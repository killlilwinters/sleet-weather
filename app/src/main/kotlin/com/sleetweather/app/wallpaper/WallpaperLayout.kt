package com.sleetweather.app.wallpaper

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Where everything stands in a wallpaper of [width] by [height] px, which is a few cells wider than the screen
 * if it [moves] with the pages of the home screen.
 */
internal data class WallpaperLayout(val width: Int, val height: Int, val density: Float, val cell: Int, val moves: Boolean) {
    /** How much wider than the screen the picture is, in px. */
    val spare: Int = if (moves) (PARALLAX_DP * density / cell).roundToInt() * cell else 0
    val columns: Int = ceil((width + spare) / cell.toFloat()).toInt().coerceAtLeast(1)
    val rows: Int = ceil(height / cell.toFloat()).toInt().coerceAtLeast(1)

    /** Where the picture begins on the screen while the home screen is at [page], 0 for its first page and 1 for its last. */
    fun left(page: Float): Int = if (spare == 0) 0 else -(spare * page.coerceIn(0f, 1f)).roundToInt()

    companion object {
        /** From the first page of the home screen to the last. More than that, and the sky would swim behind the icons. */
        const val PARALLAX_DP = 28f

        /** Where the picture is without pages, as on the lock screen. */
        const val MIDDLE = 0.5f
    }
}
