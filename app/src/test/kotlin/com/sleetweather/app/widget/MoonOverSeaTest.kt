package com.sleetweather.app.widget

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Light on the water has a moon above it, and without a moon there is no light. */
class MoonOverSeaTest {
    private val sizes = mapOf(TileLayout.PILL to (350f to 88f), TileLayout.CARD to (166f to 176f), TileLayout.WIDE to (350f to 176f))
    private val scene: WeatherSceneState = InventedWeather.night.toSceneState()

    private fun disc(layout: TileLayout, elevation: Float, isMoon: Boolean = true, strength: Float = 1f, cell: Int = 5): DiscPlace {
        val (w, h) = sizes[layout] ?: (78f to 88f)
        val canvas = WidgetCanvas((w * DENSITY).toInt(), (h * DENSITY).toInt(), DENSITY, cell, WidgetGlyphs(PreviewOutlines), WidgetInk())
        return SeaWindow(canvas, layout, 1f, scene, SeaLight(elevation, strength, isMoon), seed = 1).disc
    }

    @Test
    fun aMoonThatIsUpIsAlwaysInTheWindowAndOverTheWater() {
        for ((layout, size) in sizes) for (elevation in listOf(6f, 15f, 27f, 45f, 70f, 89f)) for (cell in listOf(2, 5, 8)) {
            val disc = disc(layout, elevation, cell = cell)
            val y = disc.y * WidgetGround.SKY_DP
            assertTrue("$layout at $elevation", disc.isSeen)
            assertEquals(1f, disc.light, 0f)
            assertTrue("$layout at $elevation: cut off above, $y", y >= RADIUS_DP)
            assertTrue("$layout at $elevation: in the water, $y", y + RADIUS_DP <= size.second * SeaWindow.horizonOf(layout) + cell / DENSITY)
        }
    }

    @Test
    fun alsoAMoonOfLittleLightIsThere() = assertTrue(disc(TileLayout.WIDE, 30f, strength = 0f).isSeen)

    @Test
    fun aMoonThatIsDownHasNoLightLeft() {
        for (layout in sizes.keys) for (elevation in listOf(-3f, -10f, -80f)) {
            assertFalse(disc(layout, elevation).isSeen)
            assertEquals(0f, disc(layout, elevation).light, 0f)
        }
    }

    @Test
    fun theSunStaysAsItWas() {
        assertTrue(disc(TileLayout.WIDE, 5f, isMoon = false).isSeen)
        assertFalse("too high for the window", disc(TileLayout.WIDE, 60f, isMoon = false).isSeen)
        assertEquals(1f, disc(TileLayout.WIDE, -5f, isMoon = false).light, 0f)
    }

    private companion object {
        const val DENSITY = 2.75f
        const val RADIUS_DP = 15f
    }
}
