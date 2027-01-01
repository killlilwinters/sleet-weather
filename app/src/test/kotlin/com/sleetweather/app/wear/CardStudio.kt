package com.sleetweather.app.wear

import com.sleetweather.app.widget.PreviewOutlines
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.app.widget.WidgetFace
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import java.awt.image.BufferedImage
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Cards of the main screen without a phone: the city's sky by [StillSky], the glass by the same steps as
 * `PixelLiquidGlassCard` (one blurred copy of the sky, frost, stepped rim) and the app's own fonts at the
 * sizes and heights of `MetricCards`. For design studies; it leaves out the sun's light in the glass.
 */
internal class CardStudio(val width: Int, val height: Int, val density: Float = 2.75f, val cell: Int = 5, val isEasy: Boolean = false) {
    val pixels = IntArray(width * height)
    private var blurred = Blur(1, 1, FloatArray(3))

    fun px(dp: Float): Int = (dp * density).roundToInt()

    // A screenshot in place of a sky

    /**
     * Takes a [shot] of the app and gives the glass of new cards what is really behind the ones in it: the sky
     * is read from [cards], left, top, width and height of glass in the shot, between their words, and freed
     * of its frost. [busy] are places with pictures that must not be taken for glass.
     */
    fun page(shot: BufferedImage, cards: List<IntArray>, busy: List<IntArray> = emptyList()) {
        for (y in 0 until height) for (x in 0 until width) pixels[y * width + x] = shot.getRGB(x, y) or (0xFF shl 24)
        val x0 = cards.minOf { it[0] }
        val y0 = cards.minOf { it[1] }
        val w = cards.maxOf { it[0] + it[2] } - x0
        val h = cards.maxOf { it[1] + it[3] } - y0
        underGlass = GlassReader.read(pixels, width, x0, y0, w, h, cards, busy)
        underLeft = x0
        underTop = y0
        underWidth = w
    }

    private var underGlass = FloatArray(0)
    private var underLeft = 0
    private var underTop = 0
    private var underWidth = 0

    fun glassOnPage(left: Int, top: Int, w: Int, h: Int) = glass(left, top, w, h, 28f * density) { x, y, out ->
        val i = ((y - underTop) * underWidth + x - underLeft) * 3
        for (c in 0..2) out[c] = underGlass[i + c]
    }

    // Sky and glass

    fun sky(scene: WeatherSceneState, seed: Int, pageHeight: Int = height, hasDisc: Boolean = true) {
        val columns = (width + cell - 1) / cell
        val rows = (pageHeight + cell - 1) / cell
        val cells = StillSky.paint(scene, StillSkyView(columns, rows, unit = cell / 5f, seed = seed, hasDisc = hasDisc))
        for (y in 0 until height) for (x in 0 until width) pixels[y * width + x] = cells[y / cell * columns + x / cell]
        // As the app: into 180 x 360, and blurred there
        val low = Blur.of(cells, columns, rows, cell, width, pageHeight)
        blurred = low
    }

    /** [strength] of the frost and its colors are those of the card's shader at a glass opacity of 0. */
    fun glass(left: Int, top: Int, w: Int, h: Int, radius: Float = 28f * density) = glass(left, top, w, h, radius) { x, y, out -> blurred.at(x, y, out) }

