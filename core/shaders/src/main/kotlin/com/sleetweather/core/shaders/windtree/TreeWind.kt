package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The air around the tree, from what the forecast says: [speed] is the mean at a height of 10 m, [gust] the
 * strongest there is within an hour, in m/s, and [fromDeg] where it comes from, clockwise from north. Without
 * a [gust] there are none, only the small eddies that a crown makes by itself; without a direction there is
 * no wind at all, since it would have to be made up.
 *
 * Gusts come by lot. Each is a front that travels with the wind (Taylor's frozen turbulence), so it meets the
 * windward side of the crown first, rises steeply and dies away slowly. Between them the wind is lower
 * than its mean, or that would not be the mean any more. In them and between them drift eddies of three
 * sizes, whose strength goes with the third root of their size (Kolmogorov).
 */
class TreeWind(speed: Float?, gust: Float?, val fromDeg: Float?, seed: Int = 5) {
    internal val mean = if (speed == null || fromDeg == null) 0f else max(speed, 0f)
    private val above = if (gust == null || mean <= 0f) 0f else (gust - mean).coerceAtLeast(0f)

    /** For how hard a wind there has to be room: the mean, or what is left of much stronger gusts between them. */
    internal val hardest = max(mean, (mean + above) * 0.62f)

    /** False where the forecast says nothing of it: then nothing moves, as whatever did would be made up. */
    val isKnown = speed != null && fromDeg != null

    /** Which way it blows, to the east and towards the viewer, who looks north. */
    internal val toX = if (fromDeg == null) 0f else -sin(fromDeg * PI.toFloat() / 180f)
    internal val toZ = if (fromDeg == null) 0f else cos(fromDeg * PI.toFloat() / 180f)

    /** The front of a storm's gust comes as a blow: the larger the step in the wind, the less time it takes. */
    private val steep = 1f - 0.55f * smoothstep(11f, 24f, above)

    private val random = FastRandom(seed * 7919 + 17)
    private val eddies = Eddies(FastRandom(seed * 104729 + 3))

    /** How strong eddies are: of what the forecast's gusts say, and never quite nothing in a crown. */
    private val rough = max(above * EDDY_SHARE, mean * 0.05f)

    // Gusts that are on their way or not over yet: when each meets the trunk, how strong it is and how long it lasts
    private val begins = DoubleArray(GUSTS) { -1e6 }
    private val strength = FloatArray(GUSTS)
    private val rises = FloatArray(GUSTS)
    private val lasts = FloatArray(GUSTS)
    private val fades = FloatArray(GUSTS)
    private val slants = FloatArray(GUSTS)
    private var next = 0
    private var last = 0.0

    var seconds = 0.0
        private set
    private var drifted = 0.0
    private val travels = max(mean + 0.4f * above, 2.5f)

    // What a call of [at] found
    internal var x = 0f
        private set
    internal var y = 0f
        private set
    internal var z = 0f
        private set

    init {
        if (above > 0f) {
            last = -SPREAD_S.toDouble()
            while (last < SPREAD_S) add()
        }
    }

    private fun add() {
        // Never two at the same moment, and never by the clock
        last += 3.2 + 6.5 * random.wait()
        begins[next] = last
        // Few reach what the forecast calls the gusts; every hour has some that do
        val lot = random.next()
        strength[next] = if (lot > 0.62f) random.range(0.76f, 0.90f) else random.range(0.30f, 0.75f)
        rises[next] = random.range(0.7f, 1.5f) * steep
        lasts[next] = random.range(0.8f, 2.6f)
        fades[next] = random.range(1.8f, 4.2f)
        slants[next] = random.range(-0.35f, 0.35f)
        next = (next + 1) % GUSTS
    }

    /**
     * Has a gust meet the trunk in [inSeconds], for pictures and films. A [share] of 1 is about the strongest that
     * comes by lot, and it takes 1.2 for one that reaches what the forecast calls the gusts by itself.
     */
    fun send(inSeconds: Float, share: Float = 1f) {
        for (i in 0 until GUSTS) if (begins[i] > seconds - 2 && begins[i] < seconds + SPREAD_S) begins[i] = -1e6
        begins[next] = seconds + inSeconds
        strength[next] = share
        rises[next] = steep
        lasts[next] = 1.9f
        fades[next] = 2.8f
        slants[next] = 0.15f
        next = (next + 1) % GUSTS
        last = seconds + inSeconds
    }

    internal fun advance(by: Double) {
        seconds += by
        drifted += by * travels
        if (above > 0f) while (last < seconds + SPREAD_S) add()
    }

    /** How hard it blows just now where the tree stands, m/s at 10 m, as the forecast's figures are measured. */
    fun now(): Float {
        at(0f, 10f, 0f)
        return sqrt(x * x + z * z)
    }

    /** The wind at a place, m, into [x], [y] and [z]. [cover] is how much of it the crown to the windward has taken, 0..1. */
    internal fun at(px: Float, py: Float, pz: Float, cover: Float = 0f) {
        if (mean <= 0f) {
            x = 0f
            y = 0f
            z = 0f
            return
        }
        val down = px * toX + pz * toZ
        val side = -px * toZ + pz * toX
        val profile = height(py)
        var along = mean + above * (gustiness(down, side) - MEAN_OF_GUSTS)
        val s = (down - drifted)
        eddies.at(s, py.toDouble(), side.toDouble(), seconds)
        along += rough * eddies.along
        val across = rough * 0.75f * eddies.across
        val up = rough * 0.5f * eddies.up
        val shelter = profile * sheltered(cover)
        along = max(along, mean * 0.12f) * shelter
        x = along * toX - across * shelter * toZ
        y = up * shelter
        z = along * toZ + across * shelter * toX
    }

    /** 0..1: how much of the strongest gust is there. */
    private fun gustiness(down: Float, side: Float): Float {
        if (above <= 0f) return 0f
        var most = 0f
        for (i in 0 until GUSTS) {
            val t = (seconds - begins[i]).toFloat() - (down + side * slants[i]) / travels
            if (t <= 0f || t > 12f) continue
            val on = smoothstep(0f, rises[i], t)
            val off = (t - rises[i] - lasts[i]).coerceAtLeast(0f) / fades[i]
            most = max(most, strength[i] * on / (1f + off * off * (1f + 2f * off)))
        }
        return most
    }

    internal companion object {
        private const val GUSTS = 12
        private const val SPREAD_S = 14.0

        /** What the gusts of [add] are on average, which the time between them has to give back. Measured by TreeWindTest. */
        private const val MEAN_OF_GUSTS = 0.31f
        private const val EDDY_SHARE = 0.22f

        /** Rough ground, m: some trees and hedges. */
        private const val ROUGH_M = 0.25f

        /** The wind near the ground is slowed down by it, by the logarithm of the height (WMO: measured at 10 m). */
        fun height(y: Float): Float = ln((max(y, 0f) + ROUGH_M) / ROUGH_M) / LN_10M

        /** What gets through to a place of which the crown to the windward takes [cover]. */
        fun sheltered(cover: Float): Float = 1f - 0.42f * cover
        private val LN_10M = ln((10f + ROUGH_M) / ROUGH_M)
    }
}

/** Smooth random air in three sizes: values on a grid that drifts with the wind, not waves. About 1 strong together. */
internal class Eddies(random: FastRandom) {
    private val values = FloatArray(SIZE * 3) { (random.next() + random.next() + random.next() - 1.5f) * 2f }
    private val mix = IntArray(SIZE).also { all ->
        for (i in all.indices) all[i] = i
        for (i in all.indices.reversed()) {
            val k = (random.next() * (i + 1)).toInt().coerceAtMost(i)
            val swap = all[i]
            all[i] = all[k]
            all[k] = swap
        }
    }
    var along = 0f
        private set
    var across = 0f
        private set
    var up = 0f
        private set

    fun at(s: Double, height: Double, side: Double, seconds: Double) {
        along = 0f
        across = 0f
        up = 0f
        for (i in 0..2) octave(s / LONG[i], height / WIDE[i] + i * 17.3 + seconds * 0.05, side / WIDE[i] + i * 41.7, WEIGHT[i])
    }

    private fun octave(a: Double, b: Double, c: Double, weight: Float) {
        val a0 = floor(a)
        val b0 = floor(b)
        val c0 = floor(c)
        val u = ease((a - a0).toFloat())
        val v = ease((b - b0).toFloat())
        val w = ease((c - c0).toFloat())
        val ia = a0.toLong().toInt()
        val ib = b0.toInt()
        val ic = c0.toInt()
        // Written out, as nothing else of the tree is asked so often: corner after corner, along [a] first, then [b], then [c]
        val near = mix[ia and MASK] + ib
        val far = mix[(ia + 1) and MASK] + ib
        val share00 = (1f - u) * (1f - v)
        val share10 = u * (1f - v)
        val share01 = (1f - u) * v
        val share11 = u * v
        val at00 = mix[near and MASK] + ic
        val at10 = mix[far and MASK] + ic
        val at01 = mix[(near + 1) and MASK] + ic
        val at11 = mix[(far + 1) and MASK] + ic
        for (k in 0..1) {
            val deep = if (k == 0) 1f - w else w
            add(3 * mix[(at00 + k) and MASK], share00 * deep * weight)
            add(3 * mix[(at10 + k) and MASK], share10 * deep * weight)
            add(3 * mix[(at01 + k) and MASK], share01 * deep * weight)
            add(3 * mix[(at11 + k) and MASK], share11 * deep * weight)
        }
    }

    private fun add(at: Int, share: Float) {
        along += share * values[at]
        across += share * values[at + 1]
        up += share * values[at + 2]
    }

    private fun ease(t: Float) = t * t * t * (t * (t * 6f - 15f) + 10f)

    private companion object {
        const val SIZE = 1024
        const val MASK = SIZE - 1

        /** m: whole crowns, boughs and branches. Drawn out along the wind. */
        val LONG = doubleArrayOf(19.0, 7.0, 2.4)
        val WIDE = doubleArrayOf(9.0, 3.6, 1.3)
        val WEIGHT = floatArrayOf(1.35f, 0.96f, 0.67f)
    }
}
