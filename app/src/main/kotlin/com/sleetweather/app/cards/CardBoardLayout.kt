package com.sleetweather.app.cards

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.ParentDataModifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.sleetweather.app.CardGap
import com.sleetweather.app.CellPicture
import com.sleetweather.app.CellRaster
import com.sleetweather.app.detail.cornerInsets
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import com.sleetweather.core.shaders.LocalGlassBackdrop
import com.sleetweather.core.shaders.LocalCatchesWeather
import com.sleetweather.core.shaders.LocalGlassCardFrame
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** The card on the board that something is in. */
internal val LocalBoardCard = staticCompositionLocalOf<BoardCard?> { null }

/**
 * Lays out the cards of [board] in [columns], of which [isBuilt] says whether they are there yet (see
 * [com.sleetweather.app.PageAssembly]). [page] is what scrolls. [content] is one element for each card.
 */
@Composable
internal fun CardBoardLayout(
    board: CardBoard,
    isBuilt: (PageCard) -> Boolean,
    page: () -> LayoutCoordinates?,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    content: @Composable (PageCard) -> Unit
) {
    val isCalm = LocalAccessibilityStyle.current.reduceMotion
    SideEffect { board.reduceMotion = isCalm }
    LaunchedEffect(board) { board.run() }

    val shown = board.present.filter(isBuilt)
    Layout(
        content = {
            for (card in shown) key(card) {
                val item = board[card]
                CompositionLocalProvider(LocalBoardCard provides item, LocalGlassCardFrame provides item.frame) {
                    CardSlotOnBoard(board, item, content)
                }
            }
        },
        modifier = modifier.onGloballyPositioned { coordinates ->
            board.coordinates = coordinates
            val top = page()?.takeIf { it.isAttached } ?: return@onGloballyPositioned
            board.placed(coordinates.positionInRoot(), top.localPositionOf(coordinates, Offset.Zero))
        }
    ) { measurables, constraints ->
        val gap = CardGap.roundToPx()
        val cell = (constraints.maxWidth - gap * (columns - 1)) / columns
        // Of a wide card. An odd pixel is given to it on a phone, where it ends at the page's margin
        val width = if (columns == 2) constraints.maxWidth else cell * 2 + gap
        board.measured(columns, cell, gap, density)
        val room = width + (CardMotion.STRETCH.dp * 2).roundToPx()
        val placeables = measurables.mapIndexed { index, measurable ->
            val card = shown[index]
            val form = measurable.parentData as CardForm
            val size = form.size
            when {
                form.hasRoom -> measurable.measure(Constraints.fixed(room, room))
                size == CardSize.WIDE && card.standardSize == CardSize.WIDE ->
                    measurable.measure(Constraints(minWidth = width, maxWidth = width)).also { board.ownHeight(card, it.height.toFloat()) }
                else -> measurable.measure(
                    Constraints.fixed(if (size.columns == 2) width else cell, if (size == CardSize.LARGE) width else cell)
                )
            }
        }
        if (board.isLive) {
            board.takeUpColumns()
            layout(constraints.maxWidth, board.heightPx) {
                placeables.forEachIndexed { index, placeable ->
                    val item = board[shown[index]]
                    placeable.placeWithLayer(0, 0, zIndex = if (item.isOnTop) 1f else 0f) {
                        translationX = item.left
                        translationY = item.top
                        alpha = item.alpha
                    }
                }
            }
        } else {
            val places = board.rows.places(board.sizes!!)
            val height = shown.maxOfOrNull { places[it]?.bottom ?: 0f } ?: 0f
            layout(constraints.maxWidth, height.roundToInt()) {
                placeables.forEachIndexed { index, placeable ->
                    val place = places[shown[index]] ?: return@forEachIndexed
                    placeable.place(place.left.roundToInt(), place.top.roundToInt())
                }
            }
        }
    }
}

/** What a card is laid out as. It comes from the composition, so content is never measured for a size it does not have yet. */
private data class CardForm(val size: CardSize, val hasRoom: Boolean)

private data class CardFormModifier(val form: CardForm) : ParentDataModifier {
    override fun Density.modifyParentData(parentData: Any?): Any = form
}

/** One card with what belongs to it while the cards are arranged. A new size composes only this. */
@Composable
private fun CardSlotOnBoard(board: CardBoard, item: BoardCard, content: @Composable (PageCard) -> Unit) {
    Box(CardFormModifier(CardForm(item.size, item.hasRoom))) {
        if (item.isOnTop) CardShadow(board, item)
        val isFirst by remember(board, item) { derivedStateOf { board.isInFirstRow(item.card) } }
        CompositionLocalProvider(LocalCatchesWeather provides isFirst) { content(item.card) }
        if (board.isEditing || board.isLive) CardHandle(board, item)
    }
}

