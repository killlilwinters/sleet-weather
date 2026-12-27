package com.sleetweather.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.sleetweather.app.cards.BoardCard
import com.sleetweather.app.cards.CardFace
import com.sleetweather.app.cards.CardFaces
import com.sleetweather.app.cards.CardFigure
import com.sleetweather.app.cards.CardFigures
import com.sleetweather.app.cards.CardSlot
import com.sleetweather.app.cards.FaceArea
import com.sleetweather.app.cards.FigureRow
import com.sleetweather.app.cards.LocalBoardCard
import com.sleetweather.app.cards.ruledAbove
import com.sleetweather.core.model.AstronomyInfo
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.shaders.LocalGlassBackdrop
import com.sleetweather.core.shaders.PixelMoon3D
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun MoonPhaseBentoCard(
    astronomy: AstronomyInfo,
    timezoneId: String,
    isSouthernHemisphere: Boolean,
    modifier: Modifier = Modifier
) {
    val strings = rememberAppStrings()
    val px = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    val is24Hour = rememberIs24Hour()
    val item = LocalBoardCard.current?.takeIf { it.isMoreThanSmall }
    val slot = remember { CardSlot(MetricCardStyle.Padding) }
    val roll = astronomy.moonTiltRad ?: if (isSouthernHemisphere) PI.toFloat() else 0f

    val illumination = CardFigure(stringResource(R.string.moon_row_illumination), strings.percent(astronomy.moonIlluminationPct))
    val full = CardFigure(
        stringResource(R.string.moon_row_next_full),
        astronomy.nextFullMoonDays.let { if (it <= 0) stringResource(R.string.today) else pluralStringResource(R.plurals.days_count, it, it) }
    )
    val rise = CardFigure(stringResource(R.string.moon_row_moonrise), clockLabel(astronomy.moonriseTime, is24Hour))
    val set = CardFigure(stringResource(R.string.moon_row_moonset), clockLabel(astronomy.moonsetTime, is24Hour))
    // In the order of the day, as in the sheet
    val setsFirst = (minutesOf(astronomy.moonsetTime) ?: Int.MAX_VALUE) < (minutesOf(astronomy.moonriseTime) ?: Int.MAX_VALUE)
    val events = if (setsFirst) listOf(set, rise) else listOf(rise, set)

    val faces = listOf(
        CardFace(CardSize.LARGE, FaceArea.WHOLE) { item?.let { GrowingMoon(it, slot, astronomy.moonPhase, roll, px) } },
        CardFace(CardSize.WIDE, FaceArea.BESIDE) { CardFigures(listOf(illumination) + events + full) },
        CardFace(CardSize.LARGE, FaceArea.BELOW) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                MoonRow(illumination, full)
                MoonRow(events[0], events[1], Modifier.ruledAbove())
            }
        }
    )
    MetricCard(
        icon = "moon",
        title = strings.displayMoonPhase(astronomy.moonPhaseName).uppercase(strings.locale),
        modifier = modifier,
        faces = faces
    ) {
        if (item == null) {
            PixelMoon3D(
                phase = astronomy.moonPhase,
                pixelSizePx = px,
                rollRad = astronomy.moonTiltRad,
                isSouthernHemisphere = isSouthernHemisphere,
                showAtmosphereGlow = true,
                modifier = MetricCardStyle.Inset.fillMaxWidth().weight(1f)
            )
        } else {
            val density = LocalDensity.current
            Spacer(MetricCardStyle.Inset.fillMaxWidth().weight(1f).then(with(slot) { Modifier.markedOn(item, density) }))
        }
        EventNote(
            moonEventText(astronomy, zoneOf(timezoneId), is24Hour, strings),
            Modifier.fillMaxWidth().then(if (item == null) Modifier else with(CardFaces) { Modifier.shownOn(item, CardSize.SMALL) }),
            TextAlign.Center
        )
    }
}

@Composable
private fun MoonRow(left: CardFigure, right: CardFigure, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(MoonStyle.Row), horizontalArrangement = Arrangement.spacedBy(MoonStyle.Gutter)) {
        FigureRow(left, Modifier.weight(1f).fillMaxSize())
        FigureRow(right, Modifier.weight(1f).fillMaxSize())
    }
}

private object MoonStyle {
    val Row = 28.dp
    val Gutter = 24.dp

    /** The Moon of a wide card reaches from below the title to here above the card's lower edge. */
    val WideFoot = 10.dp

    /** The one of a large card has this free above it, and its two rows below. */
    val LargeTop = 26.dp
    val LargeFoot = 10.dp + Row * 2 + 4.dp
}

/**
 * The one Moon of a card on its way from small to large. It has a layer as large as it can ever be and
 * is drawn into it at the size of the moment, whole cells at a time, so it grows without being scaled.
 */
@Composable
private fun GrowingMoon(item: BoardCard, slot: CardSlot, phase: Float, roll: Float, px: Float) {
    val density = LocalDensity.current
    val wideFoot = with(density) { MoonStyle.WideFoot.roundToPx() }
    val largeTop = with(density) { MoonStyle.LargeTop.roundToPx() }
    val largeFoot = with(density) { MoonStyle.LargeFoot.roundToPx() }

    fun wideness() = item.wideness.coerceAtLeast(0f)
    fun largeness() = min(item.wideness, item.tallness).coerceAtLeast(0f)
    fun largeSide() = (item.fullPx - largeTop - largeFoot).coerceAtLeast(1)
    /** From the size on a small card to that on a wide one, and from there to the large one. */
    fun onTheWay(small: Float, wide: Float, large: Float) = lerp(lerp(small, wide, wideness().coerceAtMost(1f)), large, largeness())

    val wideHeight = { (item.cellPx - wideFoot - slot.top).toFloat() }
    PixelMoon3D(
        pixelSizePx = px,
        modifier = Modifier.layout { measurable, constraints ->
            val side = largeSide()
            val placeable = measurable.measure(Constraints.fixed(side, side))
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeable.placeWithLayer(0, 0) {
                    // Middles are corners of cells, and the disc stands around one
                    fun middle(length: Float) = floor(length / px * 0.5f) * px
                    val x = onTheWay(slot.left + middle(slot.width.toFloat()), slot.left + middle(slot.width.toFloat()), item.fullPx / 2f)
                    val y = onTheWay(slot.top + middle(slot.height.toFloat()), slot.top + middle(wideHeight()), largeTop + side / 2f)
                    translationX = (x - middle(side.toFloat())).roundToInt().toFloat()
                    translationY = (y - middle(side.toFloat())).roundToInt().toFloat()
                }
            }
        }
    ) { pose ->
        val side = largeSide().toFloat()
        val across = slot.width.toFloat()
        pose.hasGlow = true
        pose.rollRad = roll
        pose.lightFor(phase)
        pose.scale = onTheWay(min(across, slot.height.toFloat()), min(across, wideHeight()), side) / side
        slot.width > 0
    }
}
