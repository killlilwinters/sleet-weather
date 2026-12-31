package com.sleetweather.app.wear

import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Films of the wardrobe, 60 pictures a second, by `ffmpeg`. Skipped unless WEAR_PREVIEW_OUT names a folder. */
class WardrobeFilms {
    private val out = System.getenv("WEAR_PREVIEW_OUT")?.let(::File)

    /** What the phone feels at a moment, in g: to the right, down and to the viewer. */
    private fun interface Hand {
        fun at(t: Float, to: FloatArray)
    }

    private fun smooth(from: Float, to: Float, t: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    /** A lean of so many degrees that is taken and given up as a wrist does it. */
    private fun lean(t: Float, vararg turns: Pair<Float, Float>): Float {
        var angle = 0f
        for ((from, degrees) in turns) angle += (degrees - angle) * smooth(from, from + 0.35f, t)
        return angle * PI.toFloat() / 180f
    }

    private val tilt = Hand { t, to ->
        val a = lean(t, 0.6f to 32f, 2.0f to -32f, 3.4f to 0f)
        to[0] = sin(a); to[1] = cos(a); to[2] = 0f
    }

    private val shake = Hand { t, to ->
        val hard = smooth(0.6f, 0.75f, t) * (1f - smooth(1.9f, 2.1f, t))
        val a = lean(t, 2.6f to 14f, 3.4f to 0f)
        to[0] = sin(a) + 2.3f * hard * sin(t * 2f * PI.toFloat() * 3.4f)
        to[1] = cos(a) - 1.3f * hard * (0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 3.4f + 1.1f))
        to[2] = 0.7f * hard * sin(t * 2f * PI.toFloat() * 2.3f)
    }

