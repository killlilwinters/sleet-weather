package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** An hour of a stored forecast, for the snow it leaves on a tree. [mm] is all that fell, as water. */
class SnowHour(val mm: Float, val isSnow: Boolean, val airC: Float, val windMs: Float, val gustMs: Float? = null)

/**
 * The snow of a place: what falls now, in [mmPerHour] of water, the air's temperature, and what of the last
 * hours still lies, [onTree] as a share of all it can hold and [onGround] in m. Without hours nothing lies. [stood] are
 * the gusts that what lies on the tree has been through, m/s at 10 m, as they would be for dry snow: it is what they
 * have left, so the same gusts take nothing more.
 */
data class SnowFall(val mmPerHour: Float = 0f, val airC: Float = -5f, val onTree: Float = 0f, val onGround: Float = 0f, val stood: Float = 0f) {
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

        /** How much more wind wet snow stands than dry: it begins to drift at 9.9 m/s in place of 7.7 (Li and Pomeroy 1997). */
        internal fun firmer(airC: Float): Float = 1f + 2.2f / 7.7f * smoothstep(-3.5f, 0f, airC)

        /**
         * What lies after [hours], the oldest first, and falls now. The last hour may be the present one, of which
         * [shareOfLast] is over. Gusts take what they take before the viewer's eyes ([SnowHold]), and only stronger ones
         * more. Besides, snow on a branch goes by itself the faster the more wind there is and the warmer it is (Roesch
         * and others 2001: 2.3% an hour for each m/s, 1.9% for each degree above -3 °C). That has the wind of an hour in it
         * already, so only the greater of the two counts.
         */
        fun after(hours: List<SnowHour>, mmPerHourNow: Float, airC: Float, shareOfLast: Float = 1f): SnowFall {
            var tree = 0f
            var stood = 0f
            var ground = 0f
            hours.forEachIndexed { i, hour ->
                val part = if (i == hours.lastIndex) shareOfLast else 1f
                if (hour.isSnow) {
                    val deep = hour.mm * part / fresh(hour.airC)
                    val before = tree
                    tree += (1f - tree) * (deep / MOST).coerceAtMost(1f)
                    // New snow is loose and has not stood anything
                    if (tree > 0f) stood *= before / tree
                    ground += deep
                } else {
                    // Rain takes it along
                    tree *= exp(-1.2f * hour.mm * part)
                    ground = max(0f, ground - 0.004f * hour.mm * part)
                }
                val byItself = exp(-part * (0.0231f * hour.windMs + 0.0193f * max(0f, hour.airC + 3f)))
                val gusts = (hour.gustMs ?: hour.windMs) / firmer(hour.airC)
                var byGusts = 1f
                if (gusts > stood) {
                    byGusts = SnowHold.stays(gusts) / SnowHold.stays(stood)
                    stood = gusts
                }
                tree *= min(byItself, byGusts)
                // Some 4 mm of water a day for each degree
                ground = max(0f, ground - part * 0.0017f * max(0f, hour.airC))
            }
            return SnowFall(max(mmPerHourNow, 0f), airC, tree.coerceIn(0f, 1f), ground, stood)
        }
    }
}
