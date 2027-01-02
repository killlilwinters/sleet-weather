package com.sleetweather.core.shaders

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Where pieces of glass lie in one picture of a pixel to a cell, side by side. A cell lies empty between them, or a
 * neighbor would show at the edge of one that is drawn stretched.
 */
internal class GlassAtlas(val slots: List<IntOffset>, val size: IntSize) {
    companion object {
        /**
         * Lays [pieces], given in cells, in rows, the high ones first. It goes by their sizes alone, so glass that
         * scrolls keeps its slot and the textures keep their size.
         */
        fun of(pieces: List<IntSize>): GlassAtlas {
            if (pieces.isEmpty()) return GlassAtlas(emptyList(), IntSize.Zero)
            val area = pieces.sumOf { it.width.toLong() * it.height }
            val width = max(pieces.maxOf { it.width }, ceil(sqrt(area.toDouble()) * ROOM).toInt())
            val slots = Array(pieces.size) { IntOffset.Zero }
            var x = 0
            var y = 0
            var row = 0
            var right = 0
            for (i in pieces.indices.sortedByDescending { pieces[it].height }) {
                val piece = pieces[i]
                if (x + piece.width > width) {
                    x = 0
                    y += row + GAP
                    row = 0
                }
                slots[i] = IntOffset(x, y)
                right = max(right, x + piece.width)
                x += piece.width + GAP
                row = max(row, piece.height)
            }
            return GlassAtlas(slots.asList(), IntSize(right, y + row))
        }

        /** A little wider than it is high, as the last row is seldom full. */
        private const val ROOM = 1.25
        private const val GAP = 1
    }
}
