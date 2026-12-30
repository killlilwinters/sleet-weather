package com.sleetweather.core.shaders.wardrobe

import kotlin.math.roundToInt

/** What a point of a surface is made of. Filled anew for every point. */
internal class Spot {
    var dye = Dyes.COTTON

    /** Lighter or darker than its form alone says, about -0.3 to 0.3. */
    var tone = 0f

    /** Meters above the cloth: seams, ribs, buttons. */
    var height = 0f
}

/**
 * The details of a surface, painted once: which stuff, how light, and the slopes of what stands out of
 * it. [left] and [top] are where it begins on the pattern, in meters.
 */
internal class Art(
    private val left: Float,
    private val top: Float,
    width: Float,
    height: Float,
    private val texel: Float = TEXEL_M,
    paint: Spot.(x: Float, y: Float) -> Unit
) {
    val columns = (width / texel).roundToInt() + 2
    val rows = (height / texel).roundToInt() + 2
    val perMeter = 1f / texel
    val dye = arrayOfNulls<Dye>(columns * rows)
    val tone = FloatArray(columns * rows)
    val slopeX = FloatArray(columns * rows)
    val slopeY = FloatArray(columns * rows)

    init {
        val h = FloatArray(columns * rows)
        val spot = Spot()
        for (r in 0 until rows) for (c in 0 until columns) {
            spot.tone = 0f
            spot.height = 0f
            spot.paint(left + (c - 0.5f) * texel, top + (r - 0.5f) * texel)
            val i = r * columns + c
            dye[i] = spot.dye
            tone[i] = spot.tone
            h[i] = spot.height
        }
        for (r in 0 until rows) for (c in 0 until columns) {
            val i = r * columns + c
            val l = h[r * columns + maxOf(c - 1, 0)]
            val e = h[r * columns + minOf(c + 1, columns - 1)]
            val u = h[maxOf(r - 1, 0) * columns + c]
            val d = h[minOf(r + 1, rows - 1) * columns + c]
            slopeX[i] = ((e - l) / (2f * texel)).coerceIn(-STEEPEST, STEEPEST)
            slopeY[i] = ((d - u) / (2f * texel)).coerceIn(-STEEPEST, STEEPEST)
        }
    }

    fun at(u: Float, v: Float): Int {
        val c = ((u - left) * perMeter + 1f).toInt()
        val r = ((v - top) * perMeter + 1f).toInt()
        return (if (r < 0) 0 else if (r >= rows) rows - 1 else r) * columns + (if (c < 0) 0 else if (c >= columns) columns - 1 else c)
    }

    companion object {
        const val TEXEL_M = 0.003f
        private const val STEEPEST = 1.5f
    }
}
