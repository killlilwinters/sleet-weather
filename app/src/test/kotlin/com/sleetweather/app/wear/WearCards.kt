package com.sleetweather.app.wear

import com.sleetweather.app.detail.ChartFill
import com.sleetweather.app.detail.ChartLine
import com.sleetweather.app.detail.ChartMarker
import com.sleetweather.app.detail.ChartRaster
import com.sleetweather.app.detail.ChartSpec
import com.sleetweather.app.detail.ChartTick
import com.sleetweather.app.detail.temperatureColor
import com.sleetweather.app.detail.withAlpha
import com.sleetweather.app.widget.WidgetCanvas
import com.sleetweather.core.designsystem.pixelTinyIconGrid
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.RoomLight
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The three directions of the study. */
internal enum class WearDesign { LAID_OUT, FIGURE, RAIL }

/** A grid without its empty rows and columns, so that things line up by what is seen of them. */
internal fun List<String>.trimmed(): List<String> {
    val rows = filter { row -> row.any { it != '.' } }
    val left = rows.minOf { row -> row.indexOfFirst { it != '.' } }
    val right = rows.maxOf { row -> row.indexOfLast { it != '.' } }
    return rows.map { it.substring(left, right + 1) }
}

/** Draws the card "What to Wear" at [left], [top] of a [studio], where the glass is already. In dp from the card's corner. */
internal class WearCards(private val studio: CardStudio, private val plan: WearPlan, private val left: Int, private val top: Int, private val light: RoomLight? = null) {
    private fun x(dp: Float) = left + studio.px(dp)
    private fun y(dp: Float) = top + studio.px(dp)

    /** Clothes keep one size at every Pixel Size, as the weather icons do. */
    private val dot = (HERO_DOT_DP * studio.density).roundToInt()

    fun header(title: String = "WHAT TO WEAR") {
        studio.grid(GarmentIcons.Hanger, x(SIDE), y(9f), (14f * studio.density / 20f).roundToInt(), one = CardStudio.Faint)
        studio.text(title, x(SIDE + 21f), y(HEADER), 13f, CardStudio.Faint, spacing = 1f, isHeading = true)
    }

    private fun note(text: String) {
        val lines = studio.wrap(text, studio.px(CELL - 2 * SIDE), 15f).take(2)
        lines.forEachIndexed { i, line -> studio.text(line, x(SIDE), y(NOTE - 18f * (lines.size - 1 - i)), 15f) }
    }

    fun small(design: WearDesign) = when (design) {
        WearDesign.LAID_OUT -> laidOut()
        WearDesign.FIGURE -> figure()
        WearDesign.RAIL -> rail()
    }

    // A: the clothes laid out side by side

    private fun laidOut() {
        header()
        studio.text(plan.headline, x(SIDE), y(HEADLINE), 20f)
        // On a day that changes: what is worn now, an arrow and what comes after it
        val shown = (plan.next?.let { listOf(plan.topGrid!!, Arrow, it.grid) } ?: plan.outfit(MOST)).map { it.trimmed() }
        if (shown.isEmpty()) return note(plan.note).also { bare() }
        val room = studio.px(CELL - 2 * SIDE)
        val taken = shown.sumOf { it[0].length * dot }
        val gap = min(studio.px(11f), (room - taken) / max(1, shown.size - 1))
        var at = x(SIDE)
        for (grid in shown) {
            studio.grid(grid, at, y(MIDDLE) - grid.size * dot / 2, dot, one = CardStudio.Muted.takeIf { grid.size == Arrow.size })
            at += grid[0].length * dot + gap
        }
        note(plan.note)
    }

    /** Nothing is known: a hanger with nothing on it. */
    private fun bare() {
        val grid = GarmentIcons.Hanger.trimmed()
        studio.grid(grid, x(SIDE), y(MIDDLE) - grid.size * dot / 2, dot, one = 0x66DDE7F2)
    }

    // B: somebody who wears them

