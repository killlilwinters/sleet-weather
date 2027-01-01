package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.max

/**
 * A tree in the wind of a forecast: the same tree for everybody, grown from a seed, its wood, twigs and leaves
 * moved by [wind]. It is some 18 m high, 40 years old, and stands alone in a meadow. Everything goes by the
 * clock and by meters, so it moves the same at every Pixel Size and frame rate. After the first picture
 * nothing is allocated. For one thread at a time.
 *
 * Its [foliage] is that of a day: a tree in winter is lighter, swings faster and gives the wind less to hold.
 * On its boughs lies what [snow] has left there. [swing] is how many times as far as wood of its kind it gives in
 * a strong wind, and so how far and how slowly it swings; up to a fresh breeze it is always itself.
 */
class LivingTree(
    wind: TreeWind,
    internal val foliage: Foliage = Foliage.SUMMER,
    val snow: SnowFall = SnowFall.NONE,
    private val swing: Float = 1f,
    internal val crown: Crown = Crown.FULL
) {
    internal val wood = Wood()
    internal val limbs = Limbs(wood, foliage.load)
    internal val twigs = Twigs(wood, limbs, Wood.SEED, crown)
    internal val meadow = Meadow(Wood.SEED)
    internal val adrift = Adrift(twigs, foliage, Wood.SEED)
    internal val days = LeafDays(wood, twigs)
    internal val flurry = Flurry(wood, limbs, Wood.SEED)
    internal val lying = if (snow.isAny) LyingSnow(wood, limbs, snow, flurry) else null
    private val cover = FloatArray(limbs.count)
    private val throws = Throws(wood)

    var wind: TreeWind = wind
        set(value) {
            field = value
            give()
            shelter()
        }

    /** False under Reduce Motion, where snow only goes and is not seen flying. */
    var isFlurrySeen: Boolean by flurry::isSeen

    /** 0..1: how much still lies of all the snow that has lain on it, 1 without any. */
    val snowLeft: Float get() = lying?.let { if (it.gathered > 0) (it.lies() / it.gathered).toFloat() else 1f } ?: 1f

    private fun give() {
        limbs.gives = 1.0 + (swing - 1.0) * smoothstep(8f, 15f, wind.mean)
    }

    init {
        give()
        shelter()
        lying?.lay(cover)
        feel()
        // Before its first step it has always stood like this
        twigs.past.keep()
        limbs.remember()
        meadow.past.keep()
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
            throws.onLimb(i, wind)
            limbs.windX[i] = throws.x.toDouble()
            limbs.windY[i] = throws.y.toDouble()
            limbs.windZ[i] = throws.z.toDouble()
        }
        twigs.feel(wind, throws)
        meadow.feel(wind)
    }

    /** How many steps it has made in all. */
    internal var steps = 0L
        private set

    internal fun secondsSince(step: Long): Float = ((steps - step) * Limbs.STEP).toFloat()

    /** On by [steps] of [Limbs.STEP] s. */
    fun advance(steps: Int) {
        this.steps += steps
        for (n in 0 until steps) {
            wind.advance(Limbs.STEP)
            // Air changes slowly beside wood: every other step is enough
            if (odd) {
                throws.step(wind, 2f * Limbs.STEP.toFloat())
                feel()
            }
            odd = !odd
            limbs.step()
            twigs.step(Limbs.STEP.toFloat())
            limbs.remember()
            twigs.shiver(Limbs.STEP.toFloat(), wind.isKnown)
            meadow.step(Limbs.STEP.toFloat())
            adrift.step(wind, Limbs.STEP.toFloat())
            lying?.step(Limbs.STEP.toFloat())
            flurry.step(wind, Limbs.STEP.toFloat())
        }
    }

    private var odd = true

    fun settle(seconds: Float) = advance((seconds / Limbs.STEP).toInt())

    /** True once nothing moves any more that anybody could see, and nothing will: whoever draws it may sleep then. */
    val isResting: Boolean get() = wind.mean < Twigs.STILL && snow.mmPerHour <= 0f && flurry.flying == 0 && max(limbs.fastest().toFloat(), twigs.fastest()) < QUIET

    private companion object {
        /** m/s: slower than this nothing gets into the next cell within some seconds, at any Pixel Size. */
        const val QUIET = 0.01f
    }
}
