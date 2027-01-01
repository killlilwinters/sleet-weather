package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The bit of meadow the tree stands on, in tussocks of a few blades. Grass is light and bends at once, so it
 * shows where a gust is just now, and the way it lies says where the wind comes from also where the crown
 * bends towards the viewer. Each tussock leans as a damped spring of its own.
 */
internal class Meadow(seed: Int) {
    private val random = FastRandom(seed * 613 + 29)
    val x = FloatArray(COUNT)
    val z = FloatArray(COUNT)
    val high = FloatArray(COUNT)

    /** The tangent of how far it leans, to the east and to the viewer. */
    val leanX = FloatArray(COUNT)
    val leanZ = FloatArray(COUNT)
    /** How each leaned an instant ago. */
    val past = Past(arrayOf(leanX))
    private val velX = FloatArray(COUNT)
    private val velZ = FloatArray(COUNT)
    private val goalX = FloatArray(COUNT)
    private val goalZ = FloatArray(COUNT)
    private val sway = FloatArray(COUNT)

    /** For each blade: how it stands apart from its tussock, how long it is and how light. */
    val apartX = FloatArray(COUNT * BLADES)
    val apartZ = FloatArray(COUNT * BLADES)
    val ownX = FloatArray(COUNT * BLADES)
    val long = FloatArray(COUNT * BLADES)
    val lot = FloatArray(COUNT * BLADES)

    init {
        for (i in 0 until COUNT) {
            val a = random.range(0f, 2f * PI.toFloat())
            // Dense in the middle and single at the end, or it would be a mat with an edge
            val r = random.next().pow(0.62f)
            x[i] = cos(a) * r * WIDE
            z[i] = sin(a) * r * DEEP + MIDDLE
            // It thins out to nothing, and is low where the crown takes its light
            high[i] = (1.7f - 1.05f * smoothstep(0.3f, 1f, r)) * random.range(0.45f, 1.15f)
            sway[i] = random.range(9f, 15f)
        }
        for (k in 0 until COUNT * BLADES) {
            apartX[k] = random.range(-0.34f, 0.34f)
            apartZ[k] = random.range(-0.2f, 0.2f)
            ownX[k] = random.range(-0.42f, 0.42f)
            long[k] = random.range(0.55f, 1.1f)
            lot[k] = random.next()
        }
    }

    fun feel(wind: TreeWind) {
        for (i in 0 until COUNT) {
            wind.at(x[i], 0.7f, z[i])
            val speed = sqrt(wind.x * wind.x + wind.z * wind.z)
            val lies = if (speed < 1e-3f) 0f else (speed / LIES_AT).pow(1.3f) / speed
            goalX[i] = wind.x * lies
            goalZ[i] = wind.z * lies
        }
    }

    fun step(h: Float) {
        past.keep()
        for (i in 0 until COUNT) {
            val w = sway[i]
            velX[i] += (w * w * (goalX[i] - leanX[i]) - 0.7f * w * velX[i]) * h
            velZ[i] += (w * w * (goalZ[i] - leanZ[i]) - 0.7f * w * velZ[i]) * h
            leanX[i] += velX[i] * h
            leanZ[i] += velZ[i] * h
        }
    }

    companion object {
        const val COUNT = 300
        const val BLADES = 6

        /** m from the middle to its ends, and how far it lies before the trunk. */
        const val WIDE = 8.2f
        const val DEEP = 4.6f
        const val MIDDLE = 0.2f

        /** The wind among the blades that lays them over by 45 degrees, m/s: at 10 m that is three times as much. */
        private const val LIES_AT = 4.8f
    }
}
