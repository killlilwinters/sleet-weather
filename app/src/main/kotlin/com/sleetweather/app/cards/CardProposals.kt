package com.sleetweather.app.cards

import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/*
 * What the cards would look like if the one in hand were let go here.
 *
 * Every proposal is made from the rows as they were when the finger came down, never from the last
 * proposal. So a card carried around and brought back finds everything where it was. Of all ways to
 * fill the rows around the card in hand, the one is taken in which the squares of the distances the
 * others have to go add up to the least: they make room like a queue, each by one place in its own
 * column, and no card flies across the page. Where two ways are as good as each other, it is the one
 * nearer to what is on the screen.
 */

/** A way to lay out the cards. */
internal class Proposal(
    val rows: List<CardRow>,
    val places: Map<PageCard, CardPlace>,
    /** How far the others have to go for it, in squares: the root of the sum of squares. */
    val effort: Float,
    /** Which of the [CardMove]'s proposals this is. */
    val index: Int = 0
)

/** The proposals for [card] while it is dragged, all of them made once. */
internal class CardMove(rows: List<CardRow>, private val card: PageCard, private val sizes: GridSizes) {
    /** [gapX] is the middle of the gap beside the card in hand, if there is one: a finger there means the card too. */
    private class Option(val shape: Shape, val place: Int, val proposal: Proposal, val gapX: Float?)

    private val from = rows.places(sizes)
    private val held = rows.inOrder().first { it.card == card }
    private val small = rows.inOrder().filter { it.size.columns == 1 && it.card != card }

    /** Nothing has moved yet. */
    val start = Proposal(rows, from, 0f)
    private val options: List<Option> = if (held.size.columns == 2) wholeRows() else singlePlaces()

    /**
     * The proposal for a card whose middle is at ([x], [y]). [current] stays unless another one is
     * nearer by a good deal ([STAY]), so a finger that trembles on the border changes nothing.
     */
    fun near(x: Float, y: Float, current: Proposal): Proposal {
        val best = options.minBy { score(it, x, y) }
        val now = options[current.index]
        if (best === now || score(best, x, y) > score(now, x, y) - STAY) return current
        if (best.proposal === start || held.size.columns == 2) return best.proposal
        val rows = fill(best.shape, small, held, best.place, from, current.places, sizes)
        return Proposal(rows, rows.places(sizes), best.proposal.effort, best.proposal.index)
    }

    /** How far away a proposal is, in squares. What it costs the others only decides between near ones. */
    private fun score(option: Option, x: Float, y: Float): Float {
        val place = option.proposal.places.getValue(card)
        val across = minOf(abs(place.centerX - x), option.gapX?.let { abs(it - x) } ?: Float.POSITIVE_INFINITY)
        return hypot(across, place.centerY - y) / sizes.pitch + option.proposal.effort * EFFORT_WEIGHT
    }

    /** A card as wide as the page goes between any two rows, and those stay as they are. */
    private fun wholeRows(): List<Option> {
        val at = start.rows.indexOfFirst { it.left.card == card }
        val others = start.rows.filterIndexed { index, _ -> index != at }
        val between = (0..others.size).filter { it != at }.map { index -> others.toMutableList().apply { add(index, CardRow(held)) } }
        if (sizes.hasLanes) return seenOnce(Option(emptyList(), 0, start, null), between.sortedBy { rows -> abs(rows.indexOfFirst { it.left.card == card } - at) })
        val moved = between.mapIndexed { i, rows -> option(emptyList(), 0, rows, i + 1) }
        return listOf(Option(emptyList(), 0, start, null)) + moved
    }

    /**
     * In lanes many orders put the cards in the same places. Of those only the first counts, which is the
     * one nearest to the order as it was, so that a card carried along its own lane changes nothing else.
     */
    private fun seenOnce(first: Option, all: List<List<CardRow>>): List<Option> {
        val options = mutableListOf(first)
        for (rows in all) {
            val new = option(emptyList(), 0, rows, options.size)
            if (options.none { it.proposal.places == new.proposal.places }) options += new
        }
        return options
    }

    /**
     * A small card goes to any place of a small card. It can also open a row between two wide ones:
     * then one of the other rows of small cards is given up for it.
     */
    private fun singlePlaces(): List<Option> {
        val shape = start.rows.shape()
        val shapes = linkedSetOf(shape)
        for (given in shape.indices.filter { shape[it] == null }) {
            val rest = shape.without(given)
            for (at in 0..rest.size) shapes += rest.toMutableList().apply { add(at, null) }
        }
        val options = mutableListOf(Option(shape, 0, start, gapBeside(rows = start.rows, from)))
        for (new in shapes) for (place in 0..small.size) {
            val rows = fill(new, small, held, place, from, null, sizes)
            if (options.any { it.proposal.rows == rows }) continue
            val option = option(new, place, rows, options.size)
            if (!sizes.hasLanes || options.none { it.proposal.places == option.proposal.places }) options += option
        }
        return options
    }

    private fun option(shape: Shape, place: Int, rows: List<CardRow>, index: Int): Option {
        val places = rows.places(sizes)
        return Option(shape, place, Proposal(rows, places, effort(from, places, card, sizes), index), gapBeside(rows, places))
    }

    private fun gapBeside(rows: List<CardRow>, places: Map<PageCard, CardPlace>): Float? =
        places.getValue(card)
            .takeIf { place -> !sizes.isSingleColumn(place.left) && rows.any { !it.isFull && it.left.card == card && it.right == null } }
            ?.let { it.centerX + sizes.pitch }

