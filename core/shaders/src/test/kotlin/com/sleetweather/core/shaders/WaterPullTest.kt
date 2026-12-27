package com.sleetweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterPullTest {
    private val pull = WaterPull()
    private val down = ScreenGravity.Down()
    private val push = ScreenGravity.Push()

    private fun hold(lean: Float = 0f, pitch: Float = 0f, seconds: Float = 2f) {
        val a = lean * PI.toFloat() / 180f
        val b = pitch * PI.toFloat() / 180f
        down.x = sin(a)
        down.y = cos(a) * cos(b)
        down.z = cos(a) * sin(b)
        repeat((seconds * 60).toInt()) { pull.advance(1f / 60f, down, push) }
    }

    private fun assertPull(x: Float, y: Float) {
        assertEquals(x, pull.x, 0.01f)
        assertEquals(y, pull.y, 0.01f)
    }

    @Test
    fun `without a sensor it is level`() {
        repeat(10) { pull.advance(1f / 60f, null, null) }
        assertPull(0f, 1f)
    }

    @Test
    fun `it goes to the lower side`() {
        hold(lean = 30f)
        assertPull(0.5f, 0.866f)
        hold(lean = -90f)
        assertPull(-1f, 0f)
    }

    @Test
    fun `on a table and tipped back the water rests at the lower edge`() {
        for (pitch in listOf(-90f, -60f, 45f, 90f)) {
            hold(pitch = pitch)
            assertPull(0f, 1f)
        }
        // A hand that trembles over the table does not throw it about
        for (i in 0 until 120) {
            down.x = 0f
            down.y = 0.05f * sin(i.toFloat())
            down.z = -1f
            pull.advance(1f / 60f, down, push)
            assertPull(0f, 1f)
        }
    }

    @Test
    fun `upside down it falls to the other edge and comes back`() {
        hold(pitch = 180f)
        assertPull(0f, -1f)
        hold(pitch = 105f)
        assertPull(0f, -1f)
        hold(pitch = 0f)
        assertPull(0f, 1f)
    }

    @Test
    fun `a swerve leaves the water behind, and no blow is too much`() {
        push.x = 0.8f
        hold(seconds = 0.2f)
        assertTrue("${pull.x}", pull.x < -0.4f)
        push.x = 40f
        push.y = -40f
        hold()
        assertTrue("${pull.x}", pull.x > -0.95f)
        assertTrue("${pull.y}", pull.y in 1f..1.65f)
        push.y = 40f
        hold()
        assertTrue("a phone that drops does not turn its sea over: ${pull.y}", pull.y > 0.3f)
        push.x = 0.03f
        push.y = 0f
        hold()
        assertPull(0f, 1f)
    }

    @Test
    fun `it never jumps`() {
        hold()
        var last = pull.y
        down.y = -1f
        repeat(60) {
            pull.advance(1f / 60f, down, push)
            assertTrue(abs(pull.y - last) < 0.12f)
            last = pull.y
        }
    }
}
