package com.sleetweather.app.wear

import androidx.compose.ui.unit.dp
import com.sleetweather.app.R
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.detail.ChartRaster
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.detail.cornerInsets
import com.sleetweather.core.designsystem.pixelTinyIconGrid
import java.awt.image.BufferedImage
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The sheet behind the card without a phone: what it says and the chart are the app's own, and where things stand
 * is set here by the sizes in `WearScreen`. With `WEAR_SHEET_OUT` set to a folder it draws days with every
 * piece there is, in both typography modes and some languages.
 */
class WearSheetPreview {
    private val out = System.getenv("WEAR_SHEET_OUT")?.let(::File)

    private class Day(val name: String, val mean: Float, val swing: Float, val mm: (Int) -> Float = { 0f }, val isSnow: Boolean = false, val wind: Float = 3f, val uv: Float = 1f) {
        fun plan(strings: TestAppStrings, isAhead: Boolean = true, is24Hour: Boolean = false) = WearPlan(
            List(WearPlan.HOURS) { i ->
                val hour = 8 + i
                val sun = cos((hour - 13) * PI.toFloat() / 14f).coerceAtLeast(0f)
                val rain = mm(i)
                WearHour(DATE.toEpochDay() * 86_400L + hour * 3600L, mean + swing * cos((hour - 15) * PI.toFloat() / 12f), rain, isSnow && rain > 0f, wind, uv * sun * sun, rain == 0f)
            },
            ZoneOffset.UTC, WearWords(strings, is24Hour, ::celsius), isAhead
        )
    }

    private val days = listOf(
        Day("heat", 35f, 3f, uv = 10f),
        Day("heat-from-noon", 30.5f, 5f, uv = 9f),
        Day("long-sleeves", 19.6f, 1.2f, uv = 4f),
        Day("hoodie", 17.5f, 3f, uv = 4f),
        Day("sweater-to-tshirt", 15.5f, 7f, uv = 5f),
        Day("light-jacket-rain", 9.5f, 1.5f, { if (it in 4..8) 1.4f else 0f }),
        Day("jacket", 5.5f, 1.5f, wind = 9f),
        Day("parka-snow", -14f, 3f, { if (it in 2..7) 0.8f else 0f }, isSnow = true, wind = 9f)
    )

    /** Draws from the top down, in dp of a phone [wide] dp wide. */
    private class Sheet(val wide: Float, val isEasy: Boolean, high: Float = 1_010f) {
        val studio = CardStudio((wide * DENSITY).roundToInt(), (high * DENSITY).roundToInt(), DENSITY, isEasy = isEasy).also { it.pixels.fill(SHEET) }
        var y = 0f

        fun px(dp: Float) = studio.px(dp)

        /** Lines of [text], each [line] dp high, as Compose sets them: the first one's baseline follows from the font's height. */
        fun words(text: String, size: Float, line: Float, left: Float, room: Float, color: Int, isCentred: Boolean = false, isHeading: Boolean = false): Int {
            val lines = studio.wrap(text, px(room), size)
            lines.forEachIndexed { i, words ->
                val base = px(y + i * line + line / 2f + size * 0.36f)
                val at = if (isCentred) px(left + room / 2f) - studio.widthOf(words, size) / 2 else px(left)
                studio.text(words, at, base, size, color, isHeading = isHeading)
            }
            return lines.size
        }

        fun card(top: Float, high: Float) {
            val cell = studio.cell
            val insets = cornerInsets(px(18f).toFloat(), cell.toFloat())
            val h = px(high)
            for (r in 0 until h step cell) {
                val inset = insets.getOrNull(minOf(r, h - cell - r).coerceAtLeast(0) / cell)?.toInt() ?: 0
                studio.rect(px(MARGIN) + inset, px(top) + r, px(wide - 2 * MARGIN) - 2 * inset, cell, CARD)
            }
        }

        fun grid(grid: List<String>, middleX: Float, middleY: Float, dot: Float, one: Int? = null) = grid.trimmed().let {
            val d = (dot * DENSITY).roundToInt().coerceAtLeast(1)
            studio.grid(it, px(middleX) - it[0].length * d / 2, px(middleY) - it.size * d / 2, d, one = one)
        }
    }