    companion object {
        /** In squares: about an eighth of a small card, more than a finger trembles. */
        const val STAY = 0.12f
        private const val EFFORT_WEIGHT = 0.05f
    }
}

/**
 * The rows once [card] has [size]. It keeps its top edge, for that is where it seems to be held
 * while its corner is pulled, and the others make room below it or close up.
 */
internal fun List<CardRow>.resized(card: PageCard, size: CardSize, sizes: GridSizes): Proposal {
    val from = places(sizes)
    val new = inOrder().first { it.card == card }.copy(size = size)
    val at = indexOfFirst { row -> row.cards.any { it.card == card } }
    val isWide = size.columns == 2
    val small = inOrder().filter { it.size.columns == 1 && it.card != card }
    fun proposal(rows: List<CardRow>): Proposal {
        val places = rows.places(sizes)
        return Proposal(rows, places, effort(from, places, card, sizes))
    }

    if (this[at].isFull == isWide) return if (isWide) proposal(toMutableList().also { it[at] = CardRow(new) }) else proposal(this)
    val shape = shape().toMutableList()
    if (isWide) shape.add(at, new) else shape[at] = null
    val needed = (small.size + (if (isWide) 0 else 1) + 1) / 2
    // One card more or less can leave over a row of small ones, which is then given up
    val given = if (shape.count { it == null } == needed) listOf(-1) else shape.indices.filter { it != at && shape[it] == null }
    return given.map { index ->
        val left = if (index < 0) shape else shape.without(index)
        val row = if (index in 0 until at) at - 1 else at
        val place = left.take(row).count { it == null } * 2
        proposal(fill(left, small, new.takeUnless { isWide }, place, from, null, sizes))
    }.minBy { it.effort }
}

private fun Shape.without(index: Int): Shape = filterIndexed { i, _ -> i != index }

/** How far all cards but [held] go between two layouts, see [Proposal.effort]. */
private fun effort(from: Map<PageCard, CardPlace>, to: Map<PageCard, CardPlace>, held: PageCard, sizes: GridSizes): Float {
    var sum = 0f
    for ((card, place) in to) if (card != held) sum += squared(from.getValue(card), place.left, place.top, sizes)
    return sqrt(sum)
}

private fun squared(from: CardPlace, left: Float, top: Float, sizes: GridSizes): Float {
    val x = (from.left - left) / sizes.pitch
    val y = (from.top - top) / sizes.pitch
    return x * x + y * y
}

/**
 * Puts [held] into the small place number [heldPlace] of [shape], if there is one in hand, and the
 * [small] cards into the others, each as near to where it was as they allow together.
 */
private fun fill(
    shape: Shape,
    small: List<SizedCard>,
    held: SizedCard?,
    heldPlace: Int,
    from: Map<PageCard, CardPlace>,
    /** What is on the screen, which decides between ways that are equally short. */
    toward: Map<PageCard, CardPlace>?,
    sizes: GridSizes
): List<CardRow> {
    val count = small.size + (if (held != null) 1 else 0)
    val spots = shape.spots(sizes, isLastAlone = count % 2 == 1).filterIndexed { index, _ -> shape[index] == null }
    val free = (0 until count).filter { held == null || it != heldPlace }
    val chosen = nearest(small.size) { card, i ->
        val spot = spots[free[i] / 2]
        val left = spot.leftOf(free[i] % 2, sizes)
        val topOf = spot.topOf(free[i] % 2, sizes)
        val now = small[card].card
        squared(from.getValue(now), left, topOf, sizes) + (toward?.let { squared(it.getValue(now), left, topOf, sizes) * TIE } ?: 0f)
    }
    val filled = arrayOfNulls<SizedCard>(spots.size * 2)
    if (held != null) filled[heldPlace] = held
    small.forEachIndexed { card, it -> filled[free[chosen[card]]] = it }
    var next = 0
    return shape.map { row -> if (row != null) CardRow(row) else CardRow(filled[next]!!, filled[next + 1]).also { next += 2 } }
}

/** Small enough that it never outweighs a way that is really shorter. */
private const val TIE = 0.001f

/** Gives each of [count] things one of as many places so that [cost] adds up to the least (the Hungarian method). */
private fun nearest(count: Int, cost: (thing: Int, place: Int) -> Float): IntArray {
    val byThing = FloatArray(count + 1)
    val byPlace = FloatArray(count + 1)
    val takenBy = IntArray(count + 1)
    val way = IntArray(count + 1)
    for (thing in 1..count) {
        takenBy[0] = thing
        var place = 0
        val least = FloatArray(count + 1) { Float.POSITIVE_INFINITY }
        val seen = BooleanArray(count + 1)
        do {
            seen[place] = true
            val row = takenBy[place]
            var step = Float.POSITIVE_INFINITY
            var next = 0
            for (p in 1..count) {
                if (seen[p]) continue
                val rest = cost(row - 1, p - 1) - byThing[row] - byPlace[p]
                if (rest < least[p]) {
                    least[p] = rest
                    way[p] = place
                }
                if (least[p] < step) {
                    step = least[p]
                    next = p
                }
            }
            for (p in 0..count) {
                if (seen[p]) {
                    byThing[takenBy[p]] += step
                    byPlace[p] -= step
                } else {
                    least[p] -= step
                }
            }
            place = next
        } while (takenBy[place] != 0)
        do {
            val before = way[place]
            takenBy[place] = takenBy[before]
            place = before
        } while (place != 0)
    }
    val result = IntArray(count)
    for (p in 1..count) result[takenBy[p] - 1] = p - 1
    return result
}
