package com.sleetweather.core.shaders.windtree

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** The leaves of a tree as they hang in still air, and how many of them are before each other from wherever one looks. */
internal class CrownLayers(private val tree: LivingTree) {
    private val twigs = tree.twigs

    /** The leaves that hang today, and for each leaf of the tree its place and its area, m and m². */
    val hung: IntArray
    val x = FloatArray(twigs.leaves)
    val y = FloatArray(twigs.leaves)
    val z = FloatArray(twigs.leaves)
    val area = FloatArray(twigs.leaves)

    init {
        val wood = tree.wood
        val foliage = tree.foliage
        val falls = tree.days.falls
        for (t in 0 until twigs.count) {
            val on = wood.twigOn[t]
            val d = wood.twigAlong[t] * wood.length[on]
            for (i in t * twigs.each until (t + 1) * twigs.each) {
                val l = twigs.at[i] * wood.twigLength[t]
                x[i] = wood.x[on] + wood.dirX[on] * d + wood.twigX[t] * l + twigs.besideX[i]
                y[i] = wood.y[on] + wood.dirY[on] * d + wood.twigY[t] * l + twigs.besideY[i]
                z[i] = wood.z[on] + wood.dirZ[on] * d + wood.twigZ[t] * l + twigs.besideZ[i]
                val long = twigs.long[i] * foliage.long(falls[i] < foliage.stays)
                area[i] = KITE * long * long
            }
        }
        var many = 0
        for (fall in falls) if (fall < foliage.leaves) many++
        hung = IntArray(many)
        many = 0
        for (i in falls.indices) if (falls[i] < foliage.leaves) hung[many++] = i
    }

    /**
     * The leaves that nobody ever sees: so many are between them and the viewer that hardly a gust shows one, and then there is
     * another right behind it. They are there for the wind and for the shade they make, and need not be drawn.
     */
    fun hidden(): BooleanArray {
        val layers = FloatArray(twigs.leaves)
        before(0f, 0f, 1f, EYE_REACH_M, layers)
        return BooleanArray(twigs.leaves) { layers[it] > HIDES }
    }

    /**
     * For each leaf, how many layers of others are before it as they are seen from a direction, into [layers]: of its own clump, and fewer of those
     * further away, since clumps have gaps between them. So what the sun sees first is in full light and right behind it
     * is shade, as no coarse box of air could tell.
     */
    fun before(toX: Float, toY: Float, toZ: Float, reach: Float, layers: FloatArray) {
        // Two directions across it
        val flat = 1f / sqrt(toX * toX + toZ * toZ)
        val ax = toZ * flat
        val az = -toX * flat
        val bx = toY * az
        val by = toZ * ax - toX * az
        val bz = -toY * ax
        // Columns of thin slices along the look, each leaf shared out among the four around it, and in each slice what it and all before it have
        val n = ceil(2f * HALF_M / reach).toInt() + 2
        val deep = ceil(2f * HALF_M / SLICE_M).toInt() + 2
        val slices = FloatArray(n * n * deep)
        val perArea = 1f / (reach * reach)
        for (isAsking in listOf(false, true)) {
            for (i in hung) {
                val a = ((x[i] * ax + z[i] * az + HALF_M) / reach).coerceIn(0f, n - 1.001f)
                val b = ((x[i] * bx + (y[i] - MIDDLE_M) * by + z[i] * bz + HALF_M) / reach).coerceIn(0f, n - 1.001f)
                val d = ((x[i] * toX + (y[i] - MIDDLE_M) * toY + z[i] * toZ + HALF_M) / SLICE_M).coerceIn(0f, deep - 1.001f)
                val column = a.toInt()
                val row = b.toInt()
                val fa = a - column
                val fb = b - row
                val from = d + TOUCHES_M / SLICE_M
                val until = d + CLUMP_M / SLICE_M
                val own = area[i] * perArea
                var sum = 0f
                for (q in 0..3) {
                    val share = (if (q and 1 == 0) 1f - fa else fa) * (if (q and 2 == 0) 1f - fb else fb)
                    val at = ((row + (q shr 1)) * n + column + (q and 1)) * deep
                    if (!isAsking) slices[at + d.toInt()] += share * own else {
                        val others = beyond(slices, at, until, deep)
                        // Without the leaf itself, as far as its slice lies before it
                        val clump = beyond(slices, at, from, deep) - others - share * own * (d.toInt() + 1 - from).coerceAtLeast(0f)
                        sum += share * (clump * OWN_CLUMP + others * OTHERS)
                    }
                }
                if (isAsking) layers[i] = max(0f, sum)
            }
            if (!isAsking) for (at in 0 until n * n) for (k in deep - 2 downTo 0) slices[at * deep + k] += slices[at * deep + k + 1]
        }
    }

    /** What a column has from a depth on towards the viewer. */
    private fun beyond(slices: FloatArray, at: Int, from: Float, deep: Int): Float {
        val k = from.toInt()
        if (k >= deep - 1) return 0f
        return slices[at + k] + (slices[at + k + 1] - slices[at + k]) * (from - k)
    }

    companion object {
        /** So far reaches a clump, m. What is in it counts for more than the same leaves further away, between which are gaps. */
        const val CLUMP_M = 1.6f
        const val OWN_CLUMP = 1.6f
        const val OTHERS = 0.5f

        /** The area of a leaf that is 1 m long. */
        private const val KITE = 0.31f
        private const val TOUCHES_M = 0.03f
        private const val SLICE_M = 0.15f

        /** How near to the line of a look a leaf has to be to hide what is there, m, and how many layers hide all. */
        private const val EYE_REACH_M = 0.22f
        private const val HIDES = 8f
        private const val HALF_M = 9.5f
        private const val MIDDLE_M = 9f
    }
}
