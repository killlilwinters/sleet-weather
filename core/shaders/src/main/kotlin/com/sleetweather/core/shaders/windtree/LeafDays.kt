package com.sleetweather.core.shaders.windtree

import kotlin.math.sqrt

/**
 * On which day each leaf comes out, turns and falls, as its place among all of them, 0 to 1. So a [Foliage] only
 * says how many have, and the same leaves stay as others go.
 */
internal class LeafDays(wood: Wood, twigs: Twigs) {
    /** The highest fall first, and come out last. */
    val falls: FloatArray

    /** The lowest turn first. */
    val turns: FloatArray

    /** The lowest grow dark first after spring. */
    val greens = FloatArray(twigs.leaves) { (twigs.lot[it] * 6421L % 10009) / 10009f }

    init {
        // They fall from single twigs and not evenly
        falls = places(twigs.leaves) { i -> (twigs.lot[i] * 7919L % 10007) / 10007f * 0.55f + (i / twigs.each * 5881 % 1009) / 1009f * 0.45f }
        // The top and the outside turn first, twig by twig, and what turns first falls first
        turns = places(twigs.leaves) { i ->
            val t = i / twigs.each
            val x = twigs.x[t] / 7.2f
            val y = (twigs.y[t] - 7f) / 9f
            val z = twigs.z[t] / 7.2f
            val open = sqrt(x * x + y.coerceAtLeast(0f) * y.coerceAtLeast(0f) + z * z).coerceAtMost(1.2f)
            (1f - falls[i]) * 0.45f - open * 0.30f + (t * 3571 % 1013) / 1013f * 0.22f + (twigs.lot[i] * 4457L % 10037) / 10037f * 0.18f
        }
    }

    private fun places(count: Int, of: (Int) -> Float): FloatArray {
        val score = FloatArray(count, of)
        val out = FloatArray(count)
        (0 until count).sortedBy { score[it] }.forEachIndexed { place, i -> out[i] = (place + 0.5f) / count }
        return out
    }
}
