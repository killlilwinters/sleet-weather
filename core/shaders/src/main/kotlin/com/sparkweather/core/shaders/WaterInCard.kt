package com.sparkweather.core.shaders

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import com.sparkweather.core.model.WeatherSceneState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt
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
 * light of [scene]; see [WaveTank]. It runs to the side the phone is tilted to and splashes when it is moved.
 *
 * Lay it over the glass of a card, as large as the card is. It leaves the rim free and is cut by the
 * card itself. Behind the words, which stand in the upper left corner as far as [quietRight] and
 * [quietBottom], foam is not as bright.
 *
 * It moves only while it is seen and [WaterStage.mayMove] says so. All of its work is done on a thread
 * of its own: for a frame the main thread hands over how the phone is held and takes the picture that
 * has been made since the last one. Under Reduce Motion it is one still picture.
 */
@Composable
fun WaterInCard(
    meters: Float,
    scene: WeatherSceneState,
    cornerRadius: Dp,
    quietRight: Dp,
    quietBottom: Dp,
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
    val water = remember(seed, isStill) { WaterView(seed) }
    water.meters = meters
    water.scene = scene
    val look = WaterLook(
        size = water.size,
        density = density,
        cellPx = (backdrop?.pixelSizePx ?: 2f).coerceAtLeast(1f),
        radiusPx = cornerRadius.value * density,
        quietRight = quietRight.value,
        quietBottom = quietBottom.value,
        isDim = style.increaseContrast
    )
    water.look = look
    if (isStill) {
        LaunchedEffect(water, look, meters, scene) { water.standStill() }
    } else {
        LaunchedEffect(water, stage) { water.run(checkNotNull(stage)) }
    }
    val shown = animateFloatAsState(if (water.isThere) 1f else 0f, tween(COMES_MS), label = "water")
    Spacer(
        modifier
            .onGloballyPositioned { water.place(it) }
            .graphicsLayer { alpha = shown.value }
            .drawBehind { water.draw(this, frame, pin) }
    )
}

private const val COMES_MS = 260

/** Everything about the picture but what is on it. */
internal data class WaterLook(
    val size: IntSize,
    val density: Float,
    val cellPx: Float,
    val radiusPx: Float,
    val quietRight: Float,
    val quietBottom: Float,
    val isDim: Boolean
) {
    /** The glass has a rim one cell wide, and the water is inside of it. */
    val columns: Int get() = ceil((size.width - 2 * cellPx) / cellPx - 0.01f).toInt()
    val rows: Int get() = ceil((size.height - 2 * cellPx) / cellPx - 0.01f).toInt()
    val isReady: Boolean get() = columns > 8 && rows > 8
}

/**
 * The water of one card. The main thread says what is wanted and shows the pictures; [maker] is only
 * touched by [WaterThread]. Between the two there is one order at a time.
 */
@Stable
internal class WaterView(private val seed: Int) {
    var meters = 0f
    var scene: WeatherSceneState? = null
    var look = WaterLook(IntSize.Zero, 1f, 1f, 0f, 0f, 0f, false)
    var size by mutableStateOf(IntSize.Zero)
        private set

    private var picture by mutableStateOf<WaterPicture?>(null)
    var isThere by mutableStateOf(false)
        private set

    /** Some of the card is in the window, or at least it is on the page that is, or will be once that page comes. */
    private var isSeen by mutableStateOf(false)
    private var isOnPage by mutableStateOf(false)
    private var isBeside by mutableStateOf(false)
    private var left = 0f
    private var screenWidth = 1f

    private val pull = WaterPull()
    private var clock = 0L
    private var frameAt = 0L
    private var aheadS = 0f

    private val maker = WaterMaker(seed)
    private val order = WaterOrder()

    @Volatile
    private var isBusy = false
    private val work = Runnable {
        maker.make(order)
        isBusy = false
    }

