package com.sleetweather.app.wind

import com.sleetweather.app.wear.CardStudio
import com.sleetweather.app.wear.WearCards
import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.shaders.SkyDisc
import com.sleetweather.core.shaders.windtree.BackLightSource
import com.sleetweather.core.shaders.windtree.Backlight
import com.sleetweather.core.shaders.windtree.SnowFall
import com.sleetweather.core.shaders.windtree.TreePainter
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * A page that scrolls, so that the tree of the Wind card passes the sun or the moon, which shines through it. Everything
 * is where the app has it on a phone of 393 x 785 dp: the disc in the sky, and the header under which cards are cut off.
 * Set `BACKLIGHT_OUT` to a folder. `BACKLIGHT_ONLY` takes names, parted by commas, `BACKLIGHT_PX` sizes of a cell (5,2), and
 * `BACKLIGHT_FILM=1` makes films of them, by `ffmpeg`, in place of stills. `BACKLIGHT_OFF=1` leaves the light out.
 */
class TreeBacklightPreview {
    private val out = System.getenv("BACKLIGHT_OUT")?.let(::File)
    private val only = System.getenv("BACKLIGHT_ONLY")?.split(",")
    private val sizes = (System.getenv("BACKLIGHT_PX") ?: "5,2").split(",").map(String::toInt)
    private val isOff = System.getenv("BACKLIGHT_OFF") != null

    private val la = InventedWeather.losAngeles
    private val chicago = SavedLocation("chicago", "Chicago", "Illinois", "United States", 41.88, -87.63, "America/Chicago")

    /** [at] are the places of the card, in dp from the top of the screen to its upper edge, for stills and as the turns of a film. */
    private class Scene(val day: WindDay, val says: String, vararg val at: Float)

    private val scenes = linkedMapOf(
        "midday" to Scene(WindDay(la, LocalDateTime.of(2026, 7, 16, 13, 0), 4f, 7f, 270f, listOf(0)), "24° | Sunny", 420f, 60f, 10f, -60f),
        "low-sun" to Scene(WindDay(la, LocalDateTime.of(2026, 7, 16, 19, 42), 4f, 7f, 270f, listOf(0)), "22° | Sunny", 520f, 270f, 180f, 80f),
        "evening-clouds" to Scene(WindDay(la, LocalDateTime.of(2026, 7, 16, 19, 42), 4f, 7f, 270f, listOf(2), cloud = 0.5f), "21° | Partly Cloudy", 520f, 270f, 180f, 80f),
        "moon" to Scene(WindDay(la, LocalDateTime.of(2026, 7, 27, 23, 10), 4f, 7f, 290f, listOf(0)), "18° | Clear", 300f, 20f, -10f, -60f),
        "closed" to Scene(WindDay(chicago, LocalDateTime.of(2026, 9, 2, 18, 30), 4f, 7f, 270f, listOf(3), cloud = 1f), "19° | Cloudy", 520f, 270f, 180f, 80f),
        "autumn" to Scene(WindDay(chicago, LocalDateTime.of(2026, 10, 20, 17, 42), 7f, 11f, 270f, listOf(0)), "12° | Sunny", 520f, 270f, 180f, 80f),
        "bare" to Scene(WindDay(chicago, LocalDateTime.of(2027, 1, 20, 16, 32), 4f, 7f, 270f, listOf(0), 2), "2° | Sunny", 520f, 270f, 180f, 80f),
        "snow" to Scene(WindDay(chicago, LocalDateTime.of(2027, 1, 14, 16, 25), 7f, 12f, 270f, listOf(0), -7, snow = SnowFall(0f, -7f, 0.9f, 0.16f)), "-7° | Sunny", 520f, 270f, 180f, 80f),
        "gale" to Scene(WindDay(la, LocalDateTime.of(2026, 7, 16, 19, 42), 20f, 32f, 270f, listOf(1)), "20° | Mostly Clear", 520f, 270f, 180f, 80f)
    )

    /** What is written on a card: found once over black and over white, and laid on it wherever it is. */
    private class Words(val wide: Int, val high: Int, cell: Int, isEasy: Boolean = false, draw: (CardStudio) -> Unit) {
        val argb: IntArray

        init {
            fun over(ground: Int) = CardStudio(wide, high, cell = cell, isEasy = isEasy).also { it.pixels.fill(ground); draw(it) }.pixels
            val black = over(0xFF000000.toInt())
            val white = over(0xFFFFFFFF.toInt())
            argb = IntArray(wide * high) { i ->
                val b = black[i]
                val alpha = 255 - ((white[i] and 255) - (b and 255))
                fun part(shift: Int) = ((b ushr shift and 255) * 255 / max(alpha, 1)).coerceAtMost(255) shl shift
                if (alpha <= 0) 0 else (alpha shl 24) or part(16) or part(8) or part(0)
            }
        }
    }

