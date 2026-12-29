package com.sleetweather.app.cards

import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

private const val DENSITY = 2.5f

private fun sizes(columns: Int, cell: Float) = GridSizes(cell * DENSITY, 10f * DENSITY, columns, DENSITY) {
    when (it) {
        PageCard.HOURS -> 190f
        PageCard.DAYS -> 590f
        PageCard.MAP -> 2 * cell + 35f
                PageCard.AIR_QUALITY -> 163f
        else -> null
    }?.times(DENSITY)
}

/** The wide pages there are: alone in the window with four columns, and beside the sidebar with three. */
private val FOUR = sizes(4, cell = 193f)
private val THREE = sizes(3, cell = 178f)

private fun mixedPages(count: Int): List<List<SizedCard>> {
    val random = Random(11)
    return List(count) { PageCard.entries.shuffled(random).map { SizedCard(it, it.sizes[random.nextInt(it.sizes.size)]) } }
}

private fun assertFits(rows: List<CardRow>, sizes: GridSizes) {
    val places = rows.places(sizes)
    assertEquals(rows.inOrder().map { it.card }.toSet(), places.keys)
    for (card in rows.inOrder()) {
        val place = places.getValue(card.card)
        assertEquals(sizes.widthOf(card.size), place.width, 0.1f)
        assertEquals(sizes.heightOf(card), place.height, 0.1f)
        assertTrue("$card at $place", place.left >= 0f && place.top >= 0f && place.right <= sizes.boardWidth + 0.1f)
        assertTrue("A wide card never lies across both lanes", place.right <= sizes.rightLane - sizes.gap + 0.1f || place.left >= sizes.rightLane - 0.1f)
    }
    val all = places.values.toList()
    for (i in all.indices) for (j in 0 until i) {
        val a = all[i]
        val b = all[j]
        assertTrue(
            "$a and $b keep the gap",
            a.right + sizes.gap <= b.left + 0.1f || b.right + sizes.gap <= a.left + 0.1f ||
                a.bottom + sizes.gap <= b.top + 0.1f || b.bottom + sizes.gap <= a.top + 0.1f
        )
    }
    assertEquals(places.values.maxOf { it.bottom }, rows.height(sizes), 0.1f)
}

class CardLanesTest {
    @Test
    fun aPhoneHasNoLanes() {
        val phone = sizes(2, 171.5f)
        val rows = CardLayout.Standard.inRows()
        var top = 0f
        val places = rows.places(phone)
        for (row in rows) {
            assertEquals(0f, places.getValue(row.left.card).left, 0f)
            assertEquals(top, places.getValue(row.left.card).top, 0.01f)
            top += phone.heightOf(row.left) + phone.gap
        }
    }

    @Test
    fun theLongCardsHaveALaneOfTheirOwn() {
        for (sizes in listOf(FOUR, THREE)) {
            val places = CardLayout.Standard.inRows().places(sizes)
            for (card in listOf(PageCard.HOURS, PageCard.DAYS, PageCard.MAP)) assertEquals(sizes.rightLane, places.getValue(card).left, 0.1f)
            assertEquals(0f, places.getValue(PageCard.HOURS).top, 0f)
            assertTrue(places.getValue(PageCard.DAYS).top > places.getValue(PageCard.HOURS).top)
            // And the other lane begins at the top as well
            assertTrue(places.values.any { it.left == 0f && it.top == 0f })
        }
    }

    @Test
    fun everyPageFitsWithoutHolesInAnyOrder() {
        for (page in mixedPages(400) + listOf(CardLayout.Standard)) for (sizes in listOf(FOUR, THREE)) {
            val rows = page.inRows()
            assertFits(rows, sizes)
            // Within a lane nothing is missing: each row begins where the one above it ends
            val places = rows.places(sizes)
            for (place in places.values) if (place.top > 0f) {
                assertTrue("Something lies right above $place", places.values.any {
                    kotlin.math.abs(it.bottom + sizes.gap - place.top) < 0.1f && it.left < place.right && it.right > place.left ||
                        kotlin.math.abs(it.bottom + sizes.gap - place.top) < 0.1f && (it.left >= sizes.rightLane) == (place.left >= sizes.rightLane)
                })
            }
        }
    }

    @Test
    fun theOrderIsKeptWithinEachLane() {
        for (page in mixedPages(200)) for (sizes in listOf(FOUR, THREE)) {
            val rows = page.inRows()
            val places = rows.places(sizes)
            for (isRight in listOf(false, true)) {
                val tops = rows.map { places.getValue(it.left.card) }.filter { (it.left >= sizes.rightLane - 0.1f) == isRight }.map { it.top }
                assertEquals(tops.sorted(), tops)
            }
        }
    }

    @Test
    fun theUsualPageEndsAboutEvenly() {
        for (sizes in listOf(FOUR, THREE)) {
            val places = CardLayout.Standard.inRows().places(sizes).values
            val left = places.filter { it.left < sizes.rightLane - 1f }.maxOf { it.bottom }
            val right = places.filter { it.left >= sizes.rightLane - 1f }.maxOf { it.bottom }
            assertTrue("$left and $right", kotlin.math.abs(left - right) <= sizes.pitch * 1.5f)
        }
    }

    @Test
    fun aCardCanBeCarriedToEveryPlaceAndBack() {
        for (page in mixedPages(12) + listOf(CardLayout.Standard)) for (sizes in listOf(FOUR, THREE)) {
            val rows = page.inRows()
            for (card in page) {
                val move = CardMove(rows, card.card, sizes)
                var now = move.start
                val home = now.places.getValue(card.card)
                var x = 0f
                while (x <= sizes.boardWidth) {
                    var y = 0f
                    while (y <= rows.height(sizes)) {
                        now = move.near(x, y, now)
                        y += sizes.pitch * 0.7f
                    }
                    assertFits(now.rows, sizes)
                    x += sizes.pitch * 0.8f
                }
                now = move.near(home.centerX, home.centerY, now)
                assertEquals("$card is back", move.start.places, now.places)
            }
        }
    }

    @Test
    fun aHandThatTremblesChangesNothing() {
        val rows = CardLayout.Standard.inRows()
        for (sizes in listOf(FOUR, THREE)) for (card in rows.inOrder()) {
            val move = CardMove(rows, card.card, sizes)
            val place = move.start.places.getValue(card.card)
            for (by in listOf(-6f, 6f)) assertSame(move.start, move.near(place.centerX + by, place.centerY - by, move.start))
        }
    }

    @Test
    fun aCardOfAnotherSizeKeepsAllOthersOnThePage() {
        for (page in mixedPages(60)) for (sizes in listOf(FOUR, THREE)) {
            val rows = page.inRows()
            for (card in page.filter { it.card.isResizable }) for (size in CardSize.entries) {
                val new = rows.resized(card.card, size, sizes)
                assertFits(new.rows, sizes)
                assertEquals(size, new.rows.inOrder().first { it.card == card.card }.size)
                assertEquals(page.map { it.card }.toSet(), new.rows.inOrder().map { it.card }.toSet())
            }
        }
    }

    @Test
    fun aStepWithoutADragIsAlwaysSeen() {
        for (page in mixedPages(40)) for (sizes in listOf(FOUR, THREE)) for (card in page) for (by in listOf(-1, 1)) {
            val next = page.stepped(card.card, by, sizes) ?: continue
            assertNotEquals(page.inRows().places(sizes), next.inRows().places(sizes))
        }
        assertNotNull(CardLayout.Standard.stepped(PageCard.DAYS, -1, FOUR))
    }
}