    fun place(coordinates: LayoutCoordinates) {
        size = coordinates.size
        val at = coordinates.positionInRoot()
        val window = coordinates.findRootCoordinates().size
        left = at.x
        screenWidth = window.width.toFloat().coerceAtLeast(1f)
        isSeen = coordinates.isOnScreen(at)
        isOnPage = at.x < window.width && at.x + size.width > 0f
        isBeside = !isOnPage && at.y < window.height && at.y + size.height > 0f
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
            }
        }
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
        pull.advance(dt, gravity.read(nanos), gravity.readPush(nanos))
        // A phone that is too slow for every frame shows every other one, and the water keeps its pace
        if (isBusy) return
        take()
        if (clock == 0L) clock = nanos
        var steps = ((nanos - clock) / STEP_NS).toFloat().roundToInt()
        clock += (steps * STEP_NS).roundToLong()
        if (steps > MOST_STEPS) steps = MOST_STEPS
        if (steps <= 0 && picture != null) return
        ask(steps.coerceAtLeast(0), pull.x, pull.y, isPictured = true)
    }

    /** While the card is still further down the page its sea gets going, so that it is not calm at first. */
    private suspend fun goAhead() {
        delay(AHEAD_AFTER_MS)
        while (aheadS < AHEAD_S) {
            if (!isBusy) {
                ask(AHEAD_STEPS, 0f, 1f, isPictured = false)
                aheadS += AHEAD_STEPS * WaterTank.STEP_S
            }
            delay(AHEAD_EVERY_MS)
        }
    }

    /** One picture of a sea that has been moving for a while. */
    suspend fun standStill() {
        while (isBusy) delay(POLL_MS)
        val steps = if (aheadS == 0f) (STILL_AT_S / WaterTank.STEP_S).toInt() else 0
        aheadS = STILL_AT_S
        if (!ask(steps, 0f, 1f, isPictured = true)) {
            aheadS = 0f
            return
        }
        while (isBusy) delay(POLL_MS)
        take()
    }

    private fun ask(steps: Int, x: Float, y: Float, isPictured: Boolean): Boolean {
        val scene = scene
        if (scene == null || !look.isReady) return false
        order.steps = steps
        order.pullX = x
        order.pullY = y
        order.meters = meters
        order.look = look
        order.scene = scene
        order.left = left
        order.screenWidth = screenWidth
        order.isPictured = isPictured
        isBusy = true
        WaterThread.handler.post(work)
        return true
    }

    private fun take() {
        val made = maker.made ?: return
        maker.made = null
        picture = made
        isThere = true
    }

    fun draw(scope: DrawScope, frame: GlassCardFrame?, pin: CardPinState?) = with(scope) {
        val picture = picture ?: return@with
        val cell = picture.cellPx
        val image = picture.image
        val card = frame.sizeOr(size)
        // A card that grows or shrinks takes its water along at its lower edge
        val top = card.height - size.height
        // Below the title of a card that slides under the page's header, as whatever else is on a card
        val padding = pin?.headerPadding?.toPx() ?: 0f
        val shift = pin?.headerShift(padding) ?: 0f
        val from = if (shift > 0f) shift + padding / 2f + pin!!.headerHeightPx else cell
        if (from >= card.height - cell) return@with
        clipRect(cell, from, max(cell, card.width - cell), card.height - cell) {
            withTransform({
                translate(cell, cell + top)
                scale(cell * card.width / size.width, cell, Offset.Zero)
            }) {
                drawImage(image, dstSize = IntSize(image.width, image.height), filterQuality = FilterQuality.None)
            }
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

        /** A page has other things to do at first. */
        const val AHEAD_AFTER_MS = 1200L
        const val AHEAD_S = 3f
        const val AHEAD_STEPS = 12
        const val AHEAD_EVERY_MS = 60L
        const val STILL_AT_S = 4.4f
        const val POLL_MS = 16L
    }
}

/** A picture with one pixel for each cell. */
internal class WaterPicture(val bitmap: Bitmap, val cellPx: Float) {
    val image: ImageBitmap = bitmap.asImageBitmap()
}

/** What the main thread wants from [WaterMaker]. Filled anew for every picture, and left alone while one is made. */
internal class WaterOrder {
    var steps = 0
    var pullX = 0f
    var pullY = 1f
    var meters = 0f
    var look = WaterLook(IntSize.Zero, 1f, 1f, 0f, 0f, 0f, false)
    var scene: WeatherSceneState? = null
    var left = 0f
    var screenWidth = 1f
    var isPictured = true
}

/** Moves the water and paints it, on [WaterThread]. */
internal class WaterMaker(private val seed: Int) {
    private var tank: WaveTank? = null
    private var painter: WaterPainter? = null
    private var look: WaterLook? = null
    private var colors = IntArray(0)

    // One is on the screen, one may still be on its way there, and one is being painted
    private var pictures = emptyArray<WaterPicture>()
    private var next = 0

