package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Who walks, and who only shakes a phone. */
class WalkingPaceTest {
    private val pace = WalkingPace()
    private val rng = FastRandom(77)
    private var t = 0f
    private var most = 0f

    private fun noise() = rng.range(-1f, 1f)

    /** [seconds] with 50 words of the sensor in each, and 60 frames. */
    private fun live(seconds: Float, turn: Float = 0.2f, side: () -> Float = { 0.3f }, up: (Float) -> Float) {
        most = 0f
        var frames = 0f
        repeat((seconds * 50).toInt()) {
            t += 0.02f
            pace.hear(0.02f, up(t), abs(side()), turn)
            frames += 1.2f
            while (frames >= 1f) {
                pace.advance(1 / 60f)
                frames -= 1f
            }
            most = maxOf(most, pace.speed)
        }
    }

    /** What steps at [rate] a second do to a phone held in front of the eyes. */
    private fun steps(rate: Float, push: Float): (Float) -> Float = { t ->
        push * sin(TWO_PI * rate * t) + 0.35f * push * sin(TWO_PI * 2 * rate * t + 1f) + 0.25f * noise()
    }

    @Test
    fun aWalkIsAsFastAsItsSteps() {
        live(8f, side = { 0.5f + 0.4f * noise() }, up = steps(1.8f, 1.8f))
        assertTrue("${pace.speed} m/s", pace.speed in 1.15f..1.65f)
        val walk = pace.speed
        live(8f, side = { 0.3f }, up = steps(1.4f, 1.1f))
        assertTrue("${pace.speed} m/s", pace.speed in 0.7f..1.2f && pace.speed < walk)
        live(8f, side = { 2f }, up = steps(2.7f, 9f))
        assertTrue("${pace.speed} m/s", pace.speed in 2.2f..3.2f)
        // Whoever stops has stopped a second or two later
        live(2.5f) { 0.05f * noise() }
        assertTrue("${pace.speed} m/s", pace.speed < 0.15f)
        live(3f) { 0.05f * noise() }
        assertEquals(0f, pace.speed, 0f)
    }

    @Test
    fun itSetsOffWithoutALeap() {
        var before = 0f
        repeat(10) {
            live(1f, up = steps(1.9f, 2f))
            assertTrue(pace.speed - before < 1.1f)
            before = pace.speed
        }
        assertTrue(before > 1f)
    }

    @Test
    fun aHandThatShakesDoesNotWalk() {
        // From side to side, hard, at a rate steps could have
        live(10f, turn = 3f, side = { 12f * sin(TWO_PI * 2f * t) }) { t -> 3f * sin(TWO_PI * 2f * t) + noise() }
        assertEquals(0f, most, 0f)
        // Up and down, faster than anybody runs
        live(10f, turn = 0.5f, side = { 1f }) { t -> 15f * sin(TWO_PI * 5f * t) }
        assertEquals(0f, most, 0f)
        // At a runner's rate, but as no body could take it
        live(10f, turn = 0.5f, side = { 1f }) { t -> 18f * sin(TWO_PI * 2f * t) }
        assertEquals(0f, most, 0f)
    }

    @Test
    fun aCarATramAndALiftDoNotWalkAndNothingAddsUp() {
        // A rough road: strong, and without any beat
        live(60f, side = { 1.2f * noise() }) { 1.6f * noise() + 1.1f * noise() }
        assertTrue("$most m/s", most < 0.9f)
        live(3f) { 0f }
        // A tram that speeds up for twenty seconds and brakes: a long even push, added up it were 25 m/s
        live(20f, side = { 1.3f }) { 0.15f * noise() }
        live(10f, side = { 1.5f }) { 0.15f * noise() }
        assertEquals(0f, most, 0f)
        // A lift sets off and stops
        for (push in listOf(1f, 0f, -1f, 0f)) {
            live(3f, side = { 0.05f }) { push }
            assertEquals(0f, most, 0f)
        }
    }

    @Test
    fun pickingUpThePhoneIsNoStep() {
        live(2f) { 0f }
        live(0.8f, turn = 2f, side = { 2f }) { t -> 4f * sin(TWO_PI * 1.2f * t) }
        live(3f) { 0.05f * noise() }
        assertEquals(0f, most, 0f)
    }

    private companion object {
        const val TWO_PI = (2 * PI).toFloat()
    }
}
