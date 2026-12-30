package com.sleetweather.core.shaders.wardrobe

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The wardrobe without a phone. Skipped unless WARDROBE_OUT names a folder. */
class WardrobePreview {
    private val out = System.getenv("WARDROBE_OUT")?.takeIf { it.isNotEmpty() }?.let(::File)

    private fun save(cells: IntArray, columns: Int, zoom: Int, ground: Int, name: String) {
        val rows = cells.size / columns
        val image = BufferedImage(columns * zoom, rows * zoom, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until rows * zoom) for (x in 0 until columns * zoom) {
            val c = cells[y / zoom * columns + x / zoom]
            image.setRGB(x, y, over(ground, c))
        }
        ImageIO.write(image, "png", File(checkNotNull(out), "$name.png").apply { parentFile?.mkdirs() })
    }

    private fun over(a: Int, b: Int): Int {
        val t = (b ushr 24) / 255f
        fun part(s: Int) = ((a shr s and 0xFF) * (1 - t) + (b shr s and 0xFF) * t).toInt() shl s
        return part(16) or part(8) or part(0)
    }

    @Test
    fun still() {
        assumeTrue(out != null)
        tops("tshirt", Top3D(Cuts.TSHIRT, TShirtLook, 3))
        tops("jacket", Top3D(Cuts.JACKET, JacketLook, 3))
        for ((name, cut) in listOf("pants" to Pants3D.CHINOS, "shorts" to Pants3D.SHORTS)) {
            val pants = Pants3D(cut, 3, 0.10f)
            repeat(480) { pants.cloth.step() }
            println("$name points ${pants.cloth.count} stretched ${pants.cloth.mostStretched()}, fastest ${pants.cloth.fastest}")
            picture(name) { pants.follow(); pants.draw(it) }
        }
    }

    private fun wardrobe(cut: TopCut, look: TopLook, width: Float, height: Float): Wardrobe {
        val top = Top3D(cut, look, 3)
        val pants = Pants3D(Pants3D.CHINOS, 3, 0.10f)
        top.hang(width / 2f, 0.47f, 0.15f)
        pants.hang(width / 2f, 0.47f, 0.045f)
        val shoes = listOf(Shoes.looseSneaker(1), Shoes.looseSneaker(-1))
        shoes[0].place(width * 0.30f, height - 0.047f, 0.25f, Shoes.turned(0.25f, 0f))
        shoes[1].place(width * 0.70f, height - 0.047f, 0.24f, Shoes.turned(0.4f, 0f))
        return Wardrobe(top, pants, shoes).apply { walls(width, height) }
    }

    @Test
    fun films() {
        assumeTrue(out != null)
        val dp = 0.0046f
        val width = 171f * dp
        val height = 352f * dp
        val px = 5
        val columns = 470 / px
        val rows = 968 / px
        val canvas = LifeCanvas()
        canvas.size(columns, rows, 3)
        val cells = IntArray(columns * rows)
        for ((name, cut, look) in listOf(Triple("tee", Cuts.TSHIRT, TShirtLook as TopLook), Triple("jacket", Cuts.JACKET, JacketLook))) {
            val w = wardrobe(cut, look, width, height)
            w.advance(240, 0f, 1f, 0f)
            w.wake()
            val sheet = BufferedImage(columns * 3 * 9, rows * 3, BufferedImage.TYPE_INT_RGB)
            var bumps = 0
            w.tumble.bumped = Bumped { _, _, _ -> bumps++ }
            val log = StringBuilder()
            for (f in 0 until 9 * 12) {
                val t = f / 60f
                // 30 degrees to the right, then to the left, then upright
                val lean = when { t < 0.7f -> 30f; t < 1.3f -> -30f; else -> 0f } * (PI / 180.0).toFloat()
                w.advance(2, kotlin.math.sin(lean), kotlin.math.cos(lean), 0f)
                if (f % 12 == 0) {
                    canvas.begin(2.75f / px / dp, 0f, 0f, 0.1f)
                    w.draw(canvas)
                    canvas.finish(LifeLight(), cells)
                    val g = sheet.createGraphics()
                    for (y in 0 until rows) for (x in 0 until columns) {
                        g.color = java.awt.Color(over(0x3E71A3, cells[y * columns + x]))
                        g.fillRect((f / 12 * columns + x) * 3, y * 3, 3, 3)
                    }
                    log.append(" %.2f/%.2f".format(w.top.cloth.mostStretched(), kotlin.math.sqrt(w.top.cloth.fastest)))
                }
            }
            println("$name bumps $bumps, stretch/speed$log")
            ImageIO.write(sheet, "png", File(checkNotNull(out), "film-$name.png"))
        }
    }

    @Test
    fun shoes() {
        assumeTrue(out != null)
        val canvas = LifeCanvas()
        for ((size, px) in listOf("a" to 5, "b" to 2)) {
            val columns = 480 / px
            val rows = 560 / px
            canvas.size(columns, rows, if (px == 5) 3 else 1)
            val cells = IntArray(columns * rows)
            canvas.begin(2.75f / px / 0.0046f, 0f, 0f, 0.1f)
            val poses = listOf(
                Shoes.turned(0.25f, 0f) to floatArrayOf(0.2f, 0.16f), Shoes.turned(0.6f, 0f) to floatArrayOf(0.56f, 0.16f),
                Shoes.turned(3.5f, 0f) to floatArrayOf(0.2f, 0.4f), Shoes.turned(-1.2f, 0f) to floatArrayOf(0.56f, 0.4f),
                Shoes.turned(-1.57f, 0f, 1.45f) to floatArrayOf(0.15f, 0.72f), Shoes.turned(-1.57f, 0f, 1.45f) to floatArrayOf(0.27f, 0.72f),
                Shoes.turned(0.2f, 2f) to floatArrayOf(0.56f, 0.7f)
            )
            poses.forEachIndexed { i, (m, at) ->
                val shoe = Shoes.sneaker(if (i == 5) -1 else 1)
                shoe.turn(m, at[0], at[1], 0.1f)
                shoe.draw(canvas)
            }
            canvas.finish(LifeLight(), cells)
            save(cells, columns, px * 2, 0x3E71A3, "shoes-$size")
        }
    }

    private fun tops(name: String, top: Top3D) {
        val t0 = System.nanoTime()
        repeat(480) { top.cloth.step() }
        val t1 = System.nanoTime()
        println("$name points ${top.cloth.count} links ${top.cloth.links.a.size} step ${(t1 - t0) / 480 / 1000} us, stretched ${top.cloth.mostStretched()}, fastest ${top.cloth.fastest}")
        picture(name) { top.follow(); top.draw(it) }
    }

    private fun picture(name: String, draw: (LifeCanvas) -> Unit) {
        val canvas = LifeCanvas()
        for ((size, px) in listOf("a" to 5, "b" to 2)) {
            val columns = 470 / px
            val rows = 560 / px
            canvas.size(columns, rows, if (px == 5) 3 else 1)
            val cells = IntArray(columns * rows)
            var t = System.nanoTime()
            repeat(20) {
                t = System.nanoTime()
                canvas.begin(2.75f / px / 0.0046f, columns / 2f, 60f / px, 0.1f)
                draw(canvas)
                canvas.finish(LifeLight(), cells)
            }
            println("picture ${(System.nanoTime() - t) / 1000} us")
            save(cells, columns, px * 2, 0x3E71A3, "$name-$size")
        }
    }
}
