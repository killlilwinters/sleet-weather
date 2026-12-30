package com.sleetweather.app.cards

import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A page of a phone 393 dp wide. */
private val SIZES = GridSizes(cell = 171.5f, gap = 10f) {
    when (it) {
        PageCard.HOURS -> 214f
        PageCard.DAYS -> 498f
        PageCard.MAP -> 230f
        PageCard.WAVES -> 150f
        PageCard.AIR_QUALITY -> 148f
        else -> null
    }
}

/** Every page of [count] square cards in every combination of their sizes. */
private fun everyPage(count: Int): Sequence<List<SizedCard>> = sequence {
    val cards = PageCard.entries.filter { it.sizes == CardSize.ofSquareCards }.take(count)
    val combinations = generateSequence(1) { it * 3 }.elementAt(count)
    for (number in 0 until combinations) {
        var rest = number
        yield(cards.map { card -> SizedCard(card, CardSize.entries[rest % 3]).also { rest /= 3 } })
    }
}

/** Pages as people make them, all cards included. */
private fun mixedPages(count: Int, seed: Long = 7): List<List<SizedCard>> {
    val random = Random(seed)
    return List(count) {
        PageCard.entries.shuffled(random).map { card -> SizedCard(card, card.sizes[random.nextInt(card.sizes.size)]) }
    }
}

private fun assertFits(rows: List<CardRow>, cards: Collection<SizedCard>) {
    val order = rows.inOrder()
    assertEquals("Every card once", cards.map { it.card }.toSet(), order.map { it.card }.toSet())
    assertEquals(cards.size, order.size)
    val places = rows.places(SIZES)
    for (card in order) {
        val place = places.getValue(card.card)
        assertEquals(SIZES.widthOf(card.size), place.width, 0.01f)
        assertEquals(SIZES.heightOf(card), place.height, 0.01f)
        assertTrue(place.left >= 0f && place.right <= SIZES.width + 0.01f && place.top >= 0f)
    }
    val all = places.values.toList()
    for (i in all.indices) for (j in 0 until i) {
        val a = all[i]
        val b = all[j]
        val isApart = a.right + SIZES.gap <= b.left + 0.01f || b.right + SIZES.gap <= a.left + 0.01f ||
            a.bottom + SIZES.gap <= b.top + 0.01f || b.bottom + SIZES.gap <= a.top + 0.01f
        assertTrue("$a and $b keep the gap", isApart)
    }
    // A gap only beside the last small card, and only for an odd number of them
    val small = rows.filter { !it.isFull }
    assertTrue(small.dropLast(1).none { it.hasGap })
    if (cards.none { it.size == CardSize.TALL }) assertEquals(cards.count { it.size == CardSize.SMALL } % 2 == 1, small.isNotEmpty() && small.last().hasGap)
}

class CardGridTest {
    @Test
    fun theStandardPageIsTodays() {
        val rows = CardLayout.Standard.inRows()
        assertEquals(5, rows.count { it.isFull })
        // What to wear beside what it is made from, and then the small cards in pairs as ever
        assertEquals(
            listOf(listOf(PageCard.WEAR, PageCard.FEELS_LIKE, PageCard.WIND), listOf(PageCard.MOON, PageCard.SUN), listOf(PageCard.UV, PageCard.AVERAGES),
                listOf(PageCard.PRECIPITATION, PageCard.VISIBILITY), listOf(PageCard.HUMIDITY, PageCard.PRESSURE)),
            rows.filter { !it.isFull }.map { row -> listOf(row).inOrder().map { it.card } }
        )
        assertTrue(rows.none { it.hasGap })
        assertFits(rows, CardLayout.Standard)
    }

    @Test
    fun everyCombinationOfSizesFillsTheRowsWithoutGaps() {
        for (count in 0..7) for (page in everyPage(count)) assertFits(page.inRows(), page)
        for (page in mixedPages(500)) assertFits(page.inRows(), page)
    }

