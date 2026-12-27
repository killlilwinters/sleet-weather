package com.sparkweather.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.sparkweather.app.cards.BoardCard
import com.sparkweather.app.cards.CardCorner
import com.sparkweather.app.cards.CardFace
import com.sparkweather.app.cards.CardFaces
import com.sparkweather.app.cards.CardFigures
import com.sparkweather.app.cards.FaceArea
import com.sparkweather.app.cards.HourSpan
import com.sparkweather.app.cards.LocalBoardCard
import com.sparkweather.app.cards.SquareCardColumn
import com.sparkweather.app.cards.keepsTouches
import com.sparkweather.app.cards.spanFigures
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.detail.cornerInsets
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.designsystem.PixelWeatherPalette
import com.sparkweather.core.model.CardSize
import com.sparkweather.core.model.WaveForecast
import com.sparkweather.core.model.WaveForm
import com.sparkweather.core.model.WeatherSceneState
import com.sparkweather.core.shaders.GlassCardFrame
import com.sparkweather.core.shaders.LocalGlassBackdrop
import com.sparkweather.core.shaders.LocalGlassCardFrame
import com.sparkweather.core.shaders.PixelLiquidGlassCard
import com.sparkweather.core.shaders.PixelLiquidGlassSwitch
import com.sparkweather.core.shaders.WaterInCard
import com.sparkweather.core.shaders.WordsOverWater
import com.sparkweather.core.shaders.cutUnderPinnedHeader
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** Whether the wave card has a height to show, and if not, why. */
internal enum class WaveCardState {
    READING,

    /** The city has no sea nearby. */
    INLAND,

    /** There is a sea, but no reading for this hour. */
    NO_READING;

    companion object {
        fun of(waves: WaveForecast?, hasReading: Boolean): WaveCardState = when {
            hasReading -> READING
            waves != null && !waves.isCoastal -> INLAND
            else -> NO_READING
        }
    }
}

/**
 * The waves of this hour, over a line of small crests or over a sea ([WaveForm]). Words and places are the
 * same in both forms and at every size: the small card stands in the upper left square, a larger one has
 * more of the waves, and the large one also says how high they get in the next 24 hours.
 *
 * Few cities have a sea, so it is the one card with a switch, which stands on it while the cards are
 * arranged ([onKeep] is not null). On, it [isKept] in every city and says where there are no waves. Off, it
 * is only where there are some, and elsewhere an empty place has the same switch while cards are arranged.
 * That one is as wide as the page and only as high as its words.
 */
