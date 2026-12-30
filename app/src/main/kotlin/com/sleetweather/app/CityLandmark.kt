package com.sleetweather.app

import androidx.compose.ui.unit.Dp
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import com.sleetweather.core.shaders.LocalGlassBackdrop
import com.sleetweather.core.shaders.SkyStage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What a page needs to know for its skyline. There is none where the setting is off. */
@Stable
internal class CitySkylines {
    private val first = CompletableDeferred<Unit>()

    /** The first picture is there from the first frame. All later ones come up softly. */
    var isStarting = true
        private set

    fun shown() {
        first.complete(Unit)
    }

    /** Keeps the splash screen until the first city has its skyline, but never for long. */
    suspend fun awaitFirst() {
        withTimeoutOrNull(LONGEST_WAIT_MS) { first.await() }
        started()
    }

    fun started() {
        isStarting = false
    }

    private companion object {
        const val LONGEST_WAIT_MS = 400L
    }
}

/** One city in one light. [snowy] has its snow on top, null where none lies. */
private class SkylinePicture(val look: SkylineLook?, val bare: ImageBitmap, val snowy: ImageBitmap?)

/**
 * What is on screen, and how one picture turns into the next. Both are opaque and have the same
 * outline, so fading one in over the other never lets the sky through.
 */
@Stable
private class SkylineScreen {
    /** Where the picture goes, set by the layout. Null where it has no room. */
    var frame by mutableStateOf<SkylineFrame?>(null)
    var old by mutableStateOf<SkylinePicture?>(null)
    var new by mutableStateOf<SkylinePicture?>(null)
    var look by mutableFloatStateOf(0f)
    var oldSnow by mutableFloatStateOf(1f)
    var newSnow by mutableFloatStateOf(0f)

    fun settle(picture: SkylinePicture?) {
        old = picture
        new = null
        look = 0f
        oldSnow = 1f
        newSnow = 0f
    }

    /** Another change begins in the middle of one: it starts from the picture as it is now. */
    fun holdStill() {
        val from = old ?: return
        val to = new ?: return
        val mix = Bitmap.createBitmap(from.bare.width, from.bare.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(mix)
        val paint = Paint()
        layers { picture, alpha ->
            paint.alpha = (alpha * 255f).roundToInt()
            canvas.drawBitmap(picture.asAndroidBitmap(), 0f, 0f, paint)
        }
        settle(SkylinePicture(look = null, bare = mix.asImageBitmap(), snowy = null))
    }

    /** From the bottom up. At rest it is one picture. */
    inline fun layers(draw: (ImageBitmap, Float) -> Unit) {
        val from = old ?: return
        val to = new
        val lying = from.snowy
        if (lying != null && oldSnow >= 1f) {
            draw(lying, 1f)
        } else {
            draw(from.bare, 1f)
            if (lying != null && oldSnow > 0f) draw(lying, oldSnow)
        }
        if (to == null || look <= 0f) return
        val coming = to.snowy
        if (coming != null && newSnow >= 1f) {
            draw(coming, look)
        } else {
            draw(to.bare, look)
            if (coming != null && newSnow > 0f) draw(coming, newSnow * look)
        }
    }
}

/** The place of a skyline: its left and upper edge in the header, and which cell of the screen's grid that is. */
internal data class SkylineFrame(val grid: SkylineGrid, val left: Int, val top: Int, val column: Int, val row: Int) {
    val width: Int get() = grid.columns * grid.cell
    val height: Int get() = grid.rows * grid.cell
    val heightWithFooting: Int get() = (grid.rows + grid.footing) * grid.cell

