package com.sparkweather.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparkweather.app.cards.CardCorner
import com.sparkweather.app.cards.LocalBoardCard
import com.sparkweather.app.cards.keepsTouches
import com.sparkweather.app.detail.Axis
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.detail.cornerInsets
import com.sparkweather.app.detail.curveAt
import com.sparkweather.app.detail.hourTick
import com.sparkweather.app.detail.waveAxis
import com.sparkweather.app.detail.withSmallPeriod
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.designsystem.PixelWeatherPalette
import com.sparkweather.core.model.WaveForecast
import com.sparkweather.core.shaders.GlassCardFrame
import com.sparkweather.core.shaders.LocalGlassBackdrop
import com.sparkweather.core.shaders.LocalGlassCardFrame
import com.sparkweather.core.shaders.PinnedCardColumn
import com.sparkweather.core.shaders.PixelLiquidGlassCard
import com.sparkweather.core.shaders.PixelLiquidGlassSwitch
import com.sparkweather.core.shaders.cutUnderPinnedHeader
import java.time.Instant
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Whether the wave card is shown, and if not, why. */
internal enum class WaveCardState {
    SHOWN,

    /** The user does not want it. */
    OFF,

    /** The city has no sea nearby. */
    INLAND,

    /** There is a sea, but no reading for this hour. */
    NO_READING;

    companion object {
        fun of(waves: WaveForecast?, hasReading: Boolean, isWanted: Boolean): WaveCardState = when {
            !isWanted -> OFF
            hasReading -> SHOWN
            waves != null && !waves.isCoastal -> INLAND
            else -> NO_READING
        }
    }
}

/**
 * The waves of the coming hours. The card is there only while it has something to show, so it is the one
 * card with a switch. While the cards are arranged the switch stands on it ([onSwitch] is not null), and
 * where there is no card, an empty place says why and has the same switch.
 */
