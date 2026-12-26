package com.sparkweather.app

import com.sparkweather.app.cards.CardRow
import com.sparkweather.app.cards.inOrder
import com.sparkweather.core.model.CardLayout
import com.sparkweather.core.model.CardSize
import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.ForecastTab
import com.sparkweather.core.model.PageCard
import com.sparkweather.core.model.WaveForecast
import com.sparkweather.core.model.WaveForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    private fun page(size: CardSize, form: WaveForm, metres: List<Float?> = List(30) { 1f + it * 0.1f }): PageContent {
        val snapshot = DefaultLocations.fallbackSnapshot(DefaultLocations.tokyo)
        val from = snapshot.hourly.firstOrNull()?.epochSec ?: (System.currentTimeMillis() / 1000 / 3600 * 3600)
        return PageContent(
            location = DefaultLocations.tokyo,
            snapshot = snapshot.copy(waves = WaveForecast(0L, from, metres)),
            demoOverride = null,
            forecastTab = ForecastTab.CONDITIONS,
            note = null,
            cards = CardLayout(CardLayout.Standard.map { if (it.card == PageCard.WAVES) it.copy(size = size) else it }, waveForm = form),
            windowHeightDp = 785f
        )
    }

    private fun PageContent.waves(rows: List<CardRow> = this.rows) = rows.inOrder().first { it.card == PageCard.WAVES }

    @Test
    fun `only the water has the size that is stored`() {
        for (size in CardSize.entries) {
            val water = page(size, WaveForm.WATER)
            assertTrue(water.hasWater)
            assertEquals(size, water.waves().size)
            assertEquals(size, water.waves(water.rowsToArrange).size)
            val simple = page(size, WaveForm.ORIGINAL)
            assertFalse(simple.hasWater)
            assertEquals(CardSize.WIDE, simple.waves().size)
            // Nor has the empty place of a city without a sea
            val inland = page(size, WaveForm.WATER, metres = emptyList())
            assertFalse(inland.hasWater)
            assertEquals(CardSize.WIDE, inland.waves(inland.rowsToArrange).size)
        }
    }

    @Test
    fun `cards moved without the water do not change its size`() {
        for (content in listOf(page(CardSize.LARGE, WaveForm.ORIGINAL), page(CardSize.LARGE, WaveForm.WATER, metres = emptyList()))) {
            val moved = content.rowsToArrange.inOrder().reversed()
            assertEquals(CardSize.LARGE, content.toStore(moved).first { it.card == PageCard.WAVES }.size)
            assertEquals(moved.map { it.card }, content.toStore(moved).map { it.card })
        }
        val water = page(CardSize.LARGE, WaveForm.WATER)
        val smaller = water.rowsToArrange.inOrder().map { if (it.card == PageCard.WAVES) it.copy(size = CardSize.SMALL) else it }
        assertEquals(smaller, water.toStore(smaller))
    }

    @Test
    fun `the next 24 hours leave out what the forecast lacks`() {
        val metres = List(40) { hour -> if (hour in 3..5) null else if (hour == 30) 9f else 1f + (hour % 4) * 0.5f }
        val span = WaveForecast(0L, start, metres).nextHours(start)
        assertNotNull(span)
        assertEquals(1f, span!!.low, 0f)
        assertEquals("an hour further on does not count", 2.5f, span.high, 0f)
        assertNull(WaveForecast(0L, start, listOf(1f)).nextHours(start))
        assertNull(WaveForecast(0L, start, metres).nextHours(start + 90L * 3600L))
    }
}
