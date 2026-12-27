package com.sparkweather.core.shaders

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.sparkweather.core.model.WeatherSceneState
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** What water in a card has to know of the screen it is on. */
@Stable
class WaterStage(internal val gravity: ScreenGravity) {
    /** False while something covers the page or moves it as a whole: the water then stands still. Read it in no composition. */
    var mayMove: () -> Boolean = { true }
}

/** Set by a screen on which water may move; without it there is a still picture of it. */
val LocalWaterStage = staticCompositionLocalOf<WaterStage?> { null }

/**
 * Water that fills the lower half of a glass card, with waves as high as [meters] coming in, under the
 * light of [scene]; see [WaveTank]. It runs to the side the phone is tilted to and splashes when it is
 * moved, and the sides of the card are its walls, wherever [LocalGlassCardFrame] has them. Where it is
 * thin the sky behind the card shows through, bent by it, but not under Reduce Transparency.
 *
 * Lay it over the glass of a card, as large as the card is. It leaves the rim free and is cut by the
 * card itself. Behind the [words] in its upper left corner foam is not as bright.
 *
 * The largest card there can be is a square of [largestPx], known once it is laid out: the tank is made for
 * that one, so a card that is pulled needs nothing new.
 *
 * It moves only while it is seen and [WaterStage.mayMove] says so. The water is moved on a thread of its
 * own and painted by the GPU: for a frame the main thread hands over how the phone is held and where the
 * card is, and shows the last water there is. Under Reduce Motion there are only still pictures.
 */
@Composable
fun WaterInCard(
    meters: Float,
    scene: WeatherSceneState,
    cornerRadius: Dp,
    words: WordsOverWater,
    largestPx: () -> Int,
    modifier: Modifier = Modifier,
    seed: Int = 5
) {
    val style = LocalAccessibilityStyle.current
    val backdrop = LocalGlassBackdrop.current
    val stage = LocalWaterStage.current
    val density = LocalDensity.current.density
    val frame = LocalGlassCardFrame.current
    val pin = LocalCardPin.current
    val isStill = style.reduceMotion || stage == null
    val graphics = LocalGraphicsContext.current
    val water = remember(seed, isStill, frame) { WaterView(seed, frame) }
    val hdr = LocalHdrLight.current
    // A layer holds only the light there was room for when it was made
    val drawing = remember(graphics, hdr.layerEpoch) { WaterDrawing(graphics) }
    water.meters = meters
    water.scene = scene
    // Reading this first composes it anew once the layout knows
    val laidOut = water.size
    water.tankPx = max(largestPx(), if (frame == null) max(laidOut.width, laidOut.height) else 0)
    water.density = density
    // The rim of the glass is one cell wide, and the water is inside of it
    water.cellPx = (backdrop?.pixelSizePx ?: 2f).coerceAtLeast(1f)
    water.radiusPx = cornerRadius.value * density
    water.words = if (style.increaseContrast) Everywhere else words
    if (frame != null) {
        DisposableEffect(water, frame) {
            val follower = { corner: Offset, _: Float, size: Size -> water.settle(corner, size) }
            frame.follow(follower)
            onDispose { frame.unfollow(follower) }
        }
    }
    if (isStill) {
        LaunchedEffect(water, water.tankPx, density, meters, scene) { water.runStill() }
    } else {
        LaunchedEffect(water, stage) { water.run(checkNotNull(stage)) }
    }
    val clearTo = backdrop?.takeUnless { style.reduceTransparency }
    if (clearTo != null) LaunchedEffect(water, clearTo) { water.readSky(clearTo) { hdr.skyTextures++ } }
    val shown = animateFloatAsState(if (water.isThere) 1f else 0f, tween(COMES_MS), label = "water")
    Spacer(
        modifier
            .onGloballyPositioned { water.place(it) }
            .graphicsLayer { alpha = shown.value }
            .drawBehind { water.draw(this, drawing, clearTo, pin, hdr) }
    )
}

private const val COMES_MS = 260

/** How far words reach over the water now, dp from the upper left corner of the card. Asked while drawing. */
interface WordsOverWater {
    val right: Float
    val bottom: Float
}

/** Beyond any card. */
private object Everywhere : WordsOverWater {
    override val right = 4096f
    override val bottom = 4096f
}

/**
 * The water of one card. The main thread says what is wanted and shows the pictures; [maker] is only
 * touched by [WaterThread]. Between the two there is one order at a time.
 */
