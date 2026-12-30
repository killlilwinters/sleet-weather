package com.sleetweather.app.cards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sleetweather.app.MetricText
import com.sleetweather.app.detail.ChartGlyphs
import com.sleetweather.app.detail.ChartRaster
import com.sleetweather.app.detail.ChartSpec
import com.sleetweather.app.detail.ChartTop
import com.sleetweather.app.detail.withSmallPeriod
import com.sleetweather.app.fittedTo
import com.sleetweather.app.snug
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.shaders.LocalGlassBackdrop
import kotlin.math.min
import kotlin.math.roundToInt

/** A title for what is beside a small card, on the line of the card's own. */
@Composable
internal fun FaceTitle(text: String) {
    val style = PixelTheme.typography.cardHeader
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Text(text, style = style.fittedTo(text, maxWidth), maxLines = 1, softWrap = false)
    }
}

/** A name with its figure. */
internal class CardFigure(val label: String, val value: String)

/** [figures] under each other with the height shared out between them, below a [title] if they need one. */
@Composable
internal fun CardFigures(figures: List<CardFigure>, title: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        // Without a title its line stays free, so figures stand at the same height on every card
        FaceTitle(title ?: " ")
        Spacer(Modifier.padding(top = 4.dp))
        figures.forEachIndexed { index, figure ->
            FigureRow(figure, Modifier.weight(1f).then(if (index > 0) Modifier.ruledAbove() else Modifier))
        }
    }
}

@Composable
internal fun FigureRow(figure: CardFigure, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        // One size for both, so a long name does not stand small beside its large figure
        val style = MetricText.note.fittedTo("${figure.label}  ${figure.value}", maxWidth)
        Row(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                figure.label,
                style = style.copy(color = PixelWeatherPalette.TextMuted),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.snug(MetricText.note)
            )
            Text(withSmallPeriod(figure.value), style = style, maxLines = 1, softWrap = false, modifier = Modifier.snug(MetricText.note))
        }
    }
}

/** A line of one virtual pixel along the upper edge. */
@Composable
internal fun Modifier.ruledAbove(): Modifier {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    return drawBehind { drawRect(RuleColor, size = Size(size.width, cell)) }
}

/** What stands in the place of a chart that a forecast stored by an older version has no figures for. */
@Composable
internal fun NoChart(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MetricText.note.copy(color = PixelWeatherPalette.TextFaint), textAlign = TextAlign.Center)
    }
}

/** Stands at the right edge of a chart in the middle of the values it is for, if it fits between them. */
internal class ChartArt(val from: Float, val to: Float, val image: ImageBitmap, val dotDp: Float)

/**
 * The charts of the detail sheets on a card: the same raster and colours, with fewer labels, and
 * nothing in it can be touched. Made once for its size; the card may then stretch around it.
 */
