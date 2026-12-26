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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sparkweather.app.cards.CardCorner
import com.sparkweather.app.cards.LocalBoardCard
import com.sparkweather.app.cards.keepsTouches
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.detail.cornerInsets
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
import kotlin.math.atan2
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
 * The waves of this hour. The card is there only while it has something to show, so it is the one
 * card with a switch. While the cards are arranged the switch stands on it ([onSwitch] is not null), and
 * where there is no card, an empty place says why and has the same switch.
 */
@Composable
internal fun WaveHeightCard(
    waves: WaveForecast?,
    state: WaveCardState,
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
                WaveCard(shown, units, switch.takeIf { onSwitch != null }, onOpen)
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
private fun WaveCard(waves: WaveForecast?, units: UnitFormat, switch: (@Composable () -> Unit)?, onOpen: () -> Unit) {
    val minute by rememberEpochMinute()
    // The page leaves the card out in an hour without a reading. "--" is only for the moment until it does
    val height = waves?.heightAt(minute * 60)
    val value = remember(units, height) { units.waveHeight(height) }
    val typo = PixelTheme.typography
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    PixelLiquidGlassCard(cornerRadius = CardCorner.WIDE.dp, modifier = Modifier.fillMaxWidth().quietClickable(onOpen)) {
        PinnedCardColumn(
            header = { BentoHeader("wave", stringResource(R.string.card_wave_height)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = WaveStyle.Side, vertical = 16.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(value, style = typo.metricValueLarge.copy(fontSize = 26.sp))
                Spacer(Modifier.weight(1f).padding(horizontal = 16.dp).height(28.dp).drawBehind {
                    if (height == null) return@drawBehind
                    // A repeating pixel crest, not a time series. Only its amplitude changes.
                    val amplitude = (height / 3f).coerceIn(0f, 1f) * size.height * 0.35f
                    val columns = (size.width / cell).toInt()
                    for (i in 0 until columns) {
                        val offset = kotlin.math.sin(i * cell / 36.dp.toPx() * 2 * Math.PI)
                        val y = kotlin.math.round((size.height * 0.5f + offset * amplitude) / cell).toFloat() * cell
                        drawRect(Color(0xFFA3EDFF), Offset(i * cell, y), Size(cell, cell))
                        drawRect(Color(0xFF38B9EC), Offset(i * cell, y + cell), Size(cell, cell))
                    }
                })
                if (switch != null) switch() else Text(stringResource(R.string.time_now), style = typo.caption)
            }
        }
    }
}

private object WaveStyle {
    val Side = 18.dp

    /** Length of a dash around the place of a card that is not there, and of the gap after it. */
    val Dash = 6.dp
    const val DASHES = 0x8CF6FAFF.toInt()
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
        val color = Color(WaveStyle.DASHES)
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
