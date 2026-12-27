package com.sparkweather.core.shaders

import com.sparkweather.core.model.WeatherCondition
import com.sparkweather.core.model.WeatherSceneState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyStageTest {
    private val clear = WeatherCondition.CLEAR_DAY.toSceneState()
    private val snow = WeatherCondition.SNOW.toSceneState()
    private val night = WeatherCondition.CLEAR_NIGHT.toSceneState()

    private class Moment(val at: Float, val look: Float, val oldSnow: Float, val newSnow: Float, val precip: Float)

    /** Every tenth of a second of the change in one place. */
    private fun change(from: WeatherSceneState, to: WeatherSceneState): List<Moment> {
        val director = SkyDirector().apply { snapTo(from, place = "city") }
        val aim = SkyAim()
        aim.rest(to, place = "city")
        val out = mutableListOf<Moment>()
        for (tick in 0..60) {
            director.advance(aim, tick / 10f)
            val stage = director.stage
            assertEquals(to, stage.goal)
            if (!stage.isChanging) break
            out += Moment(tick / 10f, stage.look, stage.oldSnow, stage.newSnow, director.frame.precip)
        }
        assertFalse(director.stage.isChanging)
        assertEquals(1f, director.stage.look, 0f)
        return out
    }

    @Test
    fun roofsTurnWhiteLastUnderSnowThatFalls() {
        val way = change(clear, snow)
        assertTrue(way.size > 10)
        for (it in way) if (it.newSnow > 0f) {
            assertEquals(1f, it.look, 0.001f)
            assertTrue(it.precip > SkyDirector.PRECIP_SEEN)
        }
        assertTrue(way.any { it.look in 0.2f..0.8f && it.newSnow == 0f })
        assertTrue(way.any { it.newSnow in 0.1f..0.9f })
    }

    @Test
    fun roofsAreBareFirstWhileItStillSnows() {
        val way = change(snow, clear)
        assertTrue(way.any { it.oldSnow in 0.1f..0.9f && it.precip > SkyDirector.PRECIP_SEEN })
        for (it in way) if (it.look > 0f) assertEquals(0f, it.oldSnow, 0.001f)
    }

    @Test
    fun snowStaysWhereItSnowsBefore() {
        val evening = snow.copy(solarElevationDeg = -10f)
        for (it in change(snow, evening)) {
            assertEquals(1f, it.oldSnow, 0f)
            assertEquals(1f, it.newSnow, 0f)
        }
    }

    @Test
    fun theLookOnlyGoesForward() {
        for ((a, b) in listOf(clear to night, night to clear, clear to snow, snow to night)) {
            change(a, b).zipWithNext { x, y -> assertTrue(y.look >= x.look) }
        }
    }

    @Test
    fun turningRoundOnTheWayGoesBackWithoutAJump() {
        val director = SkyDirector().apply { snapTo(clear, place = "city") }
        val aim = SkyAim()
        aim.rest(night, place = "city")
        for (tick in 0..8) director.advance(aim, tick / 10f)
        val there = director.stage.look
        assertTrue(there in 0.05f..0.95f)
        aim.rest(clear, place = "city")
        director.advance(aim, 0.8f)
        assertEquals(clear, director.stage.goal)
        assertEquals(1f - there, director.stage.look, 0.05f)
    }

    @Test
    fun betweenTwoCitiesItIsNobodysWeather() {
        val director = SkyDirector().apply { snapTo(clear) }
        val aim = SkyAim()
        aim.between(clear, snow, 0.4f)
        director.advance(aim, 0.1f)
        assertNull(director.stage.goal)
    }

    @Test
    fun reduceMotionIsOnePlainFade() {
        val director = SkyDirector().apply { snapTo(clear) }
        director.changePlainlyTo(snow, now = 0f)
        val aim = SkyAim()
        aim.rest(snow)
        director.advance(aim, SkyDirector.PLAIN_S / 2, SkyDirector.PLAIN_S)
        assertEquals(snow, director.stage.goal)
        assertEquals(0.5f, director.stage.look, 0.01f)
        assertEquals(1f, director.stage.newSnow, 0f)
    }
}
