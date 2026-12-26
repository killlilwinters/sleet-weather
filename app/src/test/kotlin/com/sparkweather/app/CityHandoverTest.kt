package com.sparkweather.app

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Another city is tapped while one is still on its way back to the list. */
class CityHandoverTest {
    private val frameNanos = 16_666_667L
    private val home = mapOf("tokyo" to Rect(20f, 900f, 1060f, 1230f), "paris" to Rect(20f, 540f, 1060f, 870f))
    private val clock = BroadcastFrameClock()
    private var now = 0L

    private fun flights(test: suspend CoroutineScope.(WeatherTransitionState) -> Unit) = runBlocking {
        val state = WeatherTransitionState("tokyo")
        state.viewport = Size(1080f, 2160f)
        home.forEach { (id, rect) -> state.setCardBounds(id, rect) }
        withContext(clock) { test(state) }
    }

    private suspend fun frames(count: Int) = repeat(count) {
        yield()
        yield()
        now += frameNanos
        clock.sendFrame(now)
        yield()
    }

    private fun placeOf(state: WeatherTransitionState, id: String) = FlightGeometry().also {
        if (id == state.activeCityId) it.update(state, home.getValue(id), 0f, 40f) else state.poseLeaving(it, home.getValue(id), 0f, 40f)
    }

    private fun assertSamePlace(expected: FlightGeometry, actual: FlightGeometry) {
        assertEquals(expected.centerX, actual.centerX, 0.01f)
        assertEquals(expected.centerY, actual.centerY, 0.01f)
        assertEquals(expected.width, actual.width, 0.01f)
        assertEquals(expected.height, actual.height, 0.01f)
    }

    @Test
    fun `the city that leaves goes on from its place and the list does not light up`() = flights { state ->
        launch { state.closeToLocations("tokyo") }
        frames(4)
        val before = placeOf(state, "tokyo")
        val dim = state.listDim()
        assertTrue("half way", state.morphT in 0.2f..0.9f)

        launch { state.openFromCard("paris") }
        yield()
        assertEquals("tokyo", state.leavingId)
        assertSamePlace(before, placeOf(state, "tokyo"))
        assertEquals(dim, state.listDim(), 0.001f)
        assertEquals(1f, state.morphT, 0f)
        assertTrue(state.isAway("tokyo") && state.isAway("paris"))

        var last = state.leavingT
        repeat(8) {
            frames(1)
            assertTrue("turns back", state.leavingT >= last)
            last = state.leavingT
        }
        frames(30)
        assertNull(state.leavingId)
        assertFalse(state.inMotion)
        assertEquals(0f, state.morphT, 0f)
        assertEquals(1f, state.leavingT, 0f)
    }

    @Test
    fun `tapped again it turns round where it is`() = flights { state ->
        launch { state.closeToLocations("tokyo") }
        frames(4)
        launch { state.openFromCard("paris") }
        frames(2)
        launch { state.closeToLocations("paris") }
        frames(1)
        val tokyo = placeOf(state, "tokyo")
        val paris = placeOf(state, "paris")
        launch { state.openFromCard("tokyo") }
        yield()
        assertEquals("paris", state.leavingId)
        assertSamePlace(tokyo, placeOf(state, "tokyo"))
        assertSamePlace(paris, placeOf(state, "paris"))
        frames(30)
        assertEquals("tokyo", state.activeCityId)
        assertEquals(0f, state.morphT, 0f)
        assertNull(state.leavingId)
    }

    @Test
    fun `a pinch of the next city does not leave the last one in the air`() = flights { state ->
        launch { state.closeToLocations("tokyo") }
        frames(4)
        launch { state.openFromCard("paris") }
        frames(3)
        state.beginPinch("paris", 0L)
        val middle = Offset(540f, 1000f)
        repeat(12) { state.pinchBy(0.98f, middle, middle, 0f, 16L * (it + 1)) }
        assertNull(state.leavingId)
        assertTrue(state.isPinching)
    }
}
