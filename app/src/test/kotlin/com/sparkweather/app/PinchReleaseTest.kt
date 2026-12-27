package com.sparkweather.app

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.sparkweather.app.detail.DetailSheetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a city does when the fingers let go of it: one movement that goes on from theirs. */
class PinchReleaseTest {
    private val slot = Rect(44f, 995f, 1036f, 1327f)
    private val page = Size(1080f, 2160f)

    /** Let go of at [scale], which changes by [speed] per second. */
    private class Pinch(val name: String, val scale: Float, val speed: Float)

    private val home = listOf(
        Pinch("early, with a flick", 0.93f, -2.2f), Pinch("early", 0.75f, -1.2f), Pinch("half way", 0.6f, -1f), Pinch("flick", 0.7f, -3.5f),
        Pinch("late", 0.4f, -0.6f), Pinch("very small", 0.24f, -0.5f), Pinch("slow", 0.6f, -0.1f), Pinch("rested", 0.5f, 0f),
        Pinch("turned round", 0.5f, 1.5f)
    )
    private val back = listOf(Pinch("slow", 0.9f, 0.2f), Pinch("flick", 0.8f, 2.5f), Pinch("near", 0.95f, 2f), Pinch("rested", 0.9f, 0f))

    /** The window in the frame of letting go and in all after it. */
    private fun framesOf(pinch: Pinch, check: suspend CoroutineScope.(WeatherTransitionState, suspend () -> FlightGeometry) -> Unit = { _, _ -> }): List<FlightGeometry> {
        val frames = ArrayList<FlightGeometry>()
        val clock = BroadcastFrameClock()
        val state = WeatherTransitionState("tokyo", DetailSheetState(CoroutineScope(Dispatchers.Unconfined)))
        state.viewport = page
        state.setCardBounds("tokyo", slot)
        fun window() = FlightGeometry().also { it.update(state, slot, 0f, 40f) }
        runBlocking {
            withTimeout(10_000) {
                withContext(clock) {
                    val middle = Offset(540f, 1000f)
                    state.beginPinch("tokyo", 0L)
                    var time = 0L
                    // Long enough at one speed for the state to know it
                    repeat(PINCH_EVENTS) {
                        time += EVENT_MS
                        val scale = pinch.scale - pinch.speed * (PINCH_EVENTS - 1 - it) * EVENT_MS / 1000f
                        state.pinchBy(scale / state.pinchScale, middle, middle, 0f, time)
                    }
                    var now = time * 1_000_000L
                    frames += window()
                    launch { state.finishPinch(time + EVENT_MS) }
                    val next: suspend () -> FlightGeometry = {
                        yield()
                        yield()
                        now += FRAME_NANOS
                        clock.sendFrame(now)
                        yield()
                        window()
                    }
                    check(state, next)
                    do frames += next() while (state.isUnsettled)
                }
            }
        }
        return frames
    }

    private fun wayBetween(a: FlightGeometry, b: FlightGeometry) =
        hypot(hypot(b.width - a.width, b.height - a.height), hypot(b.centerX - a.centerX, b.centerY - a.centerY))

    @Test
    fun `it goes home without standing still`() = home.forEach { pinch ->
        val frames = framesOf(pinch)
        val speeds = frames.zipWithNext(::wayBetween)
        val turn = frames.indices.minBy { frames[it].width }
        // All the way to the farthest point, and forward until it is all but in its place
        val settled = frames.indices.last { slot.width - frames[it].width > slot.width * 0.02f }
        for (i in 0 until settled) assertTrue("${pinch.name}: ${speeds[i]} px in frame $i of $settled", speeds[i] > 5f)
        assertTrue("${pinch.name}: turns in frame $turn", turn < settled)
        assertEquals(slot.width, frames.last().width, 0f)
        assertEquals(slot.height, frames.last().height, 0f)
    }

    @Test
    fun `it turns once and has no second dip`() = home.forEach { pinch ->
        val widths = framesOf(pinch).map { it.width }
        val turn = widths.indices.minBy { widths[it] }
        for (i in 1..turn) assertTrue("${pinch.name}: forward in frame $i", widths[i] <= widths[i - 1])
        for (i in turn + 1 until widths.size) assertTrue("${pinch.name}: back in frame $i", widths[i] >= widths[i - 1] - 0.01f)
        assertTrue("${pinch.name}: gives less than after a tap", widths.min() < slot.width * (1f + FlightMotion.CARD_SWELL))
        // Forward it only gets quicker once and slower once
        val speeds = widths.drop(turn).zipWithNext { a, b -> b - a }
        val quickest = speeds.indices.maxBy { speeds[it] }
        for (i in quickest + 1 until speeds.size) assertTrue("${pinch.name}: quicker again in frame $i", speeds[i] <= speeds[i - 1] + 0.01f)
    }

    @Test
    fun `it starts with the speed of the fingers`() = home.forEach { pinch ->
        val frames = framesOf(pinch)
        val fingers = pinch.speed * page.width / 60f
        // The pull home sets in at once and changes that a little within the first frame
        assertEquals(pinch.name, fingers, frames[1].width - frames[0].width, 12f)
        if (pinch.speed < -1f) assertTrue(pinch.name, frames[1].width - frames[0].width < fingers * 0.5f)
    }

    @Test
    fun `a page that is opened again carries on and does not stop short`() = back.forEach { pinch ->
        val frames = framesOf(pinch)
        val farthest = frames.indices.maxBy { frames[it].width }
        for (i in 1 until farthest) {
            val left = frames[farthest].width - frames[i].width
            if (left > 3f) assertTrue("${pinch.name}: stands in frame $i", frames[i + 1].width - frames[i].width > 0.5f)
        }
        assertEquals(pinch.speed * page.width / 60f, frames[1].width - frames[0].width, 8f)
        assertTrue("${pinch.name}: ${frames[farthest].width}", frames[farthest].width < page.width * 1.03f)
        assertEquals(page.width, frames.last().width, 0f)
    }

    @Test
    fun `another city can be tapped while it comes forward`() = home.forEach { pinch ->
        framesOf(pinch) { state, next ->
            state.setCardBounds("paris", slot.translate(0f, 400f))
            var before = next()
            var last = 0f
            repeat(6) {
                val now = next()
                last = now.width - before.width
                before = now
            }
            launch { state.openFromCard("paris") }
            yield()
            fun leaving() = FlightGeometry().also { state.poseLeaving(it, slot, 0f, 40f) }
            assertEquals(pinch.name, before.width, leaving().width, 0.01f)
            assertEquals(pinch.name, before.height, leaving().height, 0.01f)
            next()
            assertEquals("${pinch.name}: at its speed", last, leaving().width - before.width, 14f)
            assertFalse(state.isPinching)
        }
    }

    private fun Rect.translate(x: Float, y: Float) = Rect(left + x, top + y, right + x, bottom + y)

    private companion object {
        const val PINCH_EVENTS = 12
        const val EVENT_MS = 8L
        const val FRAME_NANOS = 16_666_667L
    }
}
