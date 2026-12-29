package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.zip.CRC32

/**
 * Whatever is done to the stars, a sky without any stays as it was to the last bit. The sums are those of
 * version 1.6.4, whose stars were scattered by chance. If one of them changes, a day, a cloud or a moon has.
 */
class SkyWithoutStarsTest {
    private val covers = listOf(0f, 0.3f, 0.5f, 0.8f, 1f)
    private val views = listOf(
        StillSkyView(108, 240), StillSkyView(200, 66, 146, discX = 0.56f, discY = 0.17f), StillSkyView(166, 80, 146, hasDisc = false, seed = 9, ceiling = 0.52f)
    )

    private fun sumOf(pictures: Sequence<IntArray>): String {
        val sum = CRC32()
        pictures.forEach { picture -> picture.forEach { argb -> repeat(4) { sum.update(argb ushr 8 * it) } } }
        return sum.value.toString(16)
    }

    /** By day all of the picture, and what falls too. */
    @Test
    fun aDayIsAsItWas() {
        val scenes = WeatherCondition.entries.filter { !it.isNight }.flatMap { weather ->
            covers.map { weather.toSceneState().copy(cloudCover = it, solarElevationDeg = weather.defaultSolarElevationDeg.coerceAtLeast(17f)) }
        }
        assertEquals("9fb6c46a", sumOf(scenes.asSequence().flatMap { scene -> views.asSequence().map { StillSky.paint(scene, it) } }))
    }

    /** At night everything behind the stars: the dark, the clouds, the moon and its glow. */
    @Test
    fun theNightBehindTheStarsIsAsItWas() {
        val scenes = WeatherCondition.entries.flatMap { weather ->
            covers.flatMap { cover -> listOf(-40f, -8f, 2f).map { WeatherSceneState(weather, it, cover, weather.defaultPrecipIntensity, 0.4f, moonPhase = 0.5f) } }
        }
        assertEquals("8b141a23", sumOf(scenes.asSequence().flatMap { scene ->
            views.asSequence().map { view -> IntArray(view.columns * view.rows).also { StillSky.paint(scene, view, it) } }
        }))
    }
}
