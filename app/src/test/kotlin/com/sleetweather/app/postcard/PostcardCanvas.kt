package com.sleetweather.app.postcard

import androidx.compose.ui.graphics.toArgb
import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.app.widget.TextMask
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.app.widget.WidgetGlyphs
import com.sleetweather.core.designsystem.PixelWeatherIconPalette
import com.sleetweather.core.designsystem.pixelTinyIconGrid
import com.sleetweather.core.designsystem.pixelWeatherIconGrid
import com.sleetweather.core.model.HourlyIconKind
import com.sleetweather.core.shaders.bayer8
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.font.FontRenderContext
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow

/**
 * A picture in whole cells: everything on a postcard, letters included, stands on this one grid. It becomes
 * pixels only in [enlarged], by a whole number, so nothing is ever smoothed.
 */
internal class PostcardCanvas(val columns: Int, val rows: Int, val cells: IntArray = IntArray(columns * rows)) {

    operator fun get(x: Int, y: Int): Int = if (x in 0 until columns && y in 0 until rows) cells[y * columns + x] else 0

    /** Lays [argb] over a cell. */
    fun put(x: Int, y: Int, argb: Int) {
        if (x !in 0 until columns || y !in 0 until rows || argb ushr 24 == 0) return
        cells[y * columns + x] = WidgetCanvas.over(cells[y * columns + x], argb)
    }

    fun rect(left: Int, top: Int, width: Int, height: Int, argb: Int) {
        for (y in top until top + height) for (x in left until left + width) put(x, y, argb)
    }

    fun blit(picture: IntArray, width: Int, left: Int, top: Int, clip: Box = Box(0, 0, columns, rows)) {
        for (i in picture.indices) {
            val x = left + i % width
            val y = top + i / width
            if (x in clip.left until clip.right && y in clip.top until clip.bottom) put(x, y, picture[i])
        }
    }

    // Text

    class Line(val mask: TextMask, private val dot: Int) {
        val width get() = mask.width * dot
        private fun rowsWithInk() = (0 until mask.height).filter { y -> (0 until mask.width).any { mask.at(it, y) > 127 } }

        /** How far the ink reaches above the baseline. */
        val ascent: Int get() = rowsWithInk().firstOrNull()?.let { (mask.baseline - it) * dot } ?: 0

        inline fun cells(left: Int, baseline: Int, put: (Int, Int) -> Unit) {
            for (y in 0 until mask.height * dotSize) for (x in 0 until mask.width * dotSize) {
                if (mask.at(x / dotSize, y / dotSize) > 127) put(left + x, baseline - mask.baseline * dotSize + y)
            }
        }

        val dotSize get() = dot
    }

    /** Letters in [argb]; [shadow] is one step down and to the right, as in the app's header. */
    fun draw(line: Line, left: Int, baseline: Int, argb: Int, shadow: Int = 0, drop: Int = 1) {
        if (shadow != 0) line.cells(left, baseline) { x, y -> put(x + drop, y + drop, shadow) }
        line.cells(left, baseline) { x, y -> put(x, y, argb) }
    }

    // Icons

    fun weatherIcon(kind: HourlyIconKind, left: Int, top: Int, dot: Int = 1) = pixelWeatherIconGrid(kind).forEachIndexed { y, row ->
        row.forEachIndexed { x, c -> PixelWeatherIconPalette[c]?.let { rect(left + x * dot, top + y * dot, dot, dot, it.toArgb()) } }
    }

