package com.sparkweather.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.sparkweather.app.cards.CardCorner
import com.sparkweather.app.cards.LocalBoardCard
import com.sparkweather.app.cards.keepsTouches
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.detail.cornerInsets
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.designsystem.PixelWeatherPalette
import com.sparkweather.core.model.WaveForecast
import com.sparkweather.core.model.WaveForm
import com.sparkweather.core.model.WeatherSceneState
import com.sparkweather.core.shaders.GlassCardFrame
import com.sparkweather.core.shaders.LocalGlassBackdrop
import com.sparkweather.core.shaders.LocalGlassCardFrame
import com.sparkweather.core.shaders.PinnedCardColumn
import com.sparkweather.core.shaders.PixelLiquidGlassCard
import com.sparkweather.core.shaders.PixelLiquidGlassSwitch
import com.sparkweather.core.shaders.PixelLiquidGlassToggle
import com.sparkweather.core.shaders.WaterInCard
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

/** The controls of the wave card while the cards are arranged. */
internal class WaveCardSwitches(val onShow: (Boolean) -> Unit, val onForm: (WaveForm) -> Unit)

/** What can stand in the place of the waves. */
private enum class WaveFace { ORIGINAL, WATER, PLACE }

/**
 * The waves of this hour, as a line with a small crest or as a sea, see [WaveForm]. The card is there
 * only while it has something to show, so it is the one card with a switch. While the cards are
 * arranged the switch stands on it, and the choice between its two forms ([switches] is not null). Where
 * there is no card, an empty place says why and has the same switch.
 */
