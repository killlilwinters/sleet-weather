package com.sparkweather.core.shaders

import com.sparkweather.core.model.WeatherCondition
import com.sparkweather.core.model.WeatherSceneState
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The water of the wave card without a phone: [WaveTank] and [WaterPainter] as they run in the app, at
 * the size of the card, over the average color of its frost.
 *
 * Skipped unless WAVE_PREVIEW_OUT names a folder. It gets a sheet of pictures for each [Shot], or for
 * those whose name contains WAVE_PREVIEW_ONLY. WAVE_PREVIEW_PX is the Pixel Size in screen pixels.
 * WAVE_PREVIEW_FILM=1 writes each as a film of 60 pictures a second too, if ffmpeg is installed.
 */
class WavePreview {
    private val out = System.getenv("WAVE_PREVIEW_OUT")?.takeIf { it.isNotEmpty() }?.let(::File)
    private val only = System.getenv("WAVE_PREVIEW_ONLY").orEmpty()
    private val px = System.getenv("WAVE_PREVIEW_PX")?.toIntOrNull() ?: 5
    private val isFilmed = System.getenv("WAVE_PREVIEW_FILM") == "1"

    private class Shot(
        val name: String,
        val meters: Float,
        val scene: WeatherSceneState,
        /** Seconds before the first picture, between two of the sheet, and how many. */
        val from: Float = 6f,
        val every: Float = 0.4f,
        val count: Int = 6,
        val films: Float = 8f,
        val hold: (seconds: Float, down: ScreenGravity.Down, push: ScreenGravity.Push) -> Unit = { _, _, _ -> }
    )

    private val shots = listOf(
        Shot("calm", 0.2f, day),
        Shot("lively", 1f, day),
        Shot("breaking", 2.5f, day),
        Shot("rough", 5f, day),
        Shot("sunset", 2.5f, sunset),
        Shot("night", 2.5f, night),
        Shot("gray", 4f, gray),
        Shot("tilt", 1f, day, from = 3.8f) { t, down, _ -> hold(down, lean = -20f * SkyMath.smoothstep(4f, 4.4f, t)) },
        Shot("swerve", 1f, day, from = 3.9f, every = 0.15f) { t, _, push -> push.x = if (t in 4f..4.22f) -1.2f else if (t in 4.22f..4.44f) 1.2f else 0f },
        Shot("shake", 1f, day, from = 3.9f, every = 0.25f) { t, _, push -> push.x = if (t in 4f..5.2f) 1.4f * sin((t - 4f) * 6f * PI.toFloat()) else 0f },
        Shot("table", 1f, day, from = 4.5f) { t, down, _ -> hold(down, pitch = -90f * SkyMath.smoothstep(4f, 4.6f, t)) },
        Shot("over", 1f, day, from = 4.2f, every = 0.35f) { t, down, _ -> hold(down, pitch = 180f * SkyMath.smoothstep(4f, 4.6f, t)) },
        Shot("round", 1f, sunset, from = 4.2f, every = 0.35f) { t, down, _ -> hold(down, lean = 180f * SkyMath.smoothstep(4f, 5f, t)) }
    )

    @Test
    fun draw() {
        val out = out
        assumeTrue(out != null)
        out!!.mkdirs()
        shots.filter { only in it.name }.parallelStream().forEach { shot ->
            val stage = Stage(shot)
            stage.run(shot.from)
            val pictures = List(shot.count) {
                stage.picture().also { stage.run(shot.every) }
            }
            ImageIO.write(sheet(pictures), "png", File(out, "${shot.name}-$px.png"))
            if (isFilmed) film(Stage(shot), shot, File(out, "${shot.name}-$px.mp4"))
        }
    }

