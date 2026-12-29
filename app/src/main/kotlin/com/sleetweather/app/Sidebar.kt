package com.sleetweather.app

import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import com.sleetweather.core.shaders.drawBlurredSky
import com.sleetweather.core.shaders.LocalGlassBackdrop
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import com.sleetweather.core.shaders.LiquidGlassBackdropState
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sleetweather.core.shaders.SkyRoom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The city list beside the page of a wide window. It slides in from the left and pushes the page: the
 * header glides to its new middle, and the cards, which get other columns, fade out as they were and in
 * as they will be. The page is laid out for its new width once, while nothing of its cards is seen.
 */
@Stable
internal class Sidebar(private val scope: CoroutineScope) {
    var isOpen by mutableStateOf(false)
        private set

    /** Whether the page is laid out beside it. */
    var isPageNarrow by mutableStateOf(false)
        private set

    /** 0 = out of the window, 1 = there. */
    var shown by mutableFloatStateOf(0f)
        private set

    /** Opacity of the cards, and of all of the page while the city changes. */
    var cards by mutableFloatStateOf(1f)
        private set
    var page by mutableFloatStateOf(1f)
        private set

    /** The sky of the page, see [LendSkyTo]. */
    var backdrop by mutableStateOf<LiquidGlassBackdropState?>(null)

    /** The blurred sky as it was, while the page's place is taken by a sheet with the sky of another city. */
    private var heldSky by mutableStateOf<HeldSky?>(null)

    private class HeldSky(val picture: ImageBitmap, val scale: Size)

    suspend fun holdSky() {
        val sky = backdrop ?: return
        heldSky = HeldSky(sky.skyBlurLayer.toImageBitmap(), Size(sky.blurScaleX, sky.blurScaleY))
    }

    fun letSkyGo() {
        heldSky = null
    }

    /** The sky of a window that is [windowWidth] wide, from its left edge as far as there is room. */
    fun DrawScope.drawSky(windowWidth: Float) {
        val held = heldSky
        clipRect {
            if (held != null) {
                scale(held.scale.width, held.scale.height, pivot = Offset.Zero) { drawImage(held.picture) }
            } else {
                backdrop?.let {
                    // The page of a sheet has a sky as wide as the sheet, which is seen here after unfolding under one
                    val width = it.skyBlurLayer.size.width * it.blurScaleX
                    val fill = if (width > 0f && width < windowWidth * SHEET_SKY) windowWidth / width else 1f
                    scale(fill, pivot = Offset.Zero) { drawBlurredSky(it) }
                }
            }
        }
    }

    var isMoving by mutableStateOf(false)
        private set
    val isSeen: Boolean by derivedStateOf { shown > 0f }

    /** Reduce Motion: nothing slides, the sidebar and the page fade. */
    var reduceMotion = false
    private var sliding: Job? = null
    private var changes = 0
    private var changing: Job? = null

    /** From the choice of a city until it is there. A search ends with it. */
    var isCityChanging by mutableStateOf(false)
        private set

    fun toggle() = goTo(!isOpen)

    fun goTo(open: Boolean) {
        if (isOpen == open && !isMoving) return
        isOpen = open
        sliding?.cancel()
        sliding = scope.launch {
            isMoving = true
            val goal = if (open) 1f else 0f
            val slide = launch {
                if (reduceMotion) animate(shown, goal, animationSpec = tween(FADE_MS)) { value, _ -> shown = value }
                else animate(shown, goal, animationSpec = tween(SLIDE_MS, easing = FastOutSlowInEasing)) { value, _ -> shown = value }
            }
            if (isPageNarrow != open) {
                animate(cards, 0f, animationSpec = tween((OUT_MS * cards).roundToInt(), easing = LinearEasing)) { value, _ -> cards = value }
                isPageNarrow = open
                // Laid out and drawn once before any of it is seen
                repeat(2) { withFrameNanos { } }
            }
            animate(cards, 1f, animationSpec = tween(IN_MS, easing = LinearEasing)) { value, _ -> cards = value }
            slide.join()
            isMoving = false
        }
    }

    /** At once, as the window gets another shape. */
    fun jumpTo(open: Boolean) {
        sliding?.cancel()
        isOpen = open
        isPageNarrow = open
        shown = if (open) 1f else 0f
        cards = 1f
        isMoving = false
    }

    /** Another city is chosen in the list: what is on the page goes, [change] brings the other one, and it comes. */
    fun changeCity(change: suspend () -> Unit) {
        changing?.cancel()
        val turn = ++changes
        isCityChanging = true
        changing = scope.launch {
            try {
                animate(page, 0f, animationSpec = tween((CITY_OUT_MS * page).roundToInt(), easing = LinearEasing)) { value, _ -> page = value }
                change()
                withFrameNanos { }
                animate(0f, 1f, animationSpec = tween(CITY_IN_MS, easing = LinearEasing)) { value, _ -> page = value }
            } finally {
                // Another choice goes on from here
                if (turn == changes) {
                    page = 1f
                    isCityChanging = false
                }
            }
        }
    }