/** How much of the card's upper end is under the page's pinned header, in px. Read it only where it is drawn. */
private fun CardBoard.cutOf(item: BoardCard): Float = (viewTop() - (inPage.y + item.top - scrolled)).coerceAtLeast(0f)

/** What a card in hand throws on those below: a few steps of shade on the pixel grid, seen only around the card. */
@Composable
private fun CardShadow(board: CardBoard, item: BoardCard) {
    val cell = LocalGlassBackdrop.current?.pixelSizePx ?: 2f
    Spacer(
        Modifier
            .graphicsLayer { alpha = item.frame.lift.coerceIn(0f, 1f) }
            .drawWithCache {
                val steps = ShadowSteps.map { grown -> grown.dp.toPx() to cornerInsets((CardCorner.SQUARE + grown).dp.toPx(), cell) }
                val drop = ShadowDrop.toPx()
                onDrawBehind {
                    val cut = board.cutOf(item)
                    if (item.frame.heightPx - cut < 2 * CardCorner.SQUARE.dp.toPx()) return@onDrawBehind
                    for ((grown, insets) in steps) {
                        val width = item.frame.widthPx + 2 * grown
                        val height = item.frame.heightPx - cut + 2 * grown
                        translate(-grown, cut - grown + drop) {
                            insets.forEachIndexed { row, inset ->
                                val line = Size(width - 2 * inset, cell)
                                drawRect(ShadowStep, Offset(inset, row * cell), line)
                                drawRect(ShadowStep, Offset(inset, height - (row + 1) * cell), line)
                            }
                            val corner = insets.size * cell
                            drawRect(ShadowStep, Offset(0f, corner), Size(width, (height - 2 * corner).coerceAtLeast(0f)))
                        }
                    }
                }
            }
    )
}

/** Dp the steps of the shadow reach beyond the card, which is seen from a little above. */
private val ShadowSteps = listOf(2f, 6f, 11f)
private val ShadowDrop = 3.dp
private val ShadowStep = Color(0x1F060C14)

/** The grip on the corner a card is resized by. It moves with the corner in a layer of its own. */
@Composable
private fun CardHandle(board: CardBoard, item: BoardCard) {
    if (item.sizes.size < 2) return
    val beside = with(LocalDensity.current) { CardGrip.Beside.toPx() }
    CellPicture(
        Modifier
            .size(CardGrip.Size)
            .graphicsLayer {
                val isLeft = item.isHandleOnLeft
                val over = CardGrip.Over.toPx()
                translationX = if (isLeft) -over else item.frame.widthPx - size.width + over
                translationY = item.frame.heightPx - size.height + over
                scaleX = if (isLeft) -1f else 1f
                // It goes with the last of a card that slides under the header
                val left = item.frame.heightPx - board.cutOf(item)
                alpha = board.marks * ((left - size.height) / size.height).coerceIn(0f, 1f)
            }
            // Beside the edge of the screen a pull inwards is also Android's gesture for Back, which ends the arranging
            .systemGestureExclusion { Rect(0f, 0f, it.size.width.toFloat(), it.size.height.toFloat()).inflate(beside) }
    ) { grip() }
}

/** Measures of the grip: a thick piece of the card's own rim, as on the iPhone's widgets. */
private object CardGrip {
    val Size = 34.dp

    /** How far its box stands out over the card's sides. */
    val Over = 4.dp

    /** How far around it a finger still takes hold of it, see [CardBoard.handleAt]. */
    val Beside = 10.dp
    const val HALF_WIDTH = 2.3f
    const val FROM_DEG = 14f
    const val TO_DEG = 76f
    const val LIGHT = 0xFFF6FAFF.toInt()
    const val EDGE = 0x66060C14
}

private fun CellRaster.grip() {
    val corner = 28f
    val middle = CardGrip.Size.value - CardGrip.Over.value - corner
    val from = CardGrip.FROM_DEG * PI.toFloat() / 180f
    val to = CardGrip.TO_DEG * PI.toFloat() / 180f
    val half = max(CardGrip.HALF_WIDTH, 1f / perDp)
    for (y in 0 until height) for (x in 0 until width) {
        val dx = (x + 0.5f) / perDp - middle
        val dy = (y + 0.5f) / perDp - middle
        // The nearest point of the arc, whose ends are round
        val angle = atan2(dy, dx).coerceIn(from, to)
        val away = hypot(dx - corner * cos(angle), dy - corner * sin(angle))
        if (away <= half) put(x, y, CardGrip.LIGHT) else if (away <= half + 1f / perDp) put(x, y, CardGrip.EDGE)
    }
}