    /** Cards side by side under the same hand, each with its own sky. [size] gives width and height in dp for a moment. */
    private fun film(name: String, seconds: Float, days: List<WearDay>, hand: Hand, size: (Float) -> Pair<Float, Float> = { WearCards.CELL to WearCards.WIDTH }) {
        assumeTrue(out != null)
        val most = (0..100).map { size(seconds * it / 100f) }
        val studios = days.map { day ->
            val studio = CardStudio(1080, 2160)
            studio.sky(day.scene, day.snapshot.location.name.hashCode())
            studio
        }
        val margin = 35
        val left = 55
        val top = 825
        val w = (studios[0].px(most.maxOf { it.first }) + 2 * margin) / 2 * 2
        val h = (studios[0].px(most.maxOf { it.second }) + 2 * margin) / 2 * 2
        val clothes = days.map { Clothes(it.plan.wardrobe()) }
        val folder = File(out, "wardrobe/films").apply { mkdirs() }
        fun movie(file: String, filter: String) = ProcessBuilder(
            "ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgra", "-s", "${w * days.size}x$h", "-r", "60", "-i", "-",
            "-vf", filter, "-c:v", "libx264", "-crf", "14", "-preset", "fast", "-pix_fmt", "yuv420p", "-movflags", "+faststart", File(folder, file).path
        ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val plain = movie("$name.mp4", "null")
        val large = movie("$name-2x.mp4", "scale=iw*2:ih*2:flags=neighbor")
        val skies = studios.map { it.pixels.copyOf() }
        val bases = arrayOfNulls<IntArray>(days.size)
        val pull = FloatArray(3)
        var last = 0f to 0f
        for (c in clothes) { val s = size(0f); c.shape(WearCards.CELL, s.first, s.second); c.settle() }
        val bytes = ByteBuffer.allocate(w * days.size * h * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in 0 until (seconds * 60).toInt()) {
            val t = f / 60f
            val now = size(t)
            hand.at(t, pull)
            days.indices.toList().parallelStream().forEach { i ->
                val studio = studios[i]
                val c = clothes[i]
                val cards = WearCards(studio, days[i].plan, left, top, RoomLight.of(days[i].scene))
                c.shape(WearCards.CELL, now.first, now.second)
                if (now != last || bases[i] == null) {
                    skies[i].copyInto(studio.pixels)
                    studio.glass(left, top, studio.px(now.first), studio.px(now.second))
                    cards.wordsAt(days[i].plan, c.folded)
                    if (now.first > WearCards.WIDTH - 2f) cards.nextHours()
                    bases[i] = studio.pixels.copyOf()
                } else bases[i]!!.copyInto(studio.pixels)
                c.advance(2, pull[0], pull[1], pull[2])
                cards.clothes(c, now.first, now.second)
            }
            last = now
            bytes.clear()
            val ints = bytes.asIntBuffer()
            for (y in 0 until h) for (s in studios) ints.put(s.pixels, (top - margin + y) * s.width + left - margin, w)
            plain.outputStream.write(bytes.array())
            large.outputStream.write(bytes.array())
        }
        for (m in listOf(plain, large)) { m.outputStream.close(); check(m.waitFor() == 0) }
    }

    @Test
    fun tilt() = film("tilt-shirt-and-jacket", 8f, listOf(WearDays.dusk, WearDays.windy), tilt)

    @Test
    fun tiltRain() = film("tilt-rain-and-frost", 8f, listOf(WearDays.rain, WearDays.frost), tilt)

    @Test
    fun shake() = film("shake", 7f, listOf(WearDays.windy, WearDays.snow), shake)

    /** The same hand for a jacket and a T-shirt, for the difference between what they are made of. */
    @Test
    fun shakeMaterials() = film("shake-jacket-and-shirt", 7f, listOf(WearDays.windy, WearDays.dusk), shake)

    @Test
    fun resize() = film("resize", 9f, listOf(WearDays.windy), { t, to -> to[0] = sin(lean(t, 4.4f to 12f, 5.2f to 0f)); to[1] = 1f; to[2] = 0f }) { t ->
        val tall = smooth(0.8f, 1.9f, t) * (1f - smooth(7.0f, 8.0f, t))
        val wide = smooth(3.6f, 4.4f, t) * (1f - smooth(6.0f, 6.8f, t))
        (WearCards.CELL + (WearCards.WIDTH - WearCards.CELL) * wide) to (WearCards.CELL + (WearCards.WIDTH - WearCards.CELL) * tall)
    }

    @Test
    fun resizeWarm() = film("resize-hot-and-change", 5f, listOf(WearDays.hot, WearDays.change), { _, to -> to[0] = 0f; to[1] = 1f; to[2] = 0f }) { t ->
        WearCards.CELL to (WearCards.CELL + (WearCards.WIDTH - WearCards.CELL) * smooth(0.6f, 1.6f, t) * (1f - smooth(3.6f, 4.5f, t)))
    }

    /** Pulled from small to tall and back, with a stop half way, and once more in one go: the umbrella gets longer with the card. */
    @Test
    fun umbrellaPulled() = film("umbrella-pulled", 10f, listOf(WearDays.wet[1], WearDays.wet[3]), { _, to -> to[0] = 0f; to[1] = 1f; to[2] = 0f }) { t ->
        val tall = 0.5f * smooth(0.6f, 1.6f, t) + 0.5f * smooth(2.2f, 3.2f, t) - smooth(5.0f, 6.6f, t) + smooth(7.4f, 7.9f, t) - smooth(9.0f, 9.5f, t)
        WearCards.CELL to (WearCards.CELL + (WearCards.WIDTH - WearCards.CELL) * tall)
    }

    @Test
    fun umbrellaShaken() = film("umbrella-lean-and-shake", 11f, listOf(WearDays.wet[0], WearDays.wet[2], WearDays.wet[3]), { t, to ->
        val hard = smooth(5.6f, 5.75f, t) * (1f - smooth(6.9f, 7.1f, t))
        val a = lean(t, 0.6f to -32f, 2.2f to 32f, 3.8f to 0f)
        to[0] = sin(a) + 2.3f * hard * sin(t * 2f * PI.toFloat() * 3.4f)
        to[1] = cos(a) - 1.3f * hard * (0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 3.4f + 1.1f))
        to[2] = 0.7f * hard * sin(t * 2f * PI.toFloat() * 2.3f)
    }, { WearCards.CELL to WearCards.WIDTH })
}
