package com.sleetweather.core.shaders

import com.sleetweather.core.shaders.SkyMath.mix

/**
 * Where the sun or moon stands in a sky that is not that of a page, as shares of the picture.
 *
 * @param light of its own light at this height, 0 to 1.
 * @param elevationDeg its height over the horizon, which is at [horizon].
 */
class DiscSpot(
    val x: Float, val y: Float, val isSun: Boolean, val isSeen: Boolean, val light: Float = 1f,
    val elevationDeg: Float = 90f, val horizon: Float = 1f
) {
    /** The same, as low as a sun is that stands at [sunDeg]: on its way down, or up again. */
    internal fun at(sunDeg: Float): DiscSpot {
        val way = elevationDeg - SkyDisc.HORIZON
        val left = if (way <= 0f) 1f else ((sunDeg - SkyDisc.HORIZON) / way).coerceIn(0f, 1f)
        // One that is high above the picture sets out from its edge, or most of its way would pass unseen
        return DiscSpot(x, if (left >= 1f) y else mix(horizon, y.coerceAtLeast(EDGE), left), isSun, isSeen || left < 1f, light, elevationDeg, horizon)
    }

    companion object {
        /** Just outside of the picture. */
        private const val EDGE = -0.08f

        /**
         * [share] of the way from one place to another. The same sun, or the same moon, goes there. If one gives way
         * to the other, the sun goes down behind the horizon, or comes up from it, and the moon stays where it is:
         * [showsSun] says which of them the sky has just now, and [sunDeg] how high the sun is.
         */
        fun between(from: DiscSpot, to: DiscSpot, share: Float, showsSun: Boolean, sunDeg: Float): DiscSpot = when {
            from.isSun == to.isSun -> when {
                share <= 0f -> from
                share >= 1f -> to
                else -> DiscSpot(
                    mix(from.x, to.x, share), mix(from.y, to.y, share), to.isSun, from.isSeen || to.isSeen,
                    mix(from.light, to.light, share), mix(from.elevationDeg, to.elevationDeg, share), to.horizon
                )
            }
            else -> (if (from.isSun == showsSun) from else to).let { if (it.isSun) it.at(sunDeg) else it }
        }
    }
}
