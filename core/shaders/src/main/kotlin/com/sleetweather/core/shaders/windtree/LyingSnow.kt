package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The snow on the tree, piece by piece, in m of height. It gathers as the forecast has it fall, and the wind takes
 * it by its strength: on every branch some of it is loose and some packed, tips hold it worse than forks, and each
 * wind takes only what is weaker than itself ([SnowHold]). So what is left tells of the strongest wind there was, and
 * for how long it blew. Nothing is lost: what goes is handed to the [flurry], and [gathered] is always what lies and
 * what went.
 */
internal class LyingSnow(private val wood: Wood, private val limbs: Limbs, private val fall: SnowFall, private val flurry: Flurry) {
    val count = wood.pieces
    val high = FloatArray(count)
    val most = FloatArray(count)

    /** 0..1: how much of what lay on a piece has gone, the weakest first. New snow is loose, so it brings that down. */
    private val worn = FloatArray(count)

    /** How much more wind it takes than on an average branch. */
    private val hold = FloatArray(count)

    /** m² that it lies on, with the twigs of the piece. */
    private val area = FloatArray(count)

    /** m³ */
    var gathered = 0.0
        private set
    var gone = 0.0
        private set

    /** 0..1: what the wind that was stood leaves on these branches together, which [SnowHold.stays] has to meet. For tests. */
    var stays = 1.0
        private set

    /** m on the meadow, which no wind takes: it lies among the grass. */
    var ground = fall.onGround
        private set

    init {
        var widest = 0f
        for (i in 0 until count) widest = max(widest, hypot(wood.x[i], wood.z[i]))
        for (i in 0 until count) {
            val level = sqrt(max(1f - wood.dirY[i] * wood.dirY[i], 0f))
            // It slides from what is steep, and the trunk has none
            most[i] = if (wood.order[i] == 0) 0f else SnowFall.MOST * smoothstep(0.35f, 0.80f, level)
            area[i] = wood.length[i] * level * (2f * wood.radius[i] + TWIGS_WIDE)
            hold[i] = SnowHold.at(hypot(wood.x[i], wood.z[i]) / widest, (i * 3301 % 1009) / 1009f)
        }
    }

    /**
     * Lays what the last hours have left, before anything moves. The wind that it has stood has taken from each branch what it would have
     * taken in front of the viewer, by the [cover] that the crown gives it there.
     */
    fun lay(cover: FloatArray) {
        var full = 0.0
        var left = 0.0
        for (i in 0 until count) {
            val uneven = 0.75f + 0.5f * (i * 5167 % 1021) / 1021f
            high[i] = most[i] * (fall.onTree * uneven).coerceAtMost(1f)
            val air = fall.stood * TreeWind.height(wood.y[i]) * TreeWind.sheltered(cover[i])
            worn[i] = SnowHold.taken(air / hold[i])
            full += high[i].toDouble() * area[i]
            left += high[i].toDouble() * area[i] * (1f - worn[i])
        }
        stays = if (full > 0) left / full else 1.0
        // The hours know how much is left of all, and this only where
        val scale = if (left > 0) (full / left).toFloat() else 0f
        gathered = 0.0
        for (i in 0 until count) {
            high[i] = min(high[i] * (1f - worn[i]) * scale, most[i])
            gathered += high[i].toDouble() * area[i]
        }
        gone = 0.0
    }

    fun lies(): Double {
        var sum = 0.0
        for (i in 0 until count) sum += high[i].toDouble() * area[i]
        return sum
    }

    /** 0..1 of what piece [i] can hold. */
    fun share(i: Int): Float = if (most[i] <= 0f) 0f else high[i] / most[i]

