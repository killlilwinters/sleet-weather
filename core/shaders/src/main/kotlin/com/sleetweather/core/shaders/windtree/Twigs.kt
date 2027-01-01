package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The ends of the branches: each twig is a light rod on a spring that the air bends and slows down, and
 * carries [each] leaves. They follow the [limbs] and give their drag to them, but are too light to
 * swing them. The leaves have no forces of their own: how they stand follows from the air at their twig.
 */
internal class Twigs(private val wood: Wood, private val limbs: Limbs, seed: Int, private val crown: Crown = Crown.FULL) {
    val count = wood.twigs

    /** Leaves on a twig. */
    val each = crown.each
    private val random = FastRandom(seed * 31337 + 11)

    /** Where each twig begins, where it points and how fast that turns. */
    val x = FloatArray(count)
    val y = FloatArray(count)
    val z = FloatArray(count)
    val dirX = wood.twigX.copyOf(count)
    val dirY = wood.twigY.copyOf(count)
    val dirZ = wood.twigZ.copyOf(count)
    private val velX = FloatArray(count)
    private val velY = FloatArray(count)
    private val velZ = FloatArray(count)

    /** How its leaves stand in the air it has: how far they trail, m, and how much of its width is left as it closes. */
    val trailsX = FloatArray(count)
    val trailsY = FloatArray(count)
    val trailsZ = FloatArray(count)
    val closes = FloatArray(count) { 1f }

    /** Where each was an instant ago, and where it pointed: what it has passed since then is what a picture shows. */
    val past = Past(arrayOf(x, y, z, dirX, dirY, dirZ, trailsX, trailsY, closes))

    /** The air at it, as it meets a twig that moves. */
    val airX = FloatArray(count)
    val airY = FloatArray(count)
    val airZ = FloatArray(count)
    val air = FloatArray(count)
    private val windX = FloatArray(count)
    private val windY = FloatArray(count)
    private val windZ = FloatArray(count)
    private val sway = FloatArray(count) { 2f * PI.toFloat() * random.range(1.3f, 2.6f) / wood.twigLength[it].coerceIn(0.7f, 1.3f) }
    val cover = FloatArray(count)
    private val out = DoubleArray(3)

    // For each leaf: where along the twig, how far beside it, how large, and how it is hung
    val leaves = count * each
    val at = FloatArray(leaves)
    val besideX = FloatArray(leaves)
    val besideY = FloatArray(leaves)
    val besideZ = FloatArray(leaves)
    val long = FloatArray(leaves)
    val lookX = FloatArray(leaves)
    val lookY = FloatArray(leaves)
    val lookZ = FloatArray(leaves)

    /** 0..1: a leaf with a low number is hung so that it begins to shiver, and to turn over, in the least wind. */
    val steady = FloatArray(leaves)
    val phase = FloatArray(leaves)
    val pace = FloatArray(leaves)

    /** For how long the leaves of each twig have shivered by now, and how long any leaf has turned in a calm: in seconds of their own [pace]. */
    private val shivered = DoubleArray(count)
    private var breathed = 0.0

    /** The number by which a leaf draws its lots. Those of the first crown keep theirs, whatever comes to them. */
    val lot = IntArray(leaves) { i ->
        val n = i % each
        if (n < Crown.FIRST_LEAVES) i / each * Crown.FIRST_LEAVES + n else count * Crown.FIRST_LEAVES + i / each * (each - Crown.FIRST_LEAVES) + n - Crown.FIRST_LEAVES
    }

    init {
        // First those of the first crown, twig by twig, and then those that fill it
        for (t in 0 until count) for (n in 0 until min(each, Crown.FIRST_LEAVES)) hang(t * each + n, n, Crown.FIRST_LEAVES, random, 1f)
        val more = FastRandom(seed * 7717 + 5)
        for (t in 0 until count) for (n in Crown.FIRST_LEAVES until each) hang(t * each + n, n - Crown.FIRST_LEAVES, each - Crown.FIRST_LEAVES, more, if (n and 1 == 0) INSIDE else 1f)
        follow()
    }