    @Test
    fun wideCardsKeepTheirOrderAndSoDoSmallOnes() {
        for (page in everyPage(6)) {
            val order = page.inRows().inOrder()
            assertEquals(page.filter { it.size.columns == 2 }, order.filter { it.size.columns == 2 })
            assertEquals(page.filter { it.size.columns == 1 }, order.filter { it.size.columns == 1 })
        }
    }

    @Test
    fun theOrderOnTheScreenGivesTheSameRowsAgain() {
        for (page in everyPage(7) + mixedPages(200)) assertEquals(page.inRows(), page.inRows().inOrder().inRows())
    }

    @Test
    fun aStepAlwaysShowsAndComesToAnEnd() {
        for (page in everyPage(5) + mixedPages(40)) {
            for (card in page.map { it.card }) for (by in listOf(-1, 1)) {
                var now = page.inRows().inOrder()
                var steps = 0
                while (true) {
                    val next = now.stepped(card, by) ?: break
                    assertTrue(next.inRows() != now.inRows())
                    assertFits(next.inRows(), page)
                    now = next
                    assertTrue(++steps <= page.size * 2)
                }
                val top = now.inRows().places(SIZES).getValue(card).top
                if (by < 0) assertEquals("$card gets to the top", 0f, top, 0.01f)
            }
        }
        assertNull(CardLayout.Standard.stepped(PageCard.HOURS, -1))
    }
}

/** A tall card among all others: it stands in one column, with two small ones in the other. */
class TallCardTest {
    private val wear = SizedCard(PageCard.WEAR, CardSize.TALL)

    /** Every page of up to five other cards with the tall one at every place. */
    private val pages = (0..5).asSequence().flatMap { count -> everyPage(count) }.flatMap { page -> (0..page.size).map { page.toMutableList().apply { add(it, wear) } } }

    @Test
    fun itStandsBesideTwoSmallCards() {
        fun small(card: PageCard) = SizedCard(card, CardSize.SMALL)
        val a = small(PageCard.MOON)
        val b = small(PageCard.SUN)
        val c = small(PageCard.UV)
        assertEquals(listOf(CardRow(wear, a, b), CardRow(c)), listOf(wear, a, b, c).inRows())
        assertEquals(listOf(CardRow(a, wear, b), CardRow(c)), listOf(a, wear, b, c).inRows())
        assertEquals(listOf(CardRow(a, b), CardRow(wear, c)), listOf(a, b, wear, c).inRows())
        val places = listOf(a, wear, b).inRows().places(SIZES)
        assertEquals(CardPlace(0f, 0f, SIZES.cell, SIZES.cell), places[PageCard.MOON])
        assertEquals(CardPlace(SIZES.pitch, 0f, SIZES.cell, SIZES.width), places[PageCard.WEAR])
        assertEquals(CardPlace(0f, SIZES.pitch, SIZES.cell, SIZES.cell), places[PageCard.SUN])
        assertEquals(SIZES.width, listOf(a, wear, b).inRows().height(SIZES), 0.01f)
    }

    @Test
    fun everyPageFitsAndIsReadAsItLies() {
        for (page in pages) {
            val rows = page.inRows()
            assertFits(rows, page)
            assertEquals(rows, rows.inOrder().inRows())
            assertEquals(rows.places(SIZES).values.maxOf { it.bottom }, rows.height(SIZES), 0.01f)
        }
    }