    private var scene: WeatherSceneState? = null
    private var sunX = 0f
    private var discX = 0f
    private var from: WaterLight? = null
    private var to: WaterLight? = null
    private var light: WaterLight? = null
    private var turnedAt = 0f

    /** The last picture, until somebody takes it. */
    var made: WaterPicture? = null

    fun make(order: WaterOrder) {
        val look = order.look
        if (look != this.look) setUp(look)
        val tank = tank ?: return
        tank.meters = order.meters
        tank.advance(order.steps, order.pullX, order.pullY)
        if (!order.isPictured) return
        val light = lightOf(order, order.scene ?: return, tank.seconds)
        val painter = painter ?: return
        painter.prepare(light, tank.seconds)
        painter.paint(colors)
        cutCorners(look)
        val picture = pictures[next]
        picture.bitmap.setPixels(colors, 0, look.columns, 0, 0, look.columns, look.rows)
        made = picture
        next = (next + 1) % pictures.size
    }

    private fun setUp(look: WaterLook) {
        val old = this.look
        this.look = look
        val cell = look.cellPx / look.density
        val width = look.size.width / look.density - 2 * cell
        val height = look.size.height / look.density - 2 * cell
        // Another Pixel Size is another picture of the same water
        if (tank == null || old?.size != look.size || old.density != look.density) tank = WaveTank(width, height, seed)
        painter = checkNotNull(tank).painter(look.columns, look.rows, cell).apply {
            if (look.isDim) keepQuiet(width, height) else keepQuiet(look.quietRight, look.quietBottom)
        }
        colors = IntArray(look.columns * look.rows)
        pictures = Array(PICTURES) { WaterPicture(Bitmap.createBitmap(look.columns, look.rows, Bitmap.Config.ARGB_8888), look.cellPx) }
        next = 0
    }

    /** The light of the city's sky. When its weather changes the water takes a moment to take it on. */
    private fun lightOf(order: WaterOrder, scene: WeatherSceneState, seconds: Float): WaterLight {
        val width = order.look.size.width.toFloat()
        val isOther = scene != this.scene
        if (isOther) discX = SkyFrame().apply { set(scene) }.discX
        val sunX = (discX * order.screenWidth - order.left) / width
        if (isOther || abs(sunX - this.sunX) > 0.02f) {
            this.scene = scene
            this.sunX = sunX
            from = light
            to = WaterLight(scene, sunX)
            turnedAt = seconds
        }
        val goal = checkNotNull(to)
        val start = from
        val t = (seconds - turnedAt) / LIGHT_TURNS_S
        // A new tank begins its time anew
        if (start == null || t !in 0f..1f || order.steps == 0) {
            from = null
            light = goal
        } else if (start != goal) {
            light = WaterLight(start, goal, t)
        }
        return checkNotNull(light)
    }

    /** The corners of the card without its rim, in steps of whole cells. */
    private fun cutCorners(look: WaterLook) {
        val cell = look.cellPx
        val radius = look.radiusPx
        val count = ceil(radius / cell).toInt()
        for (row in 0 until min(count, look.rows)) {
            // Of the card's row that this one is on; the rim is as wide there as it takes to the row above
            val inset = max(insetOf(row + 1, radius, cell) + 1, insetOf(row, radius, cell)) - 1
            if (inset <= 0) continue
            cutRow(look, row, inset)
            cutRow(look, look.rows - 1 - row, inset)
        }
    }

    private fun insetOf(row: Int, radius: Float, cell: Float): Int {
        val dy = radius - (row + 0.5f) * cell
        if (dy <= 0f) return 0
        return ((radius - sqrt((radius * radius - dy * dy).coerceAtLeast(0f))) / cell).roundToInt()
    }

    private fun cutRow(look: WaterLook, row: Int, inset: Int) {
        val start = row * look.columns
        colors.fill(0, start, start + min(inset, look.columns))
        colors.fill(0, start + max(0, look.columns - inset), start + look.columns)
    }

    private companion object {
        const val PICTURES = 3
        const val LIGHT_TURNS_S = 1.6f
    }
}

/** The one thread all water is worked out on, started with the first of it. The finger and the page come before it. */
private object WaterThread {
    val handler: Handler by lazy {
        Handler(HandlerThread("water", Process.THREAD_PRIORITY_DEFAULT).apply { start() }.looper)
    }
}
