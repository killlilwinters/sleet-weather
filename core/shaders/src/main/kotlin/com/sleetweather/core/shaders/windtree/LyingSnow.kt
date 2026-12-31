package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The snow on the tree, piece by piece, in m of height. It gathers as the forecast has it fall, and goes where
 * a gust shakes the wood or takes hold of it; then that piece is bare until more falls. Nothing is lost: what
 * goes is handed to the [flurry], and [gathered] is always what lies and what went.
 */
internal class LyingSnow(private val wood: Wood, private val limbs: Limbs, private val fall: SnowFall, private val flurry: Flurry) {
    val count = wood.pieces
    val high = FloatArray(count)
    val most = FloatArray(count)

    /** m² that it lies on, with the twigs of the piece. */
    private val area = FloatArray(count)

    /** m³ */
    var gathered = 0.0
        private set
    var gone = 0.0
        private set

    /** m on the meadow, which no wind takes: it lies among the grass. */
    var ground = fall.onGround
        private set

    init {
        for (i in 0 until count) {
            val level = sqrt(max(1f - wood.dirY[i] * wood.dirY[i], 0f))
            // It slides from what is steep, and the trunk has none
            most[i] = if (wood.order[i] == 0) 0f else SnowFall.MOST * smoothstep(0.35f, 0.80f, level)
            area[i] = wood.length[i] * level * (2f * wood.radius[i] + TWIGS_WIDE)
            val uneven = 0.75f + 0.5f * (i * 5167 % 1021) / 1021f
            high[i] = most[i] * (fall.onTree * uneven).coerceAtMost(1f)
            gathered += high[i].toDouble() * area[i]
        }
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
                val add = (most[i] - high[i]) * minOf(more / most[i], 1f)
                high[i] += add
                gathered += add.toDouble() * area[i]
            }
            ground += more
        }
        val shaken = SHAKEN_FROM * fall.holds
        val carried = SnowFall.carriedFrom(fall.airC)
        for (i in 0 until count) {
            if (high[i] <= 0f) continue
            val shake = limbs.shaken(i).toFloat() / shaken
            val wx = limbs.windX[i].toFloat()
            val wz = limbs.windZ[i].toFloat()
            val air = (wx * wx + wz * wz) / (carried * carried)
            val over = shake * shake + air - 1f
            if (over <= 0f) continue
            // The last bit goes too, or a branch would keep a speck of it for ever
            val lost = minOf(high[i], (high[i] + 0.02f * most[i]) * (over * GOES_A_SECOND * h).coerceAtMost(0.2f))
            high[i] -= lost
            val much = lost.toDouble() * area[i]
            gone += much
            flurry.take(i, much.toFloat())
        }
    }

    companion object {
        /** How wide the twigs of a branch hold snow beside it, m. */
        private const val TWIGS_WIDE = 0.10f

        /** A jerk that shakes dry snow off, m/s², and how fast it goes at twice the force that takes the first of it. By judgment. */
        private const val SHAKEN_FROM = 3.2f
        private const val GOES_A_SECOND = 2.2f

        /**
         * Snow gathers so many times as fast as outdoors: a bough that a gust has bared needs hours for new snow, and
         * whoever looks at a card has a minute. What lies at first is to scale, by [SnowFall.after].
         */
        const val HURRY = 60f
    }
}