    @Test
    fun noOtherWayWouldMoveTheCardsLess() {
        for (page in pages.filter { it.size == 4 || it.size == 5 }.filterIndexed { i, _ -> i % 4 == 0 }) for (held in page.filter { it.size.columns == 1 }) {
            val move = CardMove(page.inRows(), held.card, SIZES)
            val from = move.start.places
            // Wide cards never change places with each other for a card in hand
            val wide = page.filter { it.size.columns == 2 }
            val all = orders(page).filter { order -> order.filter { it.size.columns == 2 } == wide }.map { it.inRows() }.distinct().map { it.places(SIZES) }.groupBy { it.getValue(held.card) }
            val small = page.filter { it.size == CardSize.SMALL }.map { from.getValue(it.card) }
            for ((place, ways) in all) {
                // To the places of small cards, and with the tall one to every place that any order gives it
                if (held.size == CardSize.SMALL && place !in small) continue
                val proposal = move.near(place.centerX, place.centerY, move.start)
                val reached = proposal.places.getValue(held.card)
                // Rows are not all as high, so another place can be right beside this one, and then the shorter way counts
                assertTrue("$held to $place on $page and not to $reached", hypot(place.centerX - reached.centerX, place.centerY - reached.centerY) < SIZES.pitch * 0.4f)
                val least = ways.minOf { way(from, it, held.card) }
                assertTrue("$held to $place on $page: ${proposal.effort} is not $least", reached != place || proposal.effort < least + 0.02f)
            }
        }
    }

    @Test
    fun itComesBackAndATremblingFingerChangesNothing() {
        for (page in pages.filter { it.size == 6 }.filterIndexed { i, _ -> i % 9 == 0 }) for (held in page) {
            val rows = page.inRows()
            val move = CardMove(rows, held.card, SIZES)
            val home = rows.places(SIZES).getValue(held.card)
            var now = move.start
            for (step in 0..40) {
                now = move.near(home.centerX + sin(step * 0.4f) * 200f, home.centerY + step * 25f, now)
                assertFits(now.rows, page)
            }
            assertEquals("$held", rows, move.near(home.centerX, home.centerY, now).rows)
            for (step in 0..20) assertTrue(move.start === move.near(home.centerX + cos(step * 2f) * 8f, home.centerY + sin(step * 2.6f) * 8f, move.start))
        }
    }

    @Test
    fun everySizeOfEveryCardFitsAndKeepsTheTopEdge() {
        for (page in pages.filterIndexed { i, _ -> i % 5 == 0 }) for (held in page) for (size in held.card.sizes) {
            val rows = page.inRows()
            val was = rows.places(SIZES).getValue(held.card)
            val proposal = rows.resized(held.card, size, SIZES)
            assertFits(proposal.rows, page.map { if (it.card == held.card) it.copy(size = size) else it })
            if (size == held.size) assertEquals(rows, proposal.rows)
            assertTrue("$held to $size on $page", proposal.places.getValue(held.card).top <= was.top + 0.01f)
        }
    }

    @Test
    fun aSmallCardGrowsDownInItsOwnColumn() {
        for (page in everyPage(5)) for (at in 0..5) {
            val with = page.toMutableList().apply { add(at, wear.copy(size = CardSize.SMALL)) }
            val rows = with.inRows()
            if (rows.any { it.hasGap }) continue
            val was = rows.places(SIZES).getValue(PageCard.WEAR)
            val now = rows.resized(PageCard.WEAR, CardSize.TALL, SIZES).places.getValue(PageCard.WEAR)
            assertEquals("$with", was.copy(height = SIZES.width), now)
        }
    }

    private fun way(from: Map<PageCard, CardPlace>, to: Map<PageCard, CardPlace>, held: PageCard): Float =
        kotlin.math.sqrt(to.entries.filter { it.key != held }.sumOf { (card, b) ->
            val a = from.getValue(card)
            (hypot(a.left - b.left, a.top - b.top) / SIZES.pitch).let { d -> (d * d).toDouble() }
        }).toFloat()

    private fun orders(cards: List<SizedCard>): List<List<SizedCard>> =
        if (cards.size <= 1) listOf(cards) else cards.flatMap { first -> orders(cards - first).map { listOf(first) + it } }
}

class CardProposalsTest {
    private val pages = everyPage(5).filterIndexed { i, _ -> i % 3 == 0 } + mixedPages(25) + sequenceOf(CardLayout.Standard)

