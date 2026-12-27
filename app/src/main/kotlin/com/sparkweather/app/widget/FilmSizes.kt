package com.sparkweather.app.widget

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** How large a launcher shows a widget. */
internal data class WidgetDp(val width: Float, val height: Float) {
    /** Low for an upright screen, high for one on its side, where cells are wide and low. */
    val aspect: Float get() = width / height
}

/**
 * Which sizes of a widget move. A launcher reports every size it may show and then takes the one that fits
 * its cell, by fractions of a dp that nobody else knows. So a widget moves in every size that an upright
 * screen may have, and none is left out for looking like the wrong one.
 */
internal object FilmSizes {
    /**
     * The sizes that move, one list for each film, the most upright first. Those in one list are so nearly
     * alike that they show the same sea, cut off a little sooner or later.
     */
    fun of(sizes: List<WidgetDp>, density: Float, isLargeScreen: Boolean): List<List<WidgetDp>> {
        val groups = ArrayList<MutableList<WidgetDp>>()
        // In an order of their own, as launchers report them in any
        sizes.distinct().sortedWith(compareBy({ -it.height }, { -it.width })).forEach { size ->
            val alike = groups.firstOrNull { group -> group.all { areAlike(it, size, density) } }
            if (alike != null) alike += size else groups += mutableListOf(size)
        }
        groups.sortBy { it.first().aspect }
        val upright = groups.firstOrNull()?.first()?.aspect ?: return emptyList()
        var room = MOST_SIZES
        return groups
            // A phone's home screen hardly ever turns, and the picture for that stands still. Tablets lie as often as they stand
            .filter { isLargeScreen || it.first().aspect <= upright * TURNED }
            .take(MOST_FILMS)
            .filterIndexed { i, group -> (i == 0 || group.size <= room).also { if (it) room -= group.size } }
    }

    private fun areAlike(a: WidgetDp, b: WidgetDp, density: Float): Boolean {
        val layout = TileLayout.of(a.width, a.height)
        if (layout != TileLayout.of(b.width, b.height) || abs(a.width - b.width) > ALIKE_DP || abs(a.height - b.height) > ALIKE_DP) return false
        // Nothing can be cut off something round
        return layout != TileLayout.BEAD || roundPx(a, density) == roundPx(b, density)
    }

    private fun roundPx(size: WidgetDp, density: Float) = (min(size.width, size.height) * density).roundToInt()

    /** Less than the free edge around the text, and not enough to see that the horizon is not quite where it would be. */
    private const val ALIKE_DP = 4f

    /**
     * A screen that turns makes a widget wider and lower at once: at least two and a half times on a phone.
     * The two upright screens of a foldable differ by less.
     */
    private const val TURNED = 2f

    /** Two screens and a turned one. Each film takes seconds to make. */
    private const val MOST_FILMS = 3

    /** Each size takes up to one and a half megabytes in the system and in the launcher, even if it shares its film. */
    private const val MOST_SIZES = 4
}
