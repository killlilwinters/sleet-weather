package com.sparkweather.app

import com.sparkweather.app.cards.inOrder
import com.sparkweather.core.model.CardLayout
import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.ForecastTab
import com.sparkweather.core.model.PageCard
import com.sparkweather.core.model.WaveForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveHeightCardTest {
    private val start = 1_796_083_200L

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
