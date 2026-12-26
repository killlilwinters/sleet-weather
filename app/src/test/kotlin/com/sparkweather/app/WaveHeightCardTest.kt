package com.sparkweather.app

import com.sparkweather.app.cards.inOrder
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.core.model.CardLayout
import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.DistanceUnit
import com.sparkweather.core.model.ForecastTab
import com.sparkweather.core.model.PageCard
import com.sparkweather.core.model.WaveForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class WaveHeightCardTest {
    private val units = UnitFormat(TestAppStrings.english())
    private val start = 1_796_083_200L

    private fun hours(metres: List<Float?>, hour: Float, units: UnitFormat = this.units) =
        WaveHours.of(WaveForecast(0L, start, metres), start + (hour * 3600).toLong(), ZoneOffset.UTC, units, is24Hour = true)

    @Test
    fun `the water begins a little before now`() {
        val water = hours(List(48) { 1f + it / 10f }, hour = 6.5f)!!
        assertEquals(3.5f, water.now, 1e-3f)
        assertEquals(1.3f, water.values.first(), 1e-3f)
        assertEquals(25, water.values.size)
        // What has passed is no longer among the highest to come
        assertEquals(3.7f, water.highestM, 1e-3f)
        assertEquals(2f, hours(listOf(9f, 9f, 2f, 1f, 1f), hour = 2f)!!.highestM, 0f)
    }

    @Test
    fun `there are no holes in the sea and none is made up`() {
        val water = hours(listOf(1f, null, 2f, 2f, 3f, null, 4f), hour = 3f)!!
        assertEquals(3, water.values.size)
        assertEquals(1f, water.now, 0f)
        assertNull(hours(listOf(1f, 1f, 1f, null, 1f), hour = 3f))
        assertNull(hours(listOf(1f, 1f, 1f, 1f), hour = 3f))
        assertNull(hours(listOf(1f, 1f), hour = -2f))
        assertNull(hours(listOf(1f, 1f), hour = 40f))
    }

    @Test
    fun `a height is named only where the water leaves room for it`() {
        val rising = hours(List(20) { 0.8f } + listOf(1.2f, 1.8f, 2.6f, 3.2f, 3.2f), hour = 3f)!!
        assertEquals(listOf("2 m", "4 m"), rising.levels.map { it.second })
        assertFalse(rising.isBelow(2f, from = 21f))
        assertTrue(rising.isBelow(4f, from = 21f))
        val falling = hours(listOf(3.2f, 3.2f, 3f) + List(20) { 0.8f }, hour = 2f)!!
        assertTrue(falling.isBelow(2f, from = 18f))
        // The highest wave may reach the topmost line
        assertTrue(hours(List(10) { 4f }, hour = 3f)!!.let { it.isBelow(it.axis.max, from = 0f) })
    }

    @Test
    fun `heights have one decimal in both units`() {
        assertEquals("0.6 m", units.waveOnCard(0.64f))
        assertEquals("1.0 m", units.waveOnCard(1f))
        assertEquals("2.1 ft", UnitFormat(TestAppStrings.english(), distance = DistanceUnit.MI).waveOnCard(0.64f))
        assertEquals("--", units.waveOnCard(null))
    }

    @Test
    fun `an absent card says why`() {
        val sea = WaveForecast(0L, start, listOf(1f, 1f))
        assertEquals(WaveCardState.SHOWN, WaveCardState.of(sea, hasReading = true, isWanted = true))
        assertEquals(WaveCardState.OFF, WaveCardState.of(sea, hasReading = true, isWanted = false))
        assertEquals(WaveCardState.OFF, WaveCardState.of(null, hasReading = false, isWanted = false))
        assertEquals(WaveCardState.NO_READING, WaveCardState.of(null, hasReading = false, isWanted = true))
        assertEquals(WaveCardState.NO_READING, WaveCardState.of(sea, hasReading = false, isWanted = true))
        assertEquals(WaveCardState.INLAND, WaveCardState.of(WaveForecast(0L, start, emptyList()), hasReading = false, isWanted = true))
    }

    @Test
    fun `without waves the card has a place only while the cards are arranged`() {
        val page = PageContent(
            location = DefaultLocations.tokyo,
            snapshot = DefaultLocations.fallbackSnapshot(DefaultLocations.tokyo).copy(waves = null),
            demoOverride = null,
            forecastTab = ForecastTab.CONDITIONS,
            note = null,
            windowHeightDp = 785f
        )
        assertFalse(page.rows.inOrder().any { it.card == PageCard.WAVES })
        assertTrue(page.rowsToArrange.inOrder().any { it.card == PageCard.WAVES })
        val order = CardLayout().cards.map { it.card }
        assertEquals(order.filter { card -> page.rowsToArrange.inOrder().any { it.card == card } }, page.rowsToArrange.inOrder().map { it.card })
        assertNotNull(page.waveCard)
    }
}