@Composable
internal fun WaveHeightCard(
    waves: WaveForecast?,
    state: WaveCardState,
    zone: ZoneId,
    units: UnitFormat,
    onSwitch: ((Boolean) -> Unit)?,
    onOpen: () -> Unit
) {
    // A card that is just leaving keeps its last figures
    var shown by remember { mutableStateOf(waves) }
    if (state == WaveCardState.SHOWN && shown != waves) shown = waves
    val switch: @Composable () -> Unit = { onSwitch?.let { WaveSwitch(state != WaveCardState.OFF, it) } }

    // From one to the other: the card grows or shrinks to the height of what comes, and they fade
    val isCard = state == WaveCardState.SHOWN
    val share = animateFloatAsState(if (isCard) 1f else 0f, tween(EXCHANGE_MS), label = "wave card")
    val hasCard by remember { derivedStateOf { share.value > 0f } }
    val hasPlace by remember { derivedStateOf { share.value < 1f } }
    Layout(
        content = {
            if (isCard || hasCard) Box(Modifier.graphicsLayer { alpha = share.value }) {
                WaveCard(shown, zone, units, switch.takeIf { onSwitch != null }, onOpen)
            }
            if (!isCard || hasPlace) Box(
                Modifier.graphicsLayer {
                    alpha = 1f - share.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
            ) { WavePlace(state, switch) }
        }
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        // The card comes first if both are there
        layout(constraints.maxWidth, (if (isCard) placeables.first() else placeables.last()).height) {
            placeables.forEach { it.place(0, 0) }
        }
    }
}

private const val EXCHANGE_MS = 220

@Composable
private fun WaveSwitch(isOn: Boolean, onSwitch: (Boolean) -> Unit) {
    val label = stringResource(R.string.waves_switch)
    PixelLiquidGlassSwitch(
        checked = isOn,
        onCheckedChange = onSwitch,
        modifier = Modifier.keepsTouches(LocalBoardCard.current).semantics { contentDescription = label }
    )
}

@Composable
private fun WaveCard(waves: WaveForecast?, zone: ZoneId, units: UnitFormat, switch: (@Composable () -> Unit)?, onOpen: () -> Unit) {
    val minute by rememberEpochMinute()
    val is24Hour = rememberIs24Hour()
    val height = waves?.heightAt(minute * 60)
    val hours = remember(waves, minute / 60, zone, units, is24Hour) { waves?.let { WaveHours.of(it, minute * 60, zone, units, is24Hour) } }
    val typo = PixelTheme.typography
    PixelLiquidGlassCard(cornerRadius = CardCorner.WIDE.dp, modifier = Modifier.fillMaxWidth().quietClickable(onOpen)) {
        PinnedCardColumn(
            header = {
                Box(Modifier.padding(horizontal = WaveStyle.Side)) { BentoHeader("wave", stringResource(R.string.card_wave_height)) }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().height(WaveStyle.Figures).padding(horizontal = WaveStyle.Side),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(units.waveOnCard(height), style = typo.metricValueLarge.copy(fontSize = 26.sp), maxLines = 1, modifier = Modifier.weight(1f))
                if (switch != null) {
                    Text(stringResource(R.string.waves_switch), style = MetricText.note.copy(textAlign = TextAlign.End), maxLines = 2, modifier = Modifier.weight(1.4f))
                    switch()
                } else if (hours != null) {
                    Text(
                        "${stringResource(R.string.card_figure_highest)}  ${units.waveOnCard(hours.highestM)}",
                        style = MetricText.note.copy(color = PixelWeatherPalette.TextSecondary), maxLines = 1
                    )
                }
            }
            if (hours != null) WaterChart(hours, stringResource(R.string.time_now))
        }
    }
}

private object WaveStyle {
    val Side = 18.dp
    val Figures = 48.dp
    val Water = 84.dp

    /** Length of a dash around the place of a card that is not there, and of the gap after it. */
    val Dash = 6.dp

    /** Dp from the lower edge up to where a calm sea lies: the hours are written below that. */
    const val DEPTH = 24f

    /** The highest wave stays this far below the upper edge of the water's picture. */
    const val HEADROOM = 8f

    const val FOAM = 0xFFD8F7FF.toInt()
    const val CREST = 0xFF7FDDF8.toInt()
    const val SHALLOW = 0xE635B4E4.toInt()
    const val DEEP = 0xE6123F74.toInt()
    const val GLINT = 0x59A3EDFF
    const val NOW = 0x8CF6FAFF.toInt()
    const val GUIDE = 0x4DDDE7F2
}

/** What the place of the wave card shows while the cards are arranged and it is not there. */
@Composable
private fun WavePlace(state: WaveCardState, switch: @Composable () -> Unit) {
    val frame = LocalGlassCardFrame.current
    Box(Modifier.fillMaxWidth().cutUnderPinnedHeader(CardCorner.WIDE.dp).dashedOutline(frame)) {
        Row(
            Modifier
                .graphicsLayer {
                    translationX = frame?.contentX ?: 0f
                    translationY = frame?.contentY ?: 0f
                }
                .fillMaxWidth().padding(horizontal = WaveStyle.Side, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                BentoHeader("wave", stringResource(R.string.card_wave_height))
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(
                        when (state) {
                            WaveCardState.OFF -> R.string.waves_place_off
                            WaveCardState.INLAND -> R.string.waves_place_inland
                            WaveCardState.NO_READING, WaveCardState.SHOWN -> R.string.waves_place_no_reading
                        }
                    ),
                    style = MetricText.note.copy(color = PixelWeatherPalette.TextSecondary)
                )
            }
            switch()
        }
    }
}