    fun glass(left: Int, top: Int, w: Int, h: Int, radius: Float, behind: (Int, Int, FloatArray) -> Unit) {
        val step = cell.toFloat()
        IntStream.range(0, h).parallel().forEach { y -> val rgb = FloatArray(3); for (x in 0 until w) {
            if (left + x !in 0 until width || top + y !in 0 until height) continue
            val cx = (floor(x / step) + 0.5f) * step - w / 2f
            val cy = (floor(y / step) + 0.5f) * step - h / 2f
            val sx = if (cx >= 0) 1f else -1f
            val sy = if (cy >= 0) 1f else -1f
            val qx = abs(cx) - (w / 2f - radius)
            val qy = abs(cy) - (h / 2f - radius)
            val d: Float
            var nx = 0f
            var ny = 0f
            if (qx > 0f || qy > 0f) {
                val mx = max(qx, 0f)
                val my = max(qy, 0f)
                val l = hypot(mx, my)
                d = l - radius
                nx = sx * mx / l
                ny = sy * my / l
            } else {
                d = max(qx, qy) - radius
                if (qx > qy) nx = sx else ny = sy
            }
            if (d > 0f) continue
            behind(left + x, top + y, rgb)
            val tint = 0x28 / 255f
            val alpha = 0.20f + tint * 0.36f
            fun frost(base: Float, own: Int, under: Float) = (base + (own / 255f - base) * tint * 0.82f) * alpha + under * (1f - alpha)
            var r = frost(0.10f, 0x1B, rgb[0])
            var g = frost(0.14f, 0x29, rgb[1])
            var b = frost(0.19f, 0x36, rgb[2])
            val depth = max(-d, 0f)
            val outer = if (depth <= max(step * 1.25f, density * 0.85f)) 1f else 0f
            val rimPx = max(1.8f * density, step * 2.5f)
            val mask = ((depth - rimPx) / (step * 0.35f - rimPx)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
            val lobe = max(-0.70710678f * (nx + ny), 0f).pow(4) + 0.65f * max(0.70710678f * (nx + ny), 0f).pow(4)
            val rim = outer * (0.08f + 0.42f * lobe) + mask * lobe * 0.28f
            r = 0.90f * rim + r * (1f - rim)
            g = 0.95f * rim + g * (1f - rim)
            b = rim + b * (1f - rim)
            pixels[(top + y) * width + left + x] = argb(r, g, b)
        } }
    }

    // What is on it

    fun put(x: Int, y: Int, color: Int) {
        if (x in 0 until width && y in 0 until height) pixels[y * width + x] = WidgetCanvas.over(pixels[y * width + x], color)
    }

    fun rect(left: Int, top: Int, w: Int, h: Int, color: Int) {
        for (y in top until top + h) for (x in left until left + w) put(x, y, color)
    }

    /** One of the string grids, [dot] pixels to a cell. */
    fun grid(rows: List<String>, left: Int, top: Int, dot: Int, alpha: Int = 255, one: Int? = null) = rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, c ->
            (if (one != null && c != '.') one else GarmentIcons.Palette[c])?.let { rect(left + x * dot, top + y * dot, dot, dot, WidgetCanvas.faded(it, alpha)) }
        }
    }

    fun widthOf(text: String, dp: Float, spacing: Float = 0f): Int = spans(text.replace('\u00a0', ' ')).sumOf { (part, scale) ->
        (PreviewOutlines.advance(part, face, dp * density * scale * ease) + spacing * density * part.length).toDouble()
    }.roundToInt()

    /** A line as Compose sets it; AM and PM are small. */
    fun text(text: String, left: Int, baseline: Int, dp: Float, color: Int = Primary, spacing: Float = 0f, isHeading: Boolean = false) {
        var at = left.toFloat()
        val face = if (isHeading) WidgetFace.PIXEL else face
        val ease = if (isHeading) 1f else ease
        for ((part, scale) in spans(text.replace('\u00a0', ' '))) {
            val size = dp * density * scale * ease
            for (piece in if (spacing > 0f) part.map { it.toString() } else listOf(part)) {
                if (piece.isBlank()) { at += PreviewOutlines.advance(piece, face, size) + spacing * density; continue }
                val whole = floor(at)
                val mask = PreviewOutlines.fill(piece, face, size, at - whole)
                for (y in 0 until mask.height) for (x in 0 until mask.width) {
                    val coverage = mask.at(x, y)
                    if (coverage > 0) put(whole.toInt() + x, baseline - mask.baseline + y, WidgetCanvas.faded(color, coverage))
                }
                at += PreviewOutlines.advance(piece, face, size) + spacing * density
            }
        }
    }

    /** Smaller where it would be wider than [room]. */
    fun fitted(text: String, left: Int, baseline: Int, dp: Float, room: Int, color: Int = Primary, spacing: Float = 0f, isHeading: Boolean = false) {
        val scale = (room / widthOf(text, dp, spacing).toFloat()).coerceAtMost(1f)
        text(text, left, baseline, dp * scale, color, spacing * scale, isHeading)
    }

    fun textRight(text: String, right: Int, baseline: Int, dp: Float, color: Int = Primary) = text(text, right - widthOf(text, dp), baseline, dp, color)
    fun textCentred(text: String, centre: Int, baseline: Int, dp: Float, color: Int = Primary) = text(text, centre - widthOf(text, dp) / 2, baseline, dp, color)

    fun wrap(text: String, room: Int, dp: Float): List<String> {
        val lines = ArrayList<String>()
        var line = ""
        // Chinese and Japanese break anywhere but before a stop
        for (word in text.split(Regex("(?<= )|(?<=[\\u3040-\\u9fff\\u3001\\u3002\\uff0c])(?![\\u3001\\u3002\\uff0c])"))) {
            if (widthOf((line + word).trimEnd(), dp) <= room || line.isEmpty()) line += word else { lines += line.trimEnd(); line = word }
        }
        return lines + line
    }

    private val face get() = if (isEasy) WidgetFace.REGULAR else WidgetFace.PIXEL
    private val ease get() = if (isEasy) 14f / 15f else 1f

    private fun spans(text: String): List<Pair<String, Float>> {
        val out = ArrayList<Pair<String, Float>>()
        var from = 0
        for (m in Period.findAll(text)) {
            out += text.substring(from, m.range.first) to 1f
            out += m.value to SMALL_PERIOD
            from = m.range.last + 1
        }
        out += text.substring(from) to 1f
        return out.filter { it.first.isNotEmpty() }
    }

    fun image(left: Int = 0, top: Int = 0, w: Int = width, h: Int = height): BufferedImage =
        BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { image ->
            for (y in 0 until h) image.setRGB(0, y, w, 1, pixels, (top + y) * width + left, width)
        }

    /** The frost's sky: 180 cells wide and 360 high for the whole screen. */
    private class Blur(private val scaleX: Int, private val scaleY: Int, private val rgb: FloatArray) {
        private var fx = 1f
        private var fy = 1f

        fun at(x: Int, y: Int, out: FloatArray) {
            val u = (x + 0.5f) / fx - 0.5f
            val v = (y + 0.5f) / fy - 0.5f
            val x0 = floor(u).toInt()
            val y0 = floor(v).toInt()
            val tx = u - x0
            val ty = v - y0
            for (c in 0..2) {
                fun s(px: Int, py: Int) = rgb[(py.coerceIn(0, scaleY - 1) * scaleX + px.coerceIn(0, scaleX - 1)) * 3 + c]
                out[c] = (s(x0, y0) * (1 - tx) + s(x0 + 1, y0) * tx) * (1 - ty) + (s(x0, y0 + 1) * (1 - tx) + s(x0 + 1, y0 + 1) * tx) * ty
            }
        }

        companion object {
            private const val W = 180
            private const val H = 360

            /** What Skia makes of a radius of 5. */
            private const val SIGMA = 3.387f

            fun of(cells: IntArray, columns: Int, rows: Int, cell: Int, width: Int, height: Int): Blur {
                val fx = width / W.toFloat()
                val fy = height / H.toFloat()
                val low = FloatArray(W * H * 3)
                for (y in 0 until H) for (x in 0 until W) {
                    val sums = FloatArray(3)
                    var n = 0
                    // The renderer takes few samples; the mean of nine is as smooth once it is blurred
                    for (j in 0..2) for (i in 0..2) {
                        val c = cells[(((y + (j + 0.5f) / 3f) * fy).toInt() / cell).coerceAtMost(rows - 1) * columns + (((x + (i + 0.5f) / 3f) * fx).toInt() / cell).coerceAtMost(columns - 1)]
                        sums[0] += (c ushr 16 and 0xFF) / 255f
                        sums[1] += (c ushr 8 and 0xFF) / 255f
                        sums[2] += (c and 0xFF) / 255f
                        n++
                    }
                    for (c in 0..2) low[(y * W + x) * 3 + c] = sums[c] / n
                }
                val reach = ceil(SIGMA * 3).toInt()
                val weights = FloatArray(2 * reach + 1) { exp(-(it - reach) * (it - reach) / (2f * SIGMA * SIGMA)) }
                val sum = weights.sum()
                fun pass(from: FloatArray, dx: Int, dy: Int) = FloatArray(from.size).also { to ->
                    for (y in 0 until H) for (x in 0 until W) for (c in 0..2) {
                        var s = 0f
                        for (k in -reach..reach) s += weights[k + reach] * from[((y + k * dy).coerceIn(0, H - 1) * W + (x + k * dx).coerceIn(0, W - 1)) * 3 + c]
                        to[(y * W + x) * 3 + c] = s / sum
                    }
                }
                return Blur(W, H, pass(pass(low, 1, 0), 0, 1)).also { it.fx = fx; it.fy = fy }
            }
        }
    }

    companion object {
        const val Primary = 0xFFF6FAFF.toInt()
        const val Muted = 0xFFB5C7D9.toInt()
        const val Faint = 0x80DDE7F2.toInt()
        const val Rule = 0x26FFFFFF
        private const val SMALL_PERIOD = 0.78f
        private val Period = Regex("(?<=\\d)(AM|PM)")

        fun argb(r: Float, g: Float, b: Float): Int {
            fun c(v: Float) = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            return (0xFF shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
        }
    }
}