    /** On by [h] s, with the wood and its air as they are just now. */
    fun step(h: Float) {
        val more = fall.metersPerSecond * HURRY * h
        if (more > 0f) {
            for (i in 0 until count) if (most[i] > 0f) {
                val add = (most[i] - high[i]) * min(more / most[i], 1f)
                if (add <= 0f) continue
                worn[i] *= high[i] / (high[i] + add)
                high[i] += add
                gathered += add.toDouble() * area[i]
            }
            ground += more
        }
        val shaken = SnowHold.LOOSE_MS / (SHAKEN_FROM * fall.holds)
        val dry = 1f / SnowFall.firmer(fall.airC)
        for (i in 0 until count) {
            if (high[i] <= 0f) continue
            val wx = limbs.windX[i].toFloat()
            val wz = limbs.windZ[i].toFloat()
            val shake = limbs.shaken(i).toFloat() * shaken
            // A jerk counts as the wind that pulls as hard
            val pull = sqrt((wx * wx + wz * wz) * dry * dry + shake * shake) / hold[i]
            if (pull <= SnowHold.FROM_MS) continue
            val goes = SnowHold.taken(pull) - worn[i]
            if (goes <= 0f) continue
            val now = worn[i] + goes * min(h / GOES_S, 1f)
            val lost = if (now > 0.999f) high[i] else high[i] * (now - worn[i]) / (1f - worn[i])
            worn[i] = now
            high[i] -= lost
            val much = lost.toDouble() * area[i]
            gone += much
            flurry.take(i, much.toFloat())
        }
    }

    companion object {
        /** How wide the twigs of a branch hold snow beside it, m. */
        private const val TWIGS_WIDE = 0.10f

        /** A jerk that shakes the first dry snow off, m/s². By judgment. Boughs are jerked about by less than half of it, even in a storm. */
        private const val SHAKEN_FROM = 3.2f

        /**
         * s in which a wind takes two thirds of what it can take at all. By judgment: a gust is over sooner, so
         * several of them take more than one.
         */
        private const val GOES_S = 2.8f

        /**
         * Snow gathers so many times as fast as outdoors: a bough that a gust has bared needs hours for new snow, and
         * whoever looks at a card has a minute. What lies at first is to scale, by [SnowFall.after].
         */
        const val HURRY = 60f
    }
}

/**
 * How firmly snow lies on a branch, as the wind that takes it, m/s, for dry snow. It is no single limit: threshold
 * winds of fifteen natural snow covers lay between 0.27 and 0.69 m/s of friction velocity, which is some 8 to 20 m/s
 * at 10 m (Clifton and others 2006), and what has stayed is the better bound part. Strengths go by Weibull's law, as for
 * whatever fails at its weakest place. Its numbers are judged by those winds.
 */
internal object SnowHold {
    /** The first loose grains go, and a level field of dry snow begins to drift (Li and Pomeroy 1997). */
    const val FROM_MS = 6.2f
    const val LOOSE_MS = 7.7f
    private const val SPREAD_MS = 6.6f

    /** How much of it a wind of [ms] takes in the end, 0..1. */
    fun taken(ms: Float): Float {
        val over = (ms - FROM_MS) / SPREAD_MS
        return if (over <= 0f) 0f else 1f - exp(-over * over)
    }

    /** Tips, [out] = 1, let go sooner than forks at the trunk; [lot] has no two branches alike. By judgment. */
    fun at(out: Float, lot: Float): Float = mix(1.5f, 0.88f, smoothstep(0f, 0.75f, out)) * mix(0.89f, 1.11f, lot)

    /**
     * What stays on the whole tree in the end, 0..1, with gusts of [ms] at 10 m: all branches with their
     * own holds and heights together, fitted to that sum (`TreeSnowTest`).
     */
    fun stays(ms: Float): Float {
        val over = (ms - TREE_FROM_MS) / TREE_SPREAD_MS
        return if (over <= 0f) 1f else exp(-over.pow(TREE_POWER))
    }
    private const val TREE_FROM_MS = 6.9f
    private const val TREE_SPREAD_MS = 13.5f
    private const val TREE_POWER = 1.8f
}
