package com.sleetweather.core.data

import com.sleetweather.core.model.GridVariable
import com.sleetweather.core.model.SavedLocation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue

/** A map that is moved on while the answer for where it was is still on its way. */
class MapPanRequestsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val nowMs = 500_000L * 3_600_000L + 600_000L
    private val losAngeles = SavedLocation(id = "la", name = "Los Angeles", latitude = 34.05, longitude = -118.24)

    /** 6 x 5 points, and the same two columns further east: 10 points are new. */
    private val first = GridWindow(level = 5, firstColumn = 74, firstRow = 180, columns = 6, rows = 5)
    private val second = first.copy(firstColumn = 76)

    private class Request(val url: HttpUrl) {
        val answer = CompletableDeferred<String>()
        val points: List<String> = url.queryParameter("latitude")!!.split(',')
            .zip(url.queryParameter("longitude")!!.split(',')) { latitude, longitude -> "$latitude/$longitude" }
    }

    /** Every request waits until the test answers it. */
    private class SlowHttp : HttpText {
        val sent = Channel<Request>(Channel.UNLIMITED)
        private val all = ConcurrentLinkedQueue<Request>()
        override suspend fun get(url: HttpUrl): String {
            val request = Request(url)
            all.add(request)
            sent.send(request)
            return request.answer.await()
        }

        suspend fun next(): Request = withTimeout(5_000) { sent.receive() }

        /** Or a test that fails would wait for its requests for good. */
        fun hangUp() = all.forEach { it.answer.completeExceptionally(IOException("the test is over")) }
    }

    private fun Request.succeed() {
        val start = nowMs / 3_600_000L - 4
        fun hours(v: String) = List(20) { v }.joinToString(",", "[", "]")
        val times = List(20) { (start + it) * 3600 }.joinToString(",", "[", "]")
        val all = List(points.size) { """{"hourly":{"time":$times,"precipitation":${hours("1.0")}}}""" }
        answer.complete(if (all.size == 1) all[0] else all.joinToString(",", "[", "]"))
    }

    private fun repository(http: HttpText) = WeatherGridRepository(folder.root, http, network = { 1L }) { nowMs }

    private suspend fun WeatherGridRepository.isFull(window: GridWindow) =
        !cached(GridSource.WEATHER, window).hasGaps(GridVariable.PRECIPITATION_MM, 0)

    @Test
    fun aPanAsksAtOnceAndNotAfterTheAnswerForTheOldView() = runBlocking {
        val http = SlowHttp()
        val repository = repository(http)
        val view = MutableStateFlow(first)
        // As the map does it: a new view ends what was under way for the last one
        val map = launch(Dispatchers.Default) {
            view.collectLatest { repository.refresh(GridSource.WEATHER, it, emptyList()) }
        }
        val old = http.next()
        assertEquals(30, old.points.size)
        view.value = second
        val new = withTimeoutOrNull(2_000) { http.sent.receive() }
        http.hangUp()
        assertNotNull("nothing is asked until the old view has its answer", new)
        map.cancelAndJoin()
    }

    @Test
    fun pointsOnTheirWayAreNotAskedForTwice() = runBlocking {
        val http = SlowHttp()
        val repository = repository(http)
        val places = listOf(losAngeles)
        val abandoned = launch(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, first, places) }
        val old = http.next()
        abandoned.cancelAndJoin()
        val now = async(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, second, places) }
        val new = http.next()
        assertEquals(31, old.points.size)
        assertEquals(10, new.points.size)
        assertEquals("no point twice", 41, (old.points + new.points).toSet().size)
        new.succeed()
        old.succeed()
        assertEquals(GridStatus.Complete, withTimeout(5_000) { now.await() })
        assertTrue(repository.isFull(second))
        // The view that was left has been paid for too, and is kept
        assertTrue(repository.isFull(first))
        assertTrue("one request for each view", http.sent.tryReceive().isFailure)
    }

    @Test
    fun theNewViewDoesNotWaitForASlowerOldAnswer() = runBlocking {
        val http = SlowHttp()
        val repository = repository(http)
        val elsewhere = first.copy(firstColumn = 90)
        launch(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, first, emptyList()) }
        http.next()
        val now = async(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, elsewhere, emptyList()) }
        http.next().succeed()
        assertEquals(GridStatus.Complete, withTimeoutOrNull(5_000) { now.await() })
        assertTrue(repository.isFull(elsewhere))
        http.hangUp()
    }

    @Test
    fun whateverComesFirstIsTold() = runBlocking {
        for (newComesFirst in listOf(true, false)) {
            val http = SlowHttp()
            folder.root.listFiles()!!.forEach { it.delete() }
            val repository = repository(http)
            val parts = Channel<Unit>(Channel.UNLIMITED)
            launch(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, first, emptyList()) }
            val old = http.next()
            val now = async(Dispatchers.Default) {
                repository.refresh(GridSource.WEATHER, second, emptyList()) { parts.send(Unit) }
            }
            val new = http.next()
            (if (newComesFirst) new else old).succeed()
            withTimeout(5_000) { parts.receive() }
            val grid = repository.cached(GridSource.WEATHER, second)
            val gaps = grid.slice(GridVariable.PRECIPITATION_MM, 0)!!.count { it.isNaN() }
            assertEquals(if (newComesFirst) 20 else 10, gaps)
            (if (newComesFirst) old else new).succeed()
            assertEquals(GridStatus.Complete, withTimeout(5_000) { now.await() })
            assertTrue("the last one is told by the return", parts.tryReceive().isFailure)
        }
    }

    @Test
    fun whatTheOldRequestFailedToBringIsAskedForAgain() = runBlocking {
        val http = SlowHttp()
        val repository = repository(http)
        launch(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, first, emptyList()) }
        val old = http.next()
        val now = async(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, second, emptyList()) }
        http.next().succeed()
        old.answer.completeExceptionally(IOException("timeout"))
        val again = http.next()
        assertEquals("only what is in view", 20, again.points.size)
        assertFalse(now.isCompleted)
        again.succeed()
        assertEquals(GridStatus.Complete, withTimeout(5_000) { now.await() })
        assertTrue(repository.isFull(second))
    }

    @Test
    fun aFailureOfItsOwnEndsIt() = runBlocking {
        val http = SlowHttp()
        val repository = repository(http)
        val now = async(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, first, emptyList()) }
        http.next().answer.completeExceptionally(IOException("timeout"))
        assertEquals(GridStatus.Offline, withTimeout(5_000) { now.await() })
        assertTrue(http.sent.tryReceive().isFailure)
    }

    /** Requests side by side still share one budget a minute. */
    @Test
    fun theBudgetHoldsForRequestsSideBySide() = runBlocking {
        val http = SlowHttp()
        val repository = repository(http)
        val large = GridWindow(6, 400, 280, 20, 19)
        launch(Dispatchers.Default) { repository.refresh(GridSource.WEATHER, large, emptyList()) }
        http.next()
        val other = withTimeout(5_000) { repository.refresh(GridSource.WEATHER, large.copy(level = 7), emptyList()) }
        assertTrue(other is GridStatus.RateLimited)
        assertTrue("the second never left the phone", http.sent.tryReceive().isFailure)
        http.hangUp()
    }
}
