package com.sleetweather.core.shaders

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset

/**
 * Where a glass card is and how large, while that is not what it was laid out for: on its way to
 * another place, growing under a finger or giving way to another card. The glass is then drawn for
 * this size, with its own corners, rim, light and sky, and nothing is laid out or composed.
 *
 * Provide one around each card that can move, see [LocalGlassCardFrame]. As long as it is not
 * [isLive] the card is where the layout has put it and costs what any card does.
 */
@Stable
class GlassCardFrame {
    /** True while [moveTo] decides about the card. */
    var isLive by mutableStateOf(false)
        private set
    var widthPx by mutableFloatStateOf(0f)
        private set
    var heightPx by mutableFloatStateOf(0f)
        private set

    /** Radius of the corners on the way between two shapes, or 0 for the card's own. */
    var radiusPx by mutableFloatStateOf(0f)

    /** 0 = lies on the page, 1 = in somebody's hand: lit a little more. */
    var lift by mutableFloatStateOf(0f)

    /** How far what is on the card is moved, so that it stays in the middle of a card that gives way. */
    var contentX by mutableFloatStateOf(0f)
        private set
    var contentY by mutableFloatStateOf(0f)
        private set

    /** Its corner among the other cards, px: what the page does with all of them alike does not change it. */
    var onBoard = Offset.Zero
        private set

    private var corner = Offset.Zero
    private var topInPage = 0f
    private val followers = ArrayList<(corner: Offset, topInPage: Float, size: Size) -> Unit>(2)

    /** Tells [follower] at once and at every step where the card is: its corner in the root, its top in the page and its size. */
    internal fun follow(follower: (corner: Offset, topInPage: Float, size: Size) -> Unit) {
        followers += follower
        if (isLive) follower(corner, topInPage, Size(widthPx, heightPx))
    }

    internal fun unfollow(follower: (corner: Offset, topInPage: Float, size: Size) -> Unit) {
        followers -= follower
    }

    /**
     * The card has its [corner] here in the root now, its top edge at [topInPage] of the page that
     * scrolls (see [CardPinLine.content]), and this size. Among the other cards it is [onBoard].
     */
    fun moveTo(
        corner: Offset,
        topInPage: Float,
        width: Float,
        height: Float,
        contentX: Float = 0f,
        contentY: Float = 0f,
        onBoard: Offset = Offset.Zero
    ) {
        this.onBoard = onBoard
        widthPx = width
        heightPx = height
        this.contentX = contentX
        this.contentY = contentY
        this.corner = corner
        this.topInPage = topInPage
        isLive = true
        for (i in followers.indices) followers[i](corner, topInPage, Size(width, height))
    }

    /** The card is where the layout has it again. */
    fun rest() {
        isLive = false
        radiusPx = 0f
        lift = 0f
        contentX = 0f
        contentY = 0f
    }
}

val LocalGlassCardFrame = staticCompositionLocalOf<GlassCardFrame?> { null }

/** The size to draw a card for that was laid out with [laidOut]. */
internal fun GlassCardFrame?.sizeOr(laidOut: Size): Size =
    if (this == null || !isLive) laidOut else Size(widthPx, heightPx)

internal fun GlassCardFrame?.radiusOr(own: Float): Float = if (this == null || !isLive || radiusPx <= 0f) own else radiusPx

/** Draws with [size] in place of the size of the element, which can be larger or smaller. */
internal inline fun DrawScope.drawSized(size: Size, block: DrawScope.() -> Unit) {
    if (size == this.size) block() else inset(0f, 0f, this.size.width - size.width, this.size.height - size.height, block)
}
