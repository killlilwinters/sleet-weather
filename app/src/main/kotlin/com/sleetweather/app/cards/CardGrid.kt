package com.sleetweather.app.cards

import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard

/*
 * How the cards of a page fill its columns. An order of cards with sizes goes in, rows and places
 * come out, with no state and nothing of Compose.
 *
 * A row is a wide card, or two places for small ones side by side. A tall card stands in a row as high
 * as two, which has its two places for small ones in the other column, one above the other. Small cards
 * go to the first place that is free, so a gap can only come after the very last of them. A tall card
 * joins a small one that is still alone, and stands on its right then. The rows are the same on every
 * screen. A phone has them one below the other; where there are more than two columns,
 * each row goes to one of two lanes, see CardLanes.kt.
 */

/** One row: a wide card, or a small one and perhaps another beside it, or a tall one with up to two small ones beside it. */
internal data class CardRow(
    val left: SizedCard,
    val right: SizedCard? = null,
    /** Beside a tall card only: the lower one of the two small ones. */
    val under: SizedCard? = null
) {
    val isFull: Boolean get() = left.size.columns == 2

    /** As they are read. */
    val cards: List<SizedCard> get() = listOfNotNull(left, right, under)
    val form: RowForm
        get() = when {
            isFull || left.size.isTall -> RowForm(left)
            right?.size?.isTall == true -> RowForm(right, isBigRight = true)
            else -> RowForm.SMALL
        }

    /** Whether another small card finds a place in it. */
    val hasGap: Boolean get() = !isFull && (right == null || form.big != null && under == null)
}

/** What a row is without its small cards: a wide card, a tall one in one of its columns, or neither. */
internal data class RowForm(val big: SizedCard?, val isBigRight: Boolean = false) {
    val isWide: Boolean get() = big != null && big.size.columns == 2
    val isTall: Boolean get() = big != null && big.size.isTall

    companion object {
        val SMALL = RowForm(null)
    }
}

internal val CardSize.isTall: Boolean get() = columns == 1 && rows == 2
internal val CardSize.isSmall: Boolean get() = columns == 1 && rows == 1

/** A card's place in px, from the top left corner of all the cards. */
internal data class CardPlace(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
}

/**
 * The sizes of the grid in px: a square, the gap, and the heights of cards that have their own. With
 * more than two [columns] it has lanes, for which [density] says how large all of this is for the eye.
 */
internal class GridSizes(
    val cell: Float,
    val gap: Float,
    val columns: Int = 2,
    val density: Float = 1f,
    private val ownHeight: (PageCard) -> Float? = { null }
) {
    val pitch: Float get() = cell + gap

    /** A wide card, which on a phone is as wide as the page. */
    val width: Float get() = cell * 2 + gap

    /** All columns together. */
    val boardWidth: Float get() = cell * columns + gap * (columns - 1)
    val hasLanes: Boolean get() = columns > 2

    fun widthOf(size: CardSize): Float = if (size.columns == 2) width else cell

    fun heightOf(card: SizedCard): Float = when (card.size) {
        CardSize.SMALL -> cell
        CardSize.WIDE -> ownHeight(card.card) ?: cell
        CardSize.LARGE, CardSize.TALL -> width
    }
}

/** Fills rows with the cards in their order, a small one always into the first free place. There is never more than one row with a gap. */
internal fun List<SizedCard>.inRows(): List<CardRow> {
    val rows = mutableListOf<CardRow>()
    var gap = -1
    for (card in this) {
        when {
            card.size.columns == 2 -> rows += CardRow(card)
            gap >= 0 && !(card.size.isTall && rows[gap].form.isTall) -> {
                val row = rows[gap]
                rows[gap] = if (row.right == null) row.copy(right = card) else row.copy(under = card)
                if (!rows[gap].hasGap) gap = -1
            }
            else -> {
                gap = rows.size
                rows += CardRow(card)
            }
        }
    }
    return rows
}

/** The cards as they are read, row by row. Filling rows with them gives the same rows again. */
internal fun List<CardRow>.inOrder(): List<SizedCard> = flatMap { it.cards }

/** Where every card of these rows lies. */
internal fun List<CardRow>.places(sizes: GridSizes): Map<PageCard, CardPlace> {
    val spots = shape().spots(sizes, smallCards)
    val places = LinkedHashMap<PageCard, CardPlace>()
    forEachIndexed { index, row ->
        val spot = spots[index]
        var small = 0
        for (it in row.cards) {
            places[it.card] = if (it.size.isSmall) {
                CardPlace(spot.leftOf(small, sizes), spot.topOf(small, sizes), sizes.cell, sizes.cell).also { small++ }
            } else {
                CardPlace(spot.bigLeft(sizes), spot.bigTop(sizes), sizes.widthOf(it.size), sizes.heightOf(it))
            }
        }
    }
    return places
}

/** How high these rows are together. */
internal fun List<CardRow>.height(sizes: GridSizes): Float = when {
    isEmpty() -> 0f
    sizes.hasLanes -> places(sizes).values.maxOf { it.bottom }
    else -> sumOf { sizes.heightOf(it.form).toDouble() }.toFloat() + sizes.gap * (size - 1)
}

/** How high a row is on a phone. */
internal fun GridSizes.heightOf(row: RowForm): Float = row.big?.let(::heightOf) ?: cell

/**
 * The forms of the rows without the small cards. The places of small cards are counted from the top,
 * two in each row that is not wide.
 */
internal typealias Shape = List<RowForm>

internal val List<CardRow>.smallCards: Int get() = sumOf { row -> row.cards.count { it.size.isSmall } }

internal fun List<CardRow>.shape(): Shape = map { it.form }

/**
 * The next order in which [card] is further up ([by] = -1) or further down ([by] = 1), one step on
 * the screen, or null at the end. For whoever moves cards without dragging them. [sizes] tells where
 * there are lanes, in which another order can look the same.
 */
internal fun List<SizedCard>.stepped(card: PageCard, by: Int, sizes: GridSizes? = null): List<SizedCard>? {
    val now = inRows()
    val places = sizes?.takeIf { it.hasLanes }?.let { now.places(it) }
    val order = now.inOrder().toMutableList()
    var index = order.indexOfFirst { it.card == card }
    if (index < 0) return null
    while (index + by in order.indices) {
        order.add(index + by, order.removeAt(index))
        index += by
        // Two orders can fill the rows alike, and that would be a step nobody sees
        val next = order.inRows()
        if (if (places != null) next.places(sizes) != places else next != now) return next.inOrder()
    }
    return null
}
