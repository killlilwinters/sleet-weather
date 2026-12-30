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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sleetweather.app.MetricCardStyle
import com.sleetweather.app.MetricText
import com.sleetweather.app.R
import com.sleetweather.app.cards.BoardCard
import com.sleetweather.app.cards.CardChart
import com.sleetweather.app.cards.CardCorner
import com.sleetweather.app.cards.CardFace
import com.sleetweather.app.cards.CardFaces
import com.sleetweather.app.cards.ChartArt
import com.sleetweather.app.cards.FaceArea
import com.sleetweather.app.cards.FaceTitle
import com.sleetweather.app.cards.LocalBoardCard
import com.sleetweather.app.cards.SquareCardColumn
import com.sleetweather.app.cards.arrangedByActions
import com.sleetweather.app.cards.ruledAbove
import com.sleetweather.app.detail.withSmallPeriod
import com.sleetweather.app.fittedTo
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.WearForm
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.ClothesInCard
import com.sleetweather.core.shaders.PixelLiquidGlassCard
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.RoomLight
import kotlin.math.roundToInt

/**
 * What to wear, in words that are the same in both [forms][WearForm], and between or below them either as
 * icons side by side or as clothes that are really there: folded on a low card, on a rail on a high one.
 * What a card shows besides follows from its size alone. A design study that the Display Lab puts on the
 * page; its sentences are in English only, see [WearPlan].
 */
