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
    internal var gain = 1f
        private set
    private val levels = FloatArray(tank.nx)

    /** How high the bed is under each column, in whole cells as the tank counts them. */
    private val floors = FloatArray(tank.nx)
    private var shape = -1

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
            nextSize = clamp(0.4f * size + 0.6f * chance, SMALLEST, LARGEST)
            period = periodOf(target, tank.height * (1f - WaveTank.LEVEL) + 6f) * (0.86f + 0.28f * random.next()) * (0.9f + 0.1f * nextSize)
        }
        val zone = min(ZONE_DP, tank.width * MOST_ZONE)
        val perCell = tank.h / zone
        val last = (zone / tank.h).toInt()
        val now = size + (nextSize - size) * phase
        val swing = sin(2f * PI.toFloat() * phase)
        // It gives way to water that comes back, or it would now and then stop all of the sea
        val against = clamp(-flow(last) * (if (swing < 0f) -1f else 1f) / GIVES_WAY, 0f, 1f)
        val power = target * now * gain * STRENGTH * WaterTank.GRAVITY * swing * (1f - YIELDS * against)
        for (i in 1..last) {
            // Pressure on the surface that is highest at the wall: along the bottom it pushes the same
            val across = i * perCell
            val push = power * (0.5f * PI.toFloat() / zone) * sin(PI.toFloat() * across) * dt
            for (j in tank.topRow until tank.ny) tank.u[tank.at(i, j)] += push
        }
    }

    /** How fast the water runs away from the wall in the first [cells] columns, dp/s. */
    private fun flow(cells: Int): Float {
        var sum = 0f
        var n = 0
        for (j in tank.topRow until tank.ny) for (i in 1..cells) {
            val c = tank.at(i, j)
            if (tank.dense[c] < 0.5f) continue
            sum += tank.u[c]
            n++
        }
        return if (n == 0) 0f else sum / n
    }

    /** Measures how high the waves are, without the slope of a tilted tank, and corrects the push. */
    private fun follow(dt: Float) {
        val nx = tank.columns
        if (shape != tank.shape) {
            shape = tank.shape
            for (i in 0 until nx) floors[i] = (tank.topRow until tank.ny).count { tank.isSolid(tank.at(i, it)) } * tank.h
        }
        var mean = 0f
        var slope = 0f
        for (i in 0 until nx) {
            var sum = 0f
            for (j in tank.topRow until tank.ny) sum += tank.dense[tank.at(i, j)]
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
        // Parcels are not quite evenly spread, which is no wave
        val now = max(0f, sum / nx - NOISE_DP * NOISE_DP)
        // What a swerve or a moving wall has stirred up is no reason to send fewer waves: as soon as it
        // calms down it is forgotten, and until then the push is hardly less
        val isStorm = measured > STORM * max(target, 3f)
        variance += (now - variance) * (1f - exp(-dt / if (isStorm && now < variance) FORGETS_S else LOOKS_BACK_S))
        measured = 4f * sqrt(variance)
        val wrong = clamp(ln(max(target, 0.5f) / max(measured, 0.3f)), -1.5f, 1.5f)
        // Water rubs against the glass, and the wilder it is the more
        tank.friction = LEAST_FRICTION + (MOST_FRICTION - LEAST_FRICTION) * clamp((measured / max(target, 3f) - 0.9f) / 0.9f, 0f, 1f)
        val next = gain * exp(wrong * dt / if (wrong > 0f) RAISES_S else LOWERS_S)
        gain = clamp(next, if (isStorm) max(LEAST_GAIN, min(gain, STORM_GAIN)) else LEAST_GAIN, MOST_GAIN)
    }

    private var variance = 0f

    companion object {
        /** The push reaches so far from the wall, dp, and never further than this share of the tank. */
        private const val ZONE_DP = 70f
        private const val MOST_ZONE = 0.35f
        private const val STRENGTH = 0.30f

        /** Against water that runs as fast as this, dp/s, a push has so much less of its strength. */
        private const val GIVES_WAY = 12f
        private const val YIELDS = 0.75f

        /** Of a wave of usual size: none so small or so many that the sea looks like a calmer one. */
        private const val SMALLEST = 0.6f
        private const val LARGEST = 1.55f
        private const val LOOKS_BACK_S = 1.6f
        private const val FORGETS_S = 0.6f
        private const val NOISE_DP = 0.8f
        private const val RAISES_S = 1.1f
        private const val LOWERS_S = 2.4f

        /** So much higher than it should be the sea is only after a swerve or the like. */
        private const val STORM = 1.7f
        private const val STORM_GAIN = 0.8f
        private const val LEAST_FRICTION = 0.12f
        private const val MOST_FRICTION = 1.1f
        private const val LEAST_GAIN = 0.3f
        private const val MOST_GAIN = 2.5f

        /** dp of a wave of [meters]: always more for more, and never more than the tank can hold. */
        fun heightOf(meters: Float): Float = 54f * (1f - exp(-meters.coerceAtLeast(0f) / 3.4f))

        /** Length of the waves, dp. The forecast has none; higher waves are longer. */
        fun lengthOf(height: Float): Float = min(110f + 7.4f * height, 380f)

        /** Seconds, from the speed that water as deep as the tank's gives such a length. */
        fun periodOf(height: Float, depth: Float): Float {
            val k = 2f * PI.toFloat() / lengthOf(height)
            return 2f * PI.toFloat() / sqrt(WaterTank.GRAVITY * k * tanh(k * depth))
        }
    }
}
