package com.sparkweather.core.shaders

import com.sparkweather.core.model.WeatherSceneState
import com.sparkweather.core.shaders.SkyMath.mix
import com.sparkweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * What a city's sky does to the water in a [WaterTank]: the colors that water has under it, and where
 * its sun or moon stands. Water takes red from the light first and then green, so what is near the
 * surface is turquoise and what is deep is dark blue; under a red or a gray sky it is neither.
 *
 * [sunX] is where the sun or moon stands, as a share of the tank's width; it can be outside.
 */
class WaterLight private constructor(val sunX: Float) {
    /** From the deepest water to the brightest. */
    internal val deep = IntArray(DEPTHS)

    /** The surface from above, from what looks into the water to what mirrors the brightest of the sky. */
    internal val mirror = IntArray(MIRRORS)
    internal val mirrorLight = FloatArray(MIRRORS)

    /** The bank of sand under water and out of it, from its shade to its light. */
    internal val sand = IntArray(SANDS)
    internal val drySand = IntArray(SANDS)
    private val single = IntArray(5)
    internal val foam: Int get() = single[0]
    internal val foamShade: Int get() = single[1]
    internal val foamDeep: Int get() = single[2]
    internal val glow: Int get() = single[3]
    internal val glowSoft: Int get() = single[4]
    private val numbers = FloatArray(5)

    /** 1 for a clear sun, 0 behind closed clouds. */
    internal val strength: Float get() = numbers[0]

    /** How high the light stands, as its sine: it goes the steeper into the water. */
    internal val height: Float get() = numbers[1]
    internal val bodyLight: Float get() = numbers[2]
    internal val skyLow: Float get() = numbers[3]
    internal val skyHigh: Float get() = numbers[4]
    internal var lowAlong = 1f
        private set

    /** Something between [from] and [to]: the weather of a city changes, and its water with it. */
    constructor(from: WaterLight, to: WaterLight, t: Float) : this(mix(from.sunX, to.sunX, t)) {
        for (i in deep.indices) deep[i] = blend(from.deep[i], to.deep[i], t)
        for (i in mirror.indices) {
            mirror[i] = blend(from.mirror[i], to.mirror[i], t)
            mirrorLight[i] = mix(from.mirrorLight[i], to.mirrorLight[i], t)
        }
        for (i in sand.indices) {
            sand[i] = blend(from.sand[i], to.sand[i], t)
            drySand[i] = blend(from.drySand[i], to.drySand[i], t)
        }
        for (i in single.indices) single[i] = blend(from.single[i], to.single[i], t)
        for (i in numbers.indices) numbers[i] = mix(from.numbers[i], to.numbers[i], t)
        lowAlong = cosOf(height * 0.6f)
    }

