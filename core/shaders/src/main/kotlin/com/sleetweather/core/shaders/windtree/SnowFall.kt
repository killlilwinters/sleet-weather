package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.exp
import kotlin.math.max

/** An hour of a stored forecast, for the snow it leaves on a tree. [mm] is all that fell, as water. */
class SnowHour(val mm: Float, val isSnow: Boolean, val airC: Float, val windMs: Float, val gustMs: Float? = null)

/**
 * The snow of a place: what falls now, in [mmPerHour] of water, the air's temperature, and what of the last
 * hours still lies, [onTree] as a share of all it can hold and [onGround] in m. Without hours nothing lies.
 */
class SnowFall(val mmPerHour: Float = 0f, val airC: Float = -5f, val onTree: Float = 0f, val onGround: Float = 0f) {
    internal val metersPerSecond: Float get() = mmPerHour / fresh(airC) / 3600f

    /** How much better snow holds that is near melting: it freezes to the wood and to itself. By judgment: sources only agree that it does. */
    internal val holds: Float get() = 1f + 1.4f * smoothstep(-3.5f, -0.3f, airC)
    internal val isAny: Boolean get() = mmPerHour > 0f || onTree > 0f || onGround > 0f

    companion object {
        val NONE = SnowFall()

        /** How high it lies on a level branch at most, m, before it slides off by itself. */
        internal const val MOST = 0.10f

        /** Fresh snow, kg/m³ (Hedstrom and Pomeroy 1998), so mm of water over this are meters of snow. */
        fun fresh(airC: Float): Float = 67.9f + 51.3f * exp(minOf(airC, 0f) / 2.59f)

        /** The wind at 10 m from which on it takes loose snow along, m/s: 7.7 for dry and 9.9 for wet snow (Li and Pomeroy 1997). */
        internal fun carriedFrom(airC: Float): Float = 7.7f + 2.2f * smoothstep(-3.5f, 0f, airC)

        /**
         * What lies after [hours], the oldest first, and falls now. The last hour may be the present one, of which
         * [shareOfLast] is over. Snow on a branch goes by itself the faster the more wind there is and the warmer it is
         * (Roesch and others 2001: 2.3% an hour for each m/s, 1.9% for each degree above -3 °C).
         */
        fun after(hours: List<SnowHour>, mmPerHourNow: Float, airC: Float, shareOfLast: Float = 1f): SnowFall {
            var tree = 0f
            var ground = 0f
            hours.forEachIndexed { i, hour ->
                val part = if (i == hours.lastIndex) shareOfLast else 1f
                if (hour.isSnow) {
                    val deep = hour.mm * part / fresh(hour.airC)
                    tree += deep / MOST * (1f - tree)
                    ground += deep
                } else {
                    // Rain takes it along
                    tree *= exp(-1.2f * hour.mm * part)
                    ground = max(0f, ground - 0.004f * hour.mm * part)
                }
                val over = ((hour.gustMs ?: hour.windMs) / carriedFrom(hour.airC)).let { it * it - 1f }.coerceAtLeast(0f)
                tree *= exp(-part * (0.0231f * hour.windMs + 0.0193f * max(0f, hour.airC + 3f) + BLOWN * over))
                // Some 4 mm of water a day for each degree
                ground = max(0f, ground - part * 0.0017f * max(0f, hour.airC))
            }
            return SnowFall(max(mmPerHourNow, 0f), airC, tree.coerceIn(0f, 1f), ground)
        }

        /** How much of it an hour of gusts takes that are strong enough, by judgment. */
        private const val BLOWN = 0.9f
    }
}
