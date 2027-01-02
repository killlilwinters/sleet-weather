package com.sleetweather.core.shaders.wardrobe

import java.util.TreeSet

/**
 * The order in which a cloth holds its threads, two and two that have no point in common. Each thread moves its points on
 * from where the one before has left them, so they cannot be taken at once in the order in which they were sewn. Like this
 * they can, which is a good part of the time that clothes take ([Cloth]).
 *
 * Nothing else changes, not by a bit: of any two that share a point, the one that was first still is.
 */
internal class Pairing private constructor(
    /** The numbers of all threads in their order. */
    val order: IntArray,
    /** So many from the first on are in pairs. The few after them go one by one. */
    val paired: Int
) {
    companion object {
        /** For threads from the points [a] to the points [b]. */
        fun of(a: IntArray, b: IntArray): Pairing {
            val count = a.size
            // Who waits for whom: for both points of each, the next thread that has it too
            val next = IntArray(2 * count) { -1 }
            val waits = IntArray(count)
            val last = IntArray(maxOf(a.maxOrNull() ?: 0, b.maxOrNull() ?: 0) + 1) { -1 }
            for (n in 0 until 2 * count) {
                val k = n shr 1
                val p = if (n and 1 == 0) a[k] else b[k]
                if (last[p] >= 0) {
                    next[last[p]] = k
                    waits[k]++
                }
                last[p] = n
            }
            // Whoever has the longest row behind it goes first, or one such row is left at the end, which has no pairs
            val behind = IntArray(count)
            for (n in 2 * count - 1 downTo 0) if (next[n] >= 0) behind[n shr 1] = maxOf(behind[n shr 1], behind[next[n]] + 1)
            val ready = TreeSet<Int> { k, l -> if (behind[k] != behind[l]) behind[l] - behind[k] else k - l }
            for (k in 0 until count) if (waits[k] == 0) ready += k
            val order = IntArray(count)
            var done = 0
            var paired = 0
            fun take(k: Int) {
                ready.remove(k)
                order[done++] = k
            }
            fun free(k: Int) {
                for (n in 2 * k..2 * k + 1) if (next[n] >= 0 && --waits[next[n]] == 0) ready += next[n]
            }
            while (done < count) {
                val one = ready.first()
                take(one)
                // Whatever is ready has no point in common with anything else that is, as one of the two would wait
                val other = ready.firstOrNull()
                if (other != null && paired == done - 1) {
                    take(other)
                    paired = done
                }
                free(one)
                if (order[done - 1] != one) free(order[done - 1])
            }
            return Pairing(order, paired)
        }
    }
}
