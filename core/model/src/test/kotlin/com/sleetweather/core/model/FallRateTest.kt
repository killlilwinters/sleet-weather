package com.sleetweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FallRateTest {
    @Test
    fun mediumWeatherIsHalf() {
        assertEquals(0.5f, FallRate.share(FallRate.HALF_RAIN, isSnow = false), 1e-4f)
        assertEquals(0.5f, FallRate.share(FallRate.HALF_SNOW, isSnow = true), 1e-4f)
    }

    @Test
    fun everyStepFromDrizzleToCloudburstIsADifferentOne() {
        val rates = listOf(0.1f, 0.3f, 1f, 2.5f, 5f, 8f, 15f, 30f, 50f)
        val shares = rates.map { FallRate.share(it, isSnow = false) }
        // The least of them is still seen, and none is lost in its neighbour
        assertTrue("${shares.first()}", shares.first() > 0.06f)
        shares.zipWithNext { a, b -> assertTrue("$shares", b - a > 0.05f) }
        assertEquals(1f, shares.last(), 1e-4f)
        assertEquals(1f, FallRate.share(300f, isSnow = false), 0f)
    }

    @Test
    fun theWayBackIsTheSame() {
        for (isSnow in listOf(false, true)) {
            for (mm in listOf(0.05f, 0.1f, 0.7f, 2.5f, 9.9f)) {
                assertEquals(mm, FallRate.mmPerHour(FallRate.share(mm, isSnow), isSnow), mm * 1e-3f)
            }
        }
    }

    @Test
    fun crumbsAndNonsenseAreDry() {
        for (mm in listOf(0f, 0.01f, -1f, Float.NaN)) assertEquals(0f, FallRate.share(mm, isSnow = false), 0f)
        assertEquals(0f, FallRate.mmPerHour(0f, isSnow = true), 0f)
        assertEquals(0f, FallRate.mmPerHour(Float.NaN, isSnow = true), 0f)
    }
}
