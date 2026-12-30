package com.sleetweather.app.postcard

import com.sleetweather.core.model.PostcardShape
import kotlin.math.ceil

/**
 * How large the cards are in the preview. A cell of a card is a whole number of pixels, or its cells would
 * not be alike.
 *
 * @param width of the sheet and
 * @param height what its controls leave of it, both in pixels.
 */
internal class PostcardStage(width: Float, height: Float, density: Float) {
    private val tallest = PostcardShape.entries.maxOf { it.rows }
    private val widest = width - 2 * BESIDE_DP * density

    /** Where there is hardly any room the sheet scrolls, rather than that the card gets too small to be judged. */
    private val byHeight = maxOf((height / tallest).toInt(), ceil(LEAST_DP * density / tallest).toInt())

    /** The same for all shapes, so that nothing below the cards moves as one is chosen. */
    val heightPx: Int = tallest * byHeight

    /** Whether the sheet is a little too low for all of it, so that it is worth to move closer together. */
    val isTight: Boolean = heightPx > height

    /** What whole cells leave over, shared out between the parts of the sheet: this much more for a gap. */
    val airPx: Float = ((height - heightPx) / 4).coerceIn(0f, MOST_AIR_DP * density)

    /** Pixels to a cell. A wide card may be larger than the others, as it has more room above and below. */
    fun cellOf(shape: PostcardShape): Int =
        minOf((heightPx / shape.rows), (widest / shape.columns).toInt()).coerceAtLeast(1)

    companion object {
        /** Between two cards. */
        const val GAP_DP = 10f

        /** On each side of the widest card: the gap, and the edge of the next one, which says that there is one. */
        private const val BESIDE_DP = GAP_DP + 5f
        private const val MOST_AIR_DP = 20f
        private const val LEAST_DP = 240f
    }
}
