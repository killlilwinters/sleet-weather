package com.sleetweather.app.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Size
import com.sleetweather.core.data.GridSource
import com.sleetweather.core.data.GridStatus
import com.sleetweather.core.data.GridWindow
import com.sleetweather.core.data.MapForecasts
import com.sleetweather.core.model.GridVariable
import com.sleetweather.core.model.PointSeries
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherGrid
import com.sleetweather.core.model.WeatherMapLayer
import com.sleetweather.core.model.WebMercator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The full map is moved while its forecast loads. Every answer comes when the test says so. */
class MapForecastTest {
    /** Points come in by request, and a request goes on when whoever sent it has left. */
    private class SlowForecasts : MapForecasts {
        class Ask(val window: GridWindow) {
            val answer = CompletableDeferred<GridStatus>()
        }

        val asked = Channel<Ask>(Channel.UNLIMITED)
        private val underWay = ArrayList<Ask>()
        private val known = HashSet<Pair<Int, Int>>()

        private fun points(window: GridWindow) = (0 until window.columns * window.rows)
            .map { window.firstColumn + it % window.columns to window.firstRow + it / window.columns }

        override suspend fun cached(source: GridSource, window: GridWindow): WeatherGrid {
            val rain = points(window).map { if (it in known) 1f else Float.NaN }.toFloatArray()
            return WeatherGrid(
                window.level, window.firstColumn, window.firstRow, window.columns, window.rows,
                startStep = 0L, steps = 1, fetchedAtMs = 1L, data = mapOf(GridVariable.PRECIPITATION_MM to rain)
            )
        }

        override suspend fun cachedPlaces(source: GridSource, places: List<SavedLocation>) = emptyMap<String, PointSeries>()

        override suspend fun refresh(
            source: GridSource, window: GridWindow?, places: List<SavedLocation>, onPart: suspend () -> Unit
        ): GridStatus = coroutineScope {
            val others = underWay.toList()
            val own = Ask(window!!)
            underWay.add(own)
            asked.send(own)
            others.forEach {
                launch {
                    it.answer.await()
                    onPart()
                }
            }
            own.answer.await().also { coroutineContext.job.cancelChildren() }
        }

        fun answer(ask: Ask) {
            known += points(ask.window)
            underWay.remove(ask)
            ask.answer.complete(GridStatus.Complete)
        }
    }

    private val forecasts = SlowForecasts()
    private val map = MapForecast(forecasts) { layer, grid -> MapField(layer, grid, emptyList()) }
    private val losAngeles = MapCamera(WebMercator.x(-118.24), WebMercator.y(34.05), REGIONAL_MAP_ZOOM)
    private var camera by mutableStateOf(losAngeles)
    private var isMoved by mutableStateOf(false)
    private var nowSec by mutableDoubleStateOf(600.0)

    private fun set(change: () -> Unit) {
        change()
        Snapshot.sendApplyNotifications()
    }

    /** Runs the map, [playing] with a timeline and a clock that go on all the time. */
    private fun test(playing: Boolean = false, block: suspend CoroutineScope.() -> Unit) = runBlocking {
        val loading = launch {
            map.maintain {
                ForecastView(
                    WeatherMapLayer.PRECIPITATION, GridSource.WEATHER, camera, Size(1080f, 2160f), 2.75f,
                    isMoved, nowSec, emptyList()
                )
            }
        }
        val timeline = launch {
            while (playing) {
                set { nowSec += 0.01 }
                delay(4)
            }
        }
        block()
        loading.cancelAndJoin()
        timeline.cancelAndJoin()
    }

    private suspend fun next() = withTimeout(3_000) { forecasts.asked.receive() }

    private suspend fun waitUntil(condition: () -> Boolean) = withTimeout(3_000) { while (!condition()) delay(2) }

    /** About four tenths of a screen to the west and north. */
    private fun pan() {
        camera = camera.copy(x = camera.x - 0.008, y = camera.y - 0.015)
    }

    private fun gaps() = map.field!!.grid.slice(GridVariable.PRECIPITATION_MM, 0)!!.count { it.isNaN() }

    private val isReady get() = map.isReady(WeatherMapLayer.PRECIPITATION)

    @Test
    fun aPanDuringTheFirstLoadingIsAskedForWithoutWaiting() {
        for (playing in listOf(false, true)) MapForecastTest().run {
            test(playing) {
                val first = next()
                set { pan() }
                val second = next()
                assertFalse(first.answer.isCompleted)
                assertTrue(second.window != first.window)
                assertFalse(isReady)
                forecasts.answer(second)
                waitUntil { map.status == MapDataStatus.Ready }
                assertEquals(0, gaps())
                assertEquals(second.window.firstColumn, map.field!!.grid.firstColumn)
                assertTrue(isReady)
            }
        }
    }

    /** Half a picture would show as gaps in the data, so the ground stays bare until all of it is there. */
    @Test
    fun theFirstForecastComesInOnePiece() = test {
        val first = next()
        set { pan() }
        val second = next()
        forecasts.answer(first)
        waitUntil { map.field != null }
        assertTrue(gaps() > 0)
        assertFalse(isReady)
        forecasts.answer(second)
        waitUntil { isReady }
        assertEquals(0, gaps())
    }

    @Test
    fun theOldPictureStaysUntilTheMapRestsAndGoesOnFillingThen() {
        for (playing in listOf(false, true)) MapForecastTest().run {
            test(playing) {
                forecasts.answer(next())
                waitUntil { map.status == MapDataStatus.Ready }
                val old = map.field
                set { isMoved = true; pan() }
                delay(600)
                assertSame("nothing changes under the finger", old, map.field)
                assertTrue("and nothing is asked", forecasts.asked.tryReceive().isFailure)

                set { isMoved = false }
                waitUntil { map.field !== old }
                assertTrue("what is known of the new view is there at once", gaps() > 0)
                assertTrue("and does not go out", isReady)
                val second = next()

                // On again before that has come: neither view waits for the other
                set { pan() }
                val third = next()
                val before = gaps()
                forecasts.answer(second)
                waitUntil { gaps() < before }
                assertTrue(isReady)
                assertEquals(MapDataStatus.Loading, map.status)
                forecasts.answer(third)
                waitUntil { map.status == MapDataStatus.Ready }
                assertEquals(0, gaps())
                assertTrue("one request for each rest", forecasts.asked.tryReceive().isFailure)
            }
        }
    }

    @Test
    fun anAnswerDuringThePauseBeforeTheNextRequestIsShownToo() = test {
        forecasts.answer(next())
        waitUntil { map.status == MapDataStatus.Ready }
        set { pan() }
        val second = next()
        val shown = map.field
        set { pan() }
        waitUntil { map.field !== shown }
        val before = gaps()
        forecasts.answer(second)
        next()
        assertTrue(gaps() < before)
    }

    @Test
    fun nothingIsMadeAgainWhenNothingNewHasCome() = test {
        assertNull(map.field)
        forecasts.answer(next())
        waitUntil { map.status == MapDataStatus.Ready }
        set { pan() }
        waitUntil { map.status == MapDataStatus.Loading }
        val shown = map.field
        assertNotNull(shown)
        next()
        assertSame(shown, map.field)
    }
}
