package com.sparkweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** The phone in the world: at once with the hand, slowly with the compass, and never with a leap. */
class PhoneAttitudeTest {
    private val phone = PhoneAttitude()
    private var nanos = 1_000_000_000L

    /** A rotation: tipped from lying on its back, then turned to a heading. */
    private class Turn(tipDeg: Float, headingDeg: Float) {
        private val a = tipDeg * RAD / 2
        private val b = -headingDeg * RAD / 2
        val x = cos(b) * sin(a)
        val y = sin(b) * sin(a)
        val z = sin(b) * cos(a)
        val w = cos(b) * cos(a)
    }

    /**
     * One frame with the phone at [heading], as the gyroscope knows it in a world of its own that is
     * turned by [gyroOff], and the compass with an error of [compassOff].
     */
    private fun frame(heading: Float, tip: Float = 90f, gyroOff: Float = 0f, compassOff: Float = 0f, isSure: Boolean = true) {
        nanos += FRAME_NS
        Turn(tip, heading + gyroOff).let { phone.hearGyro(it.x, it.y, it.z, it.w, nanos, 0) }
        Turn(tip, heading + compassOff).let { phone.hearCompass(it.x, it.y, it.z, it.w, isSure) }
        phone.advance(FRAME_NS / 1e9f)
    }

    private fun heading() = atan2(phone.view.intoE, phone.view.intoN) / RAD
    private fun off(a: Float, b: Float) = PhoneAttitude.wrap((a - b) * RAD) / RAD

    @Test
    fun itLooksWhereTheCompassSaysWhateverWorldTheGyroscopeHas() {
        for (gyroOff in listOf(0f, 77f, 180f, 300f)) {
            phone.reset()
            repeat(30) { frame(heading = 120f, gyroOff = gyroOff) }
            assertEquals(0f, off(120f, heading()), 0.5f)
        }
        assertEquals(1f, phone.trust, 0.7f)
    }

    @Test
    fun itFollowsTheHandWithoutLagAllTheWayRound() {
        repeat(30) { frame(0f, gyroOff = 40f) }
        // A turn in two seconds, across north as well
        for (i in 1..240) {
            val heading = i * 3f
            frame(heading, gyroOff = 40f)
            assertTrue("at $heading: ${heading()}", kotlin.math.abs(off(heading, heading())) < 8f)
        }
        repeat(20) { frame(720f, gyroOff = 40f) }
        assertEquals(0f, off(0f, heading()), 0.5f)
    }

    @Test
    fun aCompassThatCorrectsItselfTurnsTheWorldSlowly() {
        repeat(30) { frame(90f, gyroOff = 10f) }
        var before = heading()
        var most = 0f
        // 60 degrees at once, and after ten seconds it has its way
        repeat(1200) {
            frame(90f, gyroOff = 10f, compassOff = 60f)
            most = maxOf(most, kotlin.math.abs(off(heading(), before)))
            before = heading()
        }
        assertTrue("$most degrees in a frame", most <= PhoneAttitude.MOST_CORRECTION / 60f + 0.02f)
        assertEquals(0f, off(150f, heading()), 1.5f)
    }

    @Test
    fun straightUpAndDownNothingLeaps() {
        repeat(30) { frame(30f, tip = 170f) }
        val last = FloatArray(3)
        fun take() { last[0] = phone.view.rightE; last[1] = phone.view.upN; last[2] = phone.view.intoU }
        take()
        // Through straight overhead, where a heading turns over by 180 degrees
        for (i in 0..60) {
            frame(30f, tip = 170f + i / 3f)
            val moved = kotlin.math.abs(phone.view.rightE - last[0]) + kotlin.math.abs(phone.view.upN - last[1]) + kotlin.math.abs(phone.view.intoU - last[2])
            assertTrue("$i: $moved", moved < 0.05f)
            take()
        }
    }

    @Test
    fun magneticNorthIsCorrectedToTrueNorth() {
        // Where the needle points 12 degrees east of north, what it calls north lies 12 degrees to the east
        phone.declinationDeg = 12f
        repeat(30) { frame(0f) }
        assertEquals(12f, heading(), 0.5f)
    }

    @Test
    fun withoutNorthThereIsNoWindAndADoubtfulOneCountsLess() {
        nanos += FRAME_NS
        Turn(90f, 0f).let { phone.hearGyro(it.x, it.y, it.z, it.w, nanos, 0) }
        repeat(60) { phone.advance(1 / 60f) }
        assertEquals(0f, phone.trust, 1e-4f)
        repeat(240) { frame(0f, isSure = false) }
        assertTrue("${phone.trust}", phone.trust in 0.5f..0.7f)
        repeat(240) { frame(0f) }
        assertTrue(phone.trust > 0.95f)
        // Once sure, the gyroscope keeps north for a while
        repeat(600) { frame(0f, isSure = false) }
        assertTrue(phone.trust > 0.95f)
        var before = phone.trust
        repeat(2400) {
            frame(0f, isSure = false)
            assertTrue(before - phone.trust < 0.02f)
            before = phone.trust
        }
        assertTrue(phone.trust < 0.7f)
    }

    @Test
    fun aRotationHasTwoNamesAndBothAreTheSame() {
        repeat(30) { frame(200f) }
        val into = floatArrayOf(phone.view.intoE, phone.view.intoN, phone.view.intoU)
        repeat(10) {
            nanos += FRAME_NS
            Turn(90f, 200f).let { phone.hearGyro(-it.x, -it.y, -it.z, -it.w, nanos, 0) }
            phone.advance(1 / 60f)
            val dot = (into[0] * phone.view.intoE + into[1] * phone.view.intoN + into[2] * phone.view.intoU).coerceIn(-1f, 1f)
            assertTrue(acos(dot) < 0.01f)
        }
    }

    private companion object {
        const val RAD = (PI / 180.0).toFloat()
        const val FRAME_NS = 16_666_667L
    }
}
