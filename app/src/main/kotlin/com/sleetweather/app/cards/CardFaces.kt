package com.sleetweather.app.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.shaders.PinnedCardColumn
import kotlin.math.roundToInt

/*
 * What a square card shows once it is larger. The small card itself stays in the upper left corner at
 * every size, laid out as a square and never stretched; the rest stands beside it and below. It is laid
 * out once for the size it belongs to, and only its opacity follows the glass as that grows.
 */

/** A part of a card there is no room for on a small one. */
internal class CardFace(val size: CardSize, val area: FaceArea, val content: @Composable () -> Unit)

internal enum class FaceArea {
    /** To the right of the small card. */
    BESIDE,

    /** Across the card below it. */
    BELOW,

    /** All of the card, and there unless it is a small one that lies still: for what grows with the glass. */
    WHOLE;

    /** In px of a card whose square is [cell] and whose full width is [width]. */
    fun place(cell: Int, width: Int, density: Density): IntRect = with(density) {
        val side = CardFaces.Side.roundToPx()
        val foot = CardFaces.Foot.roundToPx()
        when (this@FaceArea) {
            BESIDE -> IntRect(cell + CardFaces.Between.roundToPx(), CardFaces.Top.roundToPx(), width - side, cell - foot)
            BELOW -> IntRect(side, cell, width - side, width - foot)
            WHOLE -> IntRect(0, 0, width, width)
        }
    }
}

internal object CardFaces {
    val Side = 16.dp
    val Top = 8.dp
    val Foot = 10.dp

    /** From the small card to what is beside it, besides the padding the small one has. */
    val Between = 4.dp

    /** How far it comes from the left while it appears, as if drawn out by the glass. */
    private val Way = 18.dp

    /** How much of what belongs to [size] is seen on a card [wide] and [tall] on its way from small (0) to large (1). */
    fun shown(size: CardSize, wide: Float, tall: Float): Float = when (size) {
        CardSize.SMALL -> 1f - rise(maxOf(wide, tall), 0.1f, 0.55f)
        // One comes while the other goes, or a card held half way would be empty
        CardSize.WIDE -> rise(wide, 0.35f, 0.9f) * (1f - rise(tall, 0.1f, 0.6f))
        CardSize.LARGE -> rise(wide, 0.35f, 0.9f) * rise(tall, 0.2f, 0.75f)
        CardSize.TALL -> rise(tall, 0.35f, 0.9f) * (1f - rise(wide, 0.1f, 0.6f))
    }

    fun rise(value: Float, from: Float, to: Float): Float {
        val t = ((value - from) / (to - from)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** Lets something appear and go with the size it belongs to. */
    fun Modifier.shownOn(item: BoardCard, size: CardSize): Modifier = graphicsLayer {
        val wide = item.wideness
        alpha = shown(size, wide, item.tallness)
        translationX = -Way.toPx() * (1f - wide).coerceIn(0f, 1f)
        // Nothing in it overlaps, so it needs no picture of its own to fade
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/**
 * The column of a square glass card: [header] over [body], as on a small card whatever the size, and
 * around it those of the [faces] that belong to the sizes the card has or is just getting. [behind] all
 * of them lies what grows with the glass and is there at every size. [padding] is around the small card.
 */
@Composable
internal fun SquareCardColumn(
    padding: PaddingValues,
    headerPadding: Dp,
    faces: List<CardFace>,
    header: @Composable () -> Unit,
    behind: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit
) {
    val item = LocalBoardCard.current
    PinnedCardColumn(
        header = header,
        modifier = Modifier.asSmallCard(item).padding(padding),
        fillBody = true,
        headerPadding = headerPadding
    ) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (item != null && behind != null) {
                Box(Modifier.on(item, FaceArea.WHOLE, padding), propagateMinConstraints = true) { behind() }
            }
            Column(Modifier.fillMaxSize(), content = body)
            if (item != null) faces.forEach { face ->
                val isThere = if (face.area == FaceArea.WHOLE) item.isMoreThanSmall else face.size in item.faces
                if (isThere) key(face.size, face.area) {
                    Box(
                        Modifier
                            .on(item, face.area, padding)
                            .then(if (face.area == FaceArea.WHOLE) Modifier else with(CardFaces) { Modifier.shownOn(item, face.size) }),
                        propagateMinConstraints = true
                    ) { face.content() }
                }
            }
        }
    }
}

/** Lays a card's content out as a square in the upper left corner, however large the card is. */
internal fun Modifier.asSmallCard(item: BoardCard?): Modifier = layout { measurable, constraints ->
    val side = item?.cellPx ?: constraints.maxWidth
    val placeable = measurable.measure(if (item == null) constraints else Constraints.fixed(side, side))
    layout(constraints.maxWidth, if (item == null || !constraints.hasBoundedHeight) placeable.height else constraints.maxHeight) { placeable.place(0, 0) }
}

/** Puts something on its [area] of the card, from inside the small card's body, which fills what [padding] and header leave. */
private fun Modifier.on(item: BoardCard, area: FaceArea, padding: PaddingValues): Modifier = layout { measurable, constraints ->
    val place = area.place(item.cellPx, item.fullPx, this)
    val placeable = measurable.measure(Constraints.fixed(place.width.coerceAtLeast(0), place.height.coerceAtLeast(0)))
    val left = padding.calculateStartPadding(LayoutDirection.Ltr).roundToPx()
    val top = bodyTop(item.cellPx, padding, constraints.maxHeight)
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(place.left - left, place.top - top) }
}

/** Where the body of a small card begins, which is [height] high and reaches down to the padding. */
internal fun Density.bodyTop(cell: Int, padding: PaddingValues, height: Int): Int =
    cell - padding.calculateBottomPadding().toPx().roundToInt() - height

/** Where something stands on a small card, in px of the card, for what grows from there to elsewhere. Not state: it is set before anything is drawn. */
internal class CardSlot(private val padding: PaddingValues) {
    var left = 0
        private set
    var top = 0
        private set
    var width = 0
        private set
    var height = 0
        private set

    /** On an element right inside the column of [item]. */
    fun Modifier.markedOn(item: BoardCard, density: Density): Modifier = onPlaced { coordinates ->
        val body = coordinates.parentLayoutCoordinates ?: return@onPlaced
        val at = coordinates.positionInParent()
        left = at.x.roundToInt()
        top = at.y.roundToInt() + density.bodyTop(item.cellPx, padding, body.size.height)
        width = coordinates.size.width
        height = coordinates.size.height
    }
}
