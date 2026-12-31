package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom

/**
 * Leaves that the wind has torn off. In autumn a breeze is enough, green ones hold on until twigs break
 * (Beaufort 8). They fly with the air at their place, which they follow within a moment, sink and tumble, so
 * they also show a wind that blows towards the viewer or away.
 */
internal class Adrift(private val twigs: Twigs, private val foliage: Foliage, seed: Int) {
    private val random = FastRandom(seed * 977 + 41)
    val isThere = BooleanArray(MOST)
    val x = FloatArray(MOST)
    val y = FloatArray(MOST)
    val z = FloatArray(MOST)
    val velX = FloatArray(MOST)
    val velY = FloatArray(MOST)
    val velZ = FloatArray(MOST)
    val turn = FloatArray(MOST)
    val lot = FloatArray(MOST)
    private val spin = FloatArray(MOST)
    private var next = 0
    var any = false
        private set

    fun step(wind: TreeWind, h: Float) {
        if (foliage.leaves <= 0f) return
        // One twig after the other is asked, by lot, whether it loses one
        val t = (random.next() * twigs.count).toInt().coerceAtMost(twigs.count - 1)
        val holds = if (foliage.loose >= 1f) AUTUMN_HOLDS else GREEN_HOLDS
        val over = ((twigs.air[t] - holds) / holds).coerceIn(0f, 1f)
        if (random.next() < h * foliage.loose * MOST_A_SECOND * over * over) tear(t)
        any = false
        for (i in 0 until MOST) if (isThere[i]) {
            wind.at(x[i], y[i], z[i])
            // Tumbling, it slips to one side and to the other
            val p = Twigs.flap(turn[i]) * 2f - 1f
            val k = h * FOLLOWS
            velX[i] += (wind.x + p * 0.7f * (lot[i] - 0.5f) * 2f - velX[i]) * k
            velY[i] += (wind.y * 1.6f - SINKS * (0.8f + 0.4f * p) - velY[i]) * k
            velZ[i] += (wind.z + p * 0.5f - velZ[i]) * k
            x[i] += velX[i] * h
            y[i] += velY[i] * h
            z[i] += velZ[i] * h
            val s = turn[i] + spin[i] * h
            turn[i] = s - s.toInt()
            if (y[i] < 0f || x[i] < -AWAY || x[i] > AWAY || z[i] > NEAREST || z[i] < -2f * AWAY) isThere[i] = false else any = true
        }
    }

    private fun tear(t: Int) {
        val i = next
        next = (next + 1) % MOST
        isThere[i] = true
        x[i] = twigs.x[t] + twigs.dirX[t]
        y[i] = twigs.y[t] + twigs.dirY[t]
        z[i] = twigs.z[t] + twigs.dirZ[t]
        velX[i] = 0f
        velY[i] = 0f
        velZ[i] = 0f
        turn[i] = random.next()
        spin[i] = random.range(1.2f, 3.4f)
        lot[i] = random.next()
    }

    companion object {
        const val MOST = 40
        private const val GREEN_HOLDS = 11f
        private const val AUTUMN_HOLDS = 5f
        private const val MOST_A_SECOND = 14f

        /** A leaf falls at about 1.2 m/s, and has the speed of the air within a tenth of a second. */
        private const val SINKS = 1.2f
        private const val FOLLOWS = 9f
        private const val AWAY = 19f
        private const val NEAREST = 13f
    }
}
