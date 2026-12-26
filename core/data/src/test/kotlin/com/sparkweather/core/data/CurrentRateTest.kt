package com.sparkweather.core.data

import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.FallRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What "current" precipitation of Open-Meteo is: a sum over the last quarter of an hour, snow as water. */
class CurrentRateTest {
    private fun currentOf(json: String) =
        testJson.decodeFromString(OpenMeteoCurrentDto.serializer(), json)

    @Test
    fun aQuarterOfAnHourCountsFourTimes() {
        val cur = currentOf("""{"time":"2026-12-25T11:45","interval":900,"precipitation":0.6,"rain":0.6,"weather_code":61}""")
        assertEquals(2.4f, cur.precipMmPerHour()!!, 1e-4f)
        assertEquals(2.4f, currentOf("""{"interval":3600,"precipitation":2.4}""").precipMmPerHour()!!, 1e-4f)
    }

    @Test
    fun snowIsCountedAsWaterAndOnlyOnce() {
        // 0.7 cm of snow is 1 mm of water, which the total has in it already
        val cur = currentOf("""{"interval":3600,"precipitation":1.0,"snowfall":0.7,"weather_code":73}""")
        assertEquals(1f, cur.precipMmPerHour()!!, 1e-4f)
        assertEquals(1f, currentOf("""{"interval":3600,"snowfall":0.7}""").precipMmPerHour()!!, 1e-4f)
    }

    @Test
    fun withoutMillimetersTheCodeSaysHowHardItRains() {
        assertNull(currentOf("""{"weather_code":63}""").precipMmPerHour())
        fun strength(json: String) = OpenMeteoClient().toSnapshot(
            DefaultLocations.losAngeles,
            OpenMeteoForecastDto(
                timezone = "America/Los_Angeles",
                current = currentOf(json),
                hourly = OpenMeteoHourlyDto(time = listOf("2026-12-25T11:00"), weatherCode = listOf(63)),
                daily = OpenMeteoDailyDto(time = listOf("2026-12-25"))
            ),
            DefaultLocations.fallbackSnapshot().astronomy, null, 0L
        ).current.precipIntensityNorm

        val light = strength("""{"time":"2026-12-25T11:45","weather_code":61}""")
        val heavy = strength("""{"time":"2026-12-25T11:45","weather_code":65}""")
        assertTrue("$light, $heavy", light > 0f && heavy > light)
        assertEquals(0f, strength("""{"time":"2026-12-25T11:45","weather_code":3}"""), 0f)
        // Known to be nothing is not unknown
        assertEquals(0f, strength("""{"time":"2026-12-25T11:45","weather_code":61,"precipitation":0.0}"""), 0f)
        assertEquals(
            FallRate.share(4f, isSnow = false),
            strength("""{"time":"2026-12-25T11:45","weather_code":63,"precipitation":1.0}"""), 1e-5f
        )
    }
}
