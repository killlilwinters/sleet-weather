package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Where the screen is in the world. */
class WindowViewTest {
    private val view = WindowView()

    private fun hold(lean: Float = 0f, pitch: Float = 0f, heading: Float = 0f) = view.apply { set(ScreenGravity.Pose(lean, pitch), heading) }

    @Test
    fun anUprightPhoneLooksWhereItsHeadingSays() {
        hold()
        assertEquals(1f, view.into(0f, 1f, 0f), 1e-5f)
        assertEquals(1f, view.right(1f, 0f, 0f), 1e-5f)
        assertEquals(1f, view.down(0f, 0f, -1f), 1e-5f)
        hold(heading = 90f)
        assertEquals(1f, view.into(1f, 0f, 0f), 1e-5f)
        assertEquals(1f, view.right(0f, -1f, 0f), 1e-5f)
        // Overhead with the screen down it looks up, and flat on a table at the ground
        assertEquals(1f, hold(pitch = 90f).into(0f, 0f, 1f), 1e-5f)
        assertEquals(1f, hold(pitch = -90f).into(0f, 0f, -1f), 1e-5f)
        // Its right edge down, what falls goes to the right
        assertTrue(hold(lean = 30f).right(0f, 0f, -1f) > 0.49f)
    }

    @Test
    fun theThreeDirectionsStaySquareInEveryPose() {
        for (lean in -180..180 step 15) for (pitch in -90..90 step 10) for (heading in 0..345 step 45) {
            hold(lean.toFloat(), pitch.toFloat(), heading.toFloat())
            assertEquals(1f, WindowView.length(view.rightE, view.rightN, view.rightU), 1e-3f)
            assertEquals(1f, WindowView.length(view.intoE, view.intoN, view.intoU), 1e-3f)
            assertEquals(0f, view.right(view.intoE, view.intoN, view.intoU), 1e-3f)
            assertEquals(0f, view.down(view.intoE, view.intoN, view.intoU), 1e-3f)
        }
    }

    @Test
    fun aRotationSensorSaysTheSameAsAPose() {
        // Upright, its back to the heading: tipped up from lying on its back, then turned
        for (heading in 0..350 step 10) for (tip in listOf(0f, 30f, 90f, 150f, 179f)) {
            val a = tip * PI.toFloat() / 360f
            val b = -heading * PI.toFloat() / 360f
            val quaternion = WindowView().apply { set(cos(b) * sin(a), sin(b) * sin(a), sin(b) * cos(a), cos(b) * cos(a), 0) }
            hold(pitch = tip - 90f, heading = heading.toFloat())
            for ((x, y, z) in listOf(Triple(1f, 0f, 0f), Triple(0f, 1f, 0f), Triple(0f, 0f, 1f))) {
                assertEquals("$heading $tip", view.right(x, y, z), quaternion.right(x, y, z), 2e-3f)
                assertEquals("$heading $tip", view.down(x, y, z), quaternion.down(x, y, z), 2e-3f)
                assertEquals("$heading $tip", view.into(x, y, z), quaternion.into(x, y, z), 2e-3f)
            }
        }
    }

    @Test
    fun aheadIsKeptFromTheTableToOverhead() {
        for (pitch in -90..85 step 5) {
            hold(pitch = pitch.toFloat(), heading = 40f)
            val off = abs(view.aheadE * cos(40f * RAD) - view.aheadN * sin(40f * RAD))
            assertTrue("pitch $pitch: $off", off < 0.02f && view.aheadN > 0f)
        }
        // Straight overhead nothing says where ahead is: it stays
        hold(pitch = 90f, heading = 200f)
        assertTrue(view.aheadN > 0f)
    }

    private companion object {
        const val RAD = (PI / 180.0).toFloat()
    }
}
