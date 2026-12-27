package com.sleetweather.app.cards

import com.sleetweather.app.Pollutant
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.tokyo
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.HourlyIconKind
import com.sleetweather.core.model.PrecipUnit
import com.sleetweather.core.model.PressureUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextHoursTest {
    private val units = UnitFormat(TestAppStrings.english())

    // Tuesday, 1 December 2026, 9:00 in Tokyo
    private val start = 1_796_083_200L

    private fun hour(index: Int, change: HourlyForecastItem.() -> HourlyForecastItem = { this }) = HourlyForecastItem(
        time = "", tempC = 10, precipChancePct = 0, intensityLabel = "", windMs = 3, gustMs = 6, windDirDeg = 90f,
        icon = HourlyIconKind.entries.first(), epochSec = start + index * 3600L
    ).change()

    private fun next(
        hours: List<HourlyForecastItem>,
        units: UnitFormat = this.units
    ): NextHours {
        val snapshot = DefaultLocations.fallbackSnapshot(tokyo)
        val nothing = snapshot.current.copy(
            tempC = null, feelsLikeC = null, humidityPct = null, pressureHpa = null, visibilityKm = null, uvIndex = null,
            windSpeedMs = null, windGustMs = null
        )
        return NextHours(snapshot.copy(current = nothing, hourly = hours), units, is24Hour = true)
    }

    @Test
    fun `what the forecast lacks has no chart, and a gap stays a gap`() {
        val bare = next(List(24) { hour(it) })
        assertNull(bare.humidityChart())
        assertNull(bare.pressureChart())
        assertNull(bare.visibilityChart())
        assertNull(bare.uvChart())
        assertNull(bare.feltChart())
        assertNotNull(bare.windChart())
        assertNull(next(emptyList()).precipChart())
        assertNull(next(emptyList()).precipMm)

        val gap = next(List(24) { i -> hour(i) { copy(humidityPct = if (i in 5..8) null else 40 + i) } })
        val line = gap.humidityChart()!!.lines.single().values
        assertTrue((5..8).all { line[it].isNaN() } && !line[4].isNaN() && !line[9].isNaN())
        assertEquals(40f, gap.humidity!!.low, 0f)
        assertEquals(63f, gap.humidity!!.high, 0f)
    }

    @Test
    fun `hours are named on the clock of the city`() {
        val chart = next(List(24) { hour(it) { copy(humidityPct = 50) } }).humidityChart()!!
        // From nine in the morning in Tokyo: noon is three hours on
        assertEquals(listOf(3f, 9f, 15f, 21f), chart.xTicks.map { it.at })
    }

    @Test
    fun `figures are in the unit of the user and inside the scale`() {
        val inches = UnitFormat(TestAppStrings.english(), pressure = PressureUnit.INHG, precip = PrecipUnit.INCH)
        val chart = next(List(24) { i -> hour(i) { copy(pressureHpa = 1000f + i) } }, inches).pressureChart()!!
        val line = chart.lines.single().values
        assertEquals(29.53f, line[0], 0.01f)
        assertTrue(line.all { it in chart.min..chart.max })
        assertTrue(chart.yTicks.map { it.label }.distinct().size == chart.yTicks.size)
    }

    @Test
    fun `protection is asked for from an index of three, for the first stretch only`() {
        fun uv(vararg values: Float) = next(values.mapIndexed { i, uv -> hour(i) { copy(uvIndex = uv) } }).sunProtection
        assertNull(uv(0f, 1f, 2.4f, 0f))
        assertEquals(start + 3600L to start + 3 * 3600L, uv(1f, 2.5f, 6f, 2f, 0f, 5f))
    }

    @Test
    fun `an index of a pollutant is twenty for each level`() {
        assertEquals(0f, Pollutant.PM25.index(0f), 0f)
        assertEquals(20f, Pollutant.PM25.index(10f), 1e-3f)
        assertEquals(30f, Pollutant.PM25.index(15f), 1e-3f)
        assertEquals(60f, Pollutant.O3.index(130f), 1e-3f)
        assertEquals(100f, Pollutant.NO2.index(900f), 0f)
    }
}
