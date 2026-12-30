package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The sun and moon over the wallpaper's sea while one look gives way to another. */
class DiscSpotTest {
    private val horizon = 0.64f
    private val high = DiscSpot(0.72f, 0.2f, isSun = true, isSeen = true, elevationDeg = 45f, horizon = horizon)
    private val low = DiscSpot(0.72f, 0.6f, isSun = true, isSeen = true, elevationDeg = 4f, horizon = horizon)
    private val moon = DiscSpot(0.72f, 0.4f, isSun = false, isSeen = true, elevationDeg = 24f, horizon = horizon)

    @Test
    fun `the same sun goes there without a jump`() {
        var last = high.y
        for (i in 0..50) {
            val y = DiscSpot.between(high, low, i / 50f, showsSun = true, sunDeg = 20f).y
            assertTrue(y >= last && abs(y - last) < 0.02f)
            last = y
        }
        assertEquals(low.y, last, 0f)
        assertSame(high, DiscSpot.between(high, low, 0f, showsSun = true, sunDeg = 45f))
    }

    @Test
    fun `the sun goes down before the moon is there, and comes up after it`() {
        assertEquals(high.y, DiscSpot.between(high, moon, 0f, showsSun = true, sunDeg = 45f).y, 1e-4f)
        var last = high.y
        for (deg in 45 downTo 0) {
            val spot = DiscSpot.between(high, moon, 0.4f, showsSun = true, sunDeg = deg.toFloat())
            assertTrue(spot.isSun && spot.y >= last)
            last = spot.y
        }
        assertEquals(horizon, DiscSpot.between(high, moon, 0.5f, showsSun = true, sunDeg = SkyDisc.HORIZON).y, 1e-4f)
        val after = DiscSpot.between(high, moon, 0.5f, showsSun = false, sunDeg = -2f)
        assertFalse(after.isSun)
        assertEquals("the moon stays where it is", moon.y, after.y, 0f)
        assertEquals(horizon, DiscSpot.between(moon, high, 0.5f, showsSun = true, sunDeg = SkyDisc.HORIZON).y, 1e-4f)
        assertEquals(high.y, DiscSpot.between(moon, high, 1f, showsSun = true, sunDeg = 45f).y, 1e-4f)
    }

    @Test
    fun `a sun above the picture sets out from its edge`() {
        val above = DiscSpot(0.72f, -4f, isSun = true, isSeen = false, elevationDeg = 80f, horizon = horizon)
        assertTrue(DiscSpot.between(above, moon, 0f, showsSun = true, sunDeg = 80f).let { it.y == -4f && !it.isSeen })
        assertTrue(DiscSpot.between(above, moon, 0.2f, showsSun = true, sunDeg = 60f).let { it.y in 0f..horizon && it.isSeen })
    }
}