@Composable
internal fun CardChart(spec: ChartSpec, modifier: Modifier = Modifier, scale: List<ChartArt> = emptyList()) {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val typo = PixelTheme.typography
    val style = remember(typo) { typo.caption.copy(fontSize = 12.sp, lineHeight = 14.sp) }
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val arrows = (spec.top as? ChartTop.Arrows)?.fromDeg.orEmpty()
            val glyphCell = min(cell, ChartGlyphs.CoarsestCell.toPx())
            val stripPx = if (arrows.isEmpty()) 0f else ((ARROW_STRIP.dp.toPx() / cell).toInt() * cell)
            val columns = ((size.width - spec.axisWidth.toPx()) / cell).toInt()
            val rows = ((size.height - stripPx - HOUR_STRIP.dp.toPx()) / cell).toInt()
            if (columns < 8 || rows < 8) return@drawWithCache onDrawBehind {}

            val raster = ChartRaster(spec, columns, rows, 1.dp.toPx() / cell)
            val image = raster.render().asImageBitmap()
            val plotWidth = columns * cell
            val plotBottom = stripPx + rows * cell
            val offset = IntOffset((-raster.bleed * cell).roundToInt(), stripPx.roundToInt())
            val shown = IntSize((raster.bitmapWidth * cell).roundToInt(), (raster.bitmapHeight * cell).roundToInt())

            fun measure(text: String) = measurer.measure(withSmallPeriod(text), style, maxLines = 1, softWrap = false)
            val labels = mutableListOf<Pair<TextLayoutResult, Offset>>()
            for (tick in spec.yTicks) if (tick.label.isNotEmpty()) {
                val text = measure(tick.label)
                val y = stripPx + (raster.rowOf(tick.at) + 0.5f) * cell - text.size.height / 2f
                labels += text to Offset(plotWidth + 6.dp.toPx(), y.coerceIn(0f, size.height - text.size.height))
            }
            for (level in spec.levels) {
                labels += measure(level.label) to Offset(0f, stripPx + raster.rowOf(level.at) * cell + 2.dp.toPx())
            }
            val ticks = spec.xTicks.map { it to raster.columnOf(it.at) * cell }
            // Beside a scale they end with the plot, or the last one would run into the lowest figure
            val end = if (spec.yTicks.isEmpty()) size.width else plotWidth + 2.dp.toPx()
            for ((tick, x) in ticks) if (tick.label.isNotEmpty()) {
                val text = measure(tick.label)
                val left = x + 4.dp.toPx()
                if (left + text.size.width <= end) {
                    labels += text to Offset(left, plotBottom + (size.height - plotBottom - text.size.height) / 2f)
                }
            }
            val glyphs = arrows.mapIndexedNotNull { hour, from ->
                from?.takeIf { hour % ARROW_HOURS == 1 }?.let {
                    ChartGlyphs.arrow(it).asImageBitmap() to (hour + 0.5f) / spec.slots * plotWidth
                }
            }

            val arts = scale.mapNotNull { art ->
                val dot = (art.dotDp * density).roundToInt().coerceAtLeast(1)
                val high = art.image.height * dot
                val upper = raster.rowOf(art.to) * cell
                val lower = raster.rowOf(art.from) * cell
                if (lower - upper < high) null else Triple(
                    art.image,
                    IntOffset((plotWidth + 8.dp.toPx()).roundToInt(), (stripPx + (upper + lower - high) / 2f).roundToInt()),
                    IntSize(art.image.width * dot, high)
                )
            }

            onDrawBehind {
                for ((art, at, large) in arts) drawImage(art, dstOffset = at, dstSize = large, filterQuality = FilterQuality.None)
                drawImage(image, dstOffset = offset, dstSize = shown, filterQuality = FilterQuality.None)
                drawRect(RuleColor, Offset(0f, plotBottom), Size(size.width, cell))
                if (spec.axisWidth > 0.dp) drawRect(RuleColor, Offset(plotWidth, stripPx), Size(cell, size.height - stripPx))
                // The hour lines run on beside their labels, as in the sheets
                for ((tick, x) in ticks) if (tick.at > 0f) {
                    var y = plotBottom + cell * raster.dotPitch
                    while (y < size.height) {
                        drawRect(RuleColor, Offset(x, y), Size(cell * raster.dotWidth, min(cell * raster.dotLength, size.height - y)))
                        y += cell * raster.dotPitch
                    }
                }
                for ((text, at) in labels) label(text, at)
                for ((glyph, x) in glyphs) {
                    val side = (glyph.width * glyphCell).roundToInt()
                    drawImage(
                        glyph,
                        dstOffset = IntOffset((x - side / 2f).roundToInt().coerceAtLeast(0), ((stripPx - side) / 2f).roundToInt()),
                        dstSize = IntSize(side, side),
                        filterQuality = FilterQuality.None
                    )
                }
            }
        }
    )
}

private fun DrawScope.label(text: TextLayoutResult, at: Offset) =
    drawText(text, topLeft = Offset(at.x.roundToInt().toFloat(), at.y.roundToInt().toFloat()))

private val RuleColor = Color(ChartRaster.GRID)

/** Dp below the plot for the hours, and above it for the wind's arrows. */
private const val HOUR_STRIP = 18f
private const val ARROW_STRIP = 16f

/** Hours from one arrow to the next: on a card half as wide as a sheet there is room for half as many. */
private const val ARROW_HOURS = 4