    private fun figure() {
        header()
        val s = dot
        val hasUmbrella = Extra.UMBRELLA in plan.extras
        val middle = x(CELL / 2f) - 11 * s - if (hasUmbrella) 5 * s else 0
        val head = y(33f)
        fun part(grid: List<String>, column: Int, row: Int) = studio.grid(grid, middle + column * s, head + row * s, s)
        val worn = plan.topGrid ?: return note(plan.note)
        val isHooded = plan.wearsRainJacket || plan.top == Top.COAT
        val body = 9
        if (hasUmbrella) part(GarmentIcons.Umbrella, 11, 3)
        if (Extra.SHORTS in plan.extras) { part(GarmentIcons.FigureLegs, 4, body + 22); part(GarmentIcons.FigureShorts, 4, body + 17) } else part(GarmentIcons.FigureTrousers, 4, body + 17)
        part(
            when {
                Extra.SNOW_BOOTS in plan.extras || plan.top == Top.COAT -> GarmentIcons.FigureBoots
                Extra.RAIN_BOOTS in plan.extras || plan.wearsRainJacket -> GarmentIcons.FigureRainBoots
                else -> GarmentIcons.FigureShoes
            },
            4, body + 28
        )
        if (plan.top == Top.TSHIRT) part(GarmentIcons.FigureArms, 0, body + 8)
        if (isHooded) {
            // The hood is up, with the face in it
            val hood = if (plan.top == Top.COAT) 'S' else 'K'
            part(worn.mapIndexed { i, row -> if (i > 7) row else row.replace(hood, 'L') }, 0, body + 19 - worn.size)
            part(listOf("S..S"), 9, body + 19 - worn.size + 4)
        } else {
            part(GarmentIcons.FigureHead, 5, 0)
            part(worn, 0, body + 19 - worn.size)
            if (Extra.SUNGLASSES !in plan.extras) part(listOf("S..S"), 8, 5)
        }
        if (Extra.GLOVES in plan.extras) part(GarmentIcons.FigureMittens, 0, body + 17)
        if (Extra.HAT in plan.extras && !isHooded) part(GarmentIcons.FigureBeanie, 4, -4)
        if (Extra.SUN_HAT in plan.extras) part(GarmentIcons.FigureSunHat, 2, -2)
        if (Extra.SUNGLASSES in plan.extras) part(GarmentIcons.FigureGlasses, 5, 4)
        note(plan.note)
    }

    // C: a rail on which they hang in the order of the day

    private fun rail() {
        header()
        val pegs = pegs(3)
        railAt(pegs, 0f, CELL, y(36f), dot, 12f)
        note(plan.note)
    }

    /** What is new at some hour: its place on the rail. */
    private fun pegs(most: Int): List<Pair<String, List<String>>> {
        val worn = plan.topGrid ?: return emptyList()
        val list = mutableListOf(0 to worn)
        plan.rainFrom?.let { list += it to GarmentIcons.Umbrella }
        plan.change?.let { list += it.first to it.second.grid }
        plan.changeEnds?.let { list += it to plan.top!!.grid }
        if (list.size < most) plan.extras.filter { it != Extra.UMBRELLA }.take(most - list.size).forEach { list += 0 to it.grid }
        return list.sortedBy { it.first }.take(most).let { all ->
            // An hour is written once, under the first thing of it
            all.mapIndexed { i, (at, grid) -> (if (i > 0 && all[i - 1].first == at) "" else if (at == 0) "Now" else plan.clock(at)) to grid }
        }
    }

    private fun railAt(pegs: List<Pair<String, List<String>>>, from: Float, until: Float, rail: Int, dot: Int, size: Float) {
        studio.rect(x(from), rail, studio.px(until - from), max(2, studio.px(2f)), 0xB3B5C7D9.toInt())
        val step = (until - from) / pegs.size
        pegs.forEachIndexed { i, (label, grid) ->
            val art = grid.trimmed()
            val centre = x(from + step * (i + 0.5f))
            studio.grid(Hook, centre - 2 * dot, rail - dot, dot, one = CardStudio.Muted)
            studio.grid(art, centre - art[0].length * dot / 2, rail + 4 * dot, dot)
            studio.textCentred(label, centre, rail + studio.px(4 * dot / studio.density + 23 * dot / studio.density + 16f), size, CardStudio.Muted)
        }
    }

