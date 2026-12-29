package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The stars over the sea of a widget, which fade out and in during a film of eight seconds. */
class LivingStarsTest {
    private val frames = 80
    private fun night(cover: Float) = WeatherSceneState(condition = WeatherCondition.CLEAR_NIGHT, solarElevationDeg = -40f, cloudCover = cover, precipIntensity = 0f, windSpeed = 2f)
    private fun pulses(seed: Int = 7) = List(200) { StarPulse(it + 10, seed, isBright = false, loopS = 8f) }

    private class Sky(val picture: IntArray, val calm: IntArray, val stars: LivingStars)

    private fun sky(scene: WeatherSceneState, seed: Int = 3): Sky {
        val calm = IntArray(COLUMNS * ROWS)
        val stars = LivingStars(8f)
        return Sky(StillSky.paint(scene, StillSkyView(COLUMNS, ROWS, 146, hasDisc = false, seed = seed), calm, stars), calm, stars)
    }

    @Test
    fun theLoopClosesWithoutAJumpForEveryStar() {
        for (pulse in pulses()) {
            assertEquals(pulse.at(0f), pulse.at(1f), 0.001f)
            val steps = List(frames) { abs(pulse.at((it + 1) % frames / 80f) - pulse.at(it / 80f)) }
            // A fade of 0.7 s, the quickest there is, has its steepest step in the middle
            assertTrue("a jump of ${steps.max()}", steps.max() < 0.23f)
        }
    }

    @Test
    fun aStarNeverFlickers() {
        for (pulse in pulses()) {
            val light = List(frames) { pulse.at(it / 80f) }
            val turns = light.indices.count { i ->
                val before = light[i] - light[(i + frames - 1) % frames]
                val after = light[(i + 1) % frames] - light[i]
                before > 0f && after <= 0f
            }
            assertTrue("comes back $turns times in a loop", turns <= 2)
        }
    }

    @Test
    fun theyNeverFadeTogether() {
        for (seed in listOf(7, 4711, -90210)) {
            val stars = pulses(seed)
            val sums = List(frames) { t -> stars.sumOf { it.at(t / 80f).toDouble() } / stars.size }
            assertTrue("the sky as a whole keeps its light: ${sums.min()} to ${sums.max()}", sums.max() - sums.min() < 0.09)
            val dim = List(frames) { t -> stars.count { it.at(t / 80f) < 0.5f } }
            assertTrue("some are always out, and never many: $dim", dim.min() > 0.1 * stars.size && dim.max() < 0.35 * stars.size)
            assertTrue("each has its own moment", stars.filter { !it.isSteady }.map { star -> List(frames) { star.at(it / 80f) } }.distinct().size == stars.count { !it.isSteady })
        }
    }

    @Test
    fun someShineOnAndSomeGoOut() {
        val stars = pulses()
        assertTrue(stars.count { it.isSteady } in 15..60)
        assertTrue(stars.count { it.least == 0f } in 60..130)
        assertTrue(stars.count { it.least in 0.1f..0.6f } > 40)
        // The brightest hold the picture together
        assertTrue(List(50) { StarPulse(it, 7, isBright = true, loopS = 8f) }.all { it.least >= 0.34f })
    }

    @Test
    fun aPlaceHasItsStarsAtEveryStart() {
        val first = sky(night(0f))
        val again = sky(night(0f))
        assertArrayEquals(first.picture, again.picture)
        for (t in listOf(0f, 0.3f, 0.9f)) for (k in 0 until first.stars.size) assertEquals(first.stars.color(k, 0, t), again.stars.color(k, 0, t))
        assertNotEquals(first.picture.toList(), sky(night(0f), seed = 4).picture.toList())
    }

    @Test
    fun moreStarsComeAsTheCloudsGo() {
        val lit = listOf(1f, 0.6f, 0.5f, 0.4f, 0.3f, 0f).map { cover -> (3..12).sumOf { sky(night(cover), it).stars.size } }
        assertEquals("$lit", lit.sorted(), lit)
        assertTrue("steps between: $lit", lit.zipWithNext().drop(1).all { (few, many) -> many > few })
        // At least twice as many as the usual sky has on a clear night
        val calm = IntArray(COLUMNS * ROWS)
        val usual = StillSky.paint(night(0f), StillSkyView(COLUMNS, ROWS, 146, hasDisc = false, seed = 3), calm)
        assertTrue(sky(night(0f)).stars.size > 2 * usual.indices.count { usual[it] != calm[it] })
    }

    @Test
    fun theUsualStarsStayWhereTheyAre() {
        val view = StarView.window(COLUMNS, 146, ROWS)
        val usual = StarField(SkyPlace.NOWHERE, view)
        val rich = StarField(SkyPlace.NOWHERE, view, more = LivingStars.MORE)
        val bright = usual.spots.cells.toList().chunked(2)
        assertTrue(bright.size > 5)
        for ((x, y) in bright) assertTrue("$x, $y", rich.map[y * COLUMNS + x] ushr 16 and 0xFF > 150)
        // Clouds only cover them, but for those few that the glow of a clear moon reaches
        val clear = sky(night(0f)).stars.let { s -> (0 until s.size).map(s::cell) }
        val clouded = sky(night(0.45f)).stars.let { s -> (0 until s.size).map(s::cell) }
        assertTrue("${(clouded - clear.toSet()).size} of ${clouded.size}", (clouded - clear.toSet()).size <= clouded.size / 12)
    }

    @Test
    fun aPictureNeedsFewColorsForThem() {
        val sky = sky(night(0f))
        val most = (0 until frames).maxOf { t -> (0 until sky.stars.size).map { sky.stars.color(it, sky.calm[sky.stars.cell(it)], t / 80f) }.distinct().size }
        // The palette of a film's picture has 256, and the sea needs its share
        assertTrue("$most colors", most <= 130)
    }

    @Test
    fun whoeverIsLeftOutGoesAsAWhole() {
        val stars = sky(night(0f)).stars
        val before = (0 until stars.size).map(stars::cell)
        val gone = stars.leaveOut { it % COLUMNS < COLUMNS / 2 }
        val left = (0 until stars.size).map(stars::cell)
        assertTrue(left.all { it % COLUMNS >= COLUMNS / 2 })
        assertEquals(before.toSet(), left.toSet() + gone)
    }

    /** The app's other widgets paint their nights with the same code: only what twinkles is richer. */
    @Test
    fun whoeverAsksForNoLivingStarsGetsTheUsualSky() {
        for (cover in listOf(0f, 0.3f, 0.5f, 1f)) for (seed in listOf(0, 9)) {
            val view = StillSkyView(COLUMNS, ROWS, 146, seed = seed)
            val calm = IntArray(COLUMNS * ROWS)
            val field = StarField(SkyPlace.NOWHERE, view.stars)
            val picture = StillSky.paint(night(cover), view, calm)
            val stars = picture.indices.filter { picture[it] != calm[it] }
            assertTrue(stars.all { field.map[it] ushr 16 and 0xFF > 0 })
            if (cover == 0f) assertTrue("${stars.size}", stars.size > 40)
        }
    }

    private companion object {
        const val COLUMNS = 192
        const val ROWS = 48
    }
}
