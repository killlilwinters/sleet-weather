package com.sleetweather.core.shaders

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.max
import kotlin.random.Random

/**
 * The stars of a still sky that fade out and in, each by itself, in a loop of [loopS] seconds. Handed to
 * [StillSky.paint], it also makes a clear night richer: the usual stars stay where they are, and more stand
 * between them. [StillSky] paints all of them at their brightest, and [color] tells how one is later on.
 */
class LivingStars(private val loopS: Float) {
    private val cells = ArrayList<Cell>()
    private val stars = HashMap<Int, Star>()

    private class Star(val pulse: StarPulse) {
        /** Of all its cells. */
        var brightest = 0f

        /** In twilight or behind a thin cloud nobody would see it fade, and a film is not to grow for that. */
        val isFading: Boolean get() = brightest >= LEAST_FADING && !pulse.isSteady
        fun at(t: Float): Float = if (isFading) pulse.at(t) else 1f
    }

    private class Cell(val at: Int, val star: Star, val grain: Float, val light: Float, val tint: Int)

    /** How many cells have a star in them. */
    val size: Int get() = cells.size

    /** Which cell of the picture the star's cell [k] is, row by row. */
    fun cell(k: Int): Int = cells[k].at

    /** Whether cell [k] ever looks any different. */
    fun isMoving(k: Int): Boolean = cells[k].let { it.star.isFading && stepped(it.light * it.star.pulse.least, it.grain) != stepped(it.light, it.grain) }

    /** Cell [k] over the sky [below] at [t], a share of the loop. */
    fun color(k: Int, below: Int, t: Float): Int = cells[k].let { blend(below, it.tint, stepped(it.light * it.star.at(t), it.grain)) }

    /** Takes out every star of which a cell is [unwanted], all of it, and returns where its cells were. */
    fun leaveOut(unwanted: (Int) -> Boolean): List<Int> {
        val unwantedStars = cells.filter { unwanted(it.at) }.map { it.star }.toSet()
        val (gone, left) = cells.partition { it.star in unwantedStars }
        cells.clear()
        cells += left
        return gone.map { it.at }
    }

    /** Takes in a cell of [star], and returns how it looks at its brightest. */
    internal fun add(at: Int, x: Int, y: Int, star: Int, seed: Int, isBright: Boolean, light: Float, tint: Int, below: Int): Int {
        val grain = bayer8(x, y)
        val step = stepped(light, grain)
        if (step == 0f) return below
        val whole = stars.getOrPut(star) { Star(StarPulse(star, seed, isBright, loopS)) }
        whole.brightest = max(whole.brightest, light)
        cells += Cell(at, whole, grain, light, tint)
        return blend(below, tint, step)
    }

    companion object {
        /** So many more points on a clear night, as a share of those that [StarField] has anyway. */
        internal const val MORE = 1.7f

        /**
         * The tones between the sky and the brightest star. Few enough to be seen as steps, and for the colors
         * of a picture: a palette has 256, which the sea needs too.
         */
        private const val TONES = 8
        private const val LEAST_FADING = 0.2f

        private fun stepped(light: Float, grain: Float): Float = (light * TONES + grain).toInt().coerceIn(0, TONES) / TONES.toFloat()
    }
}

/**
 * How star number [star] fades out and in during a loop of [loopS] seconds. It depends on nothing but the
 * numbers, so a film can be gone on with at any picture. No fade is quicker than [QUICKEST_S], or the sky
 * would be nervous.
 */
internal class StarPulse(star: Int, seed: Int, isBright: Boolean, loopS: Float) {
    /** All as shares of the loop. */
    private class Fade(val start: Float, val out: Float, val rest: Float, val back: Float, val depth: Float) {
        fun at(t: Float): Float {
            val since = (t - start).mod(1f)
            val gone = when {
                since < out -> smoothstep(0f, out, since)
                since < out + rest -> 1f
                else -> 1f - smoothstep(out + rest, out + rest + back, since)
            }
            return 1f - depth * gone
        }
    }

    private val fades: List<Fade>

    init {
        val random = Random(seed * 31 + star)
        val times = random.nextFloat().let { if (it < STEADY) 0 else if (it < STEADY + ONCE) 1 else 2 }
        // Steps of the golden ratio lie evenly however many are taken: so there are never many out at once
        val start = ((star * GOLDEN + (seed and 0xFFF) / 4096.0) % 1.0).toFloat()
        // The second time comes after about half of the loop, but never quite
        val second = start + 0.5f + 0.07f * (2f * random.nextFloat() - 1f)
        val longest = if (times == 1) 2.4f else 1.3f
        val longestRest = if (times == 1) 1.6f else 0.5f
        fades = List(times) { i ->
            fun length() = mix(QUICKEST_S, longest, random.nextFloat()) / loopS
            Fade(
                start = if (i == 0) start else second,
                out = length(),
                rest = longestRest * random.nextFloat() / loopS,
                back = length(),
                // The few brightest never go out, as they hold the picture together
                depth = when {
                    isBright -> mix(0.35f, 0.65f, random.nextFloat())
                    random.nextFloat() < GOES_OUT -> 1f
                    else -> mix(0.45f, 0.85f, random.nextFloat())
                }
            )
        }
    }

    val isSteady: Boolean get() = fades.isEmpty()

    /** Its light when it is at its faintest. */
    val least: Float = fades.minOfOrNull { 1f - it.depth } ?: 1f

    /** Its light at [t], a share of the loop, from 0 to 1. */
    fun at(t: Float): Float = fades.minOfOrNull { it.at(t) } ?: 1f

    companion object {
        const val QUICKEST_S = 0.7f
        private const val STEADY = 0.18f
        private const val ONCE = 0.5f
        private const val GOES_OUT = 0.55f
        private const val GOLDEN = 0.6180339887498949
    }
}