    private fun draw(plan: WearPlan, strings: TestAppStrings, isEasy: Boolean, is24Hour: Boolean = false, wide: Float = 393f): BufferedImage = Sheet(wide, isEasy).run {
        val units = UnitFormat(strings)
        // Headline and sentence
        y = 11f
        words(plan.headline, 30f, 36f, 20f, wide - 40f, CardStudio.Primary)
        y += 36f
        y += 24f * words(plan.note, 16.8f, 24f, 20f, wide - 40f, CardStudio.Primary)
        y += 12f
        // The clothes
        val pieces = plan.pieces()
        val room = wide - 2 * MARGIN - 16f
        val columns = piecesInARow(pieces.size, room.dp)
        val each = room / columns
        val rows = pieces.chunked(columns)
        fun lines(text: String) = studio.wrap(text, px(each - 6f), NOTE).size
        val highs = rows.map { row -> row.maxOf { 16f + 42f + 5f + 18f * (lines(it.label) + (it.time?.let(::lines) ?: 0)) } }
        card(y, highs.sum() + 16f)
        y += 8f
        rows.forEachIndexed { r, row ->
            val top = y
            row.forEachIndexed { i, piece ->
                val left = MARGIN + 8f + (room - row.size * each) / 2f + i * each
                grid(piece.grid, left + each / 2f, top + 8f + 21f, WearArt.HERO_DOT_DP)
                y = top + 8f + 42f + 5f
                y += 18f * words(piece.label, NOTE, 18f, left + 3f, each - 6f, CardStudio.Primary, isCentred = true)
                piece.time?.let { words(it, NOTE, 18f, left + 3f, each - 6f, GREY, isCentred = true) }
            }
            y = top + highs[r]
        }
        y += 8f + 14f + 14f
        // The chart
        words(strings.get(R.string.wear_chart_title), 19f, 24f, 20f, wide - 40f, CardStudio.Primary, isHeading = true)
        y += 24f
        words(if (plan.isAhead) plan.window else strings.get(R.string.wear_chart_now), 14.95f, 20f, 20f, wide - 40f, GREY)
        y += 20f + 12f
        chart(plan, units, is24Hour)
        // Why
        y += 28f
        words(strings.get(R.string.wear_why), 23f, 28f, 32f, wide - 48f, CardStudio.Primary, isHeading = true)
        y += 28f + 12f
        val reasons = plan.reasons()
        fun nameRoom(reason: WearReason) = wide - 2 * MARGIN - 32f - 18f - 11f - 10f - studio.widthOf(plan.valueOf(reason.cause, units), 17.6f) / DENSITY
        val high = reasons.map { reason -> 14f + 22f + 18f * (plan.names(reason.worn)?.let { studio.wrap(it, px(nameRoom(reason)), NOTE).size } ?: 0) }
        card(y, high.sum() + 32f)
        y += 16f
        reasons.forEachIndexed { i, reason ->
            val top = y
            if (i > 0) studio.rect(px(MARGIN + 16f), px(top), px(wide - 2 * MARGIN - 32f), studio.cell, ChartRaster.GRID)
            grid(pixelTinyIconGrid(reason.cause.icon), MARGIN + 16f + 9f, top + high[i] / 2f, 18f / 20f, one = GREY)
            y = top + 7f
            words(strings.get(reason.cause.label), 17.6f, 22f, MARGIN + 16f + 29f, nameRoom(reason), CardStudio.Primary)
            y += 22f
            plan.names(reason.worn)?.let { words(it, NOTE, 18f, MARGIN + 16f + 29f, nameRoom(reason), GREY) }
            studio.textRight(plan.valueOf(reason.cause, units), px(wide - MARGIN - 16f), px(top + high[i] / 2f + 6.3f), 17.6f)
            y = top + high[i]
        }
        y += 16f + 10f
        y += 18f * words(strings.get(R.string.wear_footnote), NOTE, 18f, MARGIN + 5f, wide - 2 * MARGIN - 13f, GREY)
        studio.image(h = minOf(px(y + 16f), studio.height))
    }

