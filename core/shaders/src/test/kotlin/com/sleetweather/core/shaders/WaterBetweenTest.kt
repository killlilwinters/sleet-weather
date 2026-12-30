package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class WaterBetweenTest {
    private fun scene(condition: WeatherCondition, elevation: Float, cover: Float, precip: Float = 0f) =
        WeatherSceneState(condition = condition, solarElevationDeg = elevation, cloudCover = cover, precipIntensity = precip, windSpeed = 4f)

    private val day = scene(WeatherCondition.CLEAR_DAY, 45f, 0.1f)
    private val night = scene(WeatherCondition.CLEAR_NIGHT, -40f, 0.1f)
    private val rain = scene(WeatherCondition.HEAVY_RAIN, 10f, 0.95f, 0.8f)
    private val transition = SkyTransition()

    private fun light(from: WeatherSceneState, to: WeatherSceneState, p: Float): FloatArray {
        val sky = SkyFrame()
        transition.blend(from, to, p, sky)
        transition.stage(from, to, p)
        return FloatArray(3).also { WaterBetween().light(sky, from, to, if (p >= 1f) 1f else transition.look, it) }
    }

    @Test
    fun `water that has its own sky again is as it was painted`() {
        for ((a, b) in listOf(day to night, night to rain, rain to day)) for (p in listOf(0f, 1f)) {
            for (f in light(a, b, p)) assertEquals("$p", 1f, f, 0.001f)
        }
    }

    @Test
    fun `under a red dawn between night and rain it is red as well`() {
        val reddest = (1..99).map { light(night, rain, it / 100f) }.maxBy { it[0] / it[2] }
        assertTrue("${reddest.toList()}", reddest[0] > 1.5f && reddest[0] > reddest[2] * 1.4f)
    }

    @Test
    fun `it never jumps`() {
        for ((a, b) in listOf(day to night, night to day, night to rain, rain to night, day to rain)) {
            var last = light(a, b, 0f)
            for (i in 1..200) {
                val now = light(a, b, i / 200f)
                for (k in 0..2) assertTrue("$i: ${last[k]} to ${now[k]}", abs(now[k] - last[k]) < 0.12f)
                last = now
            }
        }
    }
}