    // The wardrobe

    /** What [clothes] show, at rest or in the middle of a swing, in a card [wide] x [high] dp. */
    fun clothes(clothes: Clothes, wide: Float, high: Float) {
        clothes.shape(CELL, wide, high)
        val columns = studio.px(wide) / studio.cell
        val rows = studio.px(high) / studio.cell
        clothes.picture(columns, rows, studio.density / studio.cell, if (studio.cell < 4) 1 else if (studio.cell < 7) 2 else 3)
        val cells = IntArray(columns * rows)
        clothes.paint(light ?: RoomLight(1f, 1f, 1f, 1f), cells)
        for (r in 0 until rows) for (c in 0 until columns) {
            val argb = cells[r * columns + c]
            if (argb ushr 24 != 0) studio.rect(left + c * studio.cell, top + r * studio.cell, studio.cell, studio.cell, argb)
        }
    }

    /** The words at any height between the two, for a film: the sentence goes to its other place while the clothes are on their way. */
    fun wordsAt(plan: WearPlan, folded: Float) {
        header()
        studio.text(plan.headline, x(SIDE), y(HEADLINE), 20f)
        val down = ((folded - 0.85f) / 0.15f).coerceIn(0f, 1f)
        val up = (1f - folded / 0.25f).coerceIn(0f, 1f)
        if (down > 0f) {
            val lines = studio.wrap(plan.note, studio.px(CELL - 2 * SIDE), 15f).take(2)
            lines.forEachIndexed { i, line -> studio.text(line, x(SIDE), y(NOTE - 18f * (lines.size - 1 - i)), 15f, WidgetCanvas.faded(CardStudio.Primary, (down * 255).toInt())) }
        }
        if (up > 0f) studio.wrap(plan.note, studio.px(CELL - 2 * SIDE), 15f).take(2).forEachIndexed { i, line -> studio.text(line, x(SIDE), y(TALL_NOTE + 18f * i), 15f, WidgetCanvas.faded(CardStudio.Primary, (up * 255).toInt())) }
    }

    fun nextHours() {
        hours()
        lines(LINES_FROM, LINE, 4)
    }

    /** One column wide: folded clothes between the words, or in a tall card the words above the clothes on their rail. */
    fun wardrobe(clothes: Clothes, high: Float) {
        header()
        studio.text(plan.headline, x(SIDE), y(HEADLINE), 20f)
        clothes(clothes, CELL, high)
        if (high <= CELL) {
            if (!clothes.arrowDp.isNaN()) Arrow.trimmed().let { studio.grid(it, x(clothes.arrowDp) - it[0].length * dot / 2, y(Clothes.PILE_DP) - it.size * dot / 2, dot, one = CardStudio.Muted) }
            note(plan.note)
        } else studio.wrap(plan.note, studio.px(CELL - 2 * SIDE), 15f).take(2).forEachIndexed { i, line -> studio.text(line, x(SIDE), y(TALL_NOTE + 18f * i), 15f) }
    }

    fun wideWardrobe(clothes: Clothes) {
        wardrobe(clothes, CELL)
        hours()
    }

    /** The wardrobe, and beside it the next hours and what else to know about them. */
    fun largeWardrobe(clothes: Clothes) {
        header()
        studio.text(plan.headline, x(SIDE), y(HEADLINE), 20f)
        clothes(clothes, WIDTH, WIDTH)
        studio.wrap(plan.note, studio.px(CELL - 2 * SIDE), 15f).take(2).forEachIndexed { i, line -> studio.text(line, x(SIDE), y(TALL_NOTE + 18f * i), 15f) }
        hours()
        lines(LINES_FROM, LINE, 4)
    }

    // The larger sizes of A

    /** Beside the small card: what is worn hour by hour, as the hourly card shows the weather. */
    fun wide() {
        small(WearDesign.LAID_OUT)
        hours()
    }

