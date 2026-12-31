package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * The tree alone on plain glass. Set `TREE_PREVIEW_OUT` to a folder; `TREE_PREVIEW_PX` is the size of a cell
 * in pixels (5), `TREE_PREVIEW_ONLY` takes names, parted by commas, and `TREE_PREVIEW_FILM` a wind to film
 * as speed,gust,from,seconds, by `ffmpeg`.
 */
class TreePreview {
    private val out = System.getenv("TREE_PREVIEW_OUT")?.let(::File)
    private val px = System.getenv("TREE_PREVIEW_PX")?.toInt() ?: 5
    private val only = System.getenv("TREE_PREVIEW_ONLY")?.split(",")
    private val cell = px / DENSITY
    private val columns = ceil(CARD / cell).toInt()
    private val fine = if (px < 4) 1 else if (px < 7) 2 else 3

    private fun image(cells: IntArray) = BufferedImage(columns * px, columns * px, BufferedImage.TYPE_INT_RGB).also { image ->
        for (y in 0 until image.height) for (x in 0 until image.width) image.setRGB(x, y, over(GLASS, cells[y / px * columns + x / px]))
    }

    private fun over(base: Int, argb: Int): Int {
        val a = argb ushr 24
        return intArrayOf(16, 8, 0).sumOf { s -> ((base ushr s and 255) * (255 - a) + (argb ushr s and 255) * a) / 255 shl s }
    }

    /** A moment after a gust. */
    private fun gusted(speed: Float, from: Float, foliage: Foliage, snow: SnowFall = SnowFall.NONE) = LivingTree(TreeWind(speed, speed * 1.5f, from), foliage, snow).apply {
        settle(8f)
        wind.send(0.4f)
        settle(2f)
    }

    @Test
    fun pictures() {
        assumeTrue(out != null)
        val jobs = LinkedHashMap<String, () -> IntArray>()
        for (speed in listOf(0f, 3f, 8f, 14f, 25f)) {
            jobs["west-${speed.roundToInt()}"] = { leaves(gusted(speed, 270f, Foliage.SUMMER)) }
            jobs["masses-${speed.roundToInt()}"] = { IntArray(columns * columns).also { MassPainter(gusted(speed, 270f, Foliage.SUMMER)).paint(VIEW, columns, columns, cell, fine, DAY, it) } }
        }
        for ((name, from) in listOf("north" to 0f, "east" to 90f, "south" to 180f)) jobs["$name-14"] = { leaves(gusted(14f, from, Foliage.SUMMER)) }
        for ((name, foliage) in listOf("spring" to Foliage.SPRING, "autumn" to Foliage.AUTUMN, "winter" to Foliage.WINTER)) jobs[name] = { leaves(gusted(8f, 270f, foliage)) }
        jobs["snow"] = { leaves(gusted(3f, 270f, Foliage.WINTER, SnowFall(1f, -5f, 0.8f, 0.2f))) }
        out!!.mkdirs()
        jobs.entries.filter { only == null || it.key in only }.parallelStream().forEach { (name, paint) -> ImageIO.write(image(paint()), "png", File(out, "$name-px$px.png")) }
    }

    private fun leaves(tree: LivingTree) = IntArray(columns * columns).also { TreePainter(tree).paint(VIEW, columns, columns, cell, fine, DAY, it) }

    @Test
    fun film() {
        val asked = System.getenv("TREE_PREVIEW_FILM")
        assumeTrue(out != null && asked != null)
        val (speed, gust, from, seconds) = asked!!.split(",").map { it.toFloat() }
        val tree = LivingTree(TreeWind(speed, gust, from))
        tree.settle(10f)
        if (gust > speed) tree.wind.send(1.5f)
        val crew = Crew(5)
        val painter = TreePainter(tree, crew)
        val cells = IntArray(columns * columns)
        val side = columns * px
        val film = ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "bgr0", "-s", "${side}x$side", "-r", "30", "-i", "-", "-vf", "pad=ceil(iw/2)*2:ceil(ih/2)*2", "-c:v", "libx264", "-crf", "16", "-pix_fmt", "yuv420p", File(out, "film.mp4").path)
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val bytes = ByteBuffer.allocate(side * side * 4).order(ByteOrder.LITTLE_ENDIAN)
        film.outputStream.use { to ->
            repeat((seconds * 30).toInt()) {
                tree.advance(4)
                painter.paint(VIEW, columns, columns, cell, fine, DAY, cells)
                bytes.clear()
                bytes.asIntBuffer().put((image(cells).raster.dataBuffer as DataBufferInt).data)
                to.write(bytes.array())
            }
        }
        check(film.waitFor() == 0)
        crew.close()
    }

    private companion object {
        const val DENSITY = 2.75f
        const val CARD = 352.7f
        const val GLASS = 0x2B4A6B
        val DAY = RoomLight(1f, 1f, 1f, 1f)
        val VIEW = TreeView(238f, 287f, 11.0f)
    }
}