/** The outline of a card that is not there, in dashes, one virtual pixel thin. It gives way like a card. */
@Composable
private fun Modifier.dashedOutline(frame: GlassCardFrame?): Modifier {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    return drawWithCache {
        val color = Color(WaveStyle.NOW)
        val dash = WaveStyle.Dash.toPx()
        val insets = cornerInsets(CardCorner.WIDE.dp.toPx(), cell)
        val radius = insets.size * cell
        // The cells of the upper left corner that belong to a dash
        val corner = buildList {
            insets.forEachIndexed { row, inset ->
                val end = if (row == 0) radius else max(insets[row - 1], inset + cell)
                var x = inset
                while (x < end - cell / 2f) {
                    val angle = atan2(radius - (row + 0.5f) * cell, radius - x - cell / 2f)
                    if ((angle * radius / dash + 0.5f).toInt() % 2 == 1) add(Offset(x, row * cell))
                    x += cell
                }
            }
        }
        fun snapped(px: Float) = (px / cell).roundToInt() * cell
        onDrawBehind {
            val isLive = frame?.isLive == true
            val width = if (isLive) frame.widthPx else size.width
            val height = if (isLive) frame.heightPx else size.height
            val square = Size(cell, cell)
            for (at in corner) for (right in 0..1) for (below in 0..1) {
                val x = if (right == 0) at.x else width - at.x - cell
                val y = if (below == 0) at.y else height - at.y - cell
                drawRect(color, Offset(x, y), square)
            }
            fun side(length: Float, dashAt: (from: Float, long: Float) -> Unit) {
                val straight = length - 2 * radius
                val count = (straight / dash / 2f).roundToInt()
                for (i in 0 until count) dashAt(radius + snapped((i + 0.25f) * straight / count), snapped(dash))
            }
            side(width) { from, long ->
                drawRect(color, Offset(from, 0f), Size(long, cell))
                drawRect(color, Offset(from, height - cell), Size(long, cell))
            }
            side(height) { from, long ->
                drawRect(color, Offset(0f, from), Size(cell, long))
                drawRect(color, Offset(width - cell, from), Size(cell, long))
            }
        }
    }
}

/**
 * The water of the card: one height for every hour, in the unit on screen, from a little before now to
 * most of a day ahead. [now] and the [ticks] are counted in hours from the first.
 */
internal class WaveHours(
    val values: FloatArray,
    val axis: Axis,
    val now: Float,
    val highestM: Float,
    val ticks: List<Pair<Float, String>>,
    /** Heights to be named beside the water. */
    val levels: List<Pair<Float, String>>
) {
    /** Whether the water stays at or below [level] from the hour [from] to the end, so that its name can stand there. */
    fun isBelow(level: Float, from: Float): Boolean {
        val last = values.lastIndex.toFloat()
        // The curve may swing a hair beyond the figures it goes through
        val most = level + (axis.max - axis.min) * 0.02f
        var at = from.coerceIn(0f, last)
        while (at < last) {
            if (curveAt(values, at) > most) return false
            at += 0.25f
        }
        return values.last() <= most
    }

    companion object {
        /** So that the present hour stands inside the picture with something to compare it to. */
        private const val BEFORE = 3
        private const val HOURS = 24
        private const val HOUR_SEC = 3600L

        fun of(waves: WaveForecast, nowSec: Long, zone: ZoneId, units: UnitFormat, is24Hour: Boolean): WaveHours? {
            val present = ((nowSec - waves.startEpochSec) / HOUR_SEC).toInt().takeIf { nowSec >= waves.startEpochSec } ?: return null
            // Without gaps on either side of now, or there would be holes in the sea
            var first = present
            while (first > present - BEFORE && waves.metres.getOrNull(first - 1) != null) first--
            val heights = waves.metres.drop(first).take(HOURS + 1).takeWhile { it != null }.filterNotNull()
            // Now and at least one hour more
            if (heights.size < present - first + 2) return null
            val start = waves.startEpochSec + first * HOUR_SEC
            val highest = heights.drop(present - first).max()
            val axis = waveAxis(units, heights.max())
            return WaveHours(
                values = FloatArray(heights.size) { units.waveValue(heights[it]) },
                axis = axis,
                now = (nowSec - start) / HOUR_SEC.toFloat(),
                highestM = highest,
                ticks = heights.indices.mapNotNull { index ->
                    val hour = Instant.ofEpochSecond(start + index * HOUR_SEC).atZone(zone).hour
                    // A label right after "Now" would run into it
                    if (hour % 6 == 0 && index - (present - first) >= 3) index.toFloat() to hourTick(hour, is24Hour) else null
                },
                levels = listOf((axis.min + axis.max) / 2f, axis.max).map { it to units.shownWave(it) }
            )
        }
    }
}

