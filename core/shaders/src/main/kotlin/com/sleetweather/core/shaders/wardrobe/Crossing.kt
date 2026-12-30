package com.sleetweather.core.shaders.wardrobe

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Two ends of the same strip that may lie across each other: the rows [one] and [other] of [strip], such as the
 * ends of a scarf. Where they do, they are [apart] from each other, as thick as both are.
 *
 * Which of them is in front is not laid down. It is whichever is nearer as they meet, and that stays so until
 * they have let go of each other: cloth does not pass through cloth. An end that is folded over lies on itself in
 * the same way, and with that much between its layers it falls open again by its own weight.
 */
internal class Crossing(private val strip: Panel, private val one: IntRange, private val other: IntRange, private val apart: Float) {
    /** 1 while the other lies before the one, -1 the other way round, 0 while they do not touch. */
    private var order = 0

    // A point of one end and the three of the other around it, seen from the front, with their shares
    private val most = 2 * (one.count() + other.count()) * strip.columns
    private val point = IntArray(most)
    private val a = IntArray(most)
    private val b = IntArray(most)
    private val c = IntArray(most)
    private val shareA = FloatArray(most)
    private val shareB = FloatArray(most)
    private val isOther = BooleanArray(most)

    /** 1 where the point lies before the three, -1 behind them. */
    private val side = IntArray(most)
    private var count = 0

    private val top = FloatArray(strip.rows)
    private val bottom = FloatArray(strip.rows)

    /** Finds where they lie on each other, once a step. */
    fun look(cloth: Cloth) {
        count = 0
        find(cloth, other, one, true)
        find(cloth, one, other, false)
        if (count == 0) order = 0 else if (order == 0) {
            var sum = 0f
            for (k in 0 until count) sum += if (isOther[k]) before(cloth, k) else -before(cloth, k)
            // What meets edge to edge: the end that was laid last goes over the first
            order = if (sum / count < -apart) -1 else 1
        }
        for (k in 0 until count) side[k] = if (isOther[k]) order else -order
        val across = count
        find(cloth, one, one, false)
        find(cloth, other, other, false)
        for (k in across until count) side[k] = if (before(cloth, k) < 0f) -1 else 1
    }

    /** By how much the point of contact [k] is before the three. */
    private fun before(cloth: Cloth, k: Int): Float {
        val z = cloth.z
        val s = shareA[k]
        val t = shareB[k]
        return z[point[k]] - (z[a[k]] * s + z[b[k]] * t + z[c[k]] * (1f - s - t))
    }

    private fun find(cloth: Cloth, points: IntRange, on: IntRange, isOther: Boolean) {
        val x = cloth.x
        val y = cloth.y
        val w = strip.columns
        val node = strip.node
        var left = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        for (r in on.first until on.last) {
            var low = Float.MAX_VALUE
            var high = -Float.MAX_VALUE
            for (k in r * w until (r + 2) * w) {
                val i = node[k]
                low = min(low, y[i])
                high = max(high, y[i])
                left = min(left, x[i])
                right = max(right, x[i])
            }
            top[r] = low
            bottom[r] = high
        }
        for (k in points.first * w until (points.last + 1) * w) {
            val i = node[k]
            val px = x[i]
            val py = y[i]
            val row = k / w
            if (px < left || px > right) continue
            var found = false
            for (r in on.first until on.last) {
                if (py < top[r] || py > bottom[r] || points === on && abs(r - row) < NEXT) continue
                for (q in r * w until r * w + w - 1) {
                    found = isIn(cloth, i, px, py, node[q], node[q + 1], node[q + w], isOther) || isIn(cloth, i, px, py, node[q + 1], node[q + w + 1], node[q + w], isOther)
                    if (found) break
                }
                if (found) break
            }
        }
    }

    private fun isIn(cloth: Cloth, i: Int, px: Float, py: Float, a: Int, b: Int, c: Int, isOther: Boolean): Boolean {
        val x = cloth.x
        val y = cloth.y
        val area = (x[b] - x[a]) * (y[c] - y[a]) - (x[c] - x[a]) * (y[b] - y[a])
        if (abs(area) < 1e-7f) return false
        val s = ((x[b] - px) * (y[c] - py) - (x[c] - px) * (y[b] - py)) / area
        if (s < 0f || s > 1f) return false
        val t = ((x[c] - px) * (y[a] - py) - (x[a] - px) * (y[c] - py)) / area
        if (t < 0f || s + t > 1f) return false
        val k = count++
        point[k] = i
        this.a[k] = a
        this.b[k] = b
        this.c[k] = c
        shareA[k] = s
        shareB[k] = t
        this.isOther[k] = isOther
        return true
    }

    /** Keeps them apart, each by its share of the weight. They are laid there and not thrown. */
    fun keep(cloth: Cloth) {
        for (k in 0 until count) {
            val off = apart - before(cloth, k) * side[k]
            if (off <= 0f) continue
            val i = point[k]
            val s = shareA[k]
            val t = shareB[k]
            val u = 1f - s - t
            val l = cloth.lightness
            val per = l[i] + l[a[k]] * s * s + l[b[k]] * t * t + l[c[k]] * u * u
            val by = min(off * PARTS, MOST) / per * side[k]
            cloth.lay(i, by * l[i])
            cloth.lay(a[k], -by * s * l[a[k]])
            cloth.lay(b[k], -by * t * l[b[k]])
            cloth.lay(c[k], -by * u * l[c[k]])
        }
    }

    private companion object {
        const val PARTS = 0.3f

        /** Rows this near each other are the same bend and not two layers. */
        const val NEXT = 3

        /** The most in one of the small steps, m. */
        const val MOST = 0.0015f
    }
}