@Composable
internal fun WearCard(form: WearForm, plan: WearPlan, scene: WeatherSceneState) {
    val item = LocalBoardCard.current
    PixelLiquidGlassCard(cornerRadius = CardCorner.SQUARE.dp, modifier = Modifier.fillMaxSize()) {
        when (form) {
            WearForm.ICONS -> IconsInCard(plan, item, Modifier.matchParentSize())
            WearForm.CLOTHES -> Wardrobe(plan, scene, item, Modifier.matchParentSize())
        }
        SquareCardColumn(
            padding = MetricCardStyle.Padding,
            headerPadding = MetricCardStyle.FoldedPadding,
            faces = listOf(CardFace(CardSize.LARGE, FaceArea.WHOLE) { if (item != null) Day(form, plan, item) }),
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

@Composable
private fun Wardrobe(plan: WearPlan, scene: WeatherSceneState, item: BoardCard?, modifier: Modifier) {
    val haptics = rememberClothesHaptics()
    val outfit = remember(plan) { plan.wardrobe() }
    val light = remember(scene) { RoomLight.of(scene) }
    val arrow = remember { WearArt.Arrow.trimmed().toImage() }
    ClothesInCard(
        outfit = outfit,
        light = light,
        columnPx = { item?.cellPx ?: 0 },
        onBump = haptics::bump,
        modifier = modifier,
        between = { atDp ->
            val dot = (WearArt.HERO_DOT_DP * density).roundToInt().coerceAtLeast(1)
            drawDots(arrow, Offset(atDp * density, Clothes.PILE_DP * density), dot, PixelWeatherPalette.TextMuted)
        }
    )
}

/**
 * Up to three things side by side, or the two tops of a day that changes with an arrow between them. On a
 * high card the sentence is above them, so they lie lower there and slide as the card is pulled.
 */
@Composable
private fun IconsInCard(plan: WearPlan, item: BoardCard?, modifier: Modifier) {
    val shown = remember(plan) { plan.laidOut().map { (grid, tint) -> grid.trimmed().toImage() to tint } }
    val muted = PixelWeatherPalette.TextMuted
    val faint = PixelWeatherPalette.TextFaint
    Spacer(modifier.drawBehind {
        val dot = (WearArt.HERO_DOT_DP * density).roundToInt().coerceAtLeast(1)
        val folded = if (item == null) 1f else Clothes.foldedAt(item.heightNow / density)
        val middle = (WearArt.MIDDLE + (WearArt.MIDDLE_BELOW - WearArt.MIDDLE) * (1f - folded)) * density
        val side = 16.dp.toPx()
        val room = (item?.cellPx?.toFloat() ?: size.width) - 2 * side
        val gap = WearArt.gap(room, shown.sumOf { it.first.width } * dot, shown.size, density)
        var left = side
        for ((image, tint) in shown) {
            val wide = image.width * dot
            drawDots(image, Offset(left + wide / 2f, middle), dot, when (tint) { LaidOut.COLORS -> null; LaidOut.MUTED -> muted; LaidOut.FAINT -> faint })
            left += wide + gap
        }
    })
}

/** The sentence stands below what is in the middle of a low card, and above it on a high one. On the way it is at neither place. */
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

/** What there is room for besides: the next twelve hours, what is needed when, and what it feels like. The same for both forms, but for what is below. */
@Composable
private fun Day(form: WearForm, plan: WearPlan, item: BoardCard) {
    fun Modifier.shownAs(size: CardSize) = shown { CardFaces.shown(size, item.wideness, item.tallness) }
    Box(Modifier.fillMaxSize()) {
        val isWide = CardSize.WIDE in item.faces
        val isLarge = CardSize.LARGE in item.faces
        if (isWide || isLarge) Box(Modifier.beside(item, CardFaces.Top).shown { CardFaces.rise(item.wideness, 0.35f, 0.9f) }) { FaceTitle("NEXT 12 HOURS") }
        if (isWide) Hours(plan, WearArt.STRIP_DOT_DP, Modifier.beside(item, WearArt.HOURS_FROM.dp).shownAs(CardSize.WIDE))
        if (isLarge) {
            Box(Modifier.beside(item, WearArt.LINES_FROM.dp).shownAs(CardSize.LARGE)) { Lines(plan) }
            when (form) {
                WearForm.ICONS -> Box(Modifier.on(item) { cell, width -> below(cell, 8.dp, 0, width) }.shownAs(CardSize.LARGE)) { FeltChart(plan) }
                WearForm.CLOTHES -> Hours(plan, WearArt.LOW_DOT_DP, Modifier.on(item) { cell, width -> below(cell, 26.dp, cell, width) }.shownAs(CardSize.LARGE))
            }
        }
        if (CardSize.TALL in item.faces && form == WearForm.ICONS) {
            Column(Modifier.on(item) { cell, width -> IntRect(CardFaces.Side.roundToPx(), WearArt.ROWS_FROM.dp.roundToPx(), cell - CardFaces.Side.roundToPx(), width - CardFaces.Foot.roundToPx()) }.shownAs(CardSize.TALL)) {
                for (hour in WearArt.HOURS) HourRow(plan, hour, Modifier.weight(1f))
            }
        }
    }
}

private fun Modifier.shown(share: () -> Float) = graphicsLayer {
    alpha = share()
    compositingStrategy = CompositingStrategy.ModulateAlpha
}

/**
 * Lies at a [place] on the whole card, in px and told how large a square and the full width are. Those are
 * known only once the board has been measured, so nothing may ask for them while it is composed.
 */
private fun Modifier.on(item: BoardCard, place: Density.(cell: Int, width: Int) -> IntRect) = layout { measurable, constraints ->
    val at = place(item.cellPx, item.fullPx)
    val placeable = measurable.measure(Constraints.fixed(at.width.coerceAtLeast(0), at.height.coerceAtLeast(0)))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(at.left, at.top) }
}

/** To the right of the small card, [from] its upper edge on. */
private fun Modifier.beside(item: BoardCard, from: Dp) = on(item) { cell, width ->
    IntRect(cell + CardFaces.Between.roundToPx(), from.roundToPx(), width - CardFaces.Side.roundToPx(), cell - CardFaces.Foot.roundToPx())
}

/** In the lower half of a large card, [by] below the upper one, and from the left edge or from [column] on. */
private fun Density.below(cell: Int, by: Dp, column: Int, width: Int) = IntRect(
    if (column == 0) CardFaces.Side.roundToPx() else column + CardFaces.Between.roundToPx(), cell + by.roundToPx(), width - CardFaces.Side.roundToPx(), width - CardFaces.Foot.roundToPx()
)

/** Four moments side by side. */
@Composable
private fun Hours(plan: WearPlan, dot: Float, modifier: Modifier) = Row(modifier.fillMaxWidth()) {
    for (hour in WearArt.HOURS) Hour(plan, hour, dot, Modifier.weight(1f))
}

@Composable
private fun Hour(plan: WearPlan, hour: Int, dot: Float, modifier: Modifier) {
    if (hour >= plan.hours.size) return Spacer(modifier)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        HourTime(plan, hour)
        Garment(plan.topGridAt(hour), dot, (32.dp * (dot / WearArt.STRIP_DOT_DP) + 4.dp))
        Text(plan.degreesAt(hour), style = MetricText.note, maxLines = 1, softWrap = false)
        Garment(plan.besidesAt(hour), dot, (30.dp * (dot / WearArt.STRIP_DOT_DP) + 4.dp))
    }
}

/** The same moments below each other, on a card that is one column wide. */
@Composable
private fun HourRow(plan: WearPlan, hour: Int, modifier: Modifier) {
    if (hour >= plan.hours.size) return Spacer(modifier)
    Row(modifier.fillMaxWidth().ruledAbove(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(WearArt.ROW_TIME.dp)) { HourTime(plan, hour) }
        Garment(plan.topGridAt(hour), WearArt.STRIP_DOT_DP, 32.dp, Modifier.width(WearArt.ROW_ART.dp))
        Garment(plan.besidesAt(hour), WearArt.STRIP_DOT_DP, 32.dp, Modifier.width(WearArt.ROW_ART.dp))
        Text(plan.degreesAt(hour), Modifier.weight(1f), style = MetricText.note, textAlign = TextAlign.End, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun HourTime(plan: WearPlan, hour: Int) {
    val time = if (hour == 0) stringResource(R.string.time_now) else plan.clock(hour)
    Text(withSmallPeriod(time), style = MetricText.note.copy(fontSize = 13.sp), maxLines = 1, softWrap = false)
}

/** The felt temperature with the clothes as its scale. */
@Composable
private fun FeltChart(plan: WearPlan) {
    val spec = remember(plan) { plan.feltChart() } ?: return
    val scale = remember(spec) { plan.scaleOf(spec).map { (from, to, grid) -> ChartArt(from, to, grid.trimmed().toImage(), WearArt.TINY_DOT_DP) } }
    CardChart(spec, scale = scale)
}

/** What is needed when, spread over the height there is. */
@Composable
private fun Lines(plan: WearPlan) {
    val rows = plan.lines.take(WearArt.LINES) + WearLine(emptyList(), "Feels like", plan.range)
    BoxWithConstraints {
        // One size for all of them, or a long one would stand small among the others
        val longest = rows.maxBy { it.label.length + it.time.length }.let { "${it.label}  ${it.time}" }
        val style: TextStyle = MetricText.note.fittedTo(longest, maxWidth - 24.dp)
        val high = maxHeight
        Column {
            rows.forEachIndexed { i, row ->
                Row(
                    Modifier.fillMaxWidth().height(high / maxOf(WearArt.LINES, rows.size)).then(if (i > 0) Modifier.ruledAbove() else Modifier),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.width(24.dp).padding(end = 6.dp), contentAlignment = Alignment.Center) {
                        if (row.grid.isEmpty()) PixelTinyIcon("thermo", tint = PixelWeatherPalette.TextMuted, modifier = Modifier.size(14.dp)) else Garment(row.grid, WearArt.TINY_DOT_DP, 18.dp, Modifier.fillMaxWidth())
                    }
                    Text(row.label, style = style.copy(color = PixelWeatherPalette.TextMuted), maxLines = 1, softWrap = false)
                    Spacer(Modifier.weight(1f))
                    Text(withSmallPeriod(row.time), style = style, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun Garment(grid: List<String>?, dot: Float, high: Dp, modifier: Modifier = Modifier.fillMaxWidth()) {
    val image = remember(grid) { grid?.trimmed()?.toImage() }
    if (image == null) Spacer(modifier.height(high)) else Dots(image, dot, modifier.height(high))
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
