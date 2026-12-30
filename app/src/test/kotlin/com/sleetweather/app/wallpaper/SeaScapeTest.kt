package com.sleetweather.app.wallpaper

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeaScapeTest {
    private val screens = listOf(WallpaperLayout(1080, 2400, 2.625f, 5, moves = true), WallpaperLayout(2208, 1840, 2.4f, 5, moves = true), WallpaperLayout(2400, 1080, 2.625f, 8, moves = false))
    private val day = WeatherSceneState(condition = WeatherCondition.CLEAR_DAY, solarElevationDeg = 40f, cloudCover = 0.2f, precipIntensity = 0f, windSpeed = 4f)

    private fun scape(layout: WallpaperLayout, meters: Float = 1f, elevation: Float = 20f, isMoon: Boolean = false) =
        SeaScape(layout, SeaReading(meters, SeaLight(elevation, 1f, isMoon)), day)

    @Test
    fun `no wave is cut off above`() {
        val layout = screens[0].copy(width = 540, cell = 10)
        for (meters in listOf(0.5f, 3f, 9f)) {
            val scape = scape(layout, meters)
            val loop = scape.open(seed = 3, from = 70)
            repeat(12) {
                val water = loop.next(1)
                val edge = scape.top * scape.columns
                assertTrue("$meters m", (edge until edge + scape.columns).all { water[it] == 0 })
            }
        }
    }

    @Test
    fun `the water covers all of the screen below the horizon`() {
        val layout = screens[0].copy(width = 540, cell = 10)
        val scape = scape(layout, 2f)
        val water = scape.open(seed = 3, from = 0).next(1)
        val below = ((SeaScape.HORIZON + 0.03f) * scape.rows).toInt() * scape.columns
        assertTrue((below until water.size).all { water[it] != 0 })
    }

    @Test
    fun `the sun goes down behind the horizon`() {
        for (layout in screens) {
            assertEquals(SeaScape.HORIZON, scape(layout, elevation = 0f).disc.y, 0.01f)
            assertTrue(scape(layout, elevation = 10f).disc.y < scape(layout, elevation = 3f).disc.y)
            assertFalse("over the screen", scape(layout, elevation = 85f).disc.isSeen)
        }
    }

    @Test
    fun `a moon that is up is on the screen, and one that is down is not`() {
        for (layout in screens) {
            for (elevation in listOf(1f, 20f, 60f, 89f)) scape(layout, elevation = elevation, isMoon = true).disc.let {
                assertTrue("$elevation in $layout: ${it.y}", it.isSeen && it.y in 0.12f..SeaScape.HORIZON && it.light == 1f)
            }
            assertFalse(scape(layout, elevation = -5f, isMoon = true).disc.isSeen)
        }
    }
}
