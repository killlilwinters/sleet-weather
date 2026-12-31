package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * How a garment is folded: one crease after the other, always to the back, as in a shop. Each crease turns
 * what is beyond it by up to half a turn around a round edge, so nothing is stretched and no layer ever
 * passes through another, at any moment of it.
 */
internal class Folding(private val creases: List<Crease>, private val loft: Float) {
    /**
     * Along a line at [at] from the middle: [sideways] for one that runs down, towards [sign]. [flap] is how
     * many layers are turned over and [under] how many lie there by then. It is done between the moments
     * [from] and [to], 0 to 1.
     */
    class Crease(val sideways: Boolean, val sign: Float, val at: Float, val flap: Float, val under: Float, val from: Float, val to: Float)

    /** Puts what lies flat in [cloth] into [goal], [t] = 0 flat, 1 folded, with its neck at x, y and its face at z. */
    fun pose(cloth: Cloth, goal: Cloth.Goal, t: Float, atX: Float, atY: Float, atZ: Float) {
        for (i in 0 until cloth.count) {
            var x = cloth.flatX[i]
            var y = cloth.flatY[i]
            var z = cloth.flatZ[i].coerceIn(-loft / 2f, loft / 2f) - loft / 2f
            if (cloth.flatZ[i] > loft) z = loft * 0.4f
            for (crease in creases) {
                val turn = PI.toFloat() * ramp(crease.from, crease.to, t)
                if (turn <= 0f) continue
                val d = crease.sign * (if (crease.sideways) x else y) - crease.at
                if (d <= 0f) continue
                val flap = crease.flap * loft
                val radius = flap + z
                val mid = flap / 2f + EDGE
                val angle = minOf(d / mid, turn)
                val rest = d - angle * mid
                val out = (radius + EDGE) * sin(angle) + rest * cos(angle)
                val up = -flap - EDGE + (radius + EDGE) * cos(angle) - rest * sin(angle)
                val at = crease.sign * (crease.at + out)
                if (crease.sideways) x = at else y = at
                z = up - (crease.under - crease.flap) * loft * ramp(0f, PI.toFloat(), angle)
            }
            goal.x[i] = atX + x
            goal.y[i] = atY + y
            goal.z[i] = atZ + z
        }
    }

    companion object {
        private const val EDGE = 0.002f

        /** A top: both sides with the sleeves, then the lower part, once or twice. */
        fun top(cut: TopCut, half: Float, high: Float): Folding {
            val loft = when (cut.fabric) {
                Fabric.JERSEY, Fabric.INTERLOCK -> 0.0045f
                Fabric.KNIT, Fabric.FLEECE -> 0.009f
                Fabric.DOWN, Fabric.EXPEDITION -> 0.014f
                else -> 0.0065f
            }
            val creases = arrayListOf(
                Crease(true, 1f, half, 1f, 1f, 0.05f, 0.42f),
                Crease(true, -1f, half, 1.6f, 2f, 0.10f, 0.47f)
            )
            // A long sleeve that comes out again on the right is turned back once more
            if (cut.sleeve > half * 2f) creases += Crease(true, 1f, half, 2.6f, 3.4f, 0.22f, 0.50f)
            var layers = 3.6f
            if (cut.length > 5f * high) {
                // Long and thick: once more, or its end would look out above the collar
                creases += Crease(false, 1f, (if (cut.length > 6.2f * high) 4f else 3f) * high, layers, layers, 0.50f, 0.68f)
                creases += Crease(false, 1f, 2f * high, layers, layers + 1f, 0.66f, 0.84f)
                creases += Crease(false, 1f, high, layers, layers + 2f, 0.82f, 1f)
            } else if (cut.length > 2f * high) {
                creases += Crease(false, 1f, 2f * high, layers, layers, 0.50f, 0.76f)
                creases += Crease(false, 1f, high, layers, layers + 1f, 0.74f, 1f)
            } else creases += Crease(false, 1f, high, layers, layers, 0.50f, 1f)
            layers *= 2f
            return Folding(creases, loft)
        }

        /** Pants: one leg on the other, then in three. */
        fun pants(cut: PantsCut, high: Float): Folding = Folding(
            if (cut.length > 0.6f) listOf(
                Crease(true, -1f, 0f, 1f, 1f, 0.05f, 0.48f),
                Crease(false, 1f, 2f * high, 2f, 2f, 0.48f, 0.76f),
                Crease(false, 1f, high, 2f, 4f, 0.74f, 1f)
            ) else listOf(Crease(true, -1f, 0f, 1f, 1f, 0.05f, 0.48f), Crease(false, 1f, high, 2f, 2f, 0.48f, 1f)),
            0.005f
        )
    }
}
