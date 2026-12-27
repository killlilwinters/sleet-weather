package com.sleetweather.app.cards

import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard

/*
 * How the cards of a page fill its two columns. An order of cards with sizes goes in, rows and
 * places come out, with no state and nothing of Compose.
 *
 * A row is a card as wide as the page, or one or two small ones. Small cards go to the first place
 * that is free, so a gap can only be beside the very last of them, and only if their number is odd.
 */

/** One row: a card as wide as the page, or a small one and perhaps another beside it. */
internal data class CardRow(val left: SizedCard, val right: SizedCard? = null) {
    val isFull: Boolean get() = left.size.columns == 2
    val cards: List<SizedCard> get() = listOfNotNull(left, right)
}

/** A card's place in px, from the top left corner of all the cards. */
internal data class CardPlace(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f
}

/** The sizes of the grid in px: a square, the gap, and the heights of cards that have their own. */
internal class GridSizes(val cell: Float, val gap: Float, private val ownHeight: (PageCard) -> Float? = { null }) {
    val pitch: Float get() = cell + gap
    val width: Float get() = cell * 2 + gap

    fun widthOf(size: CardSize): Float = if (size.columns == 2) width else cell

    fun heightOf(card: SizedCard): Float = when (card.size) {
        CardSize.SMALL -> cell
        CardSize.WIDE -> ownHeight(card.card) ?: cell
        CardSize.LARGE -> width
    }
}

/** Fills rows with the cards in their order, a small one always into the first free place. */
internal fun List<SizedCard>.inRows(): List<CardRow> {
    val rows = mutableListOf<CardRow>()
    var gap = -1
    for (card in this) {
        when {
            card.size.columns == 2 -> rows += CardRow(card)
            gap >= 0 -> {
                rows[gap] = rows[gap].copy(right = card)
                gap = -1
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
internal fun List<CardRow>.places(sizes: GridSizes): Map<PageCard, CardPlace> = buildMap {
    var top = 0f
    for (row in this@places) {
        put(row.left.card, CardPlace(0f, top, sizes.widthOf(row.left.size), sizes.heightOf(row.left)))
        row.right?.let { put(it.card, CardPlace(sizes.pitch, top, sizes.cell, sizes.cell)) }
        top += sizes.heightOf(row.left) + sizes.gap
    }
}

/** How high these rows are together. */
internal fun List<CardRow>.height(sizes: GridSizes): Float =
    if (isEmpty()) 0f else sumOf { sizes.heightOf(it.left).toDouble() }.toFloat() + sizes.gap * (size - 1)

/**
 * The next order in which [card] is further up ([by] = -1) or further down ([by] = 1), one step on
 * the screen, or null at the end. For whoever moves cards without dragging them.
 */
internal fun List<SizedCard>.stepped(card: PageCard, by: Int): List<SizedCard>? {
    val now = inRows()
    val order = now.inOrder().toMutableList()
    var index = order.indexOfFirst { it.card == card }
    if (index < 0) return null
    while (index + by in order.indices) {
        order.add(index + by, order.removeAt(index))
        index += by
        // Two orders can fill the rows alike, and that would be a step nobody sees
        val next = order.inRows()
        if (next != now) return next.inOrder()
    }
    return null
}
