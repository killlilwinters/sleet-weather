package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.shaders.SkyMath.smoothstep
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The moment of the return stroke over a [StillSky], for the postcards of the app's tests: the app's own bolt,
 * and its light in the clouds, as `SkyLightningShader.kt` puts them together. With `POSTCARD_OUT` set it
 * writes one pixel per cell into the folder `cells` there.
 */
class PostcardStorm {
    private val out = System.getenv("POSTCARD_OUT")?.let(::File)

    /** The sizes that the postcards have asked for, as "238x253". */
    private val sizes = File(out, "cells/wanted.txt").takeIf { out != null && it.isFile }?.readLines().orEmpty().distinct().map { it.split('x').map(String::toInt) }

    @Test
    fun strike() {
        assumeTrue(out != null && sizes.isNotEmpty())
        val seed = System.getenv("POSTCARD_STRIKE")?.toInt() ?: 5
        for ((columns, rows) in sizes) {
            val cells = paint(columns, rows, seed)
            val image = BufferedImage(columns, rows, BufferedImage.TYPE_INT_RGB)
            image.setRGB(0, 0, columns, rows, cells, 0, columns)
            ImageIO.write(image, "png", File(out, "cells/storm-${columns}x$rows.png").also { it.parentFile?.mkdirs() })
        }
    }

    private fun paint(columns: Int, rows: Int, strike: Int): IntArray {
        val scene = WeatherCondition.THUNDERSTORM.toSceneState().copy(cloudCover = 0.92f, precipIntensity = 0.8f, solarElevationDeg = -6f)
        val skyRows = (rows * 1.45f).toInt()
        val view = StillSkyView(columns, rows, skyRows, seed = SEED)
        val dry = IntArray(columns * rows)
        val wet = StillSky.paint(scene, view, calm = dry)
        val frame = SkyFrame().apply { set(scene) }
        val aspect = columns / skyRows.toFloat()
        val time = CloudField.hash21((SEED and 0xFFF).toFloat(), (SEED ushr 12 and 0xFFF).toFloat()) * 900f
        val clouds = CloudField(aspect, time * (0.025f + 0.048f * frame.wind), frame.cloudCover, frame.discX, frame.discY, frame.discLight, frame.storm)
        // As tall as what is seen, so that the channel ends behind the houses
        val seen = CloudFieldWindow(columns, rows)
        val art = StrikeArt.make(StormSchedule(Random(strike)).plan(StrikeKind.BOLT, 0f), columns, rows, clouds, haze = 1f, keepClear = KeepClear.HEADER)
        val tones = List(6) { band -> frame.ramp.copyOfRange(band * 3, band * 3 + 3).let { (r, g, b) -> argb(r, g, b) } }
        return IntArray(columns * rows) { at ->
            val x = at % columns
            val y = at / columns
            val light = seen.sample(art, x, y)
            val thick = clouds.thickness((x + 0.5f) / columns, (y + 0.5f) / skyRows).coerceAtMost(1f).let { it * it * (3f - 2f * it) }
            val lit = (light.first * thick + light.second).coerceAtMost(1f)
            var color = dry[at]
            val band = tones.indexOf(color)
            if (band >= 0 && lit > 0.01f) {
                val grain = bayer8(x, y)
                val sky = (band + 0.5f - grain).coerceIn(0f, 5f) / 5f
                val raised = sky + lit * maxOf(0.86f - sky, 0f)
                color = tones[floor(raised * 5f + grain).toInt().coerceIn(band, 5)]
            }
            if (wet[at] != dry[at]) color = blend(color, 0xFFDBEDFA.toInt(), 0.35f)
            val bolt = art.bolt!![at]
            val level = (bolt shr 16 and 0xFF) / 255f
            if (level > 0f) {
                val tone = minOf(floor(level * 4f + bayer8(x, y)) * 0.25f, 1f)
                color = blend(color, blend(argb(0.72f, 0.80f, 1f), argb(0.97f, 0.99f, 1f), tone), tone)
            }
            color
        }
    }

    private class CloudFieldWindow(private val columns: Int, private val rows: Int) {
        /** Light in the clouds and in the air, between the coarse map's cells. */
        fun sample(art: StrikeArt, x: Int, y: Int): Pair<Float, Float> {
            val u = ((x + 0.5f) / columns * art.columns - 0.5f).coerceIn(0f, art.columns - 1.001f)
            val v = ((y + 0.5f) / rows * art.rows - 0.5f).coerceIn(0f, art.rows - 1.001f)
            fun mixed(shift: Int): Float {
                fun at(cx: Int, cy: Int) = (art.lights[0][cy.coerceAtMost(art.rows - 1) * art.columns + cx.coerceAtMost(art.columns - 1)] shr shift and 0xFF) / 255f
                val left = u.toInt()
                val top = v.toInt()
                val upper = SkyMath.mix(at(left, top), at(left + 1, top), u - left)
                val lower = SkyMath.mix(at(left, top + 1), at(left + 1, top + 1), u - left)
                return SkyMath.mix(upper, lower, v - top).let { it * it }
            }
            return mixed(16) to mixed(8)
        }
    }

    private fun argb(r: Float, g: Float, b: Float): Int =
        (0xFF shl 24) or ((r * 255f).roundToInt() shl 16) or ((g * 255f).roundToInt() shl 8) or (b * 255f).roundToInt()

    private companion object {
        const val SEED = 4711
    }
}
