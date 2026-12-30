package com.sleetweather.core.model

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
        assertFalse(CardLayout.of(null, keepsWaves = false).isStandard)
    }

    @Test
    fun theWaveCardHasItsOriginalFormUntilTheUserChoosesTheOther() {
        // What was stored before there were two, and what nobody knows
        assertEquals(WaveForm.ORIGINAL, WaveForm.of(null))
        assertEquals(WaveForm.ORIGINAL, WaveForm.of("something newer"))
        assertEquals(WaveForm.ORIGINAL, AppPreferences().waveForm)
        for (form in WaveForm.entries) assertEquals(form, WaveForm.of(form.id))
        // Stored by builds that let one choose it on the card
        assertEquals(WaveForm.WATER, WaveForm.of("water"))
        assertEquals(WearForm.ICONS, WearForm.of(null))
        assertEquals(WearForm.ICONS, AppPreferences().wearForm)
        for (form in WearForm.entries) assertEquals(form, WearForm.of(form.id))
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
    fun `the wave card keeps its size and old layouts are read as before`() {
        // Before the card had sizes nothing was stored, or a size that it could not have
        assertEquals(CardSize.WIDE, CardLayout.of("hours,days,map,waves,uv:large").sizeOf(PageCard.WAVES))
        assertEquals(CardSize.WIDE, CardLayout.of(null).sizeOf(PageCard.WAVES))
        assertEquals(CardSize.WIDE, CardLayout.of("waves:huge").sizeOf(PageCard.WAVES))
        for (size in PageCard.WAVES.sizes) {
            val stored = CardLayout(CardLayout.Standard.map { if (it.card == PageCard.WAVES) it.copy(size = size) else it })
            val read = CardLayout.of(stored.text())
            assertEquals(stored, read)
            assertEquals(size, read.sizeOf(PageCard.WAVES))
            // Hiding the card and showing it again does not lose it
            assertEquals(size, read.copy(keepsWaves = false).copy(keepsWaves = true).sizeOf(PageCard.WAVES))
        }
        assertTrue(CardLayout().isStandard)
        assertEquals(CardSize.WIDE, CardLayout().sizeOf(PageCard.WAVES))
    }
}
