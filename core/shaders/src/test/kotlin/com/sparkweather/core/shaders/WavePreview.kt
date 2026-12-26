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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The water of the wave card without a phone: [WaveTank] and [WaterPainter] as they run in the app, in
 * a card of each size and in one that is being resized, over the average color of its frost. As on a
 * phone, a picture is shown a moment after it was ordered, on a card that has gone on meanwhile.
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
        /** The card on the page at each moment. */
        val card: Card.(seconds: Float) -> Unit = {},
        val hold: (seconds: Float, down: ScreenGravity.Down, push: ScreenGravity.Push) -> Unit = { _, _, _ -> }
    )

    /** Where a card is and how large, dp. */
    private class Card(var left: Float = 0f, var width: Float = FULL_DP, var height: Float = SQUARE_DP)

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
        Shot("small", 2.5f, day, card = { width = SQUARE_DP }),
        Shot("small-rough", 5f, sunset, card = { width = SQUARE_DP }),
        Shot("large", 2.5f, day, card = { height = FULL_DP }),
        Shot("large-rough", 5f, day, card = { height = FULL_DP }),
        Shot("large-night", 2.5f, night, card = { height = FULL_DP }),
        Shot("expand-fast", 1.5f, day, from = 4f, every = 0.1f, count = 12, card = { t -> width = SQUARE_DP.to(FULL_DP, letGo(t - 4f)) }),
        Shot("expand-slow", 1.5f, day, from = 4f, every = 0.25f, count = 10, card = { t -> width = SQUARE_DP.to(FULL_DP, pull(t - 4f, 1.6f)) }),
        Shot("shrink-fast", 1.5f, day, from = 4f, every = 0.1f, count = 12, card = { t -> width = FULL_DP.to(SQUARE_DP, letGo(t - 4f)) }),
        Shot("grip-slow", 2.5f, day, from = 4f, every = 0.1f, count = 16, card = { t -> width = grip(t - 4f, 1.5f) }),
        Shot("grip-fast", 2.5f, day, from = 4f, every = 0.06f, count = 16, card = { t -> width = grip(t - 4f, 0.25f) }),
        Shot("shrink-slow", 1.5f, day, from = 4f, every = 0.25f, count = 10, card = { t -> width = FULL_DP.to(SQUARE_DP, pull(t - 4f, 1.6f)) }),
        Shot("shrink-left", 1.5f, day, from = 4f, every = 0.1f, count = 12, card = { t -> width = FULL_DP.to(SQUARE_DP, letGo(t - 4f)); left = FULL_DP - width }),
        Shot("taller", 1.5f, day, from = 4f, every = 0.12f, count = 8, card = { t -> height = SQUARE_DP.to(FULL_DP, letGo(t - 4f)) }),
        Shot("lower", 1.5f, day, from = 4f, every = 0.12f, count = 8, card = { t -> height = FULL_DP.to(SQUARE_DP, letGo(t - 4f)) }),
        Shot("grow", 1.5f, day, from = 4f, every = 0.12f, count = 8, card = { t -> width = SQUARE_DP.to(FULL_DP, letGo(t - 4f)); height = width }),
        Shot("back-and-forth", 1.5f, day, from = 4f, every = 0.12f, count = 14, films = 7f, card = { t ->
            width = FULL_DP.to(SQUARE_DP, if (t in 4f..6.4f) 0.5f - 0.5f * cos((t - 4f) * 2f * PI.toFloat() / 0.6f) else 0f)
        }),
        Shot("carried", 1.5f, day, from = 4f, every = 0.12f, count = 8, card = { t -> width = SQUARE_DP; left = (FULL_DP - SQUARE_DP) * letGo(t - 4f) }),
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
        private val card = Card().also { shot.card(it, 0f) }
        private val water = WaveTank(card.width, card.height, mostWidth = FULL_DP, mostHeight = FULL_DP).also { it.meters = shot.meters }
        private val painter = water.painter(cells(FULL_DP) + 2 * MARGIN, cells(FULL_DP), cell).also { it.keepQuiet(176f, 84f) }
        private val lines = painter.Lines()
        private val light = WaterLight(shot.scene)
        private val disc = SkyFrame().apply { set(shot.scene) }.discX
        private val frost = frostOf(shot.scene)
        private val pull = WaterPull()
        private val down = ScreenGravity.Down()
        private val push = ScreenGravity.Push()
        private val place = WaterPlace()
        private val ahead = WaterPlace()
        private var frames = 0

        /** The last pictures: what is shown is some frames old. */
        private val made = List(LATE + 1) { Made(IntArray(painter.mostColumns * painter.mostRows)) }

        /** The paper is as large as the card ever gets. */
        private val high = (0..100).maxOf { t -> Card().also { shot.card(it, t / 10f) }.height }

        private fun cells(dp: Float) = ceil(dp / cell - 0.01f).toInt()

        fun run(seconds: Float) = repeat((seconds * 60f + 0.5f).toInt()) {
            val t = frames++ / 60f
            shot.hold(t, down, push)
            shot.card(card, t)
            pull.advance(1f / 60f, down, push)
            place.follow(card.left, 0f, card.width, card.height)
            place.advance(1f / 60f)
            ahead.foresee(place, LATE / 60f)
            water.walls.aim(ahead, 2)
            water.advance(2, pull.x, pull.y)
            made[frames % made.size].let { it.left = ahead.left; it.width = ahead.width; it.height = ahead.height; it.paint() }
        }

        private inner class Made(val colors: IntArray) {
            var left = 0f
            var width = 0f
            var height = 0f
            var columns = 0
            var rows = 0
            var margin = 0

            fun paint() {
                margin = if (place.isResizing) MARGIN else 0
                columns = minOf(cells(width) + 2 * margin, painter.mostColumns)
                rows = minOf(cells(height), painter.mostRows)
                painter.frame(water.walls.cardLeft, height, columns, rows, margin)
                painter.prepare(light, (disc * SCREEN_DP - card.left) / width, water.seconds)
                painter.paint(colors, lines)
            }
        }

        fun picture(): BufferedImage {
            val shown = made[(frames + 1) % made.size]
            val image = BufferedImage(cells(FULL_DP) * px, cells(high) * px, BufferedImage.TYPE_INT_RGB)
            val left = (card.left * DENSITY).toInt()
            val wide = card.width * DENSITY
            val tall = card.height * DENSITY
            val radius = 26f * DENSITY
            val x0 = ((shown.left - place.left) * DENSITY).toInt() - shown.margin * px
            val y0 = (tall - shown.height * DENSITY).toInt()
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val i = x - left
                val ex = max(radius - minOf(i + 0.5f, wide - i - 0.5f), 0f)
                val ey = max(radius - minOf(y + 0.5f, tall - y - 0.5f), 0f)
                val isInside = ex * ex + ey * ey <= radius * radius
                val column = Math.floorDiv(i - x0, px)
                val row = Math.floorDiv(y - y0, px)
                val color = if (column in 0 until shown.columns && row in 0 until shown.rows) shown.colors[row * painter.mostColumns + column] else 0
                image.setRGB(x, y, if (!isInside) 0x141C26 else if (color == 0) frost else color)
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

        /** The water in a card as wide as the page and in a square one. */
        const val FULL_DP = 350f
        const val SQUARE_DP = 169f
        const val SCREEN_DP = 392f
        const val GAP = 10

        /** Frames from an order to its picture, and the cells more at each side of a card that is pulled. */
        const val LATE = 2
        const val MARGIN = 6

        fun Float.to(other: Float, share: Float) = this + (other - this) * share

        /** 0 to 1 as the cards' spring goes once a hand has let go, and as a slow hand pulls. */
        fun letGo(t: Float): Float {
            if (t <= 0f) return 0f
            val damped = 17f * sqrt(1f - 0.86f * 0.86f)
            return 1f - exp(-0.86f * 17f * t) * (cos(damped * t) + 0.86f * 17f / damped * sin(damped * t))
        }

        /** A finger takes the grip: the card is lifted, jumps by the slop of the touch and then follows. */
        fun grip(t: Float, seconds: Float): Float = when {
            t < 0f -> FULL_DP
            t < 0.15f -> FULL_DP + 5f * t / 0.15f
            else -> SQUARE_DP.coerceAtLeast(FULL_DP - 9f - (FULL_DP - SQUARE_DP) * (t - 0.15f) / seconds)
        }

        fun pull(t: Float, seconds: Float) = SkyMath.smoothstep(0f, seconds, t)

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
