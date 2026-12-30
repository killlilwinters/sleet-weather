package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperPaceTest {
    @Test
    fun `clouds are drawn again once they have gone on by a cell`() {
        // 3200 px in cells of 5
        val rows = 640
        val calm = WallpaperPace.driftMs(rows, wind = 0f)
        val cellsMoved = 0.025f * calm / 1000f / (2.35f * 0.86f / rows)
        assertEquals(1f, cellsMoved, 0.02f)
        assertTrue(WallpaperPace.driftMs(rows, wind = 1f) <= calm)
        assertTrue(WallpaperPace.driftMs(300, wind = 0f) >= calm)
    }

    @Test
    fun `the slow tick stays within its limits at every pixel size`() {
        for (cell in 2..8) for (wind in listOf(0f, 0.5f, 1f, 3f)) {
            assertTrue(WallpaperPace.driftMs(3200 / cell, wind) in 100L..250L)
        }
        assertEquals(250L, WallpaperPace.driftMs(0, 0f))
    }

    @Test
    fun `a clear sky is drawn half as often`() {
        assertEquals(200L, WallpaperPace.driftMs(640, wind = 1f, cover = 0.1f))
        assertEquals(100L, WallpaperPace.driftMs(640, wind = 1f, cover = 0.5f))
    }

    @Test
    fun `a storm is looked at often enough for its strikes`() {
        // Lightning starts anew after a pause of 400 ms
        assertTrue(WallpaperPace.STORM_MS < 400L)
        assertTrue(WallpaperPace.EVENT_MS <= WallpaperPace.STORM_MS)
    }

    @Test
    fun `sky and sea share the pictures of the rain`() {
        val rain = WallpaperPace.RAIN_MS
        assertEquals(1000L + rain, WallpaperPace.onBeat(1000L, rain, rain * WallpaperPace.FALLS_PER_SKY))
        assertEquals(1000L + 2 * rain, WallpaperPace.onBeat(1000L, rain, WallpaperPace.SEA_MS))
        assertEquals(1000L + WallpaperPace.SNOW_MS, WallpaperPace.onBeat(1000L, WallpaperPace.SNOW_MS, WallpaperPace.SEA_MS))
        assertEquals("as often as the beat at most", 1000L, WallpaperPace.onBeat(1000L, 100L, 33L))
    }
}