    @Test
    fun everythingComesBackWithTheCard() {
        for (page in pages) for (held in page) {
            val rows = page.inRows()
            val move = CardMove(rows, held.card, SIZES)
            val home = rows.places(SIZES).getValue(held.card)
            var now = move.start
            for (step in 0..60) {
                now = move.near(home.centerX + sin(step * 0.4f) * 200f, home.centerY + step * 25f, now)
                assertFits(now.rows, page)
            }
            now = move.near(home.centerX, home.centerY, now)
            assertEquals("$held", rows, now.rows)
        }
    }

    @Test
    fun aCardCanBeCarriedToEveryPlaceItIsShownAt() {
        for (page in mixedPages(12)) for (held in page) {
            val move = CardMove(page.inRows(), held.card, SIZES)
            val height = page.inRows().height(SIZES)
            var y = 0f
            while (y < height) {
                for (x in listOf(SIZES.cell / 2f, SIZES.width / 2f, SIZES.width - SIZES.cell / 2f)) {
                    val proposal = move.near(x, y, move.start)
                    val place = proposal.places.getValue(held.card)
                    // Let go right on its place it stays there
                    assertEquals(proposal.rows, move.near(place.centerX, place.centerY, proposal).rows)
                }
                y += 40f
            }
        }
    }

    @Test
    fun aTremblingFingerChangesNothing() {
        val random = Random(3)
        for (page in mixedPages(15)) for (held in page) {
            val move = CardMove(page.inRows(), held.card, SIZES)
            val height = page.inRows().height(SIZES)
            repeat(12) {
                val x = random.nextFloat() * SIZES.width
                val y = random.nextFloat() * height
                var now = move.near(x, y, move.start)
                var changes = 0
                for (step in 0..40) {
                    // About 8 dp to every side
                    val next = move.near(x + cos(step * 2f) * 8f, y + sin(step * 2.6f) * 8f, now)
                    if (next.rows != now.rows) changes++
                    now = next
                }
                assertTrue("$held changes $changes times", changes <= 1)
            }
        }
    }

    @Test
    fun smallCardsMakeRoomInTheColumnOfTheOneInHandOnly() {
        // Down the left column of the standard page: feels like goes to the place of humidity
        val rows = (CardLayout.Standard - SizedCard(PageCard.WEAR)).inRows()
        val move = CardMove(rows, PageCard.FEELS_LIKE, SIZES)
        val goal = move.start.places.getValue(PageCard.HUMIDITY)
        var now = move.start
        var y = move.start.places.getValue(PageCard.FEELS_LIKE).centerY
        while (y < goal.centerY) {
            now = move.near(goal.centerX, y, now)
            y += 10f
        }
        val before = move.start.places
        assertEquals(goal, now.places.getValue(PageCard.FEELS_LIKE))
        for (still in listOf(PageCard.HOURS, PageCard.WIND, PageCard.SUN, PageCard.AVERAGES, PageCard.VISIBILITY, PageCard.PRESSURE)) {
            assertEquals(before.getValue(still), now.places.getValue(still))
        }
        for ((card, place) in listOf(PageCard.MOON to PageCard.FEELS_LIKE, PageCard.UV to PageCard.MOON, PageCard.HUMIDITY to PageCard.PRECIPITATION)) {
            assertEquals(before.getValue(place), now.places.getValue(card))
        }
    }

    @Test
    fun aSmallCardOpensARowBetweenWideOnes() {
        val move = CardMove(CardLayout.Standard.inRows(), PageCard.WIND, SIZES)
        val now = move.near(SIZES.width - SIZES.cell / 2f, SIZES.cell / 2f, move.start)
        assertEquals(PageCard.WIND, now.rows.first().right?.card)
        assertEquals(PageCard.HOURS, now.rows[1].left.card)
        assertFits(now.rows, CardLayout.Standard)
    }