    /** Hangs leaf [i], the [n]th [of] so many along its twig, as far out as [out]. */
    private fun hang(i: Int, n: Int, of: Int, random: FastRandom, out: Float) {
        val along = (n + random.next()) / of
        at[i] = 0.12f + 0.95f * along
        val a = random.range(0f, 2f * PI.toFloat())
        // Widest past the middle, so that a twig ends in a tuft
        val r = out * SPREAD * sqrt(random.next()) * (0.35f + 0.85f * smoothstep(0f, 0.6f, along)) * (1f - 0.35f * smoothstep(0.75f, 1f, along))
        val c = random.range(-1f, 1f)
        val s = sqrt(1f - c * c)
        besideX[i] = r * s * cos(a)
        besideY[i] = r * c * 0.8f
        besideZ[i] = r * s * sin(a)
        long[i] = random.range(0.32f, 0.50f) * crown.long
        val b = random.range(0f, 2f * PI.toFloat())
        val w = random.range(0.2f, 0.9f)
        lookX[i] = cos(b) * w
        lookY[i] = random.range(-0.55f, 0.6f)
        lookZ[i] = sin(b) * w
        steady[i] = random.next()
        phase[i] = random.next()
        pace[i] = random.range(1.6f, 4f)
    }

    private fun follow() {
        for (t in 0 until count) {
            val i = wood.twigOn[t]
            val d = wood.twigAlong[t] * wood.length[i].toDouble()
            x[t] = (limbs.x[i] + limbs.dirX[i] * d).toFloat()
            y[t] = (limbs.y[i] + limbs.dirY[i] * d).toFloat()
            z[t] = (limbs.z[i] + limbs.dirZ[i] * d).toFloat()
        }
    }

    /** How much of the crown lies to the windward of each twig, for a wind that goes to [toX], [toZ]. */
    fun shelter(toX: Float, toZ: Float) {
        for (t in 0 until count) {
            val down = x[t] * toX + z[t] * toZ
            cover[t] = smoothstep(-6f, 6f, down) * (1f - smoothstep(0.55f, 1f, y[t] / Wood.HEIGHT))
        }
    }

    /** Looks up the air at every twig. It changes slowly, so once for each picture is enough. */
    fun feel(wind: TreeWind, throws: Throws) {
        for (t in 0 until count) {
            wind.at(x[t], y[t], z[t], cover[t])
            throws.onTwig(t, wind)
            windX[t] = throws.x
            windY[t] = throws.y
            windZ[t] = throws.z
        }
    }

    fun step(h: Float) {
        past.keep()
        follow()
        for (t in 0 until count) {
            val i = wood.twigOn[t]
            limbs.turned(i, wood.twigX[t].toDouble(), wood.twigY[t].toDouble(), wood.twigZ[t].toDouble(), out)
            val d = wood.twigAlong[t] * wood.length[i].toDouble()
            val vx = (limbs.velX[i] + (limbs.turnY[i] * limbs.dirZ[i] - limbs.turnZ[i] * limbs.dirY[i]) * d).toFloat()
            val vy = (limbs.velY[i] + (limbs.turnZ[i] * limbs.dirX[i] - limbs.turnX[i] * limbs.dirZ[i]) * d).toFloat()
            val vz = (limbs.velZ[i] + (limbs.turnX[i] * limbs.dirY[i] - limbs.turnY[i] * limbs.dirX[i]) * d).toFloat()
            val l = wood.twigLength[t]
            var ux = dirX[t]
            var uy = dirY[t]
            var uz = dirZ[t]
            val ax = windX[t] - vx - velX[t] * l * 0.6f
            val ay = windY[t] - vy - velY[t] * l * 0.6f
            val az = windZ[t] - vz - velZ[t] * l * 0.6f
            val speed = sqrt(ax * ax + ay * ay + az * az)
            airX[t] = ax
            airY[t] = ay
            airZ[t] = az
            air[t] = speed
            // Leaves turn into the wind, a twig closes and trails
            val hard = min(speed / TURNED_AT, 1f)
            val trail = if (speed < 1e-3f) 0f else TRAILS_M * hard * hard / speed
            trailsX[t] = ax * trail
            trailsY[t] = ay * trail
            trailsZ[t] = az * trail
            closes[t] = 1f / (1f + 0.45f * hard)
            // Only what comes across it bends it, so it lies down in the wind and never goes past it
            val along = ax * ux + ay * uy + az * uz
            val w2 = sway[t] * sway[t]
            val push = if (speed < 1e-3f) 0f else w2 * bends(speed) / speed
            // Damped by itself; the air does the rest, as it is felt from the moving twig
            val slow = 2f * OWN_DAMPING * sway[t]
            val gx = w2 * (out[0].toFloat() - ux) + push * (ax - along * ux) - slow * velX[t]
            val gy = w2 * (out[1].toFloat() - uy) + push * (ay - along * uy) - slow * velY[t]
            val gz = w2 * (out[2].toFloat() - uz) + push * (az - along * uz) - slow * velZ[t]
            velX[t] += gx * h
            velY[t] += gy * h
            velZ[t] += gz * h
            // It turns and is not stretched
            val out0 = velX[t] * ux + velY[t] * uy + velZ[t] * uz
            velX[t] -= out0 * ux
            velY[t] -= out0 * uy
            velZ[t] -= out0 * uz
            ux += velX[t] * h
            uy += velY[t] * h
            uz += velZ[t] * h
            val one = 1f / sqrt(ux * ux + uy * uy + uz * uz)
            dirX[t] = ux * one
            dirY[t] = uy * one
            dirZ[t] = uz * one
        }
    }

