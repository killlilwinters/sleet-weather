package com.sleetweather.app.wear

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sleetweather.app.MetricCardStyle
import com.sleetweather.app.MetricText
import com.sleetweather.app.R
import com.sleetweather.app.cards.BoardCard
import com.sleetweather.app.cards.CardCorner
import com.sleetweather.app.cards.CardFace
import com.sleetweather.app.cards.CardFaces
import com.sleetweather.app.cards.FaceArea
import com.sleetweather.app.cards.FaceTitle
import com.sleetweather.app.cards.LocalBoardCard
import com.sleetweather.app.cards.SquareCardColumn
import com.sleetweather.app.cards.arrangedByActions
import com.sleetweather.app.detail.withSmallPeriod
import com.sleetweather.app.fittedTo
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.ClothesInCard
import com.sleetweather.core.shaders.LocalGlassBackdrop
import com.sleetweather.core.shaders.PixelLiquidGlassCard
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.RoomLight
import kotlin.math.roundToInt

/**
 * What to wear, as clothes that are really there: folded between two lines of words on a square card, on a
 * rail below them on a tall one, and on the wider ones with the next twelve hours beside them. A design
 * study that the Display Lab puts on the page; its sentences are in English only, see [WearPlan].
 */
@Composable
internal fun WearCard(plan: WearPlan, scene: WeatherSceneState) {
    val item = LocalBoardCard.current
    val haptics = rememberClothesHaptics()
    val outfit = remember(plan) { plan.wardrobe() }
    val light = remember(scene) { RoomLight.of(scene) }
    val arrow = remember { WearArt.Arrow.trimmed().toImage() }
    PixelLiquidGlassCard(cornerRadius = CardCorner.SQUARE.dp, modifier = Modifier.fillMaxSize()) {
        ClothesInCard(
            outfit = outfit,
            light = light,
            columnPx = { item?.cellPx ?: 0 },
            onBump = haptics::bump,
            modifier = Modifier.matchParentSize(),
            between = { atDp ->
                val dot = (WearArt.HERO_DOT_DP * density).roundToInt().coerceAtLeast(1)
                drawDots(arrow, Offset(atDp * density, Clothes.PILE_DP * density), dot, PixelWeatherPalette.TextMuted)
            }
        )
        SquareCardColumn(
            padding = MetricCardStyle.Padding,
            headerPadding = MetricCardStyle.FoldedPadding,
            faces = listOf(CardFace(CardSize.LARGE, FaceArea.WHOLE) { if (item != null) Day(plan, item) }),
            header = { Box(MetricCardStyle.Inset) { WearHeader() } }
        ) {
            Spacer(Modifier.height(MetricCardStyle.gap(6.dp)))
            BoxWithConstraints(MetricCardStyle.Inset) {
                Text(plan.headline, style = MetricText.second.fittedTo(plan.headline, maxWidth), maxLines = 1, softWrap = false)
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                Sentence(plan.note, item, isAbove = true, Modifier.align(Alignment.TopStart))
                Sentence(plan.note, item, isAbove = false, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/** The sentence stands below folded clothes and above those on the rail. While they are on their way it is at neither place. */
@Composable
private fun Sentence(text: String, item: BoardCard?, isAbove: Boolean, modifier: Modifier) {
    BoxWithConstraints(
        modifier
            .graphicsLayer {
                val folded = if (item == null) 1f else Clothes.foldedAt(item.heightNow / density)
                alpha = if (isAbove) 1f - CardFaces.rise(folded, 0f, 0.3f) else CardFaces.rise(folded, 0.85f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .padding(horizontal = MetricCardStyle.Side)
    ) {
        Text(withSmallPeriod(text), style = MetricText.note.fittedTo(text, maxWidth, 2), maxLines = 2)
    }
}

@Composable
private fun WearHeader() {
    val title = stringResource(R.string.card_wear)
    val hanger = remember { GarmentIcons.Hanger.toImage() }
    BoxWithConstraints {
        val room = maxWidth - 20.dp
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dots(hanger, dot = 14f / 20f, Modifier.size(14.dp), PixelWeatherPalette.TextFaint)
            Spacer(Modifier.width(6.dp))
            Text(
                title,
                style = PixelTheme.typography.cardHeader.fittedTo(title, room),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.semantics { heading() }.arrangedByActions()
            )
        }
    }
}

/** Beside the clothes: the next twelve hours, and on a large card what is needed when. */
@Composable
private fun Day(plan: WearPlan, item: BoardCard) {
    val column = with(LocalDensity.current) { item.cellPx.toDp() } + CardFaces.Between
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .padding(start = column, top = CardFaces.Top, end = MetricCardStyle.Side)
                .graphicsLayer {
                    alpha = CardFaces.rise(item.wideness, 0.35f, 0.9f)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        ) {
            FaceTitle("NEXT 12 HOURS")
            Spacer(Modifier.height(9.dp))
            Row(Modifier.fillMaxWidth()) { for (hour in WearArt.HOURS) Hour(plan, hour, Modifier.weight(1f)) }
        }
        Column(
            Modifier
                .padding(start = column, top = WearArt.LINES_FROM.dp, end = MetricCardStyle.Side)
                .graphicsLayer {
                    alpha = CardFaces.shown(CardSize.LARGE, item.wideness, item.tallness)
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        ) { Lines(plan) }
    }
}

@Composable
private fun Hour(plan: WearPlan, hour: Int, modifier: Modifier) {
    if (hour >= plan.hours.size) return Spacer(modifier)
    val top = (if (hour == 0) plan.topGrid else plan.topAt(hour)?.grid)
    val besides = plan.besidesAt(hour)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        val time = if (hour == 0) stringResource(R.string.time_now) else plan.clock(hour)
        Text(withSmallPeriod(time), style = MetricText.note.copy(fontSize = 13.sp), maxLines = 1, softWrap = false)
        Garment(top, WearArt.STRIP_DOT_DP, 36.dp)
        Text(plan.degreesAt(hour), style = MetricText.note, maxLines = 1, softWrap = false)
        Garment(besides, WearArt.STRIP_DOT_DP, 34.dp)
    }
}

@Composable
private fun Lines(plan: WearPlan) {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    val rule = PixelWeatherPalette.TextFaint.copy(alpha = 0.3f)
    val rows = plan.lines.take(WearArt.LINES) + WearLine(emptyList(), "Feels like", plan.range)
    BoxWithConstraints {
        // One size for all of them, or a long one would stand small among the others
        val longest = rows.maxBy { it.label.length + it.time.length }.let { "${it.label}  ${it.time}" }
        val style: TextStyle = MetricText.note.fittedTo(longest, maxWidth - 24.dp)
        Column {
            for (row in rows) Row(
                Modifier.fillMaxWidth().height(WearArt.LINE.dp).drawBehind { drawRect(rule, size = Size(size.width, cell)) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.width(24.dp).padding(end = 6.dp), contentAlignment = Alignment.Center) {
                    if (row.grid.isEmpty()) PixelTinyIcon("thermo", tint = PixelWeatherPalette.TextMuted, modifier = Modifier.size(14.dp)) else Garment(row.grid, WearArt.TINY_DOT_DP, 18.dp)
                }
                Text(row.label, style = style.copy(color = PixelWeatherPalette.TextMuted), maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                Text(withSmallPeriod(row.time), style = style, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun Garment(grid: List<String>?, dot: Float, high: Dp) {
    val image = remember(grid) { grid?.trimmed()?.toImage() }
    if (image == null) Spacer(Modifier.height(high)) else Dots(image, dot, Modifier.fillMaxWidth().height(high))
}

/** [image] with one pixel for a dot of [dot] dp, in the middle of its place. */
@Composable
private fun Dots(image: ImageBitmap, dot: Float, modifier: Modifier, tint: Color? = null) = Spacer(
    modifier.drawBehind { drawDots(image, center, (dot * density).roundToInt().coerceAtLeast(1), tint) }
)

private fun DrawScope.drawDots(image: ImageBitmap, middle: Offset, dot: Int, tint: Color?) {
    val shown = IntSize(image.width * dot, image.height * dot)
    val at = IntOffset((middle.x - shown.width / 2f).roundToInt(), (middle.y - shown.height / 2f).roundToInt())
    drawImage(image, dstOffset = at, dstSize = shown, filterQuality = FilterQuality.None, colorFilter = tint?.let { ColorFilter.tint(it) })
}

private fun List<String>.toImage(): ImageBitmap {
    val wide = this[0].length
    val pixels = IntArray(wide * size) { i -> GarmentIcons.Palette[this[i / wide][i % wide]] ?: 0 }
    return Bitmap.createBitmap(pixels, wide, size, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** A grid without its empty rows and columns, so that things line up by what is seen of them. */
internal fun List<String>.trimmed(): List<String> {
    val rows = filter { row -> row.any { it != '.' } }
    val left = rows.minOf { row -> row.indexOfFirst { it != '.' } }
    val right = rows.maxOf { row -> row.indexOfLast { it != '.' } }
    return rows.map { it.substring(left, right + 1) }
}

/** What to have besides the top at [hour]. */
internal fun WearPlan.besidesAt(hour: Int): List<String>? {
    val h = hours[hour]
    return when {
        h.mm >= WearPlan.WET_MM && !h.isSnow -> GarmentIcons.Umbrella
        h.mm >= WearPlan.WET_MM -> GarmentIcons.SnowBoots
        (h.uv ?: 0f) >= WearPlan.UV_STRONG && h.isOpenSky -> GarmentIcons.SunHat
        (h.uv ?: 0f) >= WearPlan.UV_PROTECT && h.isOpenSky -> GarmentIcons.Sunglasses
        (h.feltC ?: 9f) < WearPlan.HAT_C -> GarmentIcons.Beanie
        else -> null
    }
}

/** Measures of the card, in dp. */
internal object WearArt {
    /** A dot of the clothes icons: 5, 4 and 2 pixels on most phones. They keep one size at every Pixel Size, as the weather icons do. */
    const val HERO_DOT_DP = 1.82f
    const val STRIP_DOT_DP = 1.1f
    const val TINY_DOT_DP = 0.73f

    /** The rows beside the clothes of a large card. */
    const val LINES_FROM = 168f
    const val LINE = 29f
    const val LINES = 4
    val HOURS = listOf(0, 4, 8, 12)

    val Arrow = listOf(
        "....W...",
        "....WW..",
        "WWWWWWW.",
        "WWWWWWWW",
        "WWWWWWW.",
        "....WW..",
        "....W..."
    )
}