    private fun hours() {
        faceTitle("NEXT 12 HOURS")
        val from = CELL + 4f
        val step = (WIDTH - SIDE - from) / HOURS.size
        val small = (STRIP_DOT_DP * studio.density).roundToInt()
        HOURS.forEachIndexed { i, hour ->
            val centre = x(from + step * (i + 0.5f))
            studio.textCentred(if (hour == 0) "Now" else plan.clock(hour), centre, y(50f), 13f, CardStudio.Primary)
            val isWet = plan.hours[hour].mm >= WearPlan.WET_MM && !plan.hours[hour].isSnow
            val grid = (if (hour == 0) plan.topGrid else plan.topAt(hour)?.grid)?.trimmed()
            if (grid != null) studio.grid(grid, centre - grid[0].length * small / 2, y(78f) - grid.size * small / 2, small)
            studio.textCentred(WearPlan.degrees(plan.hours[hour].feltC), centre, y(118f), 15f)
            val besides = when {
                isWet -> GarmentIcons.Umbrella
                plan.hours[hour].isSnow && plan.hours[hour].mm >= WearPlan.WET_MM -> GarmentIcons.SnowBoots
                (plan.hours[hour].uv ?: 0f) >= WearPlan.UV_STRONG && plan.hours[hour].isOpenSky -> GarmentIcons.SunHat
                (plan.hours[hour].uv ?: 0f) >= WearPlan.UV_PROTECT && plan.hours[hour].isOpenSky -> GarmentIcons.Sunglasses
                (plan.hours[hour].feltC ?: 9f) < WearPlan.HAT_C -> GarmentIcons.Beanie
                else -> null
            }?.trimmed()
            if (besides != null) studio.grid(besides, centre - besides[0].length * small / 2, y(143f) - besides.size * small / 2, small)
        }
    }

    /** All that is needed with its hours, and the felt temperature over the clothes that suit it. */
    fun large() {
        small(WearDesign.LAID_OUT)
        faceTitle("NEXT 12 HOURS")
        val count = min(plan.lines.size, 3) + 1
        lines(28f, (CELL - 10f - 28f) / max(3, count), 3)
        chart()
    }

    private fun lines(first: Float, high: Float, most: Int) {
        val from = CELL + 4f
        val lines = plan.lines.take(most) + WearLine(emptyList(), "Feels like", plan.range)
        val tiny = (TINY_DOT_DP * studio.density).roundToInt()
        val room = studio.px(WIDTH - SIDE - from - 24f)
        // One size for all of them, or a long one would stand small among the others
        var size = 15f
        while (size > 11f && lines.any { studio.widthOf("${it.label}  ${it.time}", size) > room }) size -= 0.5f
        lines.forEachIndexed { i, line ->
            val top = first + i * high
            if (i > 0 || first > 28f) studio.rect(x(from), y(top), studio.px(WIDTH - SIDE - from), studio.cell, ChartRaster.GRID)
            val art = line.grid.ifEmpty { pixelTinyIconGrid("thermo") }.trimmed()
            studio.grid(art, x(from + 9f) - art[0].length * tiny / 2, y(top + high / 2f) - art.size * tiny / 2, tiny, one = CardStudio.Muted.takeIf { line.grid.isEmpty() })
            val base = y(top + high / 2f + 5.5f)
            studio.text(line.label, x(from + 24f), base, size, CardStudio.Muted)
            studio.textRight(line.time, x(WIDTH - SIDE), base, size)
        }
    }

    private fun faceTitle(text: String) = studio.text(text, x(CELL + 4f), y(HEADER), 13f, CardStudio.Faint, spacing = 1f, isHeading = true)