@Stable
internal class WaterView(seed: Int, private val frame: GlassCardFrame?) {
    /** Where its water is on the board, dp. */
    private val place = WaterPlace()
    var meters = 0f
    var scene: WeatherSceneState? = null
    var words: WordsOverWater = Everywhere
    var tankPx = 0
    var radiusPx = 0f
    var density = 1f
        set(value) {
            if (value == field) return
            field = value
            if (place.isKnown) follow()
        }
    var cellPx = 1f
        set(value) {
            if (value == field) return
            field = value
            if (place.isKnown) follow()
        }

    /** What the card was last laid out as while nothing moved it. */
    var size by mutableStateOf(IntSize.Zero)
        private set

    private var picture by mutableStateOf<WaterPicture?>(null)
    var isThere by mutableStateOf(false)
        private set

    /** Some of the card is in the window, or at least it is on the page that is, or will be once that page comes. */
    private var isSeen by mutableStateOf(false)
    private var isOnPage by mutableStateOf(false)
    private var isBeside by mutableStateOf(false)

    // Where the card is on the screen, px
    private var corner by mutableStateOf(Offset.Zero)
    private var window = IntSize(1, 1)

    /** The size of the card now. Still pictures wait for it to change. */
    private var shape by mutableStateOf(Size.Zero)

    private val pull = WaterPull()
    private var clock = 0L
    private var frameAt = 0L
    private var aheadS = 0f
    private var stillShape = Size.Zero

    private val maker = WaterMaker(seed)
    private val order = WaterOrder()

    @Volatile
    private var isBusy = false
    private val work = Runnable {
        maker.make(order)
        isBusy = false
    }

    fun place(coordinates: LayoutCoordinates) {
        window = coordinates.findRootCoordinates().size
        // While it moves its layout only says how much room there is
        if (frame?.isLive == true) return
        size = coordinates.size
        settle(coordinates.positionInRoot(), Size(size.width.toFloat(), size.height.toFloat()))
    }

    private fun follow() {
        val cell = cellPx
        val onBoard = frame?.onBoard ?: Offset.Zero
        val card = Snapshot.withoutReadObservation { shape }
        place.follow(
            (onBoard.x + cell) / density, (onBoard.y + cell) / density,
            (card.width - 2 * cell) / density, (card.height - 2 * cell) / density,
            isOnBoard = frame?.isLive == true
        )
    }

    /** The card has its corner here on the screen now. */
    fun settle(corner: Offset, size: Size) {
        this.corner = corner
        shape = size
        follow()
        isOnPage = corner.x < window.width && corner.x + size.width > 0f
        val isInHeight = corner.y < window.height && corner.y + size.height > 0f
        isSeen = isOnPage && isInHeight
        isBeside = !isOnPage && isInHeight
    }

    /** Until cancelled: keeps the sky at hand while the card is seen. */
    suspend fun readSky(from: LiquidGlassBackdropState, onKept: () -> Unit) = snapshotFlow { isSeen && isThere }.collectLatest { reads ->
        if (!reads) return@collectLatest
        from.readSky(true)
        onKept()
        try {
            awaitCancellation()
        } finally {
            from.readSky(false)
        }
    }

    suspend fun run(stage: WaterStage) {
        snapshotFlow {
            if (!stage.mayMove()) REST else if (isSeen) MOVE else if (isOnPage) AHEAD else if (isBeside) BESIDE else REST
        }.collectLatest { now ->
            when (now) {
                MOVE -> move(stage.gravity)
                AHEAD -> goAhead()
                // The page beside this one comes in with a sea on it and not with empty glass
                BESIDE -> if (picture == null) {
                    goAhead()
                    standStill()
                }
                // Nor does one that got its water while something covered it, as the settings do. A page on
                // its way is there sooner than this
                REST -> {
                    delay(COVERED_AFTER_MS)
                    if (picture == null && isOnPage) {
                        goAhead(after = 0L)
                        standStill()
                    }
                }
            }
        }
    }

    /** A still picture, and another one for each size the card gets. */
    suspend fun runStill() {
        snapshotFlow { shape }.collectLatest { standStill() }
    }

    private suspend fun move(gravity: ScreenGravity) {
        gravity.listen(this, true)
        gravity.listenToPush(this, true)
        clock = 0L
        frameAt = 0L
        try {
            while (true) withFrameNanos { frame(it, gravity) }
        } finally {
            gravity.listen(this, false)
            gravity.listenToPush(this, false)
        }
    }

