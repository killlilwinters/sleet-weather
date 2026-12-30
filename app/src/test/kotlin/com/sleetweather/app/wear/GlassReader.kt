package com.sleetweather.app.wear

import kotlin.math.abs
import kotlin.math.max

/**
 * Reads the sky behind the glass cards of a screenshot, so that another card can be put in their place with
 * glass of its own. Words and pictures on a card are left out, and what is behind them is filled in from around
 * them: a blurred sky has no detail that could be lost.
 */
internal object GlassReader {
    /** RGB from 0 to 1 for [w] x [h] pixels from [x0], [y0] on, without the frost. */
    fun read(pixels: IntArray, stride: Int, x0: Int, y0: Int, w: Int, h: Int, cards: List<IntArray>, busy: List<IntArray>): FloatArray {
        fun channel(x: Int, y: Int, c: Int) = pixels[y * stride + x] ushr (16 - 8 * c) and 0xFF
        val isGlass = BooleanArray(w * h)
        for ((left, top, wide, high) in cards) for (y in top + EDGE until top + high - EDGE) for (x in left + EDGE until left + wide - EDGE) {
            val calm = (0..2).all { c -> abs(channel(x, y, c) - channel(x + 2, y, c)) + abs(channel(x, y, c) - channel(x, y + 2, c)) <= CALM }
            isGlass[(y - y0) * w + x - x0] = calm && busy.none { (l, t, bw, bh) -> x in l until l + bw && y in t until t + bh }
        }
        // Away from every edge there is
        val near = BooleanArray(w * h) { i -> !isGlass[i] }
        val clear = BooleanArray(w * h)
        for (y in REACH until h - REACH) for (x in REACH until w - REACH) {
            clear[y * w + x] = isGlass[y * w + x] && !near[(y - REACH) * w + x] && !near[(y + REACH) * w + x] && !near[y * w + x - REACH] && !near[y * w + x + REACH]
        }
        val out = FloatArray(w * h * 3)
        for (c in 0..2) {
            val value = FloatArray(w * h) { i -> channel(x0 + i % w, y0 + i / w, c).toFloat() }
            // A smooth surface first. What lies far from it is a flat piece of a picture and no glass
            var fit = surface(value, clear, w, h)
            repeat(3) { for (i in clear.indices) if (clear[i] && abs(value[i] - fit[i]) > FAR) clear[i] = false; fit = surface(value, clear, w, h) }
            val rest = filled(FloatArray(w * h) { value[it] - fit[it] }, clear, w, h)
            for (i in 0 until w * h) {
                val alpha = 0.20f + TINT * 0.36f
                val frost = BASE[c] + (OWN[c] - BASE[c]) * TINT * 0.82f
                out[i * 3 + c] = (((fit[i] + rest[i]) / 255f - frost * alpha) / (1f - alpha)).coerceIn(0f, 1f)
            }
        }
        return out
    }

    /** Least squares with 1, x, y, xy, xx and yy. */
    private fun surface(value: FloatArray, isKnown: BooleanArray, w: Int, h: Int): FloatArray {
        val n = 6
        val a = Array(n) { DoubleArray(n + 1) }
        fun terms(i: Int): DoubleArray { val x = i % w / w.toDouble() - 0.5; val y = i / w / h.toDouble() - 0.5; return doubleArrayOf(1.0, x, y, x * y, x * x, y * y) }
        for (i in value.indices step 3) if (isKnown[i]) {
            val t = terms(i)
            for (r in 0 until n) { for (c in 0 until n) a[r][c] += t[r] * t[c]; a[r][n] += t[r] * value[i] }
        }
        for (p in 0 until n) {
            val best = (p until n).maxBy { abs(a[it][p]) }
            val row = a[p]; a[p] = a[best]; a[best] = row
            for (r in 0 until n) if (r != p) { val f = a[r][p] / a[p][p]; for (c in p..n) a[r][c] -= f * a[p][c] }
        }
        val k = DoubleArray(n) { a[it][n] / a[it][it] }
        return FloatArray(value.size) { i -> val t = terms(i); var s = 0.0; for (r in 0 until n) s += k[r] * t[r]; s.toFloat() }
    }

    /** Means of ever larger squares, wherever a smaller one knows nothing. */
    private fun filled(value: FloatArray, isKnown: BooleanArray, w: Int, h: Int): FloatArray {
        val lw = (w + 1) / 2
        val lh = (h + 1) / 2
        if (w <= 2 || h <= 2 || isKnown.none { it }) return FloatArray(w * h) { if (isKnown[it]) value[it] else 0f }
        val sum = FloatArray(lw * lh)
        val count = IntArray(lw * lh)
        for (i in value.indices) if (isKnown[i]) { val j = i / w / 2 * lw + i % w / 2; sum[j] += value[i]; count[j]++ }
        val low = filled(FloatArray(lw * lh) { sum[it] / max(1, count[it]) }, BooleanArray(lw * lh) { count[it] > 0 }, lw, lh)
        return FloatArray(w * h) { i ->
            val u = (i % w - 0.5f) / 2f
            val v = (i / w - 0.5f) / 2f
            val x = kotlin.math.floor(u).toInt()
            val y = kotlin.math.floor(v).toInt()
            fun s(a: Int, b: Int) = low[b.coerceIn(0, lh - 1) * lw + a.coerceIn(0, lw - 1)]
            val tx = u - x
            val ty = v - y
            // Known ones too, or the dither of the shot would stay in it as grain
            (s(x, y) * (1 - tx) + s(x + 1, y) * tx) * (1 - ty) + (s(x, y + 1) * (1 - tx) + s(x + 1, y + 1) * tx) * ty
        }
    }

    private const val EDGE = 14
    private const val REACH = 6
    private const val CALM = 7
    private const val FAR = 12f
    private const val TINT = 0x28 / 255f
    private val BASE = floatArrayOf(0.10f, 0.14f, 0.19f)
    private val OWN = floatArrayOf(0x1B / 255f, 0x29 / 255f, 0x36 / 255f)
}