    companion object {
        /**
         * Centred over the cards, on the grid that the sky is drawn on. The header begins at [x] and
         * is [width] wide; the card's top edge is at [foot] of the window. What that is off the grid
         * goes under the card, never between the two.
         */
        fun of(grid: SkylineGrid, x: Int, width: Int, foot: Int): SkylineFrame {
            val column = ((x + (width - grid.columns * grid.cell) / 2f) / grid.cell).roundToInt()
            val row = ceil(foot / grid.cell.toFloat()).toInt() - grid.rows
            return SkylineFrame(grid, column * grid.cell - x, row * grid.cell, column, row)
        }
    }
}

/**
 * A skyline that fills its room still fades over so much of a scroll, or it would blink out. The
 * tip of a spire may then come up to the text, but is faint by that time.
 */
private val ShortestFade = 16.dp

/**
 * What a long skyline wants to have free above the cards, in px: all rows of the art at the usual Pixel
 * Size and a little air, and with the coarsest pixels the fewest rows that it can do with.
 */
internal fun longSkylineRoom(density: Float, cell: Float): Float = maxOf(84f * density, SkylineGrid.FEWEST_ROWS * cell + SKYLINE_AIR * density)

private const val SKYLINE_AIR = 12f

/** How far the ground goes down behind the cards, as far as their corners are round. */
private const val FOOTING = 24f

/** On a phone, and on what is as narrow, it is as long as it is on the iPhone's width. */
internal fun WindowLayout.hasLongSkyline(page: PageRoom): Boolean = kind != WindowKind.PHONE || page.columns > 2

/**
 * How a skyline fits over the first cards of a [page], which are [width] px wide, with [room] px free above
 * them: inside the round corners of the cards at both ends. A larger skyline may use all of the room, as
 * the last line of text ends well above it.
 */
internal fun skylineGrid(window: WindowLayout, page: PageRoom, density: Float, width: Int, room: Int, cell: Int): SkylineGrid? {
    fun px(dp: Float) = (dp * density).roundToInt()
    val isLong = window.hasLongSkyline(page)
    val inside = width - px(2 * CARD_CORNER)
    return SkylineGrid.fit(
        width = if (isLong) inside else minOf(inside, px(PHONE_SKYLINE)),
        room = room - px(SKYLINE_AIR),
        most = room,
        cell = cell,
        long = if (isLong) LongSkyline(gap = window.laneGap(page)?.let { px(it - CARD_CORNER) }, footing = px(FOOTING)) else null
    )
}

private const val CARD_CORNER = 22f
private const val PHONE_SKYLINE = 360f

/** What Increase Contrast lays over the sky, and so over what stands in it. */
internal val CONTRAST_SHADE = Color(0xA6060B12)

/** The skyline goes as the card comes up to the header: gone once the [spare] room above it has [closed]. */
internal fun landmarkAlpha(spare: Float, closed: Float, pageAlpha: Float): Float =
    pageAlpha * HeaderCollapse.fade(spare - closed, spare)

/**
 * The city's skyline over the first card. Decorative only: it takes no room and no touches. It has a
 * layer of its own, which a scroll only moves and fades. It is painted once for each look of the
 * weather, on another thread, and follows the sky from one to the next, see [SkyStage].
 *
 * [cardTop] is the card's top edge in the window, [room] the free height above it and [closed] how
 * much of that a scroll has used up, all in px. The size follows [roomOnPage], the free height on the
 * city's own page: it goes in whole steps, and a sheet with a few dp more would show a larger skyline.
 */
@Composable
internal fun CityLandmark(
    place: SavedLocation,
    scene: WeatherSceneState,
    skylines: CitySkylines,
    isSeen: () -> Boolean,
    page: PageRoom,
    pageAlpha: () -> Float,
    /** See [HeaderPlacement.start]. */
    start: Dp?,
    heroTop: () -> Int,
    cardTop: () -> Int,
    room: () -> Int,
    roomOnPage: () -> Int,
    closed: () -> Float
) {
    var previous by remember(place.id) { mutableStateOf(place) }
    val anchor = place.skylineAnchor(previous)
    if (place.isCurrentLocation && anchor != previous) SideEffect { previous = anchor }
    val skyline = remember(anchor) { anchor.skyline() }
    val backdrop = LocalGlassBackdrop.current
    val cell = (backdrop?.pixelSizePx ?: 2f).roundToInt()
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val layout = LocalWindowLayout.current
    val screen = remember(skyline) { SkylineScreen() }
    val presence = remember(screen) { Animatable(0f) }
    val stage by rememberUpdatedState(backdrop?.stage)
    val seen by rememberUpdatedState(isSeen)
    if (skyline == null) {
        SideEffect { skylines.shown() }
        return
    }

    LaunchedEffect(screen, scene, window) {
        snapshotFlow { screen.frame }.collectLatest { frame ->
            if (frame == null) {
                screen.settle(null)
                presence.snapTo(0f)
                // Without a height it has not been laid out yet
                if (room() > 0) skylines.shown()
                return@collectLatest
            }
            // Of another size there is nothing to fade from
            if (screen.old?.bare?.let { it.width != frame.grid.columns || it.height != frame.grid.rows + frame.grid.footing } == true) {
                screen.settle(null)
                // Nobody sees it come while the cards are away as well, for the sidebar
                presence.snapTo(if (pageAlpha() > 0f) 0f else 1f)
            }
            screen.holdStill()
            // News may have come while the skyline was only half there: the rest still follows
            if (screen.old != null && presence.value < 1f) {
                launch { if (seen()) presence.animateTo(1f, tween(APPEAR_MS)) else presence.snapTo(1f) }
            }
            val before = screen.old?.look
            val picture = withContext(Dispatchers.Default) {
                val look = SkylineLook.of(
                    scene,
                    top = frame.row * cell / window.height.toFloat(),
                    bottom = (frame.row + frame.grid.rows) * cell / window.height.toFloat(),
                    aspect = window.width / window.height.toFloat()
                )
                if (look == before) null else paintSkyline(skyline, look, frame)
            } ?: return@collectLatest
            when {
                screen.old == null -> {
                    screen.settle(picture)
                    if (skylines.isStarting || !seen() || pageAlpha() <= 0f) presence.snapTo(1f) else presence.animateTo(1f, tween(APPEAR_MS))
                    if (seen()) skylines.shown()
                }
                !seen() -> screen.settle(picture)
                else -> {
                    screen.new = picture
                    screen.follow(stage, scene)
                    screen.settle(picture)
                }
            }
        }
    }

    val shade = if (LocalAccessibilityStyle.current.increaseContrast) ContrastFilter else null
    Spacer(
        Modifier
            .layout { measurable, constraints ->
                val gap = room()
                val sizing = roomOnPage()
                val x = start?.roundToPx() ?: ((window.width - constraints.maxWidth) / 2)
                val grid = skylineGrid(layout, page, density.density, constraints.maxWidth, sizing, cell)
                val frame = grid?.let { SkylineFrame.of(it, x, constraints.maxWidth, cardTop()) }
                screen.frame = frame
                val placeable = measurable.measure(Constraints.fixed(frame?.width ?: 0, frame?.heightWithFooting ?: 0))
                val spare = maxOf(gap - (frame?.height ?: 0), ShortestFade.roundToPx()).toFloat()
                layout(0, 0) {
                    if (frame != null) placeable.placeWithLayer(frame.left, frame.top - heroTop()) {
                        alpha = presence.value * landmarkAlpha(spare, closed(), pageAlpha())
                    }
                }
            }
            .drawBehind {
                val size = IntSize(size.width.roundToInt(), size.height.roundToInt())
                screen.layers { picture, alpha -> drawCells(picture, size, alpha, shade) }
            }
    )
}

private fun DrawScope.drawCells(picture: ImageBitmap, size: IntSize, alpha: Float, shade: ColorFilter?) =
    drawImage(picture, dstSize = size, alpha = alpha, colorFilter = shade, filterQuality = FilterQuality.None)

private fun paintSkyline(skyline: CitySkyline, look: SkylineLook, frame: SkylineFrame): SkylinePicture {
    fun picture(isSnowy: Boolean): ImageBitmap {
        val pixels = SkylinePainter.paint(skyline, look, frame.grid, isSnowy, frame.column, frame.row)
        val bitmap = Bitmap.createBitmap(pixels, frame.grid.columns, frame.grid.rows + frame.grid.footing, Bitmap.Config.ARGB_8888)
        bitmap.prepareToDraw()
        return bitmap.asImageBitmap()
    }
    return SkylinePicture(look, picture(isSnowy = false), if (look.isSnowy) picture(isSnowy = true) else null)
}

/**
 * Turns the old picture into the new one as far as the sky has come on its way to [scene]. If the sky
 * goes elsewhere meanwhile, or never set out, the rest takes its own short time.
 */
private suspend fun SkylineScreen.follow(stage: SkyStage?, scene: WeatherSceneState) {
    var isOnItsWay = false
    var waitedFrom = -1L
    while (stage != null) {
        val goesOn = withFrameNanos { now ->
            if (waitedFrom < 0L) waitedFrom = now
            val isTheSame = stage.goal == scene
            if (isTheSame && stage.isChanging) {
                isOnItsWay = true
                look = stage.look
                oldSnow = stage.oldSnow
                newSnow = stage.newSnow
            }
            when {
                isTheSame && stage.isChanging -> true
                isOnItsWay -> false
                // The sky begins with its next tick
                else -> now - waitedFrom < STARTS_WITHIN_NS && !isTheSame
            }
        }
        if (!goesOn) break
    }
    if (stage?.goal == scene && isOnItsWay) return
    val look0 = look
    val old0 = oldSnow
    val new0 = newSnow
    Animatable(0f).animateTo(1f, tween(FINISH_MS)) {
        look = look0 + (1f - look0) * value
        oldSnow = old0
        newSnow = new0 + (1f - new0) * value
    }
}

private val ContrastFilter = ColorFilter.tint(CONTRAST_SHADE, BlendMode.SrcAtop)

/** For a picture that comes while somebody looks: at the switch in Settings, or a city's first forecast. */
private const val APPEAR_MS = 320
private const val FINISH_MS = 400
private const val STARTS_WITHIN_NS = 300_000_000L