    /** How far the header stands from where it is laid out, in the unit of [width], so that it glides to its new middle. */
    fun headerShift(width: Float): Float = if (reduceMotion) 0f else (shown - if (isPageNarrow) 1f else 0f) * width / 2f

    /** How much of the page's sky is covered. As it begins to move there is a sky under it at once. */
    fun hiddenSky(window: WindowLayout): Float = if (shown >= 1f && !isMoving) window.sidebar / window.width else 0f

    /** Where the page stands in the sky, on its way too. */
    fun skyRoom(window: WindowLayout): SkyRoom =
        window.skyRoom((if (reduceMotion) (if (isPageNarrow) 1f else 0f) else shown) * window.sidebar / window.width)

    private companion object {
        /** A sky narrower than this share of the window is that of a sheet, and no matter of rounding. */
        const val SHEET_SKY = 0.95f

        // Measured on the Duo, every 50 ms: about 0.35 s for all of it, the cards gone within the first third
        const val SLIDE_MS = 360
        const val OUT_MS = 110
        const val IN_MS = 170
        const val FADE_MS = 180

        // A tap on another city: its text goes in a tenth of a second and comes in half as much more
        const val CITY_OUT_MS = 100
        const val CITY_IN_MS = 150
    }
}

/** Measures of what is in it. */
internal object SidebarStyle {
    val Button = 46.dp
    val ButtonIcon = 24.dp

    /** From the sidebar's right edge, and between its two buttons. */
    val ButtonEnd = 14.dp
    val ButtonGap = 10.dp

    /** From the window's left edge while it is closed. */
    val ButtonStart = 20.dp

    /** From the button's row to the first card. */
    val CardsBelow = 12.dp

    /** The buttons stand beside the status bar's foot, and never in the window's corner. */
    fun buttonTop(statusBar: Dp): Dp = maxOf(statusBar + 4.dp, 24.dp)
}

/** Goes into the host of the page's sky, which the sidebar outside of it shows as well. */
@Composable
internal fun LendSkyTo(sidebar: Sidebar) {
    val backdrop = LocalGlassBackdrop.current
    SideEffect { sidebar.backdrop = backdrop }
}

/**
 * What the list lies on: the page's sky, blurred and darkened, without an edge. The list draws it itself,
 * so that the glass of its buttons and of the search has it to bend.
 */
@Composable
internal fun rememberSidebarGround(sidebar: Sidebar): DrawScope.() -> Unit {
    val style = LocalAccessibilityStyle.current
    val shade = if (style.reduceTransparency) SolidShade else SidebarShade
    // The sky beside it is darker then
    val contrast = if (style.increaseContrast) CONTRAST_SHADE else Color.Transparent
    val windowWidth = LocalWindowLayout.current.width.dp
    return remember(sidebar, shade, contrast, windowWidth) {
        {
            drawRect(SolidGround)
            with(sidebar) { drawSky(windowWidth.toPx()) }
            if (contrast.alpha > 0f) drawRect(contrast)
            drawRect(shade)
        }
    }
}

private val SidebarShade = Color(0x7A080D16)
private val SolidShade = Color(0xF00E1520)

/** Until the page has a sky. */
private val SolidGround = Color(0xFF18222F)

/** [width] wide and as high as the window, out of it on the left or in it as far as [sidebar] is. */
internal fun Modifier.slidesWith(sidebar: Sidebar, width: Dp): Modifier = layout { measurable, constraints ->
    val px = width.roundToPx()
    val placeable = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
    layout(constraints.maxWidth, placeable.height) {
        // Out of reach while it is closed
        if (sidebar.isSeen) placeable.place(0, 0) else placeable.place(-px, 0)
    }
}.graphicsLayer {
    if (sidebar.reduceMotion) alpha = sidebar.shown else translationX = -(1f - sidebar.shown) * width.toPx()
}

/** What stands left and right of the city cards, from the edges of what the list is in. */
internal val WindowLayout.citySides: Pair<Dp, Dp>
    get() = when (kind) {
        WindowKind.PHONE -> CityCardSidePadding to CityCardSidePadding
        WindowKind.PASSPORT -> page.start.dp to page.end.dp
        WindowKind.WIDE -> SidebarCitySide to SidebarCitySide
    }

/** The Duo's: cards of 294 in a sidebar of 323. */
private val SidebarCitySide = 14.dp

/** Where the list goes when the window changes its form. The city that is open stays open. */
internal enum class ListPlace { HIDDEN, SCREEN, SIDEBAR }

/**
 * [isList] is whether the list is open, on the whole screen or as a sidebar, and [isBusy] whether something
 * is under way in it, such as a search, which must not be lost.
 */
internal fun listPlaceAfter(isWide: Boolean, isList: Boolean, isBusy: Boolean): ListPlace = when {
    !isList -> ListPlace.HIDDEN
    isWide -> ListPlace.SIDEBAR
    // Folded, a sidebar would hide the city that it stood beside
    isBusy -> ListPlace.SCREEN
    else -> ListPlace.HIDDEN
}
