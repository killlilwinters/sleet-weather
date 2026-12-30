package com.sleetweather.app

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * A skyline that goes from end to end over lanes of cards. [gap] is the middle of the place where two of
 * them meet, from the skyline's left end, null where there is one. [footing] is how far its ground goes
 * down behind the cards. Both in px.
 */
internal class LongSkyline(val gap: Int?, val footing: Int)

/**
 * The cells of a skyline's picture. A cell of the hand-drawn art is [scale] cells wide and high, so
 * its shapes stay as they were drawn. Only where even one to one is too high, which takes pixels
 * coarser than 3x, does the art lose rows and columns, never the pixels their size: [isReduced].
 */
internal data class SkylineGrid(
    val columns: Int,
    val rows: Int,
    val cell: Int,
    val scale: Int,
    val isReduced: Boolean = false,
    /** Not on a phone: from end to end of all lanes, whatever its height, and with ground under it, see [footing]. */
    val isLong: Boolean = false,
    /** The column of the art that stands over the gap between two lanes, -1 where there is none. */
    val gap: Int = -1,
    /**
     * Rows below the foot of the city, behind the cards. Seen only where two of them meet: there the
     * ground goes on between their round corners and falls apart, instead of ending in a cut edge.
     */
    val footing: Int = 0
) {
    /** Columns of the art's own grid: as many as fill the width, with more or fewer houses at the ends. */
    val artColumns: Int
        get() = when {
            !isReduced -> columns / scale
            isLong -> (columns.toFloat() * SkylinePainter.HEIGHT / rows).roundToInt()
            else -> SkylinePainter.WIDTH
        }

    /** The column of the art in which the city's building has its middle: a third of the way in, for the low sun. */
    fun pivot(onRight: Boolean): Int {
        val usual = if (onRight) artColumns * 2 / 3 else artColumns / 3
        if (gap < 0 || abs(usual - gap) >= BESIDE_GAP) return usual
        // On one of the two cards and not between them: on that towards the middle
        return if (gap < artColumns / 2) gap + BESIDE_GAP else gap - BESIDE_GAP
    }

    companion object {
        /** Spires need at least so many rows to stay legible. */
        const val FEWEST_ROWS = 24

        /** Room for the widest building and some houses at both sides. */
        private const val FEWEST_COLUMNS = 100

        /** Half of the widest building and a step more. */
        private const val BESIDE_GAP = 28

        /**
         * Null if it has no place in [width] by [room] px. The picture is never higher than [most] px.
         * [long] is null on a phone.
         */
        fun fit(width: Int, room: Int, most: Int, cell: Int, long: LongSkyline? = null): SkylineGrid? {
            if (cell <= 0 || width <= 0 || room <= 0) return null
            val height = minOf(room, width * SkylinePainter.HEIGHT / SkylinePainter.WIDTH)
            val whole = height / (SkylinePainter.HEIGHT * cell).toFloat()
            fun fits(scale: Int) = scale * SkylinePainter.HEIGHT * cell <= most && width / cell / scale >= FEWEST_COLUMNS
            // Rather larger with fewer houses beside it than so small that nobody knows the building,
            // and rather the art as it is than a part of its rows
            val larger = ceil(whole).toInt()
            val scale = if (fits(larger)) larger else whole.toInt()
            if (scale >= 1) return SkylineGrid(width / cell / scale * scale, SkylinePainter.HEIGHT * scale, cell, scale).with(long)
            val rows = height / cell
            if (rows < FEWEST_ROWS) return null
            val columns = (rows.toFloat() * SkylinePainter.WIDTH / SkylinePainter.HEIGHT).roundToInt()
            return SkylineGrid(if (long != null) width / cell else minOf(columns, width / cell), rows, cell, scale = 1, isReduced = true).with(long)
        }

        private fun SkylineGrid.with(long: LongSkyline?): SkylineGrid {
            if (long == null) return this
            val grid = copy(isLong = true)
            val gap = long.gap?.let { (it.toFloat() / (columns * cell) * grid.artColumns).toInt() } ?: -1
            return grid.copy(gap = gap, footing = long.footing / cell)
        }
    }
}
