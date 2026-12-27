package com.sparkweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageCardsTest {
    private fun order(layout: CardLayout) = layout.cards.map { it.card }

    @Test
    fun nothingStoredIsTheStandardOrder() {
        assertEquals(CardLayout.Standard, CardLayout.of(null).cards)
        assertEquals(CardLayout.Standard, CardLayout.of("").cards)
        assertTrue(CardLayout.of(null).isStandard)
        assertFalse(CardLayout.of(null, showsWaves = false).isStandard)
    }

    @Test
    fun theWaveCardHasItsOriginalFormUntilTheUserChoosesTheOther() {
        // What was stored before there were two, and what nobody knows
        assertEquals(WaveForm.ORIGINAL, WaveForm.of(null))
        assertEquals(WaveForm.ORIGINAL, WaveForm.of("something newer"))
        assertEquals(WaveForm.ORIGINAL, CardLayout.of("uv,sun:large,hours,days").waveForm)
        assertEquals(WaveForm.ORIGINAL, CardLayout().waveForm)
        for (form in WaveForm.entries) assertEquals(form, WaveForm.of(form.id))
        val water = CardLayout.of("uv,sun:large", showsWaves = true, waveForm = WaveForm.WATER)
        assertEquals(WaveForm.WATER, water.waveForm)
        assertEquals(WaveForm.WATER, CardLayout.of(null, waveForm = WaveForm.WATER).waveForm)
        // Moving a card keeps it, and restoring the standard layout does not
        assertEquals(WaveForm.WATER, water.with(water.cards.reversed()).waveForm)
        assertFalse(CardLayout(waveForm = WaveForm.WATER).isStandard)
        assertTrue(CardLayout(waveForm = WaveForm.WATER).hasStandardCards)
        // It is no part of the text, so an older version of the app reads the order all the same
        assertEquals(CardLayout().text(), CardLayout(waveForm = WaveForm.WATER).text())
    }

    @Test
    fun everyLayoutComesBackFromItsText() {
        val turned = CardLayout(CardLayout.Standard.reversed().mapIndexed { i, it -> it.copy(size = it.card.sizes[i % it.card.sizes.size]) })
        assertEquals(turned.cards, CardLayout.of(turned.text()).cards)
        assertEquals(CardLayout.Standard, CardLayout.of(CardLayout().text()).cards)
    }

    @Test
    fun aCardThatIsNewerThanTheStoredLayoutComesBehindItsNeighbour() {
        val layout = CardLayout.of("uv,sun:large,hours,days")
        assertEquals(PageCard.entries.size, layout.cards.size)
        assertEquals(PageCard.entries.toSet(), order(layout).toSet())
        // Averages stands behind the UV index, the map behind the days
        assertEquals(order(layout).indexOf(PageCard.UV) + 1, order(layout).indexOf(PageCard.AVERAGES))
        assertEquals(order(layout).indexOf(PageCard.DAYS) + 1, order(layout).indexOf(PageCard.MAP))
        assertEquals(CardSize.LARGE, layout.cards.first { it.card == PageCard.SUN }.size)
    }

    @Test
    fun unknownCardsKeepTheirPlaceInTheText() {
        val text = "pollen:wide," + CardLayout().text().replace("moon", "moon,radar:huge,storms")
        assertEquals(text, CardLayout.of(text).text())
        assertEquals(CardLayout.Standard, CardLayout.of(text).cards)
    }

    @Test
    fun brokenTextNeverLosesACard() {
        for (text in listOf(",,,", "uv:huge,uv:large,uv", "hours:small,days:large", "  moon : wide ", ":", "uv::")) {
            val layout = CardLayout.of(text)
            assertEquals(text, PageCard.entries.toSet(), order(layout).toSet())
            assertEquals(text, PageCard.entries.size, layout.cards.size)
            assertTrue(text, layout.cards.all { it.size in it.card.sizes })
        }
    }

    @Test
    fun aCardWithoutDataStaysBehindTheOneItWasBehind() {
        val shown = CardLayout.Standard.filter { it.card != PageCard.WAVES && it.card != PageCard.AIR_QUALITY }
        // The moon goes to the top
        val moon = shown.first { it.card == PageCard.MOON }
        val moved = CardLayout().with(listOf(moon) + (shown - moon), moved = PageCard.MOON)
        assertEquals(
            listOf(PageCard.MOON, PageCard.HOURS, PageCard.DAYS, PageCard.MAP, PageCard.WAVES, PageCard.AIR_QUALITY, PageCard.FEELS_LIKE),
            order(moved).take(7)
        )
        // The map goes to the end and does not take the waves along
        val map = shown.first { it.card == PageCard.MAP }
        val atEnd = order(CardLayout().with(shown - map + map, moved = PageCard.MAP))
        assertEquals(atEnd.indexOf(PageCard.DAYS) + 1, atEnd.indexOf(PageCard.WAVES))
        assertEquals(PageCard.MAP, atEnd.last())
    }

    @Test
    fun `the water keeps its size and old layouts are read as before`() {
        // Before the water had sizes nothing was stored, or a size that the card could not have
        assertEquals(CardSize.WIDE, CardLayout.of("hours,days,map,waves,uv:large").sizeOf(PageCard.WAVES))
        assertEquals(CardSize.WIDE, CardLayout.of(null).sizeOf(PageCard.WAVES))
        assertEquals(CardSize.WIDE, CardLayout.of("waves:huge").sizeOf(PageCard.WAVES))
        assertEquals(WaveForm.ORIGINAL, CardLayout.of("hours,waves").waveForm)
        for (size in CardSize.entries) {
            val stored = CardLayout(CardLayout.Standard.map { if (it.card == PageCard.WAVES) it.copy(size = size) else it }, waveForm = WaveForm.WATER)
            val read = CardLayout.of(stored.text(), waveForm = WaveForm.of(stored.waveForm.id))
            assertEquals(stored, read)
            // Going to the simple form and back does not lose it
            assertEquals(size, read.copy(waveForm = WaveForm.ORIGINAL).copy(waveForm = WaveForm.WATER).sizeOf(PageCard.WAVES))
        }
        assertTrue(CardLayout().isStandard)
        assertEquals(CardSize.WIDE, CardLayout().sizeOf(PageCard.WAVES))
    }
}