@Composable
internal fun WaveHeightCard(
    waves: WaveForecast?,
    state: WaveCardState,
    isKept: Boolean,
    form: WaveForm,
    units: UnitFormat,
    /** The sky of the city, whose light is in the water. */
    scene: @Composable () -> WeatherSceneState,
    /** Each city has a sea of its own. */
    seed: Int,
    onKeep: ((Boolean) -> Unit)?,
    onOpen: () -> Unit
) {
    val isCard = isKept || state == WaveCardState.READING
    val now = WavesNow(waves.takeIf { state == WaveCardState.READING }, state)
    // A card that is just leaving keeps its last figures
    var shown by remember { mutableStateOf(now) }
    if (isCard && shown != now) shown = now
    val item = LocalBoardCard.current
    val switch: (@Composable () -> Unit)? = onKeep?.let { keep -> { WaveSwitch(isKept, keep) } }

    // From one to the other: the glass grows or shrinks to the height of what comes, and that fades in
    val cardShare = animateFloatAsState(if (isCard) 1f else 0f, tween(EXCHANGE_MS), label = "wave card")
    val hasCard by remember { derivedStateOf { cardShare.value > 0f } }
    val hasPlace by remember { derivedStateOf { cardShare.value < 1f } }
    val faces = listOf(true, false).filter { if (it) hasCard || isCard else hasPlace || !isCard }
    Layout(
        content = {
            for (card in faces) key(card) {
                if (card) {
                    Box(Modifier.graphicsLayer { alpha = cardShare.value }) { WaveCard(shown, form, units, scene, seed, switch, onOpen) }
                } else {
                    Box(
                        Modifier.graphicsLayer {
                            alpha = 1f - cardShare.value
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                    ) { WavePlace(state) { switch?.invoke() } }
                }
            }
        }
    ) { measurables, constraints ->
        // Another size, or on the way to one: the glass is as large as its frame says and not as this is
        val isSized = constraints.hasBoundedHeight
        val width = item?.fullPx?.takeIf { it > 0 } ?: constraints.maxWidth
        val square = item?.cellPx?.takeIf { it > 0 } ?: ((width - CardGap.roundToPx()) / 2)
        val placeables = measurables.mapIndexed { index, measurable ->
            measurable.measure(
                when {
                    !faces[index] -> Constraints.fixedWidth(width)
                    isSized -> Constraints.fixed(constraints.maxWidth, constraints.maxHeight)
                    else -> Constraints.fixed(width, square)
                }
            )
        }
        // As high as its neighbors would be, which a card as wide as the page has to say itself
        val height = if (isCard) square else placeables[faces.indexOf(false)].height
        if (isSized) item?.hasOwnHeight(height)
        layout(constraints.maxWidth, if (isSized) constraints.maxHeight else height) {
            placeables.forEachIndexed { index, placeable -> placeable.place(0, 0, zIndex = if (faces[index] == isCard) 1f else 0f) }
        }
    }
}

private const val EXCHANGE_MS = 220

private data class WavesNow(val waves: WaveForecast?, val state: WaveCardState)

@Composable
private fun WaveSwitch(isOn: Boolean, onSwitch: (Boolean) -> Unit) {
    val label = stringResource(R.string.waves_switch)
    PixelLiquidGlassSwitch(
        checked = isOn,
        onCheckedChange = onSwitch,
        modifier = Modifier.keepsTouches(LocalBoardCard.current).semantics { contentDescription = label }
    )
}

/** What the switch does, for who sees it. A screen reader hears it from the switch itself. */
@Composable
private fun SwitchLabel(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.waves_switch)
    BoxWithConstraints(modifier.clearAndSetSemantics { }) {
        Text(label, style = MetricText.note.fittedTo(label, maxWidth), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun WaveCard(
    now: WavesNow,
    form: WaveForm,
    units: UnitFormat,
    scene: @Composable () -> WeatherSceneState,
    seed: Int,
    switch: (@Composable () -> Unit)?,
    onOpen: () -> Unit
) {
    val waves = now.waves
    val item = LocalBoardCard.current
    val minute by rememberEpochMinute()
    // Null for the moment until the page leaves the card out
    val height = waves?.heightAt(minute * 60)
    val value = remember(units, height) { units.waveHeight(height) }
    val next24 = CardFace(CardSize.LARGE, FaceArea.BESIDE) {
        val hour = minute / 60
        val span = remember(waves, hour) { waves?.nextHours(hour * 3600L) }
        CardFigures(spanFigures(span, units::waveHeight), stringResource(R.string.precip_next_24h))
    }
    PixelLiquidGlassCard(cornerRadius = CardCorner.SQUARE.dp, modifier = Modifier.fillMaxSize().then(if (now.state == WaveCardState.INLAND) Modifier else Modifier.quietClickable(onOpen))) {
        if (height != null && form == WaveForm.WATER) {
            // The label of the switch stands a line further down, where the waves are
            val label = animateFloatAsState(if (switch != null) 1f else 0f, tween(EXCHANGE_MS), label = "words over water")
            WaterInCard(
                meters = height,
                scene = scene(),
                cornerRadius = CardCorner.SQUARE.dp,
                words = remember(item) { WaterWords(item, label) },
                largestPx = { item?.fullPx ?: 0 },
                modifier = Modifier.matchParentSize(),
                seed = seed
            )
        }
        SquareCardColumn(
            padding = MetricCardStyle.Padding,
            headerPadding = MetricCardStyle.FoldedPadding,
            faces = if (now.state == WaveCardState.READING) listOf(next24) else emptyList(),
            header = {
                Box(Modifier.padding(horizontal = MetricCardStyle.Side)) { BentoHeader("wave", stringResource(R.string.card_wave_height)) }
            },
            behind = if (height != null && form == WaveForm.ORIGINAL) ({ WaveCrests(height, item) }) else null
        ) {
            Spacer(Modifier.height(MetricCardStyle.gap(6.dp)))
            BoxWithConstraints(MetricCardStyle.Inset.fillMaxWidth()) {
                val style = PixelTheme.typography.metricValueLarge.copy(fontSize = 26.sp)
                if (switch == null) {
                    WaveFigure(value, style, isNow = height != null)
                } else {
                    // Beside the switch on a small card
                    val fitted = style.fittedTo(value, maxWidth - WaveStyle.SwitchRoom)
                    Box(Modifier.fillMaxWidth().height(WaveStyle.FigureHeight), contentAlignment = Alignment.CenterStart) {
                        Text(value, style = fitted, maxLines = 1, softWrap = false)
                        Box(Modifier.align(Alignment.CenterEnd).atRightEnd(item)) { switch() }
                    }
                }
            }
            if (switch != null) SwitchLabel(MetricCardStyle.Inset)
            if (now.state != WaveCardState.READING) {
                Spacer(Modifier.weight(1f))
                CardNote(stringResource(if (now.state == WaveCardState.INLAND) R.string.waves_none else R.string.waves_empty))
            }
        }
    }
}

/** The figure and "Now", which stands below it where a long unit leaves no room. */
@Composable
private fun WaveFigure(value: String, style: TextStyle, isNow: Boolean) {
    FlowRow(
        Modifier.heightIn(min = WaveStyle.FigureHeight).wrapContentHeight(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(value, style = style, maxLines = 1, softWrap = false)
        if (isNow) Text(stringResource(R.string.time_now), style = PixelTheme.typography.caption, maxLines = 1, softWrap = false)
    }
}

/**
 * Takes what stands at the right end of the small card along to that of a wide one, where the empty place
 * has its switch too. On a large card the figures of the day stand there, and it comes back.
 */
private fun Modifier.atRightEnd(item: BoardCard?): Modifier = if (item == null) this else graphicsLayer {
    translationX = (item.fullPx - item.cellPx) * CardFaces.shown(CardSize.WIDE, item.wideness, item.tallness)
}

/**
 * A repeating pixel crest, not a time series: only its height says how high the waves are, up to 3 m. It
 * lies in what the words leave of the card, larger on a large one, and a wider card has more crests.
 */
@Composable
private fun WaveCrests(meters: Float, item: BoardCard?) {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    Spacer(
        Modifier.fillMaxSize().drawBehind {
            val width = item?.widthNow ?: size.width
            val height = item?.heightNow ?: size.height
            val crests = Crests.on(
                heightDp = height / density,
                squareDp = (item?.cellPx?.toFloat() ?: size.height) / density,
                tallness = item?.tallness ?: 0f,
                meters = meters
            ) ?: return@drawBehind
            val side = MetricCardStyle.Side.toPx()
            val line = crests.line.dp.toPx().let { max(1, (it / cell).roundToInt()) } * cell
            val turn = 2f * PI.toFloat() * cell / crests.length.dp.toPx()
            for (i in 0 until ((width - 2f * side) / cell).toInt()) {
                val x = side + i * cell
                val y = ((crests.middle + sin(i * turn) * crests.height) * density / cell).roundToInt() * cell
                drawRect(Color(0xFFA3EDFF), Offset(x, y), Size(cell, line))
                drawRect(Color(0xFF38B9EC), Offset(x, y + line), Size(cell, line))
            }
        }
    )
}

/** How the crests lie on a card, in dp: around [middle], each [length] long and [height] high to either side, drawn with two lines of [line]. */
internal class Crests private constructor(val middle: Float, val length: Float, val height: Float, val line: Float) {
    companion object {
        private const val LENGTH = 36f
        private const val HEIGHT = 28f * 0.35f
        private const val LINE = 0.7f

        /** Above them is the figure, or the lower edge of the small card, and below them the edge. */
        private const val FOOT = 12f

        // As the whole is enlarged for a small and for a large card
        private const val SMALL = 1.6f
        private const val LARGE = 2.6f

        /** Null while a card that is just coming has no room for them. */
        fun on(heightDp: Float, squareDp: Float, tallness: Float, meters: Float): Crests? {
            val tall = tallness.coerceIn(0f, 1f)
            val top = lerp(WaveStyle.WORDS_BOTTOM, squareDp, tall)
            val bottom = heightDp - FOOT
            val room = (bottom - top) / 2f
            if (room <= 0f) return null
            val scale = lerp(SMALL, LARGE, tall)
            val height = HEIGHT * scale * (meters / 3f).coerceIn(0f, 1f)
            return Crests((top + bottom) / 2f, LENGTH * scale, height.coerceAtMost(room), LINE * scale)
        }
    }
}

/** Lowest, highest and mean of the 24 hours from [fromEpochSec] on, or null without two readings among them. */
internal fun WaveForecast.nextHours(fromEpochSec: Long): HourSpan? {
    val heights = (0L until 24L).mapNotNull { heightAt(fromEpochSec + it * 3600L) }
    return if (heights.size < 2) null else HourSpan(heights.min(), heights.max(), heights.average().toFloat())
}

/**
 * The corner of the card its words stand in, which reaches further as the figures of the large card come out,
 * and with the [label] of the switch.
 */
private class WaterWords(private val item: BoardCard?, private val label: State<Float>) : WordsOverWater {
    private val figures: Float
        get() = if (item == null) 0f else CardFaces.shown(CardSize.LARGE, item.wideness, item.tallness)
    override val right: Float get() = lerp(WaveStyle.WORDS_RIGHT, WaveStyle.FIGURES_RIGHT, figures)
    override val bottom: Float
        get() = max(lerp(WaveStyle.WORDS_BOTTOM, WaveStyle.FIGURES_BOTTOM, figures), lerp(WaveStyle.WORDS_BOTTOM, WaveStyle.LABEL_BOTTOM, label.value))
}

private object WaveStyle {
    val Side = 18.dp

    /** Dp from the corner of the card to the end of its words, and of the figures beside them on the large card. */
    const val WORDS_RIGHT = 176f
    const val WORDS_BOTTOM = 84f
    const val LABEL_BOTTOM = 108f
    const val FIGURES_RIGHT = 400f
    const val FIGURES_BOTTOM = 164f

    /** The line of the figure, and what of its width the switch takes. */
    val FigureHeight = 40.dp
    val SwitchRoom = 72.dp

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
                SwitchLabel()
                Text(
                    stringResource(
                        if (state == WaveCardState.INLAND) R.string.waves_place_inland else R.string.waves_place_no_reading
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