    private inner class Page(val scene: Scene, private val cell: Int) {
        private val studio = CardStudio(1080, 2160, cell = cell)
        private val side = studio.px(WearCards.WIDTH)
        private val square = studio.px(WearCards.CELL)
        private val gap = studio.px(WearCards.WIDTH) - 2 * square
        private val left = studio.px(20f)
        private val pin = studio.px(PIN_DP) / cell * cell
        private val sky: IntArray
        private val day = scene.day
        val tree = day.tree()
        private val painter = TreePainter(tree).apply { seeThrough() }
        private val card = WindTreeCards(studio, day, 0, 0)
        private val words = Words(side, side, cell) { WindTreeCards(it, day, 0, 0).words() }
        private val others = listOf("uv" to "FEELS LIKE", "uv" to "UV INDEX", "uv" to "HUMIDITY", "uv" to "VISIBILITY").zip(listOf("23°", "5", "64%", "16 km")).map { (head, value) ->
            Words(square, square, cell) {
                it.text(head.second, it.px(16f), it.px(23.3f), 13f, CardStudio.Faint, spacing = 1f, isHeading = true)
                it.text(value, it.px(16f), it.px(64f), 32f)
            }
        }
        private val header = Words(1080, pin, cell, isEasy = true) {
            it.textCentred(day.place.name, 540, it.px(72f), 32f)
            it.textCentred(scene.says, 540, it.px(104f), 18f, CardStudio.Muted)
        }
        private val light = Backlight()
        private val source = BackLightSource.of(day.scene).takeIf { !isOff }
        private val disc = SkyDisc.of(day.scene)
        private var cells = IntArray(0)
        val pixels get() = studio.pixels

        init {
            studio.sky(day.scene, day.place.name.hashCode())
            sky = studio.pixels.copyOf()
            tree.settle(if (scene.says.startsWith("-")) 1f else 9f)
            cells = card.paint(painter)
        }

        fun step(steps: Int) {
            tree.advance(steps)
            cells = card.paint(painter)
        }

        private fun put(words: Words, x: Int, y: Int) {
            for (r in max(0, pin - y) until min(words.high, studio.height - y)) for (c in 0 until words.wide) {
                val argb = words.argb[r * words.wide + c]
                if (argb != 0) studio.pixels[(y + r) * studio.width + x + c] = WidgetCanvas.over(studio.pixels[(y + r) * studio.width + x + c], argb)
            }
        }

        private fun glass(x: Int, y: Int, w: Int, h: Int): Boolean {
            val top = max(y, pin)
            if (y + h - top < 2 * cell || top >= studio.height) return false
            studio.glass(x, top, w, y + h - top, min(28f * studio.density, (y + h - top) / 2f))
            return true
        }

        /** Draws the page with the upper edge of the card at [at] dp. */
        fun draw(at: Float) {
            sky.copyInto(studio.pixels)
            val top = studio.px(at)
            for (k in 0..1) for (row in listOf(top - (square + gap) * (1 + k), top + side + gap + (square + gap) * k)) for (c in 0..1) {
                val x = left + c * (square + gap)
                if (glass(x, row, square, square)) put(others[(c + k * 2) % 4], x, row)
            }
            if (glass(left, top, side, side)) {
                tree(top)
                put(words, left, top)
            }
            put2(header)
        }

        private fun put2(words: Words) {
            for (i in words.argb.indices) if (words.argb[i] != 0) studio.pixels[i] = WidgetCanvas.over(studio.pixels[i], words.argb[i])
        }

        private fun tree(top: Int) {
            val n = card.columns
            val isLit = light.light(
                cells, checkNotNull(painter.behind), source, (disc.x * studio.width - left) / cell, (disc.y * studio.height - top) / cell, SkyDisc.RADIUS * 0.93f * studio.height / cell,
                cell / studio.density, card.clearOfLight
            )
            val over = light.over
            // Words on a card under the header begin below its title
            val from = max(0, pin + cell - top)
            for (r in from / cell until n - 1) for (c in 1 until n - 1) {
                val i = r * n + c
                if (!isLit) {
                    if (cells[i] != 0) rect(left + c * cell, top + r * cell) { WidgetCanvas.over(it, cells[i]) }
                    continue
                }
                val a = over[i * 4 + 3]
                if (a > 0f) rect(left + c * cell, top + r * cell) { under ->
                    fun part(shift: Int, k: Int) = min(((under ushr shift and 255) * (1f - a) + over[i * 4 + k] * 255f + 0.5f).toInt(), 255) shl shift
                    0xFF000000.toInt() or part(16, 0) or part(8, 1) or part(0, 2)
                }
            }
        }

        private inline fun rect(x: Int, y: Int, color: (Int) -> Int) {
            for (py in max(y, pin) until min(y + cell, studio.height)) for (px in x until x + cell) studio.pixels[py * studio.width + px] = color(studio.pixels[py * studio.width + px])
        }

        fun image() = studio.image()

        fun card(at: Float): BufferedImage {
            val top = max(studio.px(at), pin)
            return studio.image(left - 20, top - 60, side + 40, studio.px(at) + side - top + 80)
        }
    }

