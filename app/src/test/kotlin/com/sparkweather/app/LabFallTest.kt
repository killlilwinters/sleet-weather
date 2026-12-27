package com.sparkweather.app

import com.sparkweather.core.model.FallRate
import com.sparkweather.core.model.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabFallTest {
    @Test
    fun theSkyGetsTheMillimetersAndTheWindOfTheSliders() {
        val scene = LabFall(mmPerHour = 7f, windKmh = 36f, windFromDeg = 90f, tempC = 3f).scene(moonPhase = 0.5f)
        assertEquals(7f, FallRate.mmPerHour(scene.precipIntensity, isSnow = false), 0.05f)
        assertEquals(10f, scene.windMs!!, 1e-3f)
        assertEquals(90f, scene.windFromDeg!!, 0f)
        val snow = LabFall(mmPerHour = 40f).of(WeatherCondition.SNOW)
        assertTrue(snow.tempC < 0f && snow.mmPerHour == FallRate.MOST_SNOW)
        assertEquals(0f, LabFall().of(WeatherCondition.FOG).scene(0.5f).precipIntensity, 0f)
    }

    @Test
    fun theSliderCoversDrizzleAndCloudburst() {
        for (mm in listOf(0.1f, 0.5f, 3f, 50f)) assertEquals(mm, LabFall.mmAt(LabFall.positionOf(mm, 50f), 50f), mm * 0.01f)
        assertEquals(0f, LabStance.FACING.pose(200f).heading - 200f, 0f)
        assertEquals(20f, LabStance.AWAY.pose(200f).heading, 0f)
        assertEquals(290f, LabStance.SIDE.pose(200f).heading, 0f)
    }
}