/** From side to side of the card and down to its lower edge. Drawn once an hour; at rest it costs one picture. */
@Composable
private fun WaterChart(hours: WaveHours, now: String) {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    val measurer = rememberTextMeasurer(cacheSize = 12)
    val typo = PixelTheme.typography
    val style = typo.caption.copy(fontSize = 12.sp, lineHeight = 14.sp, color = PixelWeatherPalette.TextPrimary)
    Spacer(
        Modifier.fillMaxWidth().height(WaveStyle.Water).drawWithCache {
            val columns = ceil(size.width / cell).toInt().coerceAtLeast(1)
            val rows = ceil(size.height / cell).toInt().coerceAtLeast(1)
            val raster = CellRaster(columns, rows, density / cell).apply { water(hours) }
            val image = android.graphics.Bitmap.createBitmap(raster.pixels, columns, rows, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
            val shown = IntSize((columns * cell).roundToInt(), (rows * cell).roundToInt())
            fun measure(text: String) = measurer.measure(withSmallPeriod(text), style, maxLines = 1, softWrap = false)
            fun x(hour: Float) = hour / (hours.values.size - 1) * size.width
            val texts = mutableListOf<Pair<TextLayoutResult, Offset>>()
            val foot = size.height - 6.dp.toPx()
            for ((at, label) in listOf(hours.now to now) + hours.ticks) {
                val text = measure(label)
                val left = x(at) - text.size.width / 2f
                if (left >= 4.dp.toPx() && left + text.size.width <= size.width - 8.dp.toPx()) texts += text to Offset(left, foot - text.size.height)
            }
            for ((level, label) in hours.levels) {
                val text = measure(label)
                val left = size.width - text.size.width - 14.dp.toPx()
                if (!hours.isBelow(level, left / size.width * (hours.values.size - 1))) continue
                texts += text to Offset(left, raster.rowOf(hours, level) * cell - text.size.height)
            }
            onDrawBehind {
                drawImage(image, dstSize = shown, filterQuality = FilterQuality.None)
                for ((text, at) in texts) drawText(text, topLeft = Offset(at.x.roundToInt().toFloat(), at.y.roundToInt().toFloat()))
            }
        }
    )
}

private fun CellRaster.rowOf(hours: WaveHours, value: Float): Int {
    val calm = height - cells(WaveStyle.DEPTH)
    val top = cells(WaveStyle.HEADROOM) + cells(10f)
    val share = (value - hours.axis.min) / (hours.axis.max - hours.axis.min)
    return (calm - share * (calm - top)).roundToInt()
}

private fun CellRaster.water(hours: WaveHours) {
    val s = WaveStyle
    for ((level, _) in hours.levels) {
        val row = rowOf(hours, level)
        for (x in 0 until width) if (x % 4 < 2) put(x, row, s.GUIDE)
    }
    val foam = cells(1.6f).coerceAtLeast(1)
    val crest = cells(3f).coerceAtLeast(1)
    // Short glints in rows that follow the surface, as pixel art draws water
    val apart = cells(9f).coerceAtLeast(3)
    val period = cells(26f).coerceAtLeast(6)
    val length = cells(8f).coerceAtLeast(2)
    val thick = cells(1f).coerceAtLeast(1)
    for (x in 0 until width) {
        val surface = rowOf(hours, curveAt(hours.values, (x + 0.5f) / width * (hours.values.size - 1)))
        for (y in max(0, surface) until height) {
            val depth = y - surface
            val argb = when {
                depth < foam -> s.FOAM
                depth < foam + crest -> s.CREST
                else -> dithered(s.SHALLOW, s.DEEP, depth / (height * 0.75f), x, y)
            }
            put(x, y, argb)
            if (depth > foam + crest) {
                val line = depth / apart
                val shift = line * period * 5 / 8
                if (depth % apart < thick && (x + shift) % period < length) put(x, y, s.GLINT)
            }
        }
    }
    val at = (hours.now / (hours.values.size - 1) * width).roundToInt()
    val surface = rowOf(hours, curveAt(hours.values, hours.now))
    for (y in 0 until height - cells(22f)) if (y % 3 < 2) put(at, y, s.NOW)
    val dot = cells(9f).coerceAtLeast(3)
    val core = cells(6f).coerceAtLeast(2)
    bar(at - dot / 2, surface - dot / 2, dot, dot, dot / 2, 0xFF0A2A4A.toInt())
    bar(at - core / 2, surface - core / 2, core, core, core / 2, ForecastChartStyle.SNOW)
}