    private val asked get() = scenes.entries.filter { only == null || it.key in only }.flatMap { (name, scene) -> sizes.map { Triple(name, scene, it) } }

    private fun sizeOf(cell: Int) = if (cell % 2 == 0) "${cell / 2}x" else "${cell / 2f}x"

    @Test
    fun stills() {
        assumeTrue(out != null && System.getenv("BACKLIGHT_FILM") == null)
        checkNotNull(out).mkdirs()
        // A few at a time, or the test runs out of memory
        asked.chunked(4).forEach { some -> some.parallelStream().forEach { (name, scene, cell) ->
            val page = Page(scene, cell)
            val all by lazy { scene.at.map { page.draw(it); page.image() } }
            if (System.getenv("BACKLIGHT_CARD") != null) {
                // Only the card, where the tree has the disc behind it
                page.draw(scene.at[2])
                ImageIO.write(page.card(scene.at[2]), "png", File(out, "card-$name-${sizeOf(cell)}${if (isOff) "-off" else ""}.png"))
                return@forEach
            }
            val sheet = BufferedImage(all.sumOf { it.width + 30 } - 30, 2160, BufferedImage.TYPE_INT_RGB)
            all.forEachIndexed { i, one -> sheet.graphics.drawImage(one, i * 1110, 0, null) }
            ImageIO.write(sheet, "png", File(out, "still-$name-${sizeOf(cell)}${if (isOff) "-off" else ""}.png"))
        } }
    }

    @Test
    fun films() {
        assumeTrue(out != null && System.getenv("BACKLIGHT_FILM") != null)
        checkNotNull(out).mkdirs()
        asked.chunked(4).forEach { some -> some.parallelStream().forEach { (name, scene, cell) ->
            val page = Page(scene, cell)
            encode(File(out, "film-$name-${sizeOf(cell)}${if (isOff) "-off" else ""}.mp4")) { to ->
                for (frame in 0 until SECONDS * 60) {
                    page.step(2)
                    page.draw(way(scene.at, frame / 60f))
                    to(page.pixels)
                }
            }
        } }
    }

    /** From one place to the next, with a rest at each: a slow drag up, and all of the way back at the end. */
    private fun way(at: FloatArray, seconds: Float): Float {
        val stops = at.toList() + at.first()
        val each = SECONDS / (stops.size - 1f)
        val k = floor(seconds / each).toInt().coerceAtMost(stops.size - 2)
        val part = ((seconds - k * each) / (each * 0.72f)).coerceIn(0f, 1f)
        return stops[k] + (stops[k + 1] - stops[k]) * (0.5f - 0.5f * cos(part * PI.toFloat()))
    }

    private fun encode(file: File, draw: ((IntArray) -> Unit) -> Unit) {
        val ffmpeg = ProcessBuilder(
            "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "1080x2160", "-r", "60", "-i", "-",
            "-c:v", "libx264", "-crf", "16", "-preset", "fast", "-pix_fmt", "yuv420p", "-movflags", "+faststart", file.path
        ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val bytes = ByteBuffer.allocate(1080 * 2160 * 4).order(ByteOrder.LITTLE_ENDIAN)
        ffmpeg.outputStream.use { to ->
            draw { pixels ->
                bytes.clear()
                bytes.asIntBuffer().put(pixels)
                to.write(bytes.array())
            }
        }
        check(ffmpeg.waitFor() == 0)
    }

    private companion object {
        /** Where the pinned header ends on a phone with a status bar of 24 dp. */
        const val PIN_DP = 119f
        val SECONDS = System.getenv("BACKLIGHT_SECONDS")?.toInt() ?: 16
    }
}
