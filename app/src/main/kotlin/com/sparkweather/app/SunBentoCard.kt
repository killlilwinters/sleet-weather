package com.sparkweather.app

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.sparkweather.app.cards.BoardCard
import com.sparkweather.app.cards.CardFace
import com.sparkweather.app.cards.CardFaces
import com.sparkweather.app.cards.CardFigure
import com.sparkweather.app.cards.CardFigures
import com.sparkweather.app.cards.CardSlot
import com.sparkweather.app.cards.FaceArea
import com.sparkweather.app.cards.LocalBoardCard
import com.sparkweather.app.detail.NO_VALUE
import com.sparkweather.app.detail.duration
import com.sparkweather.app.detail.hourTick
import com.sparkweather.app.detail.withSmallPeriod
import com.sparkweather.core.data.SunDetailsCalculator
import com.sparkweather.core.designsystem.PixelTheme
import com.sparkweather.core.model.AstronomyInfo
import com.sparkweather.core.model.CardSize
import com.sparkweather.core.model.SavedLocation
import com.sparkweather.core.model.SunEvent
import com.sparkweather.core.model.SunLight
import com.sparkweather.core.shaders.LocalGlassBackdrop
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun SunPathBentoCard(
    astronomy: AstronomyInfo,
    events: List<SunEvent>,
    location: SavedLocation,
    modifier: Modifier = Modifier
) {
    val strings = rememberAppStrings()
    val is24Hour = rememberIs24Hour()
    val epochMinute by rememberEpochMinute()
    val zone = remember(location.timezoneId) { zoneOf(location.timezoneId) }
    val card = remember(astronomy, events, zone, epochMinute, is24Hour, strings) {
        SunCard.of(astronomy, events, zone, epochMinute * 60, is24Hour, strings)
    }
    val item = LocalBoardCard.current?.takeIf { it.isMoreThanSmall }
    val slot = remember { CardSlot(MetricCardStyle.Padding) }

    // Worked out only for a card that shows it, and again on another day
    val isLarger = item != null
    val light by produceState<SunLight?>(null, isLarger, location, astronomy.sunriseEpochSec) {
        if (isLarger) value = SunDetailsCalculator().light(location)
    }
    fun time(epochSec: Long?) = epochSec?.let { clockLabel(it, zone, is24Hour) } ?: NO_VALUE
    val daylight = light?.let { duration(it.daylightSec, strings) } ?: NO_VALUE
    val first = CardFigure(stringResource(R.string.sun_row_first_light), time(light?.firstEpochSec))
    val last = CardFigure(stringResource(R.string.sun_row_last_light), time(light?.lastEpochSec))
    val total = CardFigure(stringResource(R.string.sun_row_total_daylight), daylight)

    val faces = listOf(
        CardFace(CardSize.LARGE, FaceArea.WHOLE) { item?.let { SunArc(it, slot, card) } },
        CardFace(CardSize.WIDE, FaceArea.BESIDE) {
            // The curve passes between them
            Box {
                Box(Modifier.height(SunStyle.TwoFigures)) { CardFigures(listOf(first, last)) }
                val text = stringResource(R.string.sun_total_daylight_caption, daylight)
                BoxWithConstraints(Modifier.align(Alignment.BottomEnd)) {
                    Text(
                        text, style = MetricText.note.fittedTo(text, maxWidth), maxLines = 1, softWrap = false,
                        modifier = Modifier.snug(MetricText.note)
                    )
                }
            }
        },
        CardFace(CardSize.LARGE, FaceArea.BESIDE) {
            Box { Box(Modifier.height(SunStyle.ThreeFigures)) { CardFigures(listOf(first, last, total)) } }
        },
        CardFace(CardSize.LARGE, FaceArea.BELOW) { DayQuarters(is24Hour) }
    )
    MetricCard(
        icon = if (card.isUp) "sunset" else "sunrise",
        title = stringResource(if (card.isUp) R.string.card_sunset_title else R.string.card_sunrise_title),
        modifier = modifier,
        faces = faces
    ) {
        CardNumber(withSmallPeriod(card.time))
        // From edge to edge of the card
        if (item == null) {
            CellPicture(Modifier.fillMaxWidth().weight(1f), card) { sunPath(card) }
            EventNote(card.note)
        } else {
            val density = LocalDensity.current
            Spacer(Modifier.fillMaxWidth().weight(1f).then(with(slot) { Modifier.markedOn(item, density) }))
            // On a large card it moves up to the time, out of the way of the curve
            Box(Modifier.graphicsLayer { translationY = -slot.height * SunStyle.largeness(item) }) { EventNote(card.note) }
        }
    }
}

