package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What a strong wind does to a crown beside leaning on it. Every mass of leaves is a bluff body that sheds eddies
 * of its own size, and the harder it blows, the quicker they follow each other (by the Strouhal number): a bough is
 * thrown about once or twice a second in a gale, a tuft four times, a twig eight times. Up to a fresh wind the leaves close in
 * and it stays quiet; from there on they flutter as a flag does above its critical speed. So each bough, tuft and twig
 * whips to and fro by itself, whatever the large gust does, and a breeze is what it was.
 *
 * Smooth noise by lot, as a second order process, and never a wave.
 */
internal class Buffets(private val size: FloatArray, seed: Int) {
    private val random = FastRandom(seed)
    private val first = FloatArray(size.size * 3)
    private val second = FloatArray(size.size * 3)

    /** The eddies at each, as a share of the wind's speed. */
    fun x(i: Int) = second[i * 3]
    fun y(i: Int) = second[i * 3 + 1]
    fun z(i: Int) = second[i * 3 + 2]

    /** On by [seconds], in a wind of [speed] at the one with number [i]. */
    fun step(i: Int, speed: Float, seconds: Float) {
        val k = min(TURNS * speed / size[i] * seconds, 0.7f)
        // So that it is as strong at every pace
        val even = sqrt((2f - k) / max(k, 1e-4f)) * EVENS
        for (q in i * 3..i * 3 + 2) {
            first[q] += ((random.next() + random.next() - 1f) * even - first[q]) * k
            second[q] += (first[q] - second[q]) * k
        }
    }

    companion object {
        /** 2 pi times the Strouhal number of a bluff body. */
        private const val TURNS = 6.2832f * 0.17f

        /** The sum of two lots has a deviation of 0.41, and what is smoothed twice has lost the root of a half. */
        private const val EVENS = 1.414f / 0.408f

        /** From where on leaves flutter, and where all of them do, m/s. */
        private const val BEGINS = 15f
        private const val IS_FULL = 36f

        /** How strong the eddies are in a wind of [speed], as a share of it. */
        fun strength(speed: Float): Float = smoothstep(BEGINS, IS_FULL, speed)
    }
}

/** The [Buffets] of every bough, tuft and twig of a tree, and the wind with them. */
internal class Throws(private val wood: Wood) {
    private val boughs = Buffets(FloatArray(wood.boughs + 1) { BOUGH_M }, 4421)
    private val tufts = Buffets(FloatArray(wood.tufts + 1) { TUFT_M }, 7703)
    private val twigs = Buffets(FloatArray(wood.twigs) { TWIG_M }, 9109)

    /** To which bough and tuft each piece of wood belongs, and -1 for the trunk. */
    private val boughOf = IntArray(wood.pieces) { -1 }
    private val tuftOf = IntArray(wood.pieces) { -1 }

    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set

    init {
        for (t in 0 until wood.twigs) {
            tuftOf[wood.twigOn[t]] = wood.twigTuft[t]
            boughOf[wood.twigOn[t]] = wood.twigBough[t]
        }
        for (i in wood.pieces - 1 downTo 1) if (boughOf[i] >= 0 && wood.order[wood.parent[i]] > 0 && boughOf[wood.parent[i]] < 0) boughOf[wood.parent[i]] = boughOf[i]
        for (i in 0 until wood.pieces) if (wood.order[i] == 0) boughOf[i] = -1
    }

    private var isOn = false

    fun step(wind: TreeWind, seconds: Float) {
        // One speed for all: what matters is how quickly they follow each other, and that is a guess anyway
        wind.at(0f, 10f, 0f)
        val speed = sqrt(wind.x * wind.x + wind.z * wind.z)
        isOn = Buffets.strength(speed * 1.2f) > 0f
        if (!isOn) return
        for (i in 0..wood.boughs) boughs.step(i, speed, seconds)
        for (i in 0..wood.tufts) tufts.step(i, speed, seconds)
        for (i in 0 until wood.twigs) twigs.step(i, speed, seconds)
    }

    /** What [wind] has found last, with what throws piece [i] about, into [x], [y] and [z]. */
    fun onLimb(i: Int, wind: TreeWind) = add(boughOf[i], tuftOf[i], -1, wind)

    fun onTwig(t: Int, wind: TreeWind) = add(wood.twigBough[t], wood.twigTuft[t], t, wind)

    private fun add(bough: Int, tuft: Int, twig: Int, wind: TreeWind) {
        x = wind.x
        y = wind.y
        z = wind.z
        if (!isOn || bough < 0) return
        val speed = sqrt(x * x + z * z)
        val much = speed * Buffets.strength(speed)
        if (much <= 0f) return
        var ax = boughs.x(bough) * OF_BOUGH
        var ay = boughs.y(bough) * OF_BOUGH
        var az = boughs.z(bough) * OF_BOUGH
        if (tuft >= 0) {
            ax += tufts.x(tuft) * OF_TUFT
            ay += tufts.y(tuft) * OF_TUFT
            az += tufts.z(tuft) * OF_TUFT
        }
        if (twig >= 0) {
            ax += twigs.x(twig) * OF_TWIG
            ay += twigs.y(twig) * OF_TWIG
            az += twigs.z(twig) * OF_TWIG
        }
        x += ax * much
        y += ay * much
        z += az * much
    }

    private companion object {
        /** How large they are, m. */
        const val BOUGH_M = 4.2f
        const val TUFT_M = 1.9f
        const val TWIG_M = 0.9f

        /** How strong the eddies of each are, of the wind. Together that is as rough as the air in and behind a crown. */
        const val OF_BOUGH = 0.5f
        const val OF_TUFT = 0.85f
        const val OF_TWIG = 0.15f
    }
}
