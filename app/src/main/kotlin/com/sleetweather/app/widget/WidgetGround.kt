package com.sleetweather.app.widget

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.FALL_UNIT_PX
import com.sleetweather.core.shaders.LivingStars
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import com.sleetweather.core.shaders.bayer8
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** What a widget is made of. */
internal enum class WidgetMaterial {
    /** A window onto the city's own sky. */
    SKY,

    /** Smoked glass over the wallpaper, with the city's weather faintly in it and everything on it white. */
    GLASS,

    /** The same glass in the colors Android takes from the wallpaper. */
    TINTED
}

/**
 * Where the sun or moon stands in a widget, clear of its text. Shares of the width and of the sky's height.
 *
 * @param light how much of its light is there: less for a moon that has not risen yet.
 */
internal class DiscPlace(val x: Float, val y: Float, val scale: Float = 1f, val isSeen: Boolean = true, val light: Float = 1f) {
    companion object {
        /** Behind the upper edge: only its light reaches the widget. */
        val OUTSIDE = DiscPlace(0.72f, -0.06f, isSeen = false)
    }
}

/**
 * The body of a widget. A widget is a picture shown by another app: it cannot see the wallpaper, so
 * its glass does not bend anything. What it can honestly do is let the wallpaper through, dim it as
 * smoked glass does, and carry its own light: a rim, a soft sheen and what falls or shines in the sky.
 */