    fun tinyIcon(rows: List<String>, left: Int, top: Int, argb: Int, dot: Int = 1) = rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, c ->
            val share = when (c) { 'W', 'Y' -> 255; 'C' -> 184; 'B' -> 140; else -> 0 }
            if (share > 0) rect(left + x * dot, top + y * dot, dot, dot, WidgetCanvas.faded(argb, share))
        }
    }

    fun tinyIcon(name: String, left: Int, top: Int, argb: Int, dot: Int = 1) = tinyIcon(pixelTinyIconGrid(name), left, top, argb, dot)

    // Glass

    /**
     * Glass over what is drawn so far: the app's own optics (`PIXEL_LIQUID_GLASS_AGSL` for buttons, its panel
     * branch with [frost]), worked out for each cell. [cellDp] is how large a cell is on the phone.
     */
    fun glass(box: Box, radius: Float, frost: Int = 0, most: Float = 0.39f, tint: Float = 0f, fold: Float = 0.6f, cellDp: Float = 1f) {
        val behind = if (frost > 0) softened(frost) else cells.copyOf()
        val halfW = box.width / 2f
        val halfH = box.height / 2f
        val r = radius.coerceAtMost(minOf(halfW, halfH))
        val gradR = (radius * 5f / 3f).coerceAtMost(minOf(halfW, halfH))
        val bevel = 0.6f * r
        for (y in box.top until box.bottom) for (x in box.left until box.right) {
            val px = x + 0.5f - box.left - halfW
            val py = y + 0.5f - box.top - halfH
            val d = distance(px, py, halfW, halfH, r).first
            if (d > 0f) continue
            val (_, nx, ny) = distance(px, py, halfW, halfH, gradR)
            val u = (-d / bevel.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val shift = -(fold * (1f - u).pow(3) * bevel)
            val sx = (x + 0.5f - 0.04f * px + nx * shift).toInt().coerceIn(box.left, box.right - 1)
            val sy = (y + 0.5f - 0.04f * py + ny * shift).toInt().coerceIn(box.top, box.bottom - 1)
            val c = behind[sy.coerceIn(0, rows - 1) * columns + sx.coerceIn(0, columns - 1)]
            var cr = (c ushr 16 and 0xFF) / 255f
            var cg = (c ushr 8 and 0xFF) / 255f
            var cb = (c and 0xFF) / 255f
            val luma = 0.2126f * cr + 0.7152f * cg + 0.0722f * cb
            val target: Float
            val chroma: Float
            if (frost > 0) {
                target = 0.105f + (most - 0.105f) * luma * (1.7f - 0.7f * luma)
                chroma = 0.95f
            } else {
                val crystal = 0.1244f + luma * (0.9976f - 0.3961f * luma)
                val knee = 0.6f * most
                target = if (crystal <= knee) crystal else knee + (most - knee) * (1f - exp(-(crystal - knee) / (most - knee)))
                chroma = 1.1f
            }
            cr = target + chroma * (cr - luma); cg = target + chroma * (cg - luma); cb = target + chroma * (cb - luma)
            cr += (0.137f - cr) * tint; cg += (0.161f - cg) * tint; cb += (0.196f - cb) * tint
            // The faint glint along the top and the bottom, in steps
            val lobe = abs(ny).pow(2.5f)
            val stepped = ((lobe * 4f + bayer8(x, y)).toInt()) / 4f
            val edge = when { -d <= 1.2f -> 0.015f + 0.26f * stepped + 0.05f; -d <= 2.3f -> 0.06f * stepped; else -> 0f }
            cells[y * columns + x] = argb(cr + edge * 0.92f, cg + edge * 0.96f, cb + edge)
        }
    }

    private fun distance(px: Float, py: Float, bx: Float, by: Float, r: Float): Triple<Float, Float, Float> {
        val sx = if (px >= 0) 1f else -1f
        val sy = if (py >= 0) 1f else -1f
        val qx = abs(px) - (bx - r)
        val qy = abs(py) - (by - r)
        if (qx > 0f || qy > 0f) {
            val mx = maxOf(qx, 0f)
            val my = maxOf(qy, 0f)
            val l = hypot(mx, my).coerceAtLeast(1e-5f)
            return Triple(l - r, sx * mx / l, sy * my / l)
        }
        return Triple(maxOf(qx, qy) - r, if (qx > qy) sx else 0f, if (qx > qy) 0f else sy)
    }

    /** All of the picture through three box blurs. */
    fun softened(radius: Int): IntArray {
        var from = cells.copyOf()
        repeat(3) { from = boxed(boxed(from, radius, isRow = true), radius, isRow = false) }
        return from
    }

    private fun boxed(from: IntArray, radius: Int, isRow: Boolean): IntArray {
        val out = IntArray(from.size)
        val length = if (isRow) columns else rows
        for (line in 0 until if (isRow) rows else columns) {
            fun at(i: Int) = i.coerceIn(0, length - 1).let { if (isRow) from[line * columns + it] else from[it * columns + line] }
            var r = 0; var g = 0; var b = 0
            for (i in -radius..radius) at(i).let { r += it ushr 16 and 0xFF; g += it ushr 8 and 0xFF; b += it and 0xFF }
            val n = 2 * radius + 1
            for (i in 0 until length) {
                val c = (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or b / n
                if (isRow) out[line * columns + i] = c else out[i * columns + line] = c
                at(i + radius + 1).let { r += it ushr 16 and 0xFF; g += it ushr 8 and 0xFF; b += it and 0xFF }
                at(i - radius).let { r -= it ushr 16 and 0xFF; g -= it ushr 8 and 0xFF; b -= it and 0xFF }
            }
        }
        return out
    }

    // Out

    /** One cell to [scale] by [scale] pixels. */
    fun enlarged(scale: Int): BufferedImage {
        val image = BufferedImage(columns * scale, rows * scale, BufferedImage.TYPE_INT_RGB)
        val row = IntArray(columns * scale)
        for (y in 0 until rows) {
            for (x in row.indices) row[x] = cells[y * columns + x / scale]
            for (i in 0 until scale) image.setRGB(0, y * scale + i, row.size, 1, row, 0, row.size)
        }
        return image
    }

    fun save(file: File, scale: Int) {
        file.absoluteFile.parentFile!!.mkdirs()
        ImageIO.write(enlarged(scale), "png", file)
    }

    companion object {
        fun argb(r: Float, g: Float, b: Float): Int {
            fun channel(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            return (0xFF shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
        }
    }
}

internal data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/** The app's three fonts, always one dot to a whole number of cells. */
internal object PostcardType {
    private val glyphs = WidgetGlyphs(PreviewOutlines)
    private val known = HashMap<Triple<String, WidgetFace, Int>, TextMask>()

    /** DotGothic16, the app's pixel font. */
    fun pixel(text: String, dot: Int = 1) =
        PostcardCanvas.Line(known.getOrPut(Triple(text, WidgetFace.PIXEL, 16)) { glyphs.mask(text, WidgetFace.PIXEL, 16f, isSmooth = false) }, dot)

    /** Inter cut into cells, as the large header of the main screen. */
    fun large(text: String, em: Int, face: WidgetFace = WidgetFace.REGULAR) =
        PostcardCanvas.Line(known.getOrPut(Triple(text, face, em)) { glyphs.mask(text, face, em.toFloat(), isSmooth = false) }, 1)

    /** Whether Inter has all letters. Others, such as Japanese, are set in the pixel font. */
    fun isInter(text: String): Boolean = inter.canDisplayUpTo(text) < 0

    /** The city's name in at most [room] cells, in the first size of Inter that fits, or in whole dots of the pixel font. */
    fun name(text: String, room: Int, sizes: List<Int>, face: WidgetFace = WidgetFace.REGULAR): PostcardCanvas.Line {
        if (!isInter(text)) return listOf(3, 2, 1).filter { it * 16 <= sizes.first() + 8 }.map { pixel(text, it) }.let { all -> all.firstOrNull { it.width <= room } ?: all.last() }
        return sizes.map { large(text, it, face) }.let { all -> all.firstOrNull { it.width <= room } ?: all.last() }
    }

    /** Silkscreen, as on the map: figures five cells high. Other alphabets than Latin are not in it. */
    fun tiny(text: String, dot: Int = 1): PostcardCanvas.Line = PostcardCanvas.Line(known.getOrPut(Triple(text, WidgetFace.PIXEL, 8)) {
        val outline = silkscreen.createGlyphVector(context, text)
        val image = BufferedImage(outline.logicalBounds.width.toInt() + 4, 12, BufferedImage.TYPE_INT_ARGB)
        image.createGraphics().run {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            color = Color.WHITE
            fill(outline.getOutline(1f, 9f))
            dispose()
        }
        TextMask.trimmed(image.width, image.height, 9) { x, y -> if (image.getRGB(x, y) ushr 24 > 127) 255 else 0 }
    }, dot)

    private val fonts = listOf(File("../core/designsystem/src/main/res/font"), File("core/designsystem/src/main/res/font")).first { it.isDirectory }
    private val silkscreen = Font.createFont(Font.TRUETYPE_FONT, fonts.resolve("silkscreen_regular.ttf")).deriveFont(8f)
    val inter: Font = Font.createFont(Font.TRUETYPE_FONT, fonts.resolve("inter_var.ttf"))
    private val context = FontRenderContext(AffineTransform(), true, true)
}
