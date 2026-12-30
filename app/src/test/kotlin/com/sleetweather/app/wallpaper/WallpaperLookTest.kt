package com.sleetweather.app.wallpaper

import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the launcher is told, and when a film of the sea is another one. */
class WallpaperLookTest {
    private val layout = WallpaperLayout(1080, 2400, 2.625f, 5, moves = true)

    private fun content(condition: WeatherCondition, elevation: Float, cover: Float = 0.1f, precip: Float = 0f) = WallpaperContent(
        DefaultLocations.initialList().first(),
        WeatherSceneState(condition = condition, solarElevationDeg = elevation, cloudCover = cover, precipIntensity = precip, windSpeed = 4f),
        skyline = null, sea = null, seaProblem = null, prefs = AppPreferences()
    )

    private val day = content(WeatherCondition.CLEAR_DAY, 45f)
    private val night = content(WeatherCondition.CLEAR_NIGHT, -40f)

    @Test
    fun `letters stay white wherever black ones would be hard to read`() {
        for (content in listOf(night, content(WeatherCondition.SUNSET, 2f), content(WeatherCondition.THUNDERSTORM, 20f, 1f, 0.9f))) {
            assertFalse("${content.scene.condition}", WallpaperTones.of(content).kind.isBright)
        }
        assertFalse("a dark sea lies under the icons", WallpaperTones.of(day, sea = 0xFF10344C.toInt()).kind.isBright)
        assertTrue(WallpaperTones.isBright(0xFFE0E8F0.toInt()))
        assertFalse(WallpaperTones.isBright(0xFF3C78B4.toInt()))
    }

    @Test
    fun `a few more clouds are no news for the phone, but night is`() {
        assertEquals(WallpaperTones.of(day).kind, WallpaperTones.of(content(WeatherCondition.CLEAR_DAY, 43f, 0.14f)).kind)
        assertNotEquals(WallpaperTones.of(day).kind, WallpaperTones.of(night).kind)
    }

    private fun key(meters: Float = 1.2f, elevation: Float = 45f, content: WallpaperContent = day, layout: WallpaperLayout = this.layout) =
        SeaKey.of(content, SeaReading(meters, SeaLight(elevation, 1f, isMoon = false)), layout)

    @Test
    fun `a film is made anew only when it would look different`() {
        assertEquals("the same in every run of the app", key(), key())
        assertEquals("waves of the same tenth of a meter", key(1.2f), key(1.22f))
        assertNotEquals(key(1.2f), key(1.4f))
        assertEquals("the sun hardly moved", key(elevation = 45f), key(elevation = 46f))
        assertNotEquals(key(elevation = 10f), key(elevation = 4f))
        assertNotEquals(key(), key(content = night))
        assertNotEquals("another pixel size", key(), key(layout = layout.copy(cell = 6)))
    }

    @Test
    fun `the preview makes the film of the home screen`() {
        assertEquals(key(), key(layout = layout.within(0.42f)))
    }
}
