package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class ClothesPullTest {
    private val frame = 1f / 60f

    private fun ClothesPull.hold(deg: Float, seconds: Float, tremble: Float = 0f, push: (Float) -> Float = { 0f }) {
        val random = Random(4)
        val a = deg * 3.14159f / 180f
        repeat((seconds / frame).toInt()) {
            fun noise() = (random.nextFloat() - 0.5f) * 2f * tremble
            advance(frame, sin(a) + noise(), cos(a) + noise(), noise(), push(it * frame), 0f)
        }
    }

    @Test
    fun aHandThatTremblesIsStill() {
        val pull = ClothesPull()
        pull.hold(12f, 1f, tremble = 0.006f)
        assertEquals(sin(12f * 3.14159f / 180f), pull.x, 0.02f)
        val x = pull.x
        val y = pull.y
        repeat(20) {
            pull.hold(12f, 0.5f, tremble = 0.006f)
            assertEquals("The clothes could never sleep", x, pull.x, 0f)
            assertEquals(y, pull.y, 0f)
            assertFalse(pull.isBusy)
        }
    }

    @Test
    fun aTurnArrives() {
        val pull = ClothesPull()
        pull.hold(30f, 0.6f)
        assertEquals(0.5f, pull.x, 0.004f)
        assertEquals(0.866f, pull.y, 0.004f)
        assertFalse(pull.isBusy)
    }

    /** A card that was covered has its sensor turned on again, and that says nothing at first. */
    @Test
    fun aSilentSensorHoldsThePhoneAsItWas() {
        val pull = ClothesPull()
        pull.hold(40f, 0.6f)
        val x = pull.x
        val y = pull.y
        repeat(12) {
            pull.advance(frame, null, null)
            assertEquals("Nobody has put it upright", x, pull.x, 0f)
            assertEquals(y, pull.y, 0f)
        }
        pull.hold(40f, 0.2f)
        assertEquals(x, pull.x, 0.004f)
        repeat(60) { pull.advance(frame, null, null) }
        assertEquals("One that never speaks is taken as upright", 0f, pull.x, 0.004f)
        assertEquals(1f, pull.y, 0.004f)
    }

    @Test
    fun aPushLeavesTheClothesBehindAndPasses() {
        val pull = ClothesPull()
        pull.hold(0f, 0.15f) { 1.2f }
        assertTrue("pushed to the right they go to the left, ${pull.x}", pull.x < -0.7f)
        pull.hold(0f, 0.15f) { 9f }
        assertTrue("and never harder than a shake may be", abs(pull.x) < 2.5f)
        pull.hold(0f, 0.6f)
        assertEquals(0f, pull.x, 0f)
        assertFalse(pull.isBusy)
    }

    @Test
    fun softBumpsHideBehindAHardOne() {
        val gate = BumpGate()
        assertFalse("it only shifts its weight", gate.allows(0, 0.01f))
        assertTrue(gate.allows(100, 0.9f))
        assertFalse(gate.allows(130, 1f))
        assertFalse(gate.allows(190, 0.4f))
        assertTrue(gate.allows(240, 0.8f))
        assertTrue(gate.allows(900, 0.1f))
    }

    @Test
    fun tumblingShoesNeverBuzz() {
        val gate = BumpGate()
        val random = Random(9)
        val felt = (0L until 5000L step 8).count { gate.allows(it, random.nextFloat()) }
        assertTrue("$felt in 5 s", felt in 15..60)
    }
}
