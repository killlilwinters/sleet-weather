package com.sleetweather.core.shaders.windtree

import kotlin.math.max

/**
 * A tree in the wind of a forecast: the same tree for everybody, grown from a seed, its wood, twigs and leaves
 * moved by [wind]. It is some 18 m high, 40 years old, and stands alone in a meadow. Everything goes by the
 * clock and by meters, so it moves the same at every Pixel Size and frame rate. After the first picture
 * nothing is allocated. For one thread at a time.
 *
 * Its [foliage] is that of a season: a tree in winter is lighter, swings faster and gives the wind less to hold.
 */
class LivingTree(wind: TreeWind, internal val foliage: Foliage = Foliage.SUMMER) {
    internal val wood = Wood()
    internal val limbs = Limbs(wood, foliage.leaves)
    internal val twigs = Twigs(wood, limbs, Wood.SEED)
    internal val meadow = Meadow(Wood.SEED)
    internal val adrift = Adrift(twigs, foliage, Wood.SEED)
    private val cover = FloatArray(limbs.count)

    var wind: TreeWind = wind
        set(value) {
            field = value
            shelter()
        }

    init {
        shelter()
        feel()
    }

    private fun shelter() {
        twigs.shelter(wind.toX, wind.toZ)
        cover.fill(0f)
        val many = IntArray(limbs.count)
        for (t in 0 until twigs.count) {
            cover[wood.twigOn[t]] += twigs.cover[t]
            many[wood.twigOn[t]]++
        }
        for (i in cover.indices) if (many[i] > 0) cover[i] /= many[i]
    }

    private fun feel() {
        val limbs = limbs
        for (i in 0 until limbs.count) {
            val d = limbs.sailAt[i]
            wind.at((limbs.x[i] + limbs.dirX[i] * d).toFloat(), (limbs.y[i] + limbs.dirY[i] * d).toFloat(), (limbs.z[i] + limbs.dirZ[i] * d).toFloat(), cover[i])
            limbs.windX[i] = wind.x.toDouble()
            limbs.windY[i] = wind.y.toDouble()
            limbs.windZ[i] = wind.z.toDouble()
        }
        twigs.feel(wind)
        meadow.feel(wind)
    }

    /** On by [steps] of [Limbs.STEP] s. */
    fun advance(steps: Int) {
        for (n in 0 until steps) {
            wind.advance(Limbs.STEP)
            // Air changes slowly beside wood: every other step is enough
            if (odd) feel()
            odd = !odd
            limbs.step()
            twigs.step(Limbs.STEP.toFloat())
            twigs.shiver(Limbs.STEP.toFloat(), wind.isKnown)
            meadow.step(Limbs.STEP.toFloat())
            adrift.step(wind, Limbs.STEP.toFloat())
        }
    }

    private var odd = true

    fun settle(seconds: Float) = advance((seconds / Limbs.STEP).toInt())

    /** True once nothing moves any more that anybody could see, and nothing will: whoever draws it may sleep then. */
    val isResting: Boolean get() = wind.mean < Twigs.STILL && max(limbs.fastest().toFloat(), twigs.fastest()) < QUIET

    private companion object {
        /** m/s: slower than this nothing gets into the next cell within some seconds, at any Pixel Size. */
        const val QUIET = 0.01f
    }
}
