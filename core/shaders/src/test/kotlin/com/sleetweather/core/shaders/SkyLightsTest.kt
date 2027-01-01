package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.windtree.BackLightSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyLightsTest {
    private fun SkyLights.at(scene: WeatherSceneState, headroom: Float = 1f, strike: StrikeGlint? = null) = apply {
        update(SkyFrame().apply { set(scene) }, FallingStar(), 540f, 1080f, headroom, strike)
    }

    private fun lights(condition: WeatherCondition, headroom: Float = 1f, strike: StrikeGlint? = null) =
        SkyLights().at(condition.toSceneState(), headroom, strike)

    /** A bolt straight down the middle of the left half. */
    private fun bolt(level: Float) = StrikeGlint().apply {
        this.level = level
        x = 0.25f
        y = 0.5f
        path = FloatArray(42) { if (it % 2 == 0) 0.25f else it / 2 / 20f }
    }

    @Test
    fun theMoonLightsTheGlassFromItsPlace() {
        val moon = lights(WeatherCondition.CLEAR_NIGHT).disc
        assertEquals(SkyDisc.MOON_X, moon.x, 0f)
        assertEquals(SkyDisc.MOON_Y, moon.y, 0f)
        assertTrue(moon.level > 0f && moon.level <= 1f)
    }

    @Test
    fun headroomMakesTheSunBrighterThanTheMoon() {
        val sun = lights(WeatherCondition.CLEAR_DAY, headroom = 2.5f).disc.level
        val moon = lights(WeatherCondition.CLEAR_NIGHT, headroom = 2f).disc.level
        assertTrue("$sun $moon", sun > moon && moon > 1f && sun <= 2.5f)
    }

    @Test
    fun anOvercastSkyHasNoDisc() {
        for (c in listOf(WeatherCondition.HEAVY_RAIN, WeatherCondition.SNOW, WeatherCondition.THUNDERSTORM)) {
            assertEquals(c.name, 0f, lights(c, headroom = 2.5f).disc.level, 0f)
        }
    }

    @Test
    fun lightningLightsTheGlassOnlyWhileItFlashes() {
        assertEquals(0f, lights(WeatherCondition.THUNDERSTORM).lightning.level, 0f)
        assertEquals(0f, lights(WeatherCondition.THUNDERSTORM, strike = bolt(0f)).lightning.level, 0f)
        assertTrue(lights(WeatherCondition.THUNDERSTORM, headroom = 2.5f, strike = bolt(1f)).lightning.level > 1.5f)
        // Never above white in SDR
        assertEquals(1f, lights(WeatherCondition.THUNDERSTORM, strike = bolt(1f)).lightning.level, 0f)
        assertEquals(0.5f, lights(WeatherCondition.THUNDERSTORM, strike = bolt(0.5f)).lightning.level, 1e-5f)
    }

    @Test
    fun eachGlassTakesTheStretchOfTheBoltNearestToIt() {
        val lights = lights(WeatherCondition.THUNDERSTORM, strike = bolt(1f))
        val light = SkyLights.Light()
        // A card the bolt passes behind: where it goes in at the top, not somewhere inside
        lights.lightningBeside(0.05f, 0.6f, 0.95f, 0.8f, 0.5f, light)
        assertEquals(0.25f, light.x, 0f)
        assertEquals(0.55f, light.y, 1e-5f)
        assertEquals(1f, light.level, 0f)
        // A button beside the bolt: the channel at its own height
        lights.lightningBeside(0.7f, 0.88f, 0.9f, 0.94f, 0.5f, light)
        assertEquals(0.25f, light.x, 0f)
        assertEquals(0.9f, light.y, 1e-5f)
        // A flash in the cloud has one place for all glass
        val flash = lights(WeatherCondition.THUNDERSTORM, strike = StrikeGlint().apply { level = 0.2f; x = 0.6f; y = 0.2f })
        flash.lightningBeside(0.05f, 0.6f, 0.95f, 0.8f, 0.5f, light)
        assertEquals(0.6f, light.x, 0f)
        assertEquals(0.2f, light.y, 0f)
        assertEquals(0.2f, light.level, 1e-5f)
    }

    @Test
    fun glassIsDrawnAnewOnlyWhenALightChanges() {
        val lights = SkyLights()
        val scene = WeatherCondition.CLEAR_NIGHT.toSceneState()
        lights.at(scene)
        val first = lights.revision
        for (i in 1..200) lights.at(scene)
        assertEquals(first, lights.revision)
        lights.at(scene, headroom = 1.5f)
        assertTrue(lights.revision != first)
    }

    @Test
    fun aCrescentIsFainterThanAFullMoon() {
        assertEquals(1f, SkyLights.moonShare(0.5f), 0f)
        assertEquals(0.25f, SkyLights.moonShare(0f), 0f)
        assertEquals(SkyLights.moonShare(0.3f), SkyLights.moonShare(0.7f), 1e-5f)
    }

    private fun BackLightSource.numbers() = listOf(level, red, green, blue, colors, soft, hazy, wide)

    /** A tree in the app gets the light that its pictures on a computer have, with or without room above white. */
    @Test
    fun aTreeIsLitByTheSameDiscAsInItsPreviews() {
        for (condition in WeatherCondition.entries) for (cover in listOf(0f, 0.3f, 0.8f)) {
            val scene = condition.toSceneState().copy(cloudCover = cover)
            val want = BackLightSource.of(scene)
            for (headroom in listOf(1f, 3f)) {
                val got = BackLightSource()
                val light = got.take(SkyLights().at(scene, headroom))
                if (want == null || want.level <= 0f) {
                    assertEquals("$condition", 0f, got.level, 0f)
                    continue
                }
                assertTrue("$condition", light != null)
                want.numbers().zip(got.numbers()).forEachIndexed { n, (a, b) -> assertEquals("$condition $cover, number $n", a, b, 0.003f) }
            }
        }
    }

    @Test
    fun aFlashOutshinesTheDiscAndIsNeverAboveWhite() {
        val got = BackLightSource()
        val lights = lights(WeatherCondition.THUNDERSTORM, headroom = 3f, strike = bolt(1f))
        assertTrue(got.take(lights) === lights.lightning)
        assertTrue("${got.level}", got.level in 0.1f..1f)
        // It has no edge that leaves could make sparkles of
        assertEquals(1f, got.soft, 0f)
    }
}