    /** Lets the leaves shiver for [seconds], which has no effect on anything else. */
    fun shiver(seconds: Float, breathes: Boolean) {
        var calm = false
        for (t in 0 until count) {
            val speed = air[t]
            if (speed < STILL) calm = true else shivered[t] += (seconds * (0.55f + 0.45f * min(speed / 6f, 1.6f))).toDouble()
        }
        // The air of a calm still rises and sinks a little: a leaf here and there turns, slowly
        if (breathes && calm) breathed += seconds * 0.07
    }

    /** Where leaf [i] of twig [t] is in its shiver, 0 to 1. */
    fun phase(t: Int, i: Int): Float {
        val p = phase[i] + pace[i] * if (air[t] < STILL && steady[i] < BREATHES) shivered[t] + breathed else shivered[t]
        return (p - p.toLong()).toFloat()
    }

    /** The same for whoever works the phase out by itself, in seconds of a leaf's own pace. */
    fun shivered(t: Int): Float = shivered[t].toFloat()

    fun breathed(): Float = breathed.toFloat()

    fun fastest(): Float {
        var most = 0f
        for (t in 0 until count) most = max(most, velX[t] * velX[t] + velY[t] * velY[t] + velZ[t] * velZ[t])
        return sqrt(most)
    }

    companion object {
        private const val SPREAD = 0.68f

        /** Every other leaf that fills a crown hangs further in, where it is seen between the others and not at the outline. */
        private const val INSIDE = 0.6f

        /** From this speed of the air on its leaves have turned into it as far as they do, m/s, and trail by so much. */
        const val TURNED_AT = 14f
        private const val TRAILS_M = 0.36f
        private const val OWN_DAMPING = 0.09f

        /** Which leaves turn in a calm. */
        const val BREATHES = 0.10f

        /** Below this no leaf moves, m/s (Tadrist et al. 2018: leaves begin to flutter at about 1.3). */
        const val STILL = 0.5f

        /**
         * How far a twig is bent, as the tangent: some 4 degrees at 3 m/s, 17 at 8, 36 at 14 and 60 at 25. The
         * drag of leaves that turn into the wind grows by about the 1.6th power of its speed.
         */
        fun bends(speed: Float): Float = if (speed <= FOLDS) (speed / 17f).pow(1.6f) else BENT_THERE * (speed / FOLDS).pow(0.8f)

        /** As for the [Limbs]. */
        private const val FOLDS = Limbs.FOLDS.toFloat()
        private val BENT_THERE = (FOLDS / 17f).pow(1.6f)

        /** 0..1 and back, for a leaf that shivers: it snaps over and does not swing like a clock. */
        fun flap(phase: Float): Float {
            val t = abs(2f * phase - 1f)
            return t * t * (3f - 2f * t)
        }
    }
}
