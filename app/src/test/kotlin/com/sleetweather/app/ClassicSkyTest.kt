package com.sleetweather.app

import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.shaders.SkyPoints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32

/** The sky of the widgets of version 1.2, which are on people's home screens and never change by themselves. */
class ClassicSkyTest {
    private val losAngeles = SkyPlace.of(34.0522, -118.2437, 1_798_610_400L)
    private val sydney = SkyPlace.of(-33.8688, 151.2093, 1_798_610_400L)
    private fun sky(weather: WeatherCondition, isDay: Boolean, from: SkyPlace, seed: Int = 77) =
        PixelSkyPainter.miniSky(weather, isDay, seed, from, W, H, skyRows = 266)

    /** To the last pixel what version 1.6.4 painted: by day, and when it rains or snows. */
    @Test
    fun withoutStarsNothingHasChanged() {
        val sum = CRC32()
        for (isDay in listOf(true, false)) for (weather in WeatherCondition.entries) for (seed in listOf(0, 77, -4711)) {
            if (isDay || weather.defaultPrecipIntensity > 0.2f) sky(weather, isDay, sydney, seed).forEach { argb -> repeat(4) { sum.update(argb ushr 8 * it) } }
        }
        assertEquals("5cac0e05", sum.value.toString(16))
    }

    /** Two places differ in the cells of their stars and nowhere else. */
    @Test
    fun atNightOnlyTheStarsAreOthers() {
        for (weather in listOf(WeatherCondition.CLEAR_NIGHT, WeatherCondition.PARTLY_CLOUDY_NIGHT, WeatherCondition.FOG)) {
            val stars = listOf(losAngeles, sydney).flatMap { place -> SkyPoints(place, W, H, 266, 330).let { s -> (0 until s.size).map(s::cell) } }
            val near = stars.flatMap { listOf(it, it - 1, it + 1, it - W, it + W) }.toSet()
            val a = sky(weather, false, losAngeles)
            val b = sky(weather, false, sydney)
            val others = a.indices.filter { a[it] != b[it] }
            assertTrue("$weather: ${others.size}", others.size >= 12)
            assertTrue(others.all { it in near })
        }
    }

    /** As many as the old ones: one to 330 cells on the average over places and hours. */
    @Test
    fun thereAreAsManyAsBefore() {
        val counts = (0 until 24).flatMap { listOf(losAngeles, sydney).map { place -> SkyPoints(place.at(place.epochSec + it * 3_100_000L), W, H, 266, 330).size } }
        assertEquals(W * H / 330.0, counts.average(), 0.45 * W * H / 330)
        assertTrue("$counts", counts.min() > 25)
    }

    private companion object {
        const val W = 166
        const val H = 176
    }
}
