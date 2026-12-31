package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.LightLevel
import com.sleetweather.core.shaders.SkyDisc
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.cos

/** What the flakes of a [Flurry] have for light: the city's own sun or moon, or the gray of a closed sky. */
class SnowLight internal constructor(
    /** 0xRRGGBB of a flake as it drifts, and of one that throws the light at the viewer. */
    internal val body: Int,
    internal val glint: Int,
    /** 0..1: how much a flake is seen, and how bright its glint is. */
    internal val shows: Float,
    internal val flashes: Float,
    /** How bright the brightest glints are where white is 1, for a display that can show it. Always less than the sun or moon they are from. */
    internal val above: Float
) {
    companion object {
        val DAY = SnowLight(0xF4F8FF, 0xFFFFFF, 0.92f, 1f, LightLevel.FALLING_STAR + 2f)

        fun of(scene: WeatherSceneState): SnowLight {
            val open = if (SkyDisc.isShown(scene)) SkyDisc.openness(scene.cloudCover) else 0f
            if (SkyDisc.isMoon(scene)) {
                val full = (1f - cos(2f * PI.toFloat() * scene.moonPhase)) / 2f
                val lit = open * full
                return SnowLight(blend(0x8C99B4, 0xAFC2E6, lit), blend(0xC2CCE0, 0xE8F1FF, lit), mix(0.56f, 0.86f, lit), mix(0.74f, 1f, lit), mix(1f, LightLevel.STAR, lit))
            }
            val low = 1f - smoothstep(3f, 20f, scene.solarElevationDeg)
            return SnowLight(
                body = blend(0xD3DCE8, blend(DAY.body, 0xFFDDB0, low), open),
                glint = blend(0xF2F7FF, blend(DAY.glint, 0xFFE9B8, low), open),
                shows = mix(0.78f, DAY.shows, open),
                flashes = mix(0.80f, 1f, open),
                above = mix(1.6f, DAY.above, open)
            )
        }

        private fun blend(from: Int, to: Int, t: Float): Int {
            fun part(s: Int) = mix((from ushr s and 255).toFloat(), (to ushr s and 255).toFloat(), t).toInt() shl s
            return part(16) or part(8) or part(0)
        }
    }
}

/**
 * The cells of a picture that a display with room above white shows brighter than white, and how bright, where
 * white is 1. The picture itself has them as bright as it can, so without such a display nothing is missing and
 * nothing is different. Whoever draws it puts these few cells over it by `LightLevel.shown`.
 */
class Glints internal constructor() {
    val cell = IntArray(MOST)
    val level = FloatArray(MOST)
    var count = 0
        private set

    internal fun clear() {
        count = 0
    }

    /** Keeps the brightest if there are too many. */
    internal fun add(at: Int, bright: Float) {
        var i = count
        if (count < MOST) count++ else {
            i = 0
            for (k in 1 until MOST) if (level[k] < level[i]) i = k
            if (level[i] >= bright) return
        }
        cell[i] = at
        level[i] = bright
    }

    companion object {
        const val MOST = 40
    }
}