internal class WidgetGround(
    private val material: WidgetMaterial,
    /** 0 for the clearest glass that text can still be read on, 1 for nearly closed. */
    private val opacity: Float,
    /** Android says that the wallpaper is so bright that dark text would suit it. */
    private val isWallpaperBright: Boolean,
    private val cornerDp: Float,
    /** Pixels at the right and at the bottom that do not belong to the widget, see [WidgetPainter.draw]. */
    private val cutRight: Int = 0,
    private val cutBottom: Int = 0
) {
    /**
     * Paints the ground behind everything drawn so far, so call it last. No [scene] is no sky: a plain dark
     * pane. With a [sea] that is [isMoving], the ground and what stands on it stay two pictures, and the
     * film returned goes in between.
     */
    fun WidgetCanvas.paint(
        scene: WeatherSceneState?,
        disc: DiscPlace,
        seed: Int,
        ceiling: Float = CEILING,
        sea: SeaWindow? = null,
        isMoving: Boolean = false,
        land: WidgetLand? = null
    ): WidgetFilm? {
        val columns = (width + cell - 1) / cell
        val rows = (height + cell - 1) / cell
        val cardSkyRows = (SKY_DP * density / cell).roundToInt()
        val skyRows = max(rows, cardSkyRows)
        val calm = IntArray(columns * rows) { PLAIN }
        // Rain and snow would hang still in the air over moving water, and with them there are no stars
        val isWet = scene != null && scene.precipIntensity > 0f
        val stars = if (sea != null && !isWet) LivingStars(SeaWindow.LOOP_S) else null
        val sky = scene?.let {
            StillSky.paint(
                it,
                StillSkyView(
                    columns = columns,
                    rows = rows,
                    skyRows = skyRows,
                    // As much smaller as a widget is than the screen
                    unit = cell / FALL_UNIT_PX * FALL_SCALE * SCREEN_DENSITY / density,
                    discX = disc.x,
                    discY = disc.y * SKY_DP * density / cell / skyRows,
                    discScale = disc.scale * SKY_DP * density / cell / skyRows,
                    hasDisc = disc.isSeen,
                    discLight = disc.light,
                    seed = seed,
                    ceiling = ceiling,
                    // Down to the water, however high the waves are: other waves must not move the stars
                    starRows = sea?.openRows ?: rows,
                    // A large widget shows more constellations and not larger ones
                    starSkyRows = cardSkyRows
                ),
                calm,
                stars
            )
        } ?: calm
        stars?.let { keepOffWords(it, columns, rows) }?.forEach { sky[it] = calm[it] }
        // Standing still it is the film's first picture: some stars are out just then, as in any moment of a real night
        if (stars != null && !isMoving) for (k in 0 until stars.size) stars.cell(k).let { sky[it] = stars.color(k, calm[it], 0f) }
        val open = if (sea != null && isWet) calm.copyOf() else sky.copyOf()
        val plain = calm.copyOf()
        val water = sea?.still(plain)
        val solid = water ?: land?.paint(plain, columns, rows)
        if (solid != null) for (i in sky.indices) {
            sky[i] = if (solid[i] != 0) solid[i] else open[i]
            if (solid[i] != 0) calm[i] = solid[i]
        }
        val isCalm = aroundText(sky, calm, columns, rows)
        val shade = if (material == WidgetMaterial.SKY || opacity <= 0f) NO_SHADE else behindText(columns, rows)
        val isInside = corners()
        sea?.fall?.draw(sky, 0f, isCalm)
        val shine = if (sea != null && isMoving && material == WidgetMaterial.TINTED) ByteArray(columns * rows) else null
        // Above the waves the film has only the cells of stars that fade. All else there stands still, in the ground
        val fading = if (sea != null && isMoving && stars != null) fadingStars(stars, sea, isCalm) else null
        val film = if (sea != null && isMoving) film(sea, stars, fading, plain, isCalm, shade, isInside, shine) else null
        soften(calm, columns, rows, isCalm)
        for (row in 0 until rows) for (column in 0 until columns) {
            val i = row * columns + column
            val color = if (isCalm[i]) calm[i] else sky[i]
            // Glass over glass would be darker, so under a film there is only its first picture, if that is opaque
            val isBare = film != null && sea != null && (row >= sea.top || fading != null && fading[i]) && material != WidgetMaterial.SKY
            val argb = when {
                material == WidgetMaterial.SKY -> color
                isBare && material == WidgetMaterial.GLASS -> 0
                else -> glass(color, column, row, rows, shade.getOrElse(i) { 0f })
            }
            // The launcher gives all of the ground one dark color, so what shines belongs to the front
            val light = if (material == WidgetMaterial.TINTED && !isBare) shineOf(color, solid != null && solid[i] != 0) else 0
            shine?.set(i, (light ushr 24).toByte())
            for (y in row * cell until min(height, (row + 1) * cell)) for (x in column * cell until min(width, (column + 1) * cell)) {
                val at = y * width + x
                if (film == null) ground[at] = WidgetCanvas.over(argb, shadow[at]) else ground[at] = argb
                if (film != null) front[at] = WidgetCanvas.over(shadow[at], front[at])
                if (light != 0) front[at] = WidgetCanvas.over(light or WHITE_RGB, front[at])
            }
        }
        finish(isInside, onTop = film != null || material == WidgetMaterial.TINTED)
        return film
    }

    /**
     * What stands on a film when its water is older than the words: these are drawn anew, as [paint] would
     * have put them there, and nothing is painted behind them. [light] is that of the film.
     */
    fun WidgetCanvas.paintWords(light: ByteArray?) {
        val columns = (width + cell - 1) / cell
        for (y in 0 until height) for (x in 0 until width) {
            val at = y * width + x
            front[at] = WidgetCanvas.over(shadow[at], front[at])
            val shine = light?.getOrNull(y / cell * columns + x / cell)?.toInt() ?: 0
            if (shine != 0) front[at] = WidgetCanvas.over((shine shl 24) or WHITE_RGB, front[at])
        }
        finish(corners(), onTop = true)
    }

    /** Between a figure and its unit a star would be read as a dot. Returns the cells that are empty now. */
    private fun WidgetCanvas.keepOffWords(stars: LivingStars, columns: Int, rows: Int): List<Int> {
        val has = hasText(columns, rows)
        val besides = max(1, px(STAR_BESIDES_DP) / cell)
        val above = max(1, px(STAR_ABOVE_DP) / cell)
        return stars.leaveOut { i ->
            val row = i / columns
            val column = i % columns
            (max(0, row - above)..min(rows - 1, row + above)).any { r -> (max(0, column - besides)..min(columns - 1, column + besides)).any { has[r * columns + it] } }
        }
    }

    /** The cells that hold text or an icon. */
    private fun WidgetCanvas.hasText(columns: Int, rows: Int): BooleanArray {
        val has = BooleanArray(columns * rows)
        for (y in 0 until height) for (x in 0 until width) if (front[y * width + x] ushr 24 > FAINT || shadow[y * width + x] ushr 24 > SOLID) has[y / cell * columns + x / cell] = true
        return has
    }

    /** Marks the cells above the [sea] in which a star fades out and in. Null if there are none. */
    private fun fadingStars(stars: LivingStars, sea: SeaWindow, isCalm: BooleanArray): BooleanArray? {
        val fading = (0 until stars.size).filter { stars.isMoving(it) }.map(stars::cell).filter { it < sea.top * sea.columns && !isCalm[it] }
        if (fading.isEmpty()) return null
        return BooleanArray(isCalm.size).also { marked -> fading.forEach { marked[it] = true } }
    }

    /**
     * The moving part of the picture: all below the reach of the highest wave, and above it the [fading] stars,
     * with nothing between them. So a sky full of stars adds next to nothing to the film, and none adds nothing.
     */
    private fun WidgetCanvas.film(
        sea: SeaWindow, stars: LivingStars?, fading: BooleanArray?, plain: IntArray, isCalm: BooleanArray,
        shade: FloatArray, isInside: (Int, Int) -> Boolean, light: ByteArray?
    ): WidgetFilm {
        val columns = sea.columns
        val rows = sea.rows
        // From the very top or not at all: then both pictures are as large, and a launcher that is a pixel off stretches both alike
        val first = if (fading != null) 0 else sea.top
        return WidgetFilm(0, first * cell, width - cutRight, height - cutBottom - first * cell, cell, columns, { x, y -> isInside(x, y + first * cell) }, light) { from ->
            val water = sea.open(plain, from)
            val picture = IntArray(columns * rows)
            var frame = from
            val next: (Int) -> IntArray = { painters ->
                val now = water.next(painters)
                val t = frame++ % SeaWindow.FRAMES / SeaWindow.FRAMES.toFloat()
                for (i in picture.indices) picture[i] = if (now[i] != 0) now[i] else plain[i]
                soften(picture, columns, rows, isCalm)
                if (stars != null) for (k in 0 until stars.size) {
                    val i = stars.cell(k)
                    if (now[i] == 0 && !isCalm[i]) picture[i] = stars.color(k, plain[i], t)
                }
                sea.fall.draw(picture, t, isCalm)
                IntArray(columns * (rows - first)) { k ->
                    val i = k + first * columns
                    when {
                        i < sea.top * columns && (fading == null || !fading[i]) -> 0
                        material == WidgetMaterial.SKY -> picture[i]
                        material == WidgetMaterial.GLASS -> glass(picture[i], i % columns, i / columns, rows, shade.getOrElse(i) { 0f })
                        else -> shineOf(picture[i], now[i] != 0) or WHITE_RGB
                    }
                }
            }
            next
        }
    }

    /** No body at all: what is drawn stands on the wallpaper itself. Only its shadow is behind it. */
    fun WidgetCanvas.leaveOut() {
        shadow.copyInto(ground)
    }

    /**
     * The cells where the sky keeps still: those that hold text or an icon, those right beside them, and
     * the whole of any star, flake or drop that reaches in there. Half a flake would look like dirt.
     */
    private fun WidgetCanvas.aroundText(sky: IntArray, calm: IntArray, columns: Int, rows: Int): BooleanArray {
        val has = hasText(columns, rows)
        val still = BooleanArray(columns * rows)
        val open = ArrayDeque<Int>()
        fun visit(column: Int, row: Int, reach: Int, onlyBusy: Boolean) {
            for (r in max(0, row - reach)..min(rows - 1, row + reach)) for (c in max(0, column - reach)..min(columns - 1, column + reach)) {
                val i = r * columns + c
                if (still[i] || onlyBusy && sky[i] == calm[i]) continue
                still[i] = true
                if (sky[i] != calm[i]) open += i
            }
        }
        // At least a dp of room around letters, however fine the cells are
        val reach = max(1, px(1.2f) / cell)
        for (i in has.indices) if (has[i]) visit(i % columns, i / columns, reach, onlyBusy = false)
        while (open.isNotEmpty()) open.removeFirst().let { visit(it % columns, it / columns, 1, onlyBusy = true) }
        return still
    }

    /**
     * How much darker the glass is behind text, from 0 to 1: a soft patch with dithered edges that follows
     * the words. A widget cannot blur its wallpaper, and small letters are lost on a busy one. Whoever moves
     * the slider below its usual place wants the glass clearer, so there the shade goes too.
     */
    private fun WidgetCanvas.behindText(columns: Int, rows: Int): FloatArray {
        var level = FloatArray(columns * rows)
        for (y in 0 until height) for (x in 0 until width) if (front[y * width + x] ushr 24 > FAINT) level[y / cell * columns + x / cell] = 1f
        val reach = max(1, (px(SHADE_DP) / cell.toFloat()).roundToInt())
        // Full a little way around the letters, and soft beyond
        level = averaged(level, columns, rows, reach)
        for (i in level.indices) level[i] = if (level[i] > 0f) 1f else 0f
        repeat(2) { level = averaged(level, columns, rows, reach) }
        for (i in level.indices) level[i] = min(1f, level[i] * SHADE_GAIN) * min(1f, opacity / WidgetSettings.DEFAULT_OPACITY)
        return level
    }

    /** The mean of the square around each cell, [reach] cells to every side. */
    private fun averaged(level: FloatArray, columns: Int, rows: Int, reach: Int): FloatArray {
        // In whole numbers, or adding and taking away again would leave a trace of what was there
        val sums = IntArray((columns + 1) * (rows + 1))
        for (y in 0 until rows) for (x in 0 until columns) {
            sums[(y + 1) * (columns + 1) + x + 1] = (level[y * columns + x] * 255f).roundToInt() +
                sums[y * (columns + 1) + x + 1] + sums[(y + 1) * (columns + 1) + x] - sums[y * (columns + 1) + x]
        }
        return FloatArray(columns * rows) { i ->
            val left = max(0, i % columns - reach)
            val right = min(columns, i % columns + reach + 1)
            val top = max(0, i / columns - reach)
            val bottom = min(rows, i / columns + reach + 1)
            val sum = sums[bottom * (columns + 1) + right] - sums[top * (columns + 1) + right] - sums[bottom * (columns + 1) + left] + sums[top * (columns + 1) + left]
            sum / 255f / ((right - left) * (bottom - top))
        }
    }

    /**
     * Holds back the dither right behind text. Its dots are as large as the strokes of small letters, which
     * would be lost among them. The tone stays the same, so that no patch shows around the words.
     */
    private fun soften(calm: IntArray, columns: Int, rows: Int, isCalm: BooleanArray) {
        val sharp = calm.copyOf()
        for (row in 0 until rows) for (column in 0 until columns) {
            val i = row * columns + column
            if (!isCalm[i]) continue
            var r = 0
            var g = 0
            var b = 0
            var n = 0
            for (y in max(0, row - 2)..min(rows - 1, row + 2)) for (x in max(0, column - 2)..min(columns - 1, column + 2)) {
                val c = sharp[y * columns + x]
                r += c ushr 16 and 0xFF
                g += c ushr 8 and 0xFF
                b += c and 0xFF
                n++
            }
            val mean = (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or b / n
            calm[i] = WidgetCanvas.mix(sharp[i], mean, CALMING)
        }
    }

    /** The sky turned into tinted glass: its colors darkened, and alpha from how much light it holds. */
    private fun glass(sky: Int, column: Int, row: Int, rows: Int, shade: Float): Int {
        val clearest = (if (isWallpaperBright) CLEAREST_ON_BRIGHT else CLEAREST) + if (material == WidgetMaterial.TINTED) DENSER_TINT else 0f
        // Light from above, as if the pane were lit along its upper edge
        val sheen = 0.10f * (1f - row / rows.toFloat())
        val open = clearest + (FROSTED - clearest) * opacity
        val body = open + (SHADED - open).coerceAtLeast(0f) * shade
        val inIt = lightIn(sky)
        // Alpha in few steps, dithered like everything else, so that the pane has a grain
        val alpha = step((body - sheen + if (material == WidgetMaterial.TINTED) 0f else inIt).coerceIn(0f, 1f), column, row)
        val color = if (material == WidgetMaterial.TINTED) {
            TINT_BED
        } else {
            val lit = WidgetCanvas.mix(WidgetCanvas.mix(GLASS_BED, sky, 0.35f), sky, (inIt * 2f + opacity * 0.35f).coerceAtMost(1f))
            WidgetCanvas.mix(lit, GLASS_BED, shade * SHADED_COLOR)
        }
        return ((alpha * 255f).roundToInt() shl 24) or (color and 0xFFFFFF)
    }

    /** Alpha of the light a cell adds to a tinted widget. Water is dark, and still has to show its waves. */
    private fun shineOf(color: Int, isWater: Boolean): Int {
        val light = if (isWater) (luminance(color) * 0.95f).coerceAtMost(0.8f) else lightIn(color) * TINTED_LIGHT
        return (light * SHINE_STEPS).roundToInt() * 255 / SHINE_STEPS shl 24
    }

    /** How much of a cell shines, such as the sun, a star or foam, instead of only being bright. */
    private fun lightIn(sky: Int): Float = ((luminance(sky) - 0.30f).coerceAtLeast(0f) * 0.9f).coerceAtMost(0.5f)

    private fun step(alpha: Float, column: Int, row: Int): Float {
        val level = alpha * ALPHA_STEPS
        val whole = level.toInt()
        return (whole + if (level - whole > bayer8(column, row)) 1 else 0) / ALPHA_STEPS
    }

    /** Whether a pixel lies within the stepped corners. */
    private fun WidgetCanvas.corners(): (Int, Int) -> Boolean {
        val right = width - cutRight
        val bottom = height - cutBottom
        val corner = min(px(cornerDp), min(right, bottom) / 2)
        val radius = max(1, (corner / cell.toFloat()).roundToInt())
        return { x, y ->
            val fromLeft = min(x, right - 1 - x)
            val fromTop = min(y, bottom - 1 - y)
            val dx = radius - fromLeft / cell - 0.5f
            val dy = radius - fromTop / cell - 0.5f
            fromLeft >= 0 && fromTop >= 0 && (dx <= 0f || dy <= 0f || dx * dx + dy * dy <= radius * radius + 0.25f)
        }
    }

    /** Cuts the stepped corners out of both layers and lays the light along the edge. */
    private fun WidgetCanvas.finish(isInside: (Int, Int) -> Boolean, onTop: Boolean) {
        val right = width - cutRight
        val bottom = height - cutBottom
        val corner = min(px(cornerDp), min(right, bottom) / 2)
        val rim = fine
        val strength = when (material) {
            WidgetMaterial.SKY -> 0.55f
            else -> 1f
        }
        for (y in 0 until height) {
            val fromTop = min(y, bottom - 1 - y)
            // A glint along the top and a weaker one along the bottom, with little at the sides
            val share = y / bottom.toFloat()
            val glint = when {
                share < 0.5f -> 0.10f + 0.36f * (1f - share * 2f).let { it * it }
                else -> 0.10f + 0.20f * (share * 2f - 1f).let { it * it }
            }
            for (x in 0 until width) {
                val i = y * width + x
                val fromLeft = min(x, right - 1 - x)
                if (!isInside(x, y)) {
                    ground[i] = 0
                    front[i] = 0
                    continue
                }
                if (fromLeft >= rim + corner && fromTop >= rim) continue
                val onRim = !isInside(fromLeft - rim, fromTop) || !isInside(fromLeft, fromTop - rim)
                if (onRim) {
                    val alpha = (255f * glint * strength).roundToInt() shl 24
                    val layer = if (onTop) front else ground
                    layer[i] = WidgetCanvas.over(layer[i], alpha or 0xFFFFFF)
                }
            }
        }
    }

    companion object {
        /** The sky behind a widget is this high, and the widget shows its top. As in the city list. */
        const val SKY_DP = 266f
        private const val FALL_SCALE = 1.6f

        /** Pixels to a dp of the phone that [FALL_UNIT_PX] was tuned on. */
        private const val SCREEN_DENSITY = 2.75f

        /** The brightest the sky gets behind text, so that white stays readable on it. */
        const val CEILING = 0.52f

        /** White text of a widget's smallest size needs this much of a dark pane behind it. */
        private const val CLEAREST = 0.38f
        private const val CLEAREST_ON_BRIGHT = 0.64f

        /** Tinted text is not as bright as white. */
        private const val DENSER_TINT = 0.12f
        private const val TINTED_LIGHT = 1.2f
        private const val FROSTED = 0.90f

        /** What is behind text is at least this dark, whatever the glass is like. */
        private const val SHADED = 0.78f
        private const val SHADED_COLOR = 0.5f
        private const val SHADE_DP = 5f
        private const val SHADE_GAIN = 1.35f
        private val NO_SHADE = FloatArray(0)
        private const val ALPHA_STEPS = 14f

        /** Alpha of rules and guides, behind which it may rain. */
        private const val FAINT = 0x60

        /** Darker shadows than those of letters belong to something round, like the dark side of the Moon. */
        private const val SOLID = 0xC0
        private const val CALMING = 0.7f

        /** More than half of the gap between two words. */
        private const val STAR_BESIDES_DP = 6f
        private const val STAR_ABOVE_DP = 2.5f

        private const val PLAIN = 0xFF1D2C3A.toInt()
        private const val GLASS_BED = 0xFF0B1420.toInt()
        private const val WHITE_RGB = 0xFFFFFF
        private const val SHINE_STEPS = 12

        /** Taken over by the launcher's tint, which only looks at the alpha. */
        private const val TINT_BED = 0xFF10181F.toInt()

        fun luminance(argb: Int): Float =
            (0.30f * (argb ushr 16 and 0xFF) + 0.59f * (argb ushr 8 and 0xFF) + 0.11f * (argb and 0xFF)) / 255f
    }
}