    private inner class Stage(private val shot: Shot) {
        private val cell = px / DENSITY
        private val columns = ceil(WIDE_DP / cell).toInt()
        private val rows = ceil(HIGH_DP / cell).toInt()
        private val water = WaveTank(WIDE_DP, HIGH_DP).also { it.meters = shot.meters }
        private val painter = water.painter(columns, rows, cell).also { it.keepQuiet(176f, 84f) }
        private val light = WaterLight(shot.scene, SkyFrame().apply { set(shot.scene) }.discX)
        private val frost = frostOf(shot.scene)
        private val colors = IntArray(columns * rows)
        private val pull = WaterPull()
        private val down = ScreenGravity.Down()
        private val push = ScreenGravity.Push()
        private var frames = 0

        fun run(seconds: Float) = repeat((seconds * 60f + 0.5f).toInt()) {
            shot.hold(frames++ / 60f, down, push)
            pull.advance(1f / 60f, down, push)
            water.advance(2, pull.x, pull.y)
        }

        fun picture(): BufferedImage {
            painter.prepare(light, water.seconds)
            painter.paint(colors)
            val image = BufferedImage(columns * px, rows * px, BufferedImage.TYPE_INT_RGB)
            val radius = 26f / cell
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val i = x / px
                val j = y / px
                val ex = max(radius - minOf(i + 0.5f, columns - i - 0.5f), 0f)
                val ey = max(radius - minOf(j + 0.5f, rows - j - 0.5f), 0f)
                val color = colors[j * columns + i]
                image.setRGB(x, y, if (ex * ex + ey * ey > radius * radius) 0x141C26 else if (color == 0) frost else color)
            }
            return image
        }
    }

    private fun film(stage: Stage, shot: Shot, to: File) {
        stage.run(max(0f, shot.from - 1f))
        val first = stage.picture()
        val ffmpeg = runCatching {
            ProcessBuilder(
                "ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "bgr0", "-s", "${first.width}x${first.height}",
                "-r", "60", "-i", "-", "-c:v", "libx264", "-crf", "16", "-pix_fmt", "yuv420p", "-vf", "pad=ceil(iw/2)*2:ceil(ih/2)*2", to.path
            ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        }.getOrNull() ?: return
        ffmpeg.outputStream.buffered().use { pipe ->
            repeat((shot.films * 60).toInt()) {
                for (color in (stage.picture().raster.dataBuffer as DataBufferInt).data) {
                    pipe.write(color)
                    pipe.write(color shr 8)
                    pipe.write(color shr 16)
                    pipe.write(0)
                }
                stage.run(1f / 60f)
            }
        }
        ffmpeg.waitFor()
    }

    private fun sheet(pictures: List<BufferedImage>): BufferedImage {
        val one = pictures.first()
        val lines = (pictures.size + 1) / 2
        val sheet = BufferedImage(2 * one.width + GAP, lines * (one.height + GAP) - GAP, BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        pictures.forEachIndexed { i, it -> g.drawImage(it, i % 2 * (one.width + GAP), i / 2 * (one.height + GAP), null) }
        g.dispose()
        return sheet
    }

    /** What the frosted glass of a card is over the lower sky, on average. */
    private fun frostOf(scene: WeatherSceneState): Int {
        val sky = StillSky.paint(scene, StillSkyView(columns = 24, rows = 48, hasDisc = false)).drop(24 * 24)
        fun channel(shift: Int, base: Float) = (sky.map { it ushr shift and 0xFF }.average() * 0.72 + base * 0.28 * 255).toInt() shl shift
        return channel(16, 0.10f) or channel(8, 0.14f) or channel(0, 0.19f)
    }

    private companion object {
        const val DENSITY = 2.75f
        const val WIDE_DP = 350f
        const val HIGH_DP = 169f
        const val GAP = 10

        val day = WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f)
        val sunset = WeatherSceneState(WeatherCondition.SUNSET, 4f, 0.25f, 0f, 0.4f)
        val night = WeatherSceneState(WeatherCondition.CLEAR_NIGHT, -40f, 0.1f, 0f, 0.4f, moonPhase = 0.45f)
        val gray = WeatherSceneState(WeatherCondition.HEAVY_RAIN, 30f, 0.95f, 0.5f, 0.4f)

        /** As a [ScreenGravity.Pose] of these degrees. */
        fun hold(down: ScreenGravity.Down, lean: Float = 0f, pitch: Float = 0f) {
            val a = lean * PI.toFloat() / 180f
            val b = pitch * PI.toFloat() / 180f
            down.x = sin(a)
            down.y = cos(a) * cos(b)
            down.z = cos(a) * sin(b)
        }
    }
}