    /** The felt temperature as the app's own chart draws it. Beside it are clothes in place of figures. */
    private fun chart() {
        val felt = FloatArray(plan.hours.size) { plan.hours[it].feltC ?: Float.NaN }
        val known = felt.filterNot { it.isNaN() }
        if (known.size < 2) return
        val low = min(known.min() - 2f, known.max() - 9f)
        val high = max(known.max() + 2f, known.min() + 9f)
        val limits = WearPlan.Bands.map { it.first }.filter { it > low && it < high }
        val cell = studio.cell
        val width = (studio.px(WIDTH - 2 * SIDE) - studio.px(AXIS)) / cell
        val rows = (studio.px(WIDTH - 10f) - studio.px(CELL + 8f) - studio.px(18f)) / cell
        val stops = IntArray(9) { withAlpha(temperatureColor(high + (low - high) * it / 8f), 0x59) }
        val spec = ChartSpec(
            slots = plan.hours.size - 1, min = low, max = high,
            lines = listOf(ChartLine(felt, ::temperatureColor, width = 4f, fill = ChartFill(stops, absolute = true))),
            yTicks = limits.map { ChartTick(it, "") },
            xTicks = (3 until plan.hours.size - 1 step 3).map { ChartTick(it.toFloat(), plan.clock(it)) },
            markers = listOf(ChartMarker(0f, felt[0], color = temperatureColor(felt[0])))
        )
        val raster = ChartRaster(spec, width, rows, studio.density / cell)
        // There is no bitmap on a computer, but its pixels are finished before it is asked for
        runCatching { raster.render() }
        @Suppress("UNCHECKED_CAST")
        val cells = ChartRaster::class.java.getDeclaredField("pixels").apply { isAccessible = true }.get(raster) as IntArray
        val x0 = x(SIDE)
        val y0 = y(CELL + 8f)
        for (r in 0 until raster.bitmapHeight) for (c in 0 until raster.bitmapWidth) {
            val argb = cells[r * raster.bitmapWidth + c]
            if (argb ushr 24 != 0) studio.rect(x0 + (c - raster.bleed) * cell, y0 + r * cell, cell, cell, argb)
        }
        val bottom = y0 + rows * cell
        studio.rect(x0, bottom, studio.px(WIDTH - 2 * SIDE), cell, ChartRaster.GRID)
        studio.rect(x0 + width * cell, y0, cell, bottom + studio.px(18f) - y0, ChartRaster.GRID)
        for (tick in spec.xTicks) studio.text(tick.label, x0 + raster.columnOf(tick.at) * cell + studio.px(4f), bottom + studio.px(15f), 12f, CardStudio.Muted)
        // Each piece in the middle of the temperatures it is for
        val edges = listOf(low) + limits + high
        val tiny = (TINY_DOT_DP * studio.density).roundToInt()
        edges.zipWithNext { a, b ->
            val art = WearPlan.Bands.last { it.first <= (a + b) / 2f }.second.trimmed()
            val room = (raster.rowOf(a) - raster.rowOf(b)) * cell
            if (room >= art.size * tiny) {
                val middle = y0 + (raster.rowOf(a) + raster.rowOf(b)) * cell / 2
                studio.grid(art, x0 + width * cell + studio.px(8f), middle - art.size * tiny / 2, tiny)
            }
        }
    }

    companion object {
        /** Of a phone 393 dp wide: a square, and both columns with the gap. */
        const val WIDTH = 352.7f
        const val CELL = 171.35f
        const val SIDE = 16f
        const val HEADER = 23.3f
        const val HEADLINE = 57.5f
        const val NOTE = 157.8f
        const val MIDDLE = 92f
        private const val AXIS = 28f

        /** The sentence under the headline of a tall card, and the rows beside the clothes of a large one. */
        private const val TALL_NOTE = 79f
        private const val LINES_FROM = 168f
        private const val LINE = 29f

        /** Dp of a dot: 5, 4 and 2 pixels on most phones. */
        const val HERO_DOT_DP = 1.82f
        const val STRIP_DOT_DP = 1.1f
        const val TINY_DOT_DP = 0.73f

        /** Three things say what to wear. More of them would be a list. */
        const val MOST = 3
        val HOURS = listOf(0, 4, 8, 12)

        private val Arrow = listOf(
            "....W...",
            "....WW..",
            "WWWWWWW.",
            "WWWWWWWW",
            "WWWWWWW.",
            "....WW..",
            "....W..."
        )
        private val Hook = listOf(
            ".WW.",
            "W..W",
            "...W",
            "..W.",
            "..W."
        )
    }
}
