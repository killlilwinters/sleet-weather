package com.sparkweather.core.shaders

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Sends waves into a [WaterTank] from its left end, one after the other and no two alike: heights drawn
 * by lot as on a real sea (Rayleigh), in groups, with periods that go with them. Nothing repeats.
 *
 * A wave is a push on the water at that end and nothing more; what becomes of it is up to the water.
 * What comes back from the other end and what a tilt adds is part of the motion too, so the push is
 * less while the tank is already as rough as it should be, see [follow].
 */
class WaterWaves(private val tank: WaterTank, seed: Int = 5) {
    private val random = SeaRandom(seed)

    /** The significant wave height to reach, dp in the tank. */
    var target = 0f

    private var phase = 0f
    private var size = 1f
    private var nextSize = 1f
    private var period = 1f
    private var gain = 1f
    private val zone = tank.width * ZONE
    private val levels = FloatArray(tank.nx)

    /** How high the bed is under each column, in whole cells as the tank counts them. */
    private val floors = FloatArray(tank.nx) { i -> (0 until tank.ny).count { tank.isSolid(tank.at(i, it)) } * tank.h }

    /** What the significant height is now, over the last seconds. */
    var measured = 0f
        private set

    fun drive(dt: Float) {
        follow(dt)
        if (target <= 0f) return
        phase += dt / period
        if (phase >= 1f) {
            phase -= 1f
            size = nextSize
            // Large ones come in groups: each has something of the one before
            val chance = sqrt(-2f * ln(random.next().coerceIn(0.02f, 0.999f))) / 1.25f
            nextSize = (0.45f * size + 0.55f * chance).coerceIn(0.35f, 1.55f)
            period = periodOf(target) * (0.86f + 0.28f * random.next()) * (0.9f + 0.1f * nextSize)
        }
        val now = size + (nextSize - size) * phase
        val power = target * now * gain * STRENGTH * WaterTank.GRAVITY * sin(2f * PI.toFloat() * phase)
        val perCell = tank.h / zone
        val last = (zone / tank.h).toInt()
        for (i in 1..last) {
            // Pressure on the surface that is highest at the wall: along the bottom it pushes the same
            val across = i * perCell
            val push = power * (0.5f * PI.toFloat() / zone) * sin(PI.toFloat() * across) * dt
            for (j in 0 until tank.ny) tank.u[tank.at(i, j)] += push
        }
    }

    /** Measures how high the waves are, without the slope of a tilted tank, and corrects the push. */
    private fun follow(dt: Float) {
        val nx = tank.nx
        var mean = 0f
        var slope = 0f
        for (i in 0 until nx) {
            var sum = 0f
            for (j in 0 until tank.ny) sum += tank.dense[tank.at(i, j)]
            levels[i] = floors[i] + sum * tank.h
            mean += levels[i]
        }
        mean /= nx
        var spread = 0f
        for (i in 0 until nx) {
            val x = i - (nx - 1) / 2f
            slope += x * (levels[i] - mean)
            spread += x * x
        }
        slope /= spread
        var sum = 0f
        for (i in 0 until nx) {
            val off = levels[i] - mean - slope * (i - (nx - 1) / 2f)
            sum += off * off
        }
        variance += (sum / nx - variance) * (1f - exp(-dt / LOOKS_BACK_S))
        measured = 4f * sqrt(variance)
        val wrong = ln(max(target, 0.5f) / max(measured, 0.3f)).coerceIn(-1.5f, 1.5f)
        // Water rubs against the glass, and the wilder it is the more
        tank.friction = LEAST_FRICTION + (MOST_FRICTION - LEAST_FRICTION) * ((measured / max(target, 3f) - 0.9f) / 0.9f).coerceIn(0f, 1f)
        gain = (gain * exp(wrong * dt / CORRECTS_S)).coerceIn(LEAST_GAIN, MOST_GAIN)
    }

    private var variance = 0f

    companion object {
        private const val ZONE = 0.2f
        private const val STRENGTH = 0.30f
        private const val LOOKS_BACK_S = 1.6f
        private const val CORRECTS_S = 1.8f
        private const val LEAST_FRICTION = 0.12f
        private const val MOST_FRICTION = 1.1f
        private const val LEAST_GAIN = 0.05f
        private const val MOST_GAIN = 2.5f

        /** dp of a wave of [meters]: always more for more, and never more than the tank can hold. */
        fun heightOf(meters: Float): Float = 54f * (1f - exp(-meters.coerceAtLeast(0f) / 3.4f))

        /** Length of the waves, dp. The forecast has none; higher waves are longer. */
        fun lengthOf(height: Float): Float = min(110f + 7.4f * height, 380f)

        /** Seconds, from the speed that water as deep as the tank's gives such a length. */
        fun periodOf(height: Float, depth: Float = 78f): Float {
            val k = 2f * PI.toFloat() / lengthOf(height)
            return 2f * PI.toFloat() / sqrt(WaterTank.GRAVITY * k * tanh(k * depth))
        }
    }
}