    /** As `PixelChart` does it, whose cells are made by the app's own raster. */
    private fun Sheet.chart(plan: WearPlan, units: UnitFormat, is24Hour: Boolean) {
        val felt = plan.hours.mapNotNull { it.feltC?.let(units::tempValue) }
        val spec = plan.dayChart(units, felt.min() to felt.max(), is24Hour, null)
        val strips = listOf(plan.topStretches(), plan.besidesStretches()).filter { it.isNotEmpty() }
        val cell = studio.cell
        val x0 = px(MARGIN)
        val top = px(y)
        val signs = px(25f * strips.size) / cell * cell
        val all = px(wide - 2 * MARGIN)
        val columns = (all - px(34f)) / cell
        val rows = px(183f) / cell
        val raster = ChartRaster(spec, columns, rows, DENSITY / cell)
        // There is no bitmap on a computer, but its pixels are finished before it is asked for
        runCatching { raster.render() }
        val cells = ChartRaster::class.java.getDeclaredField("pixels").apply { isAccessible = true }.get(raster) as IntArray
        val y0 = top + signs
        for (r in 0 until raster.bitmapHeight) for (c in 0 until raster.bitmapWidth) {
            val argb = cells[r * raster.bitmapWidth + c]
            if (argb ushr 24 != 0) studio.rect(x0 + (c - raster.bleed) * cell, y0 + r * cell, cell, cell, argb)
        }
        val plotBottom = y0 + rows * cell
        val bottom = top + signs + px(183f + 32f)
        val firstLine = signs + raster.topPad * cell
        fun column(slot: Int) = x0 + raster.columnOf(slot.toFloat()) * cell
        strips.forEachIndexed { row, stretches ->
            val high = firstLine / strips.size
            for (sign in stretches) {
                if (sign.from > 0) studio.rect(column(sign.from), top + high * row, cell, (if (row == 0) plotBottom - top else high * (row + 1)) - high * row, ChartRaster.GRID)
                val room = minOf((sign.until - sign.from) * columns * cell / spec.slots, px(34f))
                val dot = (WearArt.SIGN_DOT_DP * DENSITY).roundToInt()
                sign.grid.trimmed().let { studio.grid(it, x0 + sign.from * columns * cell / spec.slots + room / 2 - it[0].length * dot / 2, top + high * row + maxOf(cell, high / 2 - it.size * dot / 2), dot) }
            }
        }
        studio.rect(x0, top, all, cell, ChartRaster.GRID)
        studio.rect(x0, bottom - cell, all, cell, ChartRaster.GRID)
        studio.rect(x0 + columns * cell, top, cell, bottom - top, ChartRaster.GRID)
        for (tick in spec.yTicks) studio.text(tick.label, x0 + columns * cell + px(7f), y0 + raster.rowOf(tick.at) * cell + px(4.5f), 12.5f, GREY)
        for (tick in spec.xTicks) studio.text(tick.label, column(tick.at.toInt()) + px(4f), (plotBottom + bottom) / 2 + px(4.5f), 12.5f, GREY)
        y += (bottom - top) / DENSITY
    }

    private fun save(name: String, image: BufferedImage) = File(checkNotNull(out), "$name.png").let { it.parentFile!!.mkdirs(); ImageIO.write(image, "png", it) }

    @Test
    fun sheets() {
        assumeTrue(out != null)
        val english = TestAppStrings.english()
        for (day in days) for (isEasy in listOf(false, true)) save(day.name + if (isEasy) "-easy" else "", draw(day.plan(english), english, isEasy))
        // On the narrowest phone, in every language
        for ((folder, strings) in TestAppStrings.folders()) for (day in days.filter { it.name in listOf("heat", "long-sleeves", "light-jacket-rain", "parka-snow") }) {
            save("languages/$folder-${day.name}", draw(day.plan(strings, is24Hour = true), strings, isEasy = false, is24Hour = true, wide = 360f))
        }
    }

    /** The headline has one line, and a name has two at most, with no word broken, on a phone 360 dp wide. */
    @Test
    fun namesHaveRoomInEveryLanguage() {
        val wrong = listOf(false, true).flatMap { isEasy ->
            val sheet = Sheet(360f, isEasy, high = 10f)
            TestAppStrings.folders().flatMap { (folder, strings) ->
                (Top.entries.map { it.label } + Extra.entries.map { it.label }).flatMap { label ->
                    val name = strings.get(label)
                    val room = sheet.px((360f - 2 * MARGIN - 16f) / 3 - 6f)
                    val lines = sheet.studio.wrap(name, room, NOTE)
                    listOfNotNull(
                        "$folder: $name is too long for a headline".takeIf { sheet.studio.widthOf(name, 30f) > sheet.px(320f) },
                        "$folder: $name on $lines".takeIf { lines.size > 2 || lines.any { sheet.studio.widthOf(it, NOTE) > room } }
                    )
                }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    private companion object {
        val DATE: LocalDate = LocalDate.of(2026, 7, 16)
        const val DENSITY = 2.75f
        const val MARGIN = 16f
        const val NOTE = 13.78f
        const val SHEET = 0xFF1A1A1C.toInt()
        const val CARD = 0xFF27262B.toInt()
        const val GREY = 0xFF8F8E94.toInt()
    }
}