private object SunStyle {
    /** What the figures take with their empty line for a title, on a wide and on a large card. */
    val TwoFigures = 64.dp
    val ThreeFigures = 90.dp

    /** The curve of a large card, from its upper edge and above its lower one, where the hours are. */
    val LargeTop = 96.dp
    val LargeFoot = 32.dp

    fun largeness(item: BoardCard): Float = item.tallness.coerceIn(0f, 1f)
}

/** Six, twelve and eighteen o'clock under the curve of a large card. */
@Composable
private fun DayQuarters(is24Hour: Boolean) {
    val style = PixelTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 14.sp)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val card = maxWidth + CardFaces.Side * 2
        for (quarter in 1..3) {
            Text(
                withSmallPeriod(hourTick(quarter * 6, is24Hour)), style = style, maxLines = 1,
                modifier = Modifier.centredAt(card * (quarter / 4f) - CardFaces.Side, maxHeight - 8.dp)
            )
        }
    }
}

/**
 * The sun's way on a card that is larger, or about to be. It is drawn anew for every width and height
 * the glass has, on the pixel grid, into one bitmap that is made once.
 */
@Composable
private fun SunArc(item: BoardCard, slot: CardSlot, card: SunCard) {
    val px = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    val picture = remember(card, px) { ArcPicture(card, px) }
    Spacer(
        Modifier.drawBehind {
            if (slot.height <= 0) return@drawBehind
            val large = SunStyle.largeness(item)
            val top = lerp(slot.top.toFloat(), SunStyle.LargeTop.toPx(), large).roundToInt()
            val bottom = lerp((slot.top + slot.height).toFloat(), item.fullPx - SunStyle.LargeFoot.toPx(), large)
            // From edge to edge of the glass, wherever that is just now
            val left = -item.frame.contentX
            with(picture) { draw(left.roundToInt(), top, item.widthNow, bottom - top, size.width, size.height) }
        }
    )
}

private class ArcPicture(private val card: SunCard, private val px: Float) {
    private var pixels = IntArray(0)
    private var bitmap: Bitmap? = null
    private var image: androidx.compose.ui.graphics.ImageBitmap? = null
    private var shownWidth = 0
    private var shownHeight = 0

    /** [width] by [height] px of a card that never gets larger than [mostWidth] by [mostHeight], give or take a stretch. */
    fun DrawScope.draw(left: Int, top: Int, width: Float, height: Float, mostWidth: Float, mostHeight: Float) {
        val mostColumns = ceil(mostWidth * STRETCHED / px).toInt().coerceAtLeast(1)
        val mostRows = ceil(mostHeight / px).toInt().coerceAtLeast(1)
        val columns = ceil(width / px).toInt().coerceIn(1, mostColumns)
        val rows = ceil(height / px).toInt().coerceIn(1, mostRows)
        val target = bitmap?.takeIf { it.width >= mostColumns && it.height >= mostRows }
            ?: Bitmap.createBitmap(mostColumns, mostRows, Bitmap.Config.ARGB_8888).also {
                bitmap = it
                image = it.asImageBitmap()
                pixels = IntArray(mostColumns * mostRows)
                shownWidth = 0
            }
        if (columns != shownWidth || rows != shownHeight) {
            pixels.fill(0, 0, min(pixels.size, columns * rows))
            CellRaster(columns, rows, density / px, pixels).sunPath(card)
            target.setPixels(pixels, 0, columns, 0, 0, columns, rows)
            shownWidth = columns
            shownHeight = rows
        }
        drawImage(
            image ?: return,
            srcSize = IntSize(columns, rows),
            dstOffset = IntOffset(left, top),
            dstSize = IntSize((columns * px).roundToInt(), (rows * px).roundToInt()),
            filterQuality = FilterQuality.None
        )
    }

    private companion object {
        /** Glass that is pulled past its largest size is this much wider at the most. */
        const val STRETCHED = 1.15f
    }
}