    private fun frame(nanos: Long, gravity: ScreenGravity) {
        val dt = if (frameAt == 0L) 0f else ((nanos - frameAt) / 1e9f).coerceIn(0f, LONGEST_FRAME_S)
        frameAt = nanos
        place.advance(dt)
        pull.advance(dt, gravity.read(nanos), gravity.readPush(nanos))
        take()
        // A phone that is too slow for every frame shows every other one, and the water keeps its pace
        if (isBusy) return
        if (clock == 0L) clock = nanos
        var steps = ((nanos - clock) / STEP_NS).toFloat().roundToInt()
        clock += (steps * STEP_NS).roundToLong()
        if (steps > MOST_STEPS) steps = MOST_STEPS
        if (steps <= 0 && picture != null) return
        ask(steps.coerceAtLeast(0), pull.x, pull.y, isPictured = true)
    }

    /** While the card is still further down the page its sea gets going, so that it is not calm at first. */
    private suspend fun goAhead(after: Long = AHEAD_AFTER_MS) {
        delay(after)
        while (aheadS < AHEAD_S) {
            if (!isBusy) {
                ask(AHEAD_STEPS, 0f, 1f, isPictured = false)
                aheadS += AHEAD_STEPS * WaterTank.STEP_S
            }
            delay(AHEAD_EVERY_MS)
        }
    }

    /** One picture of a sea that has been moving for a while. */
    private suspend fun standStill() {
        awaitDone()
        val seconds = if (aheadS == 0f) STILL_AT_S else if (stillShape != Size.Zero && stillShape != shape) SETTLES_S else 0f
        if (!ask((seconds / WaterTank.STEP_S).toInt(), 0f, 1f, isPictured = true)) return
        aheadS = STILL_AT_S
        stillShape = shape
        awaitDone()
        take()
    }

    private suspend fun awaitDone() {
        while (isBusy) delay(POLL_MS)
    }

    private fun ask(steps: Int, x: Float, y: Float, isPictured: Boolean): Boolean {
        val scene = scene
        if (scene == null || tankPx <= 0 || !place.isKnown) return false
        order.steps = steps
        order.pullX = x
        order.pullY = y
        order.meters = meters
        order.tankPx = tankPx
        order.density = density
        order.scene = scene
        order.place.foresee(place, SHOWN_AFTER_S)
        order.screenLeft = Snapshot.withoutReadObservation { corner.x }
        order.cardWidth = Snapshot.withoutReadObservation { shape.width }.coerceAtLeast(1f)
        order.screenWidth = window.width.toFloat().coerceAtLeast(1f)
        order.isPictured = isPictured
        isBusy = true
        WaterThread.post(work)
        return true
    }

    private fun take() {
        val made = maker.made ?: return
        maker.made = null
        picture = made
        isThere = true
    }

    fun draw(scope: DrawScope, drawing: WaterDrawing, clearTo: LiquidGlassBackdropState?, pin: CardPinState?, hdr: HdrLight) = with(scope) {
        val picture = picture ?: return@with
        val cell = cellPx
        val card = frame.sizeOr(size)
        // Below the title of a card that slides under the page's header, as whatever else is on a card
        val padding = pin?.headerPadding?.toPx() ?: 0f
        val shift = pin?.headerShift(padding) ?: 0f
        val from = if (shift > 0f) shift + padding / 2f + pin!!.headerHeightPx else cell
        if (from >= card.height - cell) return@with
        clipRect(cell, from, max(cell, card.width - cell), card.height - cell) {
            drawing.draw(this, picture, card, cell, radiusPx, place.left - picture.left, words, clearTo, corner - (clearTo?.rootOrigin ?: Offset.Zero), hdr)
        }
    }

    private companion object {
        const val REST = 0
        const val AHEAD = 1
        const val MOVE = 2
        const val BESIDE = 3
        const val STEP_NS = WaterTank.STEP_S.toDouble() * 1e9
        const val LONGEST_FRAME_S = 0.05f

        /** More time than this is not made up for after a frame that was late. */
        const val MOST_STEPS = 6

        /** From the order to the frame that shows the picture: the next one. */
        const val SHOWN_AFTER_S = 0.017f

        /** A page has other things to do at first. */
        const val AHEAD_AFTER_MS = 1200L
        const val COVERED_AFTER_MS = 500L
        const val AHEAD_S = 3f
        const val AHEAD_STEPS = 12
        const val AHEAD_EVERY_MS = 60L
        const val STILL_AT_S = 4.4f

        /** Until water has filled a card of another size and calmed down. */
        const val SETTLES_S = 1.5f
        const val POLL_MS = 16L
    }
}
