package com.sparkweather.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CityFlightTest {
    private val step = 0.001f

    private fun fromRest(from: Float, goal: Float) = FlightPath().apply {
        start(from, goal, FlightMotion.pushFrom(from, goal), FlightMotion.FLIGHT_S)
    }

    @Test
    fun `an opening never stands still and never turns back`() {
        val path = fromRest(1f, 0f)
        var last = 1f
        var time = step
        while (time < path.seconds * 0.97f) {
            val now = path.at(time)
            assertTrue("stands still at $time", now < last)
            assertTrue("past the goal at $time", now >= 0f)
            last = now
            time += step
        }
    }

    @Test
    fun `it answers in the first frame and is there after 300 to 400 ms`() {
        val path = fromRest(1f, 0f)
        assertTrue(1f - path.at(FlightClock.FRAME_S) > 0.05f)
        assertTrue(path.seconds in 0.3f..0.4f)
        assertEquals(0f, path.at(path.seconds), 0f)
        assertEquals(0f, path.speedAt(path.seconds), 0f)
    }

    @Test
    fun `there is one slowing down and no wall at the end`() {
        val path = fromRest(1f, 0f)
        val speeds = (0..360).map { abs(path.speedAt(it * step)) }
        val fastest = speeds.indexOf(speeds.max())
        assertTrue("fastest at $fastest ms", fastest < 90)
        for (i in fastest + 1..360) assertTrue("faster again at $i ms", speeds[i] <= speeds[i - 1])
        // The last 50 ms are slow: nothing arrives at speed
        assertTrue(speeds[310] < speeds[fastest] * 0.08f)
    }

    @Test
    fun `speed is the change of the value`() {
        val path = FlightPath().apply { start(0.4f, 1f, -3f, FlightMotion.FLIGHT_S) }
        for (i in 1 until 350) {
            val time = i * step
            val measured = (path.at(time + step) - path.at(time - step)) / (2 * step)
            assertEquals(measured, path.speedAt(time), 0.02f)
        }
    }

    @Test
    fun `back is the same way as there`() {
        val opening = fromRest(1f, 0f)
        val closing = fromRest(0f, 1f)
        for (i in 0..360) assertEquals(1f - opening.at(i * step), closing.at(i * step), 1e-5f)
    }

    @Test
    fun `an interrupted and reversed flight goes on at its place and speed`() {
        for (at in listOf(0.02f, 0.08f, 0.15f, 0.25f, 0.33f)) {
            val opening = fromRest(1f, 0f)
            val back = FlightPath().apply {
                start(opening.at(at), 1f, opening.speedAt(at), FlightMotion.FLIGHT_S)
            }
            assertEquals(opening.at(at), back.at(0f), 1e-5f)
            assertEquals(opening.speedAt(at), back.speedAt(0f), 1e-3f)
            assertEquals(1f, back.at(back.seconds), 0f)
            // Its speed turns round without a jump
            var last = back.speedAt(0f)
            for (i in 1..360) {
                val now = back.speedAt(i * step)
                assertTrue("speed jumps at $i ms", abs(now - last) < 0.25f)
                last = now
            }
        }
    }

    @Test
    fun `something fast and near stops sooner instead of going past`() {
        val path = FlightPath().apply { start(0.8f, 1f, 3f, FlightMotion.FLIGHT_S) }
        assertTrue(path.seconds < FlightMotion.FLIGHT_S)
        assertEquals(3f, path.speedAt(0f), 1e-4f)
        for (i in 0..360) assertTrue(path.at(i * step) <= 1f + 1e-5f)
    }

    @Test
    fun `what the fingers let go of only slows down`() {
        val path = FlightPath().apply { coast(0.6f, -2f, FlightMotion.AFTER_PINCH_S) }
        assertEquals(0.6f, path.at(0f), 1e-5f)
        assertEquals(-2f, path.speedAt(0f), 1e-3f)
        for (i in 1..320) {
            assertTrue(path.at(i * step) <= path.at((i - 1) * step))
            assertTrue(path.speedAt(i * step) >= path.speedAt((i - 1) * step) - 1e-3f)
        }
        assertEquals(0f, path.speedAt(path.seconds), 0f)
    }

    @Test
    fun `the card's text is gone before the page's comes out`() {
        val gone = (0..100).map { it / 100f }.last { FlightMotion.cardTextAlpha(it) == 0f }
        assertTrue(FlightMotion.cardSkyAlpha(gone) > 0.5f)
        assertEquals(1f, FlightMotion.cardTextAlpha(1f), 0f)
        assertEquals(1f, FlightMotion.cardSkyAlpha(1f), 0f)
        assertEquals(1f, FlightMotion.borderAlpha(1f), 0f)
        assertEquals(0f, FlightMotion.cardSkyAlpha(0f), 0f)
    }

    @Test
    fun `corners go from the card's to square without a snap`() {
        assertEquals(66f, FlightMotion.corner(0f, 66f, 1f), 1e-3f)
        assertEquals(0f, FlightMotion.corner(0f, 66f, 0f), 0f)
        assertEquals(110f, FlightMotion.corner(110f, 66f, 0f), 0f)
        val path = fromRest(1f, 0f)
        var last = 66f
        for (i in 1..360) {
            val now = FlightMotion.corner(0f, 66f, path.at(i * step))
            assertTrue(now <= last)
            assertTrue("snaps at $i ms", last - now < 0.8f)
            last = now
        }
    }

    @Test
    fun `there is one moon as soon as the page shows through`() {
        for (i in 0..100) {
            val t = i / 100f
            // Hardly any of the page is seen until the card's moon is nearly there
            if (FlightMotion.cardSkyAlpha(t) < 0.85f) assertTrue("at $t", FlightMotion.discShare(t) > 0.7f)
        }
        assertEquals("a card at rest has its own", 0f, FlightMotion.discShare(1f), 0f)
    }

    @Test
    fun `the clock moves in its first frame at any refresh rate`() {
        for (hz in listOf(60, 90, 120)) {
            val clock = FlightClock().apply { start() }
            val frame = 1_000_000_000L / hz
            assertEquals(FlightClock.FRAME_S, clock.advance(5_000_000_000L), 1e-6f)
            for (i in 1..20) clock.advance(5_000_000_000L + i * frame)
            assertEquals(FlightClock.FRAME_S + 20f / hz, clock.seconds, 1e-3f)
        }
    }

    @Test
    fun `a late frame does not make it leap`() {
        val clock = FlightClock().apply { start() }
        clock.advance(1_000_000_000L)
        // The page was composed in the frame before
        assertEquals(2 * FlightClock.FRAME_S, clock.advance(1_066_000_000L), 1e-6f)
        clock.advance(1_083_000_000L)
        val before = clock.seconds
        assertEquals(before + FlightClock.LONGEST_STEP_S, clock.advance(1_183_000_000L), 1e-6f)
    }

    @Test
    fun `a flight that takes over goes on from the last frame`() {
        val clock = FlightClock().apply { start(movedAtNanos = 1_000_000_000L) }
        assertEquals(0.0083f, clock.advance(1_008_300_000L), 1e-5f)
        // After a rest there is nothing to go on from
        clock.start(movedAtNanos = 1_000_000_000L)
        assertEquals(FlightClock.FRAME_S, clock.advance(3_000_000_000L), 1e-6f)
    }

    private fun swelling(toCard: Boolean) = FlightSwell().apply {
        start(0f, 0f, FlightMotion.swellOf(toCard, 1f), FlightMotion.FLIGHT_S)
    }

    @Test
    fun `a city swells once and comes back for good`() {
        for (toCard in listOf(false, true)) {
            val most = FlightMotion.swellOf(toCard, 1f)
            val swell = swelling(toCard)
            val values = (0..700).map { swell.at(it * step) / most }
            val peak = values.indexOf(values.max())
            assertEquals(1f, values[peak], 1e-3f)
            assertTrue("peak at $peak ms", peak in 300..340)
            for (i in 1..700) {
                assertTrue("other side at $i ms", values[i] >= 0f)
                if (i <= peak) assertTrue(values[i] >= values[i - 1] - 1e-6f) else assertTrue("again at $i ms", values[i] <= values[i - 1] + 1e-6f)
            }
            assertEquals(0f, swell.at(swell.seconds), 0f)
            assertTrue(swell.seconds in 0.5f..0.6f)
        }
    }

    @Test
    fun `the quick part of the way is as it was`() {
        val swell = swelling(false)
        for (i in 0..150) assertEquals(0f, swell.at(i * step), 0f)
    }

    @Test
    fun `the page never stops on its way into the swell`() {
        val path = fromRest(1f, 0f)
        val swell = swelling(false)
        // Its height, from a card's to a little more than the screen's
        fun height(time: Float) = (852f - 731f * path.at(time)) * (1f + swell.at(time))
        var fastest = 0f
        for (i in 1..310) {
            val now = (height(i * step) - height((i - 1) * step)) / step
            assertTrue("stands still at $i ms", now > 0f)
            if (i > 90) assertTrue("pushed again at $i ms", now <= fastest + 1f)
            fastest = if (i > 90) minOf(fastest, now) else maxOf(fastest, now)
        }
        assertTrue(height(0.31f) > 852f)
    }

    @Test
    fun `the speed of a swell is the change of its value`() {
        val swell = FlightSwell().apply { start(0.01f, -0.05f, FlightMotion.CARD_SWELL, FlightMotion.FLIGHT_S) }
        for (i in 1..600) {
            val time = i * step
            val measured = (swell.at(time + step) - swell.at(time - step)) / (2 * step)
            assertEquals("at $i ms", measured, swell.speedAt(time), 0.004f)
        }
    }

    @Test
    fun `who turns round near the goal hardly swells`() {
        assertEquals(0f, FlightMotion.swellOf(false, 0f), 0f)
        assertEquals(FlightMotion.PAGE_SWELL * 0.1f, FlightMotion.swellOf(false, 0.1f), 1e-6f)
        assertEquals(FlightMotion.CARD_SWELL, FlightMotion.swellOf(true, 1.4f), 0f)
    }
}