    @Test
    fun aWideCardChangesNothingAboutTheOthers() {
        for (page in pages) for (held in page.filter { it.size.columns == 2 }) {
            val move = CardMove(page.inRows(), held.card, SIZES)
            var now = move.start
            for (step in 0..80) {
                now = move.near(SIZES.width / 2f, step * 30f, now)
                assertEquals(page.inRows().filter { it.left != held }, now.rows.filter { it.left != held })
            }
        }
    }

    @Test
    fun aCardThatChangesSizeKeepsItsTopWhereverThatIsPossible() {
        for (page in everyPage(6).filterIndexed { i, _ -> i % 2 == 0 } + mixedPages(100)) for (held in page.filter { it.card.isResizable }) {
            val rows = page.inRows()
            val top = rows.places(SIZES).getValue(held.card).top
            for (size in held.card.sizes) {
                val proposal = rows.resized(held.card, size, SIZES)
                assertFits(proposal.rows, page.map { if (it.card == held.card) it.copy(size = size) else it })
                if (size == held.size) assertEquals(rows, proposal.rows)
                val now = proposal.places.getValue(held.card).top
                // Only a row above that has lost its card can pull it up
                assertTrue("$held to $size went from $top to $now", now <= top + 0.01f || page.any { it.size == CardSize.TALL } || size == CardSize.TALL)
                if (page.none { it.card == PageCard.WEAR } && (size.columns == 2 || rows.none { !it.isFull && it.right == null })) assertEquals(top, now, 0.01f)
                assertEquals(rows.inOrder().filter { it.size.columns == 2 && it.card != held.card },
                    proposal.rows.inOrder().filter { it.size.columns == 2 && it.card != held.card })
            }
        }
    }

    @Test
    fun growingACardMovesOnlyWhatIsBelowIt() {
        val rows = CardLayout.Standard.inRows()
        val before = rows.places(SIZES)
        val now = rows.resized(PageCard.UV, CardSize.LARGE, SIZES)
        for (above in listOf(PageCard.HOURS, PageCard.AIR_QUALITY, PageCard.FEELS_LIKE, PageCard.WIND, PageCard.MOON, PageCard.SUN)) {
            assertEquals(before.getValue(above), now.places.getValue(above))
        }
        // The left column has lost a card and closes up, the right one only goes down
        assertEquals(PageCard.PRECIPITATION to PageCard.AVERAGES, now.rows[8].left.card to now.rows[8].right?.card)
    }

    @Test
    fun noOtherWayWouldMoveTheCardsLess() {
        // Against every order there is, for small pages
        for (page in everyPage(4)) for (held in page.filter { it.size == CardSize.SMALL }) {
            val move = CardMove(page.inRows(), held.card, SIZES)
            val from = move.start.places
            for (goal in page.filter { it.size == CardSize.SMALL }) {
                val place = from.getValue(goal.card)
                val proposal = move.near(place.centerX, place.centerY, move.start)
                val reached = proposal.places.getValue(held.card)
                val least = orders(page).map { it.inRows() }.filter { it.places(SIZES).getValue(held.card) == reached }.minOf { rows ->
                    val places = rows.places(SIZES)
                    val sum = page.filter { it.card != held.card }.sumOf {
                        val a = from.getValue(it.card)
                        val b = places.getValue(it.card)
                        (hypot(a.left - b.left, a.top - b.top) / SIZES.pitch).let { d -> (d * d).toDouble() }
                    }
                    kotlin.math.sqrt(sum).toFloat()
                }
                assertTrue("${proposal.effort} is not $least", abs(proposal.effort - least) < 0.02f)
            }
        }
    }

    private fun orders(cards: List<SizedCard>): List<List<SizedCard>> =
        if (cards.size <= 1) listOf(cards) else cards.flatMap { first -> orders(cards - first).map { listOf(first) + it } }
}