@Composable
internal fun WaveHeightCard(
    waves: WaveForecast?,
    state: WaveCardState,
    form: WaveForm,
    units: UnitFormat,
    /** The sky of the city, whose light is in the water. */
    scene: @Composable () -> WeatherSceneState,
    /** Each city has a sea of its own. */
    seed: Int,
    switches: WaveCardSwitches?,
    onOpen: () -> Unit
) {
    // A card that is just leaving keeps its last figures
    var shown by remember { mutableStateOf(waves) }
    if (state == WaveCardState.SHOWN && shown != waves) shown = waves
    val switch: @Composable () -> Unit = { switches?.let { WaveSwitch(state != WaveCardState.OFF, it.onShow) } }
    val controls: (@Composable RowScope.() -> Unit)? = if (switches == null) null else ({
        WaveFormToggle(form, switches.onForm, Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        switch()
    })

    // From one to the other: the card grows or shrinks to the height of what comes, and that fades in.
    // A card stays below another one until it is covered, or for a moment there would be less glass
    val face = if (state != WaveCardState.SHOWN) WaveFace.PLACE else if (form == WaveForm.WATER) WaveFace.WATER else WaveFace.ORIGINAL
    val shares = WaveFace.entries.map { animateFloatAsState(if (it == face) 1f else 0f, tween(EXCHANGE_MS), label = "wave card") }
    val there by remember { derivedStateOf { WaveFace.entries.filter { shares[it.ordinal].value > 0f } } }
    val faces = if (face in there) there else there + face
    Layout(
        content = {
            for (each in faces) key(each) {
                val share = shares[each.ordinal]
                if (each == WaveFace.PLACE) {
                    Box(
                        Modifier.graphicsLayer {
                            alpha = share.value
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                    ) { WavePlace(state, switch) }
                } else {
                    Box(Modifier.graphicsLayer { alpha = if (each == face || face == WaveFace.PLACE) share.value else 1f }) {
                        if (each == WaveFace.WATER) WaterCard(shown, units, scene, seed, controls, onOpen)
                        else WaveCard(shown, units, controls, onOpen)
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        layout(constraints.maxWidth, placeables[faces.indexOf(face)].height) {
            placeables.forEachIndexed { index, placeable -> placeable.place(0, 0, zIndex = if (faces[index] == face) 1f else 0f) }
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

/** Which of its two forms the card has: a word for each, since a picture would have to be learned. */
@Composable
private fun WaveFormToggle(form: WaveForm, onForm: (WaveForm) -> Unit, modifier: Modifier) {
    val backdrop = LocalGlassBackdrop.current
    val names = listOf(stringResource(R.string.waves_form_original), stringResource(R.string.waves_form_water))
    val label = stringResource(R.string.waves_form)
    val style = PixelTheme.typography.caption.copy(color = PixelWeatherPalette.TextPrimary)
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
        val width = min(maxWidth, WaveStyle.FormWidth)
        PixelLiquidGlassToggle(
            selectedIndex = form.ordinal,
            onSelect = { onForm(WaveForm.entries[it]) },
            itemCount = names.size,
            pixelSizePx = backdrop?.pixelSizePx ?: 2f,
            tintAmount = backdrop?.tintAmount ?: 0.5f,
            trackTint = Color(WaveStyle.TRACK),
            modifier = Modifier.width(width).keepsTouches(LocalBoardCard.current).semantics { contentDescription = label }
        ) { index ->
            Text(names[index], style = style.fittedTo(names[index], width / names.size - 12.dp), maxLines = 1, softWrap = false)
        }
    }
}

/** The height of the present hour as a number, or "--" for the moment until the page leaves the card out. */
@Composable
private fun presentHeight(waves: WaveForecast?): Float? {
    val minute by rememberEpochMinute()
    return waves?.heightAt(minute * 60)
}

@Composable
private fun WaveCard(waves: WaveForecast?, units: UnitFormat, controls: (@Composable RowScope.() -> Unit)?, onOpen: () -> Unit) {
    val height = presentHeight(waves)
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
                if (controls != null) {
                    Spacer(Modifier.width(12.dp))
                    controls()
                    return@Row
                }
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
                Text(stringResource(R.string.time_now), style = typo.caption)
            }
        }
    }
}

/** The same card as a sea behind glass, with waves as high as the reading, see [WaterInCard]. */
@Composable
private fun WaterCard(
    waves: WaveForecast?,
    units: UnitFormat,
    scene: @Composable () -> WeatherSceneState,
    seed: Int,
    controls: (@Composable RowScope.() -> Unit)?,
    onOpen: () -> Unit
) {
    val height = presentHeight(waves)
    val value = remember(units, height) { units.waveHeight(height) }
    val typo = PixelTheme.typography
    PixelLiquidGlassCard(cornerRadius = CardCorner.WIDE.dp, modifier = Modifier.fillMaxWidth().quietClickable(onOpen)) {
        if (height != null) {
            WaterInCard(
                meters = height,
                scene = scene(),
                cornerRadius = CardCorner.WIDE.dp,
                quietRight = WaveStyle.WordsRight,
                quietBottom = WaveStyle.WordsBottom,
                modifier = Modifier.matchParentSize(),
                seed = seed
            )
        }
        PinnedCardColumn(
            header = { BentoHeader("wave", stringResource(R.string.card_wave_height)) },
            modifier = Modifier.fillMaxWidth().height(WaveStyle.WaterHeight).padding(horizontal = WaveStyle.Side, vertical = 16.dp)
        ) {
            // The figure and the controls stand where they stand on the other card
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(value, style = typo.metricValueLarge.copy(fontSize = 26.sp))
                Spacer(Modifier.width(12.dp))
                if (controls != null) controls() else Text(stringResource(R.string.time_now), style = typo.caption)
            }
        }
    }
}

private object WaveStyle {
    val Side = 18.dp

    /** As high as a wide card of two squares is on most phones. */
    val WaterHeight = 171.dp

    /** The corner of the card its words stand in. */
    val WordsRight = 176.dp
    val WordsBottom = 84.dp

    /** The selector of the two forms has room for two words and is no wider than it has to be. */
    val FormWidth = 172.dp
    const val TRACK = 0x8C3A3D45.toInt()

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
