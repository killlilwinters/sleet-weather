package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.StillSky.cloudFlow
import kotlin.math.abs
import kotlin.math.floor
import kotlin.random.Random

/**
 * The moment of the return stroke over a [StillSky]: the app's own bolt and its light in the clouds, put
 * together as `SkyLightningShader.kt` does. For a picture of a thunderstorm that is looked at once, and
 * never for something that moves, whose flashes have rules of their own.
 */
class StillStrike private constructor(private val columns: Int, private val rows: Int, private val skyRows: Int, private val art: StrikeArt, private val frame: SkyFrame, private val clouds: CloudField) {
    private val tones = IntArray(SkyRamp.SIZE / 3) { band -> opaque(frame.ramp[band * 3], frame.ramp[band * 3 + 1], frame.ramp[band * 3 + 2]) }

    /**
     * Lights [cells], of which [calm] is the same sky without rain. [only] as in [StillSky.paint].
     * Cells whose color is none of the sky's own, such as rain, keep it over the light.
     */
    fun light(cells: IntArray, calm: IntArray, only: BooleanArray? = null) {
        for (y in 0 until rows) for (x in 0 until columns) {
            val at = y * columns + x
            if (only != null && !only[at]) continue
            var color = calm[at]
            val band = tones.indexOf(color)
            val u = ((x + 0.5f) / columns * art.columns - 0.5f).coerceIn(0f, art.columns - 1.001f)
            val v = ((y + 0.5f) / rows * art.rows - 0.5f).coerceIn(0f, art.rows - 1.001f)
            val thick = clouds.thickness((x + 0.5f) / columns, (y + 0.5f) / skyRows).coerceAtMost(1f).let { it * it * (3f - 2f * it) }
            val lit = (lightAt(u, v, shift = 16) * thick + lightAt(u, v, shift = 8)).coerceAtMost(1f)
            if (band >= 0 && lit > 0.01f) {
                val grain = bayer8(x, y)
                val sky = (band + 0.5f - grain).coerceIn(0f, 5f) / 5f
                val raised = sky + lit * maxOf(PEAK - sky, 0f)
                color = tones[floor(raised * 5f + grain).toInt().coerceIn(band, 5)]
            }
            if (cells[at] != calm[at]) color = blend(color, RAIN, 0.35f)
            val level = (art.bolt!![at] shr 16 and 0xFF) / 255f
            if (level > 0f) {
                val step = minOf(floor(level * 4f + bayer8(x, y)) * 0.25f, 1f)
                color = blend(color, blend(BRANCH, CORE, step), step)
            }
            cells[at] = color
        }
    }

    /** Light in the clouds (red) and in the air (green), between the coarse map's cells. Stored as a square root. */
    private fun lightAt(u: Float, v: Float, shift: Int): Float {
        fun at(x: Int, y: Int) = (art.lights[0][y.coerceAtMost(art.rows - 1) * art.columns + x.coerceAtMost(art.columns - 1)] shr shift and 0xFF) / 255f
        val left = u.toInt()
        val top = v.toInt()
        val upper = SkyMath.mix(at(left, top), at(left + 1, top), u - left)
        val lower = SkyMath.mix(at(left, top + 1), at(left + 1, top + 1), u - left)
        return SkyMath.mix(upper, lower, v - top).let { it * it }
    }

    companion object {
        /** How bright the sky gets where the light reaches it, a little below the moving sky's own peak. */
        private const val PEAK = 0.86f
        private const val RAIN = 0xFFDBEDFA.toInt()
        private val BRANCH = opaque(0.72f, 0.80f, 1f)
        private val CORE = opaque(0.97f, 0.99f, 1f)

        /** Bolts to choose from. */
        private const val TRIES = 10

        /** Over the sky of [scene] in [view]. Of a few bolts it takes the one that comes down nearest to [x], a share of the width. */
        fun near(x: Float, scene: WeatherSceneState, view: StillSkyView): StillStrike {
            val frame = SkyFrame().apply { set(scene) }
            view.discX?.let { frame.discX = it }
            view.discY?.let { frame.discY = it }
            val clouds = CloudField(view.columns / view.skyRows.toFloat(), view.cloudFlow(frame), frame.cloudCover, frame.discX, frame.discY, frame.discLight, frame.storm)
            val aspect = view.columns / view.rows.toFloat()
            val plan = List(TRIES) { StormSchedule(Random(view.seed + it)).plan(StrikeKind.BOLT, 0f) }.minBy { plan ->
                val shape = StepLeader.grow(plan.seed, aspect, keepClear = null)
                val channel = (0 until shape.size).filter { shape.order[it] == 0 }
                channel.map { abs(shape.x[it] / aspect - x) }.average()
            }
            // As high as what is seen, so that the channel ends behind the houses
            val art = StrikeArt.make(plan, view.columns, view.rows, clouds, haze = 1f, keepClear = null)
            return StillStrike(view.columns, view.rows, view.skyRows, art, frame, clouds)
        }
    }
}
