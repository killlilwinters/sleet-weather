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
    /** Its small cards stand one above the other. */
    val isStacked: Boolean
) {
    fun leftOf(place: Int, sizes: GridSizes): Float = if (place == 0 || isStacked) left else left + sizes.pitch
    fun topOf(place: Int, sizes: GridSizes): Float = if (place == 0 || !isStacked) top else top + sizes.pitch
}

/** Where the right lane begins. */
internal val GridSizes.rightLane: Float get() = if (hasLanes) pitch * (columns - 2) else 0f

/** Whether something that begins at [left] has another column of its lane on its left. */
internal fun GridSizes.isInRightColumn(left: Float): Boolean = if (left >= rightLane - 0.5f) left > rightLane + 0.5f else left > 0.5f

/** Whether [left] is in a lane of a single column. */
internal fun GridSizes.isSingleColumn(left: Float): Boolean = columns == 3 && left < rightLane - 0.5f

/** Where every row lies. [isLastAlone] if there is only one card in the last row of small ones. */
internal fun Shape.spots(sizes: GridSizes, isLastAlone: Boolean): List<RowSpot> {
    if (!sizes.hasLanes) {
        var top = 0f
        return map { row -> RowSpot(0f, top, isStacked = false).also { top += (row?.let(sizes::heightOf) ?: sizes.cell) + sizes.gap } }
    }
    val isRight = lanes(sizes, isLastAlone)
    val last = lastIndexOf(null)
    val tops = floatArrayOf(0f, 0f)
    return mapIndexed { index, row ->
        val lane = if (isRight[index]) 1 else 0
        val isStacked = lane == 0 && sizes.columns == 3
        val height = when {
            row != null -> sizes.heightOf(row)
            isStacked && !(isLastAlone && index == last) -> sizes.width
            else -> sizes.cell
        }
        RowSpot(if (lane == 1) sizes.rightLane else 0f, tops[lane], isStacked).also { tops[lane] += height + sizes.gap }
    }
}

/** Which rows go to the right lane. */
private fun Shape.lanes(sizes: GridSizes, isLastAlone: Boolean): BooleanArray {
    val isNarrow = sizes.columns == 3
    val isRight = BooleanArray(size) { index -> this[index].let { it != null && (isNarrow || it.card.isLong) } }
    val last = lastIndexOf(null)
    val square = sizes.cell / sizes.density
    val gap = sizes.gap / sizes.density
    fun height(index: Int, isRight: Boolean): Float = gap + when (val row = this[index]) {
        null -> if (isNarrow && !isRight && !(isLastAlone && index == last)) 2 * square + gap else square
        else -> usualHeight(row, square, gap)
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
    card.size == CardSize.LARGE -> 2 * square + gap
    card.card == PageCard.HOURS -> 190f
    card.card == PageCard.DAYS -> 590f
    // The map in it is a square, with a title above
    card.card == PageCard.MAP -> 2 * square + gap + 25f
    card.card == PageCard.AIR_QUALITY -> 163f
    else -> square
}
