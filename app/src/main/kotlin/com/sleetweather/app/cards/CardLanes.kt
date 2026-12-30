package com.sleetweather.app.cards

import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard

/*
 * Where a page has room for more than two columns, its rows lie in two lanes, as on the unfolded
 * iPhone: the long cards, which are hours, days and the map, in the right one, and the others in the
 * left one. Each lane has its rows in the user's order and goes on by itself.
 *
 * The right lane is always two squares wide, so every card in it is as on a phone. With four columns
 * the left one is as wide. With three it is a single column, which only small cards fit into: a row
 * of two stands in it one above the other, and there is no gap at all.
 *
 * Where the left lane would reach far below the right one, its last rows go over to that one. This is
 * found from the usual heights of the cards and not from the real ones, or another tab of the
 * forecast, whose rows are lower, could throw a card across the page.
 */

/** Where a row begins, in px of the board. */
internal class RowSpot(
    val left: Float,
    val top: Float,
    /** All of its cards stand one above the other. */
    val isStacked: Boolean,
    private val form: RowForm
) {
    /** Of its small card number [place], 0 or 1. */
    fun leftOf(place: Int, sizes: GridSizes): Float {
        val column = if (form.isTall) (if (form.isBigRight) 0 else 1) else place
        return if (isStacked) left else left + sizes.pitch * column
    }

    fun topOf(place: Int, sizes: GridSizes): Float = top + sizes.pitch * when {
        !form.isTall -> if (isStacked) place else 0
        !isStacked -> place
        // Read as beside each other: a tall card that stands on the right has one small card before it
        form.isBigRight -> place * 3
        else -> place + 2
    }

    fun bigLeft(sizes: GridSizes): Float = if (form.isBigRight && !isStacked) left + sizes.pitch else left
    fun bigTop(sizes: GridSizes): Float = if (form.isBigRight && isStacked) top + sizes.pitch else top
}

/** Where the right lane begins. */
internal val GridSizes.rightLane: Float get() = if (hasLanes) pitch * (columns - 2) else 0f

/** Whether something that begins at [left] has another column of its lane on its left. */
internal fun GridSizes.isInRightColumn(left: Float): Boolean = if (left >= rightLane - 0.5f) left > rightLane + 0.5f else left > 0.5f

/** Whether [left] is in a lane of a single column. */
internal fun GridSizes.isSingleColumn(left: Float): Boolean = columns == 3 && left < rightLane - 0.5f

/** Where every row lies with [small] cards in it. */
internal fun Shape.spots(sizes: GridSizes, small: Int): List<RowSpot> {
    if (!sizes.hasLanes) {
        var top = 0f
        return map { row -> RowSpot(0f, top, isStacked = false, row).also { top += sizes.heightOf(row) + sizes.gap } }
    }
    val inRow = smallInRows(small)
    val isRight = lanes(sizes, inRow)
    val tops = floatArrayOf(0f, 0f)
    return mapIndexed { index, row ->
        val lane = if (isRight[index]) 1 else 0
        val isStacked = lane == 0 && sizes.columns == 3
        val height = if (isStacked) sizes.pitch * row.stacked(inRow[index]) - sizes.gap else sizes.heightOf(row)
        RowSpot(if (lane == 1) sizes.rightLane else 0f, tops[lane], isStacked, row).also { tops[lane] += height + sizes.gap }
    }
}

/** How many small cards each row has: two, but for the last ones. */
private fun Shape.smallInRows(small: Int): IntArray {
    var left = small
    return IntArray(size) { index -> if (this[index].isWide) 0 else minOf(left, 2).also { left -= it } }
}

/** How many squares high a row is with all its cards one above the other. */
private fun RowForm.stacked(small: Int): Int = small + (if (isTall) 2 else 0)

/** Which rows go to the right lane. */
private fun Shape.lanes(sizes: GridSizes, inRow: IntArray): BooleanArray {
    val isNarrow = sizes.columns == 3
    val isRight = BooleanArray(size) { index -> this[index].let { it.isWide && (isNarrow || it.big?.card?.isLong == true) } }
    val square = sizes.cell / sizes.density
    val gap = sizes.gap / sizes.density
    fun height(index: Int, isRight: Boolean): Float {
        val row = this[index]
        return if (isNarrow && !isRight) (square + gap) * row.stacked(inRow[index]) else gap + (row.big?.let { usualHeight(it, square, gap) } ?: square)
    }
    var left = 0f
    var right = 0f
    for (index in indices) if (isRight[index]) right += height(index, true) else left += height(index, false)
    for (index in indices.reversed()) {
        if (isRight[index]) continue
        val lessLeft = left - height(index, false)
        val moreRight = right + height(index, true)
        // Only for a clear gain: two nearly even ends are not worth another order
        if (maxOf(lessLeft, moreRight) > maxOf(left, right) - square / 4) break
        isRight[index] = true
        left = lessLeft
        right = moreRight
    }
    return isRight
}

/** Always wide, and higher than what stands in the other lane. */
private val PageCard.isLong: Boolean get() = this == PageCard.HOURS || this == PageCard.DAYS || this == PageCard.MAP

/** About how high a wide card is, in dp. */
private fun usualHeight(card: SizedCard, square: Float, gap: Float): Float = when {
    card.size.rows == 2 -> 2 * square + gap
    card.card == PageCard.HOURS -> 190f
    card.card == PageCard.DAYS -> 590f
    // The map in it is a square, with a title above
    card.card == PageCard.MAP -> 2 * square + gap + 25f
    card.card == PageCard.AIR_QUALITY -> 163f
    else -> square
}
