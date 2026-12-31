package com.sleetweather.core.shaders.windtree

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The wind around the tree is that of the forecast, and nothing is made up. */
class TreeWindTest {
    /** The speed at 10 m beside the tree, every tenth of a second. */
    private fun speeds(wind: TreeWind, seconds: Int) = FloatArray(seconds * 10) {
        repeat(12) { wind.advance(Limbs.STEP) }
        wind.at(0f, 10f, 0f)
        wind.x * wind.toX + wind.z * wind.toZ
    }

    /** The WMO's gust: the highest mean of three seconds. */
    private fun gust(speeds: FloatArray) = speeds.toList().windowed(30) { it.average() }.max()

    @Test
    fun theMeanIsTheForecastsSpeedAndTheHighestIsItsGusts() {
        val all = listOf(3f to 6f, 8f to 13f, 14f to 21f, 25f to 36f).map { (speed, gust) -> Triple(speed, gust, speeds(TreeWind(speed, gust, 270f), 1800)) }
        for ((speed, gust, seen) in all) println("$speed/$gust: mean ${seen.average()}, gust ${gust(seen)}")
        for ((speed, gust, seen) in all) {
            assertEquals(speed.toDouble(), seen.average(), 0.07 * speed)
            assertEquals(gust.toDouble(), gust(seen), 0.12 * gust)
        }
    }

    @Test
    fun withoutGustsInTheForecastThereAreNone() {
        val seen = speeds(TreeWind(10f, null, 270f), 600)
        assertEquals(10.0, seen.average(), 0.3)
        assertTrue("${gust(seen)}", gust(seen) < 11.8)
    }

    @Test
    fun gustsComeAtTimesOfTheirOwn() {
        val seen = speeds(TreeWind(10f, 18f, 270f), 900)
        val rises = (30 until seen.size).filter { i -> seen[i] > 13f && (1..25).all { seen[i - it] < 13f } }
        val between = rises.zipWithNext { a, b -> b - a }
        assertTrue("$between", between.size > 20 && between.max() > 2.5 * between.min())
    }

    @Test
    fun itComesFromWhereTheForecastSays() {
        for ((from, x, z) in listOf(Triple(270f, 1f, 0f), Triple(90f, -1f, 0f), Triple(0f, 0f, 1f), Triple(180f, 0f, -1f))) {
            val wind = TreeWind(10f, 15f, from)
            assertEquals(x, wind.toX, 1e-4f)
            assertEquals(z, wind.toZ, 1e-4f)
        }
    }

    @Test
    fun aGustMeetsTheWindwardSideFirst() {
        val wind = TreeWind(8f, 16f, 270f)
        repeat(1200) { wind.advance(Limbs.STEP) }
        wind.send(1f)
        var west = -1
        var east = -1
        for (n in 0 until 540) {
            wind.advance(Limbs.STEP)
            wind.at(-8f, 9f, 0f)
            if (west < 0 && wind.x > 11f) west = n
            wind.at(8f, 9f, 0f)
            if (east < 0 && wind.x > 11f) east = n
        }
        assertTrue("$west $east", west in 0 until east - 60)
    }

    @Test
    fun whatIsNotKnownDoesNotBlow() {
        for (wind in listOf(TreeWind(null, 9f, 270f), TreeWind(9f, 12f, null), TreeWind(0f, 0f, 90f))) {
            repeat(600) { wind.advance(Limbs.STEP) }
            wind.at(0f, 12f, 0f)
            assertEquals(0f, hypot(wind.x, wind.z) + kotlin.math.abs(wind.y), 0f)
        }
    }
}
