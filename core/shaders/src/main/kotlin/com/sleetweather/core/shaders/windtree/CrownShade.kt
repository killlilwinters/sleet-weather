package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * How much light gets to each place in the crown of a tree, as it stands in still air: from the sun or moon through
 * whatever leaves are in between (Beer and Lambert: each layer takes its share of what is left), and from the sky
 * around it. It is worked out once for a tree and a height of the sun. Every leaf keeps its light as the wind
 * moves it, with its clump and the shade of it, so nothing in the crown flickers.
 */
internal class CrownShade(tree: LivingTree, private val layers: CrownLayers) {

    /** 0..1 for each leaf: how much of the sun it gets, and how much of the sky it sees. */
    val sun = FloatArray(tree.twigs.leaves)
    val sky = FloatArray(tree.twigs.leaves)

    private val leafArea = FloatArray(WIDE * HIGH * WIDE)

    private var toX = 0f
    private var toY = 0f
    private var toZ = 0f

    /** Another number each time the sun has moved: then whatever asked this for light asks again. */
    var edition = 0
        private set

    init {
        for (i in layers.hung) hang(layers.x[i], layers.y[i], layers.z[i], layers.area[i] * PER * PER * PER)
        seeSky()
    }

    /** Lets the sun stand in this direction, which has a length of 1. */
    fun light(toX: Float, toY: Float, toZ: Float) {
        if (toX == this.toX && toY == this.toY && toZ == this.toZ) return
        this.toX = toX
        this.toY = toY
        this.toZ = toZ
        edition++
        layers.before(toX, toY, toZ, SUN_REACH_M, sun)
        for (i in layers.hung) sun[i] = smoothstep(SUN_NONE, SUN_ALL, exp(-TAKES * sun[i]))
    }

    private fun hang(x: Float, y: Float, z: Float, much: Float) = atCorners(x, y, z) { at, share -> leafArea[at] += much * share }

    /** The eight cells of the box around a place, and the share of each. */
    private inline fun atCorners(x: Float, y: Float, z: Float, use: (at: Int, share: Float) -> Unit) {
        val fx = (x + HALF_M) * PER - 0.5f
        val fy = y * PER - 0.5f
        val fz = (z + HALF_M) * PER - 0.5f
        if (fx < 0f || fy < 0f || fz < 0f || fx >= WIDE - 1 || fy >= HIGH - 1 || fz >= WIDE - 1) return
        val c = fx.toInt()
        val r = fy.toInt()
        val k = fz.toInt()
        val at = (k * HIGH + r) * WIDE + c
        for (q in 0..7) use(
            at + (q and 1) + (q shr 1 and 1) * WIDE + (q shr 2) * HIGH * WIDE,
            (if (q and 1 == 0) 1f - fx + c else fx - c) * (if (q and 2 == 0) 1f - fy + r else fy - r) * (if (q and 4 == 0) 1f - fz + k else fz - k)
        )
    }

    /** Square meters of leaves in a cubic meter there. */
    private fun dense(x: Float, y: Float, z: Float): Float {
        var sum = 0f
        atCorners(x, y, z) { at, share -> sum += leafArea[at] * share }
        return sum
    }

    /** What gets through from a direction, 0 to 1. */
    private fun through(x: Float, y: Float, z: Float, dx: Float, dy: Float, dz: Float, steps: Int): Float {
        var sum = 0f
        for (n in 0 until steps) {
            val d = FROM_M + n * STEP_M
            sum += dense(x + dx * d, y + dy * d, z + dz * d) * if (d < CrownLayers.CLUMP_M) CrownLayers.OWN_CLUMP else CrownLayers.OTHERS
        }
        return exp(-TAKES * STEP_M * sum)
    }

    /** How much of the sun gets to a place in the crown or below it, 0 to 1. */
    fun sunAt(x: Float, y: Float, z: Float): Float = smoothstep(SUN_NONE, SUN_ALL, through(x, y, z, toX, toY, toZ, SUN_STEPS))

    /** How much of the sky is seen from a place, 0 to 1: more counts of what is overhead. */
    fun skyAt(x: Float, y: Float, z: Float): Float {
        var sum = 0f
        for (n in LOOKS.indices step 3) sum += through(x, y, z, LOOKS[n], LOOKS[n + 1], LOOKS[n + 2], SKY_STEPS)
        return smoothstep(SKY_NONE, SKY_ALL, sum / (LOOKS.size / 3))
    }

    /** It changes slowly from place to place, so it is looked for at one in each meter, and every leaf takes the mean of those around it. */
    private fun seeSky() {
        val wide = WIDE / 2 + 2
        val high = HIGH / 2 + 2
        val known = FloatArray(wide * high * wide) { -1f }
        for (i in layers.hung) {
            val fx = (layers.x[i] + HALF_M).coerceIn(0f, wide - 1.001f)
            val fy = layers.y[i].coerceIn(0f, high - 1.001f)
            val fz = (layers.z[i] + HALF_M).coerceIn(0f, wide - 1.001f)
            val c = fx.toInt()
            val r = fy.toInt()
            val k = fz.toInt()
            fun at(c: Int, r: Int, k: Int): Float {
                val n = (k * high + r) * wide + c
                if (known[n] < 0f) known[n] = skyAt(c - HALF_M, r.toFloat(), k - HALF_M)
                return known[n]
            }
            sky[i] = mix(
                mix(mix(at(c, r, k), at(c + 1, r, k), fx - c), mix(at(c, r + 1, k), at(c + 1, r + 1, k), fx - c), fy - r),
                mix(mix(at(c, r, k + 1), at(c + 1, r, k + 1), fx - c), mix(at(c, r + 1, k + 1), at(c + 1, r + 1, k + 1), fx - c), fy - r), fz - k
            )
        }
    }

    private companion object {
        /** A box around the crown in which leaves are counted, by cells of half a meter: what is smaller than a clump is left to the leaves. */
        const val STEP_M = 0.5f
        const val PER = 1f / STEP_M
        const val WIDE = 38
        const val HIGH = 42
        const val HALF_M = WIDE * STEP_M / 2f

        /** Leaves that hang in all directions take half of the light that their area would, and in tufts, behind each other, half of that again. */
        const val TAKES = 0.24f

        /** How far beside it a leaf still dims what is behind it, m: the sun is no point, and leaves are not quite where they were. */
        const val SUN_REACH_M = 0.3f
        const val FROM_M = 0.3f
        const val SUN_STEPS = 34
        const val SKY_STEPS = 26

        /** A picture holds less than the light of a real crown has. What gets less than the first has none here, and what gets more than the second has all of it. */
        const val SUN_NONE = 0.18f
        const val SUN_ALL = 0.58f
        const val SKY_NONE = 0.2f
        const val SKY_ALL = 0.6f

        /** Where it looks for the sky. */
        val LOOKS = floatArrayOf(0f, 1f, 0f, 0.7f, 0.7f, 0f, -0.7f, 0.7f, 0f, 0f, 0.6f, 0.8f, 0f, 0.7f, -0.7f, 0.5f, 0.1f, 0.86f, -0.5f, 0.1f, 0.86f).also {
            for (n in it.indices step 3) {
                val l = 1f / sqrt(it[n] * it[n] + it[n + 1] * it[n + 1] + it[n + 2] * it[n + 2])
                for (q in 0..2) it[n + q] *= l
            }
        }
    }
}