    constructor(scene: WeatherSceneState, sunX: Float) : this(sunX) {
        val day = smoothstep(-7f, 14f, scene.solarElevationDeg)
        val sky = StillSky.paint(scene, StillSkyView(columns = SKY_WIDE, rows = SKY_HIGH, hasDisc = false))
        val top = average(sky, 0, SKY_HIGH / 3)
        val middle = average(sky, SKY_HIGH / 3, SKY_HIGH * 2 / 3)
        val low = average(sky, SKY_HIGH * 2 / 3, SKY_HIGH)
        val open = if (SkyDisc.isShown(scene)) SkyDisc.openness(scene.cloudCover) else 0f
        val isMoon = SkyDisc.isMoon(scene)
        val strength = if (isMoon) open * ((1f - cos(2f * PI.toFloat() * scene.moonPhase)) / 2f).coerceIn(0f, 1f).pow(1.5f) * 0.8f else open
        val height = if (isMoon) 0.62f else mix(0.16f, 0.95f, smoothstep(-1f, 45f, scene.solarElevationDeg))

        lowAlong = cosOf(height * 0.6f)

        // As in the sea of the widget: water has the color of the light that comes back out of it
        // A little more than at a real night, in which one would see no water at all
        val lit = mix(0.36f, 1f, day)
        val warm = ((top[0] - top[2]) * 2.2f).coerceIn(0f, 0.75f)
        val body = floatArrayOf(
            mix(mix(0.026f, 0.030f, day) + 0.05f * top[0] * lit, 0.42f * top[0], warm),
            mix(mix(0.080f, 0.165f, day) + 0.10f * top[1] * lit, 0.50f * top[1], warm),
            mix(mix(0.165f, 0.250f, day) + 0.12f * top[2] * lit, 0.62f * top[2] + 0.05f, warm)
        )
        val strongest = max(top[0], max(top[1], top[2]))
        val gray = 1f - smoothstep(0.30f, 0.62f, (strongest - min(top[0], min(top[1], top[2]))) / strongest.coerceAtLeast(0.02f))
        val slate = mix(0.10f, 0.42f, day) * light(top) + 0.035f
        body[0] = mix(body[0], slate * 0.72f, gray * 0.85f)
        body[1] = mix(body[1], slate * 1.02f, gray * 0.85f)
        body[2] = mix(body[2], slate * 1.16f, gray * 0.85f)
        val red = smoothstep(0.1f, 0.6f, warm)
        val thin = floatArrayOf(mix(0.08f * lit, 0.66f * low[0], red), mix(0.50f * lit, 0.52f * low[1] + 0.05f, red), mix((0.54f + 0.14f * (1f - day)) * lit, 0.50f * low[2] + 0.12f, red))
        for (k in 0..2) thin[k] = mix(thin[k], slate * (0.9f + 0.55f * k.coerceAtMost(1)) * 1.9f, gray * 0.6f)
        val pale = FloatArray(3) { mix(thin[it], mix(low[it], 1f, 0.5f * lit), 0.5f) }

        for (i in 0 until DEPTHS) {
            val t = i / (DEPTHS - 1f)
            val c = FloatArray(3) {
                when {
                    t < 0.45f -> mix(body[it] * 0.42f, body[it] * 1.12f, t / 0.45f)
                    t < 0.8f -> mix(body[it] * 1.12f, thin[it], (t - 0.45f) / 0.35f)
                    else -> mix(thin[it], pale[it], (t - 0.8f) / 0.2f)
                }
            }
            deep[i] = pack(c)
        }
        // Sand is light brown, and what the water leaves of that is a dull green
        val brown = floatArrayOf(0.80f, 0.68f, 0.50f)
        val daylight = mix(0.24f, 1f, day)
        for (i in 0 until SANDS) {
            val t = i / (SANDS - 1f)
            sand[i] = pack(FloatArray(3) { mix(body[it] * 0.62f, mix(thin[it], brown[it] * (0.40f + 0.65f * low[it]) * daylight, 0.62f), t) })
            drySand[i] = pack(FloatArray(3) { mix(body[it] * 0.5f, brown[it] * (0.30f + 0.55f * low[it]) * daylight, 0.25f + 0.75f * t) })
        }
        val end = FloatArray(3) { max(low[it], middle[it]) }
        for (i in 0 until MIRRORS) {
            val t = i / (MIRRORS - 1f)
            val c = FloatArray(3) {
                val half = mix(body[it], middle[it], 0.62f)
                when {
                    t < 0.35f -> mix(body[it] * 0.7f, body[it] * 1.3f, t / 0.35f)
                    t < 0.7f -> mix(body[it] * 1.3f, half, (t - 0.35f) / 0.35f)
                    else -> mix(half, end[it], (t - 0.7f) / 0.3f)
                }
            }
            mirror[i] = pack(c)
            mirrorLight[i] = light(c)
        }
        val sun = FloatArray(3) { mix(end[it], 1f, mix(0.18f, 0.72f, lit)) }
        single[0] = pack(sun)
        single[1] = pack(FloatArray(3) { mix(end[it], sun[it], 0.35f + 0.05f * it) })
        single[2] = pack(FloatArray(3) { mix(thin[it], sun[it], 0.45f) })
        val isLow = if (isMoon) 0f else 1f - smoothstep(2f, 24f, scene.solarElevationDeg)
        val lamp = if (isMoon) floatArrayOf(0.86f, 0.92f, 1f) else floatArrayOf(1f, mix(0.97f, 0.78f, isLow), mix(0.90f, 0.46f, isLow))
        single[3] = pack(lamp)
        single[4] = pack(FloatArray(3) { mix(end[it], lamp[it], 0.55f) })
        floatArrayOf(strength, height, light(body), light(low), light(top)).copyInto(numbers)
    }

    internal companion object {
        const val DEPTHS = 9
        const val MIRRORS = 7
        const val SANDS = 6
        private const val SKY_WIDE = 24
        private const val SKY_HIGH = 18

        fun light(c: FloatArray) = 0.30f * c[0] + 0.59f * c[1] + 0.11f * c[2]

        fun pack(c: FloatArray): Int {
            fun channel(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            return (0xFF shl 24) or (channel(c[0]) shl 16) or (channel(c[1]) shl 8) or channel(c[2])
        }

        private fun average(sky: IntArray, from: Int, until: Int): FloatArray {
            val sum = FloatArray(3)
            for (y in from until until) for (x in 0 until SKY_WIDE) {
                val c = sky[y * SKY_WIDE + x]
                sum[0] += (c ushr 16 and 0xFF) / 255f
                sum[1] += (c ushr 8 and 0xFF) / 255f
                sum[2] += (c and 0xFF) / 255f
            }
            val n = (until - from) * SKY_WIDE
            for (k in 0..2) sum[k] /= n.toFloat()
            return sum
        }

        private fun blend(from: Int, to: Int, t: Float): Int {
            fun channel(shift: Int) = mix((from ushr shift and 0xFF).toFloat(), (to ushr shift and 0xFF).toFloat(), t).roundToInt() shl shift
            return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
        }

        fun cosOf(sine: Float): Float = sqrt((1f - sine * sine).coerceAtLeast(0f))
    }
}
