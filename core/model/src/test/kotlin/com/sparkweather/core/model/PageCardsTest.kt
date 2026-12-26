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
}
