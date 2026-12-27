package com.sleetweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Sends waves into a [WaterTank] from its right end, as a sea far out does: several trains at once whose
 * periods share no simple ratio, and each of them swells and fades by lot. So they add up to groups and
 * lulls, no two waves are alike and nothing repeats.
 *
 * A train is a pressure on the water near that end which runs along with the wave it makes, and nothing
 * more; what becomes of it is up to the water. All of them run to the left, over the rising sand, where
 * they grow steep and break. The shore takes nearly all of their strength, so little comes back, and the
 * tank does not begin to rock. That also asks for waves that are not longer than the tank.
 *
 * What does come back and what a tilt adds is part of the motion too, so the pressure is less while the
 * tank is already as rough as it should be, see [follow].
 */
class WaterWaves(private val tank: WaterTank, seed: Int = 5) {
    private val random = SeaRandom(seed)

    /** The significant wave height to reach, dp in the tank. */
    var target = 0f

    /** Each train is the sum of two waves a quarter of a length apart, whose sizes wander: so it also shifts by lot. */
    private val phases = FloatArray(TRAINS) { random.next() * TURN }
    private val sizes = FloatArray(TRAINS) { lot() * SHARES[it] }
    private val others = FloatArray(TRAINS) { lot() * SHARES[it] }

    /** Radians in a second and in a dp. */
    private val speeds = FloatArray(TRAINS)
    private val numbers = FloatArray(TRAINS)

    // What those were worked out for
    private var forLength = 0f
    private var forDepth = 0f

    /** What pushes at the water between two columns, dp/s². */
    private val pushes = FloatArray(tank.nx)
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
        tune()
        val keeps = exp(-dt / LASTS_S)
        val fresh = sqrt(1f - keeps * keeps)
        val power = target * gain * STRENGTH * WaterTank.GRAVITY
        var last = 0
        pushes.fill(0f)
        for (n in 0 until TRAINS) {
            sizes[n] = sizes[n] * keeps + lot() * SHARES[n] * fresh
            others[n] = others[n] * keeps + lot() * SHARES[n] * fresh
            phases[n] = (phases[n] + speeds[n] * dt) % TURN
            last = max(last, press(n, power))
        }
        for (i in 1..last) {
            // Along the bottom it is the same as at the surface
            val push = pushes[i] * dt
            for (j in tank.topRow until tank.ny) tank.u[tank.at(tank.columns - i, j)] += push
        }
    }

    /**
     * Adds what the pressure of a train does to each side between two columns, counted from the right wall,
     * and gives the last one. The pressure is a wave under a window that is widest open at the wall, and the
     * push is how much it changes from place to place.
     */
    private fun press(n: Int, power: Float): Int {
        val k = numbers[n]
        val zone = min(ZONE_LENGTHS * TURN / k, tank.width * MOST_ZONE)
        val last = min((zone / tank.h).toInt(), tank.columns - 1)
        val w = PI.toFloat() / zone
        val a = sizes[n]
        val b = others[n]
        // From one column to the next both turn by the same angle
        val waveCos = cos(k * tank.h)
        val waveSin = sin(k * tank.h)
        val openCos = cos(w * tank.h)
        val openSin = sin(w * tank.h)
        // The wall can stand anywhere in the last column
        val from = tank.width - tank.columns * tank.h
        var c = cos(k * from - phases[n])
        var s = sin(k * from - phases[n])
        var oc = cos(w * from)
        var os = sin(w * from)
        for (i in 1..last) {
            val c1 = c * waveCos - s * waveSin
            s = s * waveCos + c * waveSin
            c = c1
            val o1 = oc * openCos - os * openSin
            os = os * openCos + oc * openSin
            oc = o1
            pushes[i] += power * ((a * c + b * s) * -0.5f * w * os + (b * c - a * s) * k * (0.5f + 0.5f * oc))
        }
        return last
    }

    /** How fast the trains go and how long they are, for the present sea and tank. */
    private fun tune() {
        val depth = max(tank.groundAt(tank.width - tank.h) - tank.top - tank.height * WaveTank.LEVEL, 4f * tank.h)
        val length = min(lengthOf(target), tank.width * LONGEST)
        if (abs(length - forLength) < 1f && abs(depth - forDepth) < 1f) return
        forLength = length
        forDepth = depth
        val peak = speedOf(TURN / length, depth)
        for (n in 0 until TRAINS) {
            speeds[n] = peak * RATES[n]
            numbers[n] = numberOf(speeds[n], depth)
        }
    }

    /** By lot around 0, most of it within 1 and as good as never beyond 3. */
    private fun lot(): Float = (random.next() + random.next() + random.next() + random.next() - 2f) * 1.732f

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
        private const val TURN = 2f * PI.toFloat()

        /**
         * The trains by their periods and heights, as the spectrum of a swell has them: most of it close to one
         * period, less of what is longer and shorter. No two of them stay in step.
         */
        private val RATES = floatArrayOf(0.79f, 0.90f, 1f, 1.13f, 1.31f, 1.62f)
        private val SHARES = floatArrayOf(0.4f, 0.85f, 1f, 0.65f, 0.35f, 0.16f)
        private val TRAINS = RATES.size

        /** Seconds until a train has forgotten how large it was. */
        private const val LASTS_S = 2.5f

        /** How far from the wall a train is pressed, in its own lengths, and of the tank at the most. */
        private const val ZONE_LENGTHS = 0.7f
        private const val MOST_ZONE = 0.6f
        private const val STRENGTH = 0.2f

        /** The longest waves there are in a tank, of its width. A longer one could only make it rock. */
        private const val LONGEST = 0.95f
        private const val LOOKS_BACK_S = 2.2f
        private const val FORGETS_S = 0.6f
        private const val NOISE_DP = 0.8f
        private const val RAISES_S = 1.4f
        private const val LOWERS_S = 2.8f

        /** So much higher than it should be the sea is only after a swerve or the like. */
        private const val STORM = 1.7f
        private const val STORM_GAIN = 0.8f
        private const val LEAST_FRICTION = 0.12f
        private const val MOST_FRICTION = 1.1f
        private const val LEAST_GAIN = 0.3f
        private const val MOST_GAIN = 2.5f

        /** dp of a wave of [meters]: always more for more, and never more than the tank can hold. */
        fun heightOf(meters: Float): Float = 44f * (1f - exp(-meters.coerceAtLeast(0f) / 3f))

        /** Length of the waves, dp. The forecast has none; higher waves are longer. */
        fun lengthOf(height: Float): Float = 130f + 4.2f * height

        /** Radians a second of a wave of [number] radians a dp, over water as deep as [depth]. */
        internal fun speedOf(number: Float, depth: Float): Float = sqrt(WaterTank.GRAVITY * number * tanh(number * depth))

        /** The other way round, for which there is no formula (Newton). */
        internal fun numberOf(speed: Float, depth: Float): Float {
            var k = speed * speed / WaterTank.GRAVITY
            repeat(8) {
                val t = tanh(k * depth)
                val slope = WaterTank.GRAVITY * (t + k * depth * (1f - t * t))
                k = max(1e-4f, k - (WaterTank.GRAVITY * k * t - speed * speed) / slope)
            }
            return k
        }
    }
}
