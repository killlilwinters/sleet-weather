package com.sleetweather.app

import com.sleetweather.app.cards.CardRow
import com.sleetweather.app.cards.inOrder
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.ForecastTab
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.WaveForecast
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveHeightCardTest {
    private val start = 1_796_083_200L

    @Test
    fun `a card without a height says why`() {
        val sea = WaveForecast(0L, start, listOf(1f, 1f))
        assertEquals(WaveCardState.READING, WaveCardState.of(sea, hasReading = true))
        assertEquals(WaveCardState.NO_READING, WaveCardState.of(null, hasReading = false))
        assertEquals(WaveCardState.NO_READING, WaveCardState.of(sea, hasReading = false))
        assertEquals(WaveCardState.INLAND, WaveCardState.of(WaveForecast(0L, start, emptyList()), hasReading = false))
    }

    @Test
    fun `switched off, the card has a place without waves only while the cards are arranged`() {
        val page = PageContent(
            location = tokyo,
            snapshot = DefaultLocations.fallbackSnapshot(tokyo).copy(waves = null),
            demoOverride = null,
            forecastTab = ForecastTab.CONDITIONS,
            note = null,
            cards = CardLayout(keepsWaves = false),
            windowHeightDp = 785f
        )
        assertFalse(page.rows.inOrder().any { it.card == PageCard.WAVES })
        assertTrue(page.rowsToArrange.inOrder().any { it.card == PageCard.WAVES })
        val order = CardLayout().cards.map { it.card }
        assertEquals(order.filter { card -> page.rowsToArrange.inOrder().any { it.card == card } }, page.rowsToArrange.inOrder().map { it.card })
        assertEquals(WaveCardState.NO_READING, page.waveCard)
    }

    @Test
    fun `switched on, the card lies in every city as it does by the sea`() {
        for (size in PageCard.WAVES.sizes) {
            val sea = page(size, keepsWaves = true)
            val inland = page(size, metres = emptyList(), keepsWaves = true)
            assertTrue(inland.hasWaveCard)
            assertEquals(WaveCardState.INLAND, inland.waveCard)
            assertEquals(sea.rows, inland.rows)
            assertEquals(sea.rowsToArrange, inland.rowsToArrange)
        }
    }

    private fun page(
        size: CardSize,
        metres: List<Float?> = List(30) { 1f + it * 0.1f },
        keepsWaves: Boolean = false
    ): PageContent {
        val snapshot = DefaultLocations.fallbackSnapshot(tokyo)
        val from = snapshot.hourly.firstOrNull()?.epochSec ?: (System.currentTimeMillis() / 1000 / 3600 * 3600)
        return PageContent(
            location = tokyo,
            snapshot = snapshot.copy(waves = WaveForecast(0L, from, metres)),
            demoOverride = null,
            forecastTab = ForecastTab.CONDITIONS,
            note = null,
            cards = CardLayout(CardLayout.Standard.map { if (it.card == PageCard.WAVES) it.copy(size = size) else it }, keepsWaves),
            windowHeightDp = 785f
        )
    }

    private fun PageContent.waves(rows: List<CardRow> = this.rows) = rows.inOrder().first { it.card == PageCard.WAVES }

    @Test
    fun `the card has the size that is stored and its empty place has one of its own`() {
        for (size in PageCard.WAVES.sizes) {
            val sea = page(size)
            assertTrue(sea.hasWaveCard)
            assertEquals(size, sea.waves().size)
            assertEquals(size, sea.waves(sea.rowsToArrange).size)
            val inland = page(size, metres = emptyList())
            assertFalse(inland.hasWaveCard)
            assertEquals(CardSize.WIDE, inland.waves(inland.rowsToArrange).size)
        }
    }

    @Test
    fun `cards moved while the wave card is not there do not change its size`() {
        val inland = page(CardSize.LARGE, metres = emptyList())
        val moved = inland.rowsToArrange.inOrder().reversed()
        assertEquals(CardSize.LARGE, inland.toStore(moved).first { it.card == PageCard.WAVES }.size)
        assertEquals(moved.map { it.card }, inland.toStore(moved).map { it.card })
        val sea = page(CardSize.LARGE)
        val smaller = sea.rowsToArrange.inOrder().map { if (it.card == PageCard.WAVES) it.copy(size = CardSize.SMALL) else it }
        assertEquals(smaller, sea.toStore(smaller))
    }

    @Test
    fun `the crests stay between the words and the edge of the card at every size`() {
        for (square in listOf(138f, 170f, 200f)) for (step in 0..20) for (meters in listOf(0f, 0.4f, 3f, 14f)) {
            val tallness = step / 20f
            val height = square + tallness * (square + 12f)
            val crests = Crests.on(height, square, tallness, meters)!!
            assertTrue(crests.middle - crests.height >= 84f - 0.01f)
            assertTrue(crests.middle + crests.height <= height - 12f + 0.01f)
        }
        val small = Crests.on(170f, 170f, 0f, 3f)!!
        val large = Crests.on(352f, 170f, 1f, 3f)!!
        assertTrue("larger on a large card", large.height > small.height && large.length > small.length)
        assertEquals("and of the same shape", small.height / small.length, large.height / large.length, 0.001f)
        assertEquals("flat without waves", 0f, Crests.on(170f, 170f, 0f, 0f)!!.height, 0f)
        assertEquals("no higher than for 3 m", small.height, Crests.on(170f, 170f, 0f, 9f)!!.height, 0f)
        assertNull("no room on a card that has just come", Crests.on(70f, 170f, -0.5f, 2f))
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
