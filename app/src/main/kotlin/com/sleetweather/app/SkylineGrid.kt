package com.sleetweather.app

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The cells of a skyline's picture. A cell of the hand-drawn art is [scale] cells wide and high, so
 * its shapes stay as they were drawn. Only where even one to one is too high, which takes pixels
 * coarser than 3x, does the art lose rows and columns, never the pixels their size: [isReduced].
 */
internal data class SkylineGrid(val columns: Int, val rows: Int, val cell: Int, val scale: Int, val isReduced: Boolean = false) {
    /** Columns of the art's own grid: as many as fill the width, with more or fewer houses at the ends. */
    val artColumns: Int get() = if (isReduced) SkylinePainter.WIDTH else columns / scale

    companion object {
        /** Spires need at least so many rows to stay legible. */
        private const val FEWEST_ROWS = 24

        /** Room for the widest building and some houses at both sides. */
        private const val FEWEST_COLUMNS = 100

        /** Null if it has no place in [width] by [room] px. The picture is never higher than [most] px. */
        fun fit(width: Int, room: Int, most: Int, cell: Int): SkylineGrid? {
            if (cell <= 0 || width <= 0 || room <= 0) return null
            val height = minOf(room, width * SkylinePainter.HEIGHT / SkylinePainter.WIDTH)
            val whole = height / (SkylinePainter.HEIGHT * cell).toFloat()
            fun fits(scale: Int) = scale * SkylinePainter.HEIGHT * cell <= most && width / cell / scale >= FEWEST_COLUMNS
            // Rather larger with fewer houses beside it than so small that nobody knows the building,
            // and rather the art as it is than a part of its rows
            val larger = ceil(whole).toInt()
            val scale = if (fits(larger)) larger else whole.toInt()
            if (scale >= 1) return SkylineGrid(width / cell / scale * scale, SkylinePainter.HEIGHT * scale, cell, scale)
            val rows = height / cell
            if (rows < FEWEST_ROWS) return null
            val columns = (rows.toFloat() * SkylinePainter.WIDTH / SkylinePainter.HEIGHT).roundToInt()
            return SkylineGrid(minOf(columns, width / cell), rows, cell, scale = 1, isReduced = true)
        }
    }
}
