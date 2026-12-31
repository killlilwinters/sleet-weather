package com.sleetweather.core.shaders

import android.graphics.Bitmap
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.LifeSpace
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.RoomLight
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/**
 * The clothes of [outfit] in a glass card, in the light of its city's sky: folded in a low card and on
 * hangers in a high one, and on the way from one to the other while the card grows. They swing as the phone
 * is tilted and moved, the shoes slide and tumble, and the sides of the card are the walls of the wardrobe,
 * wherever [LocalGlassCardFrame] has them. [onBump] hears how hard something hit, 0..1.
 *
 * Lay it over the glass, as large as the card is, and the words over it. [columnPx] is the width of the part
 * the clothes are in: one column of cards, also on a wider card. [between] is drawn on top where one thing
 * lies beside what it is changed for later, at so many dp from the left.
 *
 * It moves while it is seen and [WaterStage.mayMove] says so, on a thread of its own, and sleeps once
 * everything hangs still. Without Gravity Effects only another size moves it. Under Reduce Motion there are
 * still pictures.
 */
@Composable
fun ClothesInCard(
    outfit: Outfit,
    light: RoomLight,
    columnPx: () -> Int,
    onBump: (strength: Float) -> Unit,
    modifier: Modifier = Modifier,
    between: DrawScope.(atDp: Float) -> Unit = {}
) {
    val backdrop = LocalGlassBackdrop.current
    val stage = LocalWaterStage.current
    val isStill = LocalAccessibilityStyle.current.reduceMotion || stage == null
    val density = LocalDensity.current.density
    val frame = LocalGlassCardFrame.current
    val pin = LocalCardPin.current
    val hears by rememberUpdatedState(onBump)
    val view = remember(frame) { ClothesView(frame) }
    view.outfit = outfit
    view.light = light
    view.density = density
    view.cellPx = (backdrop?.pixelSizePx ?: 2f).coerceAtLeast(1f)
    view.columnPx = columnPx
    view.onBump = { hears(it) }
    DisposableEffect(view) {
        val follower = { corner: Offset, _: Float, size: Size -> view.settle(corner, size) }
        frame?.follow(follower)
        onDispose {
            frame?.unfollow(follower)
            view.close()
        }
    }
    LaunchedEffect(view, isStill, stage) { if (isStill) view.runStill() else view.run(checkNotNull(stage)) }
    val shown = animateFloatAsState(if (view.isUpToDate) 1f else 0f, tween(CHANGES_MS), label = "clothes")
    Spacer(
        modifier
            .onGloballyPositioned { view.place(it) }
            .graphicsLayer { alpha = shown.value }
            .drawBehind { view.draw(this, pin, between) }
    )
}

private const val CHANGES_MS = 240

/** How long the last pictures took, ms, for the Display Lab: a phone tells it best itself. */
object ClothesTimes {
    /** For a sixtieth of a second of motion. */
    @Volatile
    var motionMs = 0f
        internal set

    @Volatile
    var paintMs = 0f
        internal set

    /** The same without the time in which the thread waited for a core. */
    @Volatile
    var motionWorkMs = 0f
        internal set

    @Volatile
    var paintWorkMs = 0f
        internal set

    /** How many sixtieths of a second went by from one picture to the next. */
    @Volatile
    var framesEach = 0f
        internal set

    @Volatile
    var isAsleep = true
        internal set
}

/** The clothes of one card, between the main thread, which says what is wanted and shows pictures, and [ClothesThread]. */
@Stable
internal class ClothesView(private val frame: GlassCardFrame?) {
    var outfit by mutableStateOf<Outfit?>(null)
    var light by mutableStateOf<RoomLight?>(null)
    var density by mutableStateOf(1f)
    var cellPx by mutableStateOf(1f)
    var columnPx: () -> Int = { 0 }
    var onBump: (Float) -> Unit = {}

    private var picture by mutableStateOf<ClothesPicture?>(null)

    /** The picture is of these clothes, and with Reduce Motion of a card this large. */
    val isUpToDate: Boolean get() = picture?.let { it.outfit == outfit && (!isStill || it.card == shape) } == true
    private var isStill by mutableStateOf(false)

    /** The still picture has been asked for. Without it Reduce Motion would keep the swing it was turned on in. */
    private var isAtRest = false
    private var isSeen by mutableStateOf(false)
    private var isBeside by mutableStateOf(false)
    private var shape by mutableStateOf(Size.Zero)
    private var window = IntSize(1, 1)

    private val pull = ClothesPull()
    private val gate = BumpGate()
    private var clock = 0L
    private var frameAt = 0L
    private var orderedAt = 0L
    private val pace = ClothesPace()
    private val maker = ClothesMaker()
    private val order = ClothesOrder()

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
        settle(coordinates.positionInRoot(), Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
    }

    fun settle(corner: Offset, size: Size) {
        shape = size
        val isOnPage = corner.x < window.width && corner.x + size.width > 0f
        val isInHeight = corner.y < window.height && corner.y + size.height > 0f
        isSeen = isOnPage && isInHeight
        // No further than the pages next door. Those beyond them are kept ready too, but only their pictures
        isBeside = !isSeen && isInHeight && corner.x < 2f * window.width && corner.x + size.width > -window.width || isOnPage
    }

    fun close() = ClothesThread.post { maker.close() }

    suspend fun run(stage: WaterStage) {
        isStill = false
        isAtRest = false
        snapshotFlow {
            when {
                isSeen && stage.mayMove() -> MOVES
                // A page comes in with its clothes on the rail, and one that is covered takes up what is new on it
                isSeen || isBeside -> WAITS
                else -> RESTS
            } to outfit
        }.collectLatest { (now, _) ->
            when (now) {
                MOVES -> move(stage.gravity)
                WAITS -> {
                    delay(LATER_MS)
                    standStill(FIRST_STEPS)
                }
                // Its last picture stays. A page comes near before it is seen, and gets its clothes anew then
                RESTS -> close()
            }
        }
    }

    /** A still picture, and another one for each thing that changes. */
    suspend fun runStill() {
        isStill = true
        snapshotFlow { listOf(shape, outfit, light, density, cellPx) }.collectLatest { standStill(STILL_STEPS) }
    }

    private suspend fun move(gravity: ScreenGravity) {
        gravity.listen(this, true)
        gravity.listenToPush(this, true)
        clock = 0L
        frameAt = 0L
        try {
            while (true) {
                if (maker.isAsleep && !pull.isBusy && !isBusy && maker.made == null && order.isLike(this)) {
                    // Everything hangs still: now and then somebody looks whether the phone is held as before
                    delay(LOOKS_MS)
                    clock = 0L
                    frameAt = 0L
                    val nanos = System.nanoTime()
                    pull.advance(0f, gravity.read(nanos), gravity.readPush(nanos))
                    if (!pull.isBusy) continue
                }
                withFrameNanos { frame(it, gravity) }
            }
        } finally {
            gravity.listen(this, false)
            gravity.listenToPush(this, false)
        }
    }

    private fun frame(nanos: Long, gravity: ScreenGravity) {
        val dt = if (frameAt == 0L) 0f else ((nanos - frameAt) / 1e9f).coerceIn(0f, LONGEST_FRAME_S)
        frameAt = nanos
        pace.frame(dt * 1000f)
        pull.advance(dt, gravity.read(nanos), gravity.readPush(nanos))
        if (picture == null || (maker.made?.dueAt ?: 0L) <= nanos) take()
        val bump = maker.takeBump()
        if (gate.allows(nanos / 1_000_000L, bump)) onBump(bump)
        // A phone that is too slow for every frame shows every other one, and the clothes keep their speed
        if (isBusy) return
        if (maker.isTimed) pace.worked(maker.steps, maker.motionMs, maker.paintMs)
        maker.isTimed = false
        val lasts = ((pace.each - 0.5f) * pace.frameMs * 1e6f).toLong()
        if (nanos < orderedAt + lasts) return
        if (clock == 0L) clock = nanos
        val steps = ((nanos - clock) / STEP_NS).toFloat().roundToInt()
        clock += (steps * STEP_NS).roundToLong()
        if (steps <= 0 && picture != null) return
        // It is shown when the next one is begun, also if it is done sooner, so that all of them last as long
        order.dueAt = nanos + lasts
        if (ask(steps.coerceIn(0, MOST_STEPS), FIRST_STEPS)) orderedAt = nanos
    }

    private suspend fun standStill(steps: Int) {
        awaitDone()
        take()
        if (isUpToDate && order.isLike(this) && (if (isStill) isAtRest else maker.isOpen || maker.isAsleep)) return
        order.stillFor = steps
        order.isFresh = isStill && !isAtRest
        if (!ask(0, steps)) return
        awaitDone()
        take()
        isAtRest = isStill
    }

    private suspend fun awaitDone() {
        while (isBusy) delay(POLL_MS)
    }

    private fun ask(steps: Int, first: Int): Boolean {
        if (!order.takes(this)) return false
        order.steps = steps
        order.first = first
        if (steps > 0) order.isFresh = false
        order.isStill = isStill
        order.pullX = pull.x
        order.pullY = pull.y
        order.pullZ = pull.z
        isBusy = true
        ClothesThread.post(work)
        return true
    }

    private fun take() {
        val made = maker.made ?: return
        maker.made = null
        picture = made
    }

    private fun ClothesOrder.takes(of: ClothesView): Boolean {
        val column = of.columnPx()
        if (of.outfit == null || of.light == null || of.shape.minDimension < 8f * of.cellPx || column <= 0) return false
        outfit = of.outfit
        light = of.light
        density = of.density
        cellPx = of.cellPx
        card = of.shape
        this.column = column
        return true
    }

    private fun ClothesOrder.isLike(of: ClothesView): Boolean =
        outfit == of.outfit && light == of.light && density == of.density && cellPx == of.cellPx && card == of.shape

    fun draw(scope: DrawScope, pin: CardPinState?, between: DrawScope.(Float) -> Unit) = with(scope) {
        val picture = picture ?: return@with
        val card = frame.sizeOr(size)
        val cell = picture.cellPx
        // Below the title of a card that slides under the page's header, as whatever else is on a card
        val padding = pin?.headerPadding?.toPx() ?: 0f
        val shift = pin?.headerShift(padding) ?: 0f
        val from = if (shift > 0f) shift + padding / 2f + pin!!.headerHeightPx else cell
        if (from >= card.height - cell) return@with
        clipRect(cell, from, (card.width - cell).coerceAtLeast(cell), card.height - cell) {
            val columns = picture.columns
            val rows = picture.rows
            drawImage(
                picture.image, IntOffset.Zero, IntSize(columns, rows), IntOffset.Zero,
                IntSize((columns * cell).roundToInt(), (rows * cell).roundToInt()), filterQuality = FilterQuality.None
            )
            if (!picture.arrowDp.isNaN() && picture.folded >= 1f) between(picture.arrowDp)
        }
    }

    private companion object {
        const val RESTS = 0
        const val WAITS = 1
        const val MOVES = 2
        const val STEP_NS = Clothes.STEP_S.toDouble() * 1e9
        const val LONGEST_FRAME_S = 0.05f

        /** More time than this is not made up for after a frame that was late. */
        const val MOST_STEPS = 6

        /** How long new clothes hang unseen: the worst of their swing is over then. */
        const val FIRST_STEPS = 240
        const val STILL_STEPS = 720
        const val LOOKS_MS = 50L

        /** A page has other things to do at first. */
        const val LATER_MS = 500L
        const val POLL_MS = 16L
    }
}

/** What the main thread wants. Left alone until it is made. */
internal class ClothesOrder {
    var outfit: Outfit? = null
    var light: RoomLight? = null
    var density = 1f
    var cellPx = 1f

    /** The card, and the column its clothes are in, px. */
    var card = Size.Zero
    var column = 0
    var steps = 0

    /** Steps that new clothes hang before they are seen, and all of them in another size if it is a still picture. */
    var first = 0
    var stillFor = 0
    var isStill = false

    /** Not before this frame it is to be seen, ns. */
    var dueAt = 0L

    /** Hung up anew, and not left as crooked as a swing has ended. */
    var isFresh = false
    var pullX = 0f
    var pullY = 1f
    var pullZ = 0f
}

/** A picture with one pixel for a cell, in the upper left corner of [image]. */
internal class ClothesPicture(val image: ImageBitmap, val bitmap: Bitmap) {
    var outfit: Outfit? = null
    var card = Size.Zero
    var columns = 0
    var rows = 0
    var cellPx = 1f
    var arrowDp = Float.NaN
    var folded = 0f
    var dueAt = 0L

    fun copyOf() = ClothesPicture(image, bitmap).also {
        it.outfit = outfit; it.card = card; it.columns = columns; it.rows = rows; it.cellPx = cellPx; it.arrowDp = arrowDp; it.folded = folded; it.dueAt = dueAt
    }
}

/** Moves and paints the clothes of one card, on [ClothesThread]. */
internal class ClothesMaker {
    private var clothes: Clothes? = null
    private var light: RoomLight? = null
    private var card = Size.Zero
    private var cellPx = 0f

    // One is on the screen, the one before may still be read by the renderer, and one is being made. A page that only
    // waits beside the current one has a single one
    private val pictures = arrayOfNulls<ClothesPicture>(PICTURES)
    private var next = 0

    /** It has clothes that can move on, and not only pictures of them. */
    @Volatile
    var isOpen = false
        private set
    private var isHeard = false

    /** The last picture, until somebody takes it. */
    @Volatile
    var made: ClothesPicture? = null

    @Volatile
    var isAsleep = false
        private set

    /** What the last picture took, for whoever sees that it is done. */
    var isTimed = false
    var steps = 0
        private set
    var motionMs = 0f
        private set
    var paintMs = 0f
        private set

    @Volatile
    private var bump = 0f

    /** The hardest bump since it was last asked for. */
    fun takeBump(): Float = bump.also { if (it > 0f) bump = 0f }

    fun make(order: ClothesOrder) {
        val outfit = order.outfit ?: return
        val began = System.nanoTime()
        val beganWork = Debug.threadCpuTimeNanos()
        var clothes = clothes
        val isNew = clothes?.outfit != outfit || order.isFresh
        if (clothes == null || isNew) {
            clothes?.close()
            if (!isOpen) ClothesThread.space.open()
            isOpen = true
            clothes = Clothes(outfit, HELPERS, ClothesThread.space).also { this.clothes = it }
            clothes.onBump { push, _ -> if (isHeard) bump = maxOf(bump, BumpGate.strengthOf(push)) }
        }
        val density = order.density
        clothes.shape(order.column / density, order.card.width / density, order.card.height / density)
        // Before they settle: a swing that ends unseen has to be painted too
        val wasAsleep = clothes.isAsleep
        isHeard = false
        if (isNew) clothes.settle(if (order.isStill) order.stillFor else order.first) else if (order.isStill) clothes.settle(order.stillFor)
        isHeard = !order.isStill
        if (order.steps > 0) clothes.advance(order.steps, order.pullX, order.pullY, order.pullZ)
        val moved = System.nanoTime()
        val movedWork = Debug.threadCpuTimeNanos()
        isAsleep = clothes.isAsleep
        ClothesTimes.isAsleep = isAsleep
        if (!isNew && wasAsleep && clothes.isAsleep && light == order.light && card == order.card && cellPx == order.cellPx) return
        light = order.light
        card = order.card
        cellPx = order.cellPx
        made = paint(clothes, order)
        if (isNew || order.steps == 0) return
        val done = System.nanoTime()
        steps = order.steps
        motionMs = (moved - began) / 1e6f
        paintMs = (done - moved) / 1e6f
        isTimed = true
        val frames = order.steps / 2f
        with(ClothesTimes) {
            motionMs += ((moved - began) / 1e6f / frames - motionMs) * AVERAGED
            paintMs += ((done - moved) / 1e6f - paintMs) * AVERAGED
            motionWorkMs += ((movedWork - beganWork) / 1e6f / frames - motionWorkMs) * AVERAGED
            paintWorkMs += ((Debug.threadCpuTimeNanos() - movedWork) / 1e6f - paintWorkMs) * AVERAGED
            framesEach += (frames - framesEach) * AVERAGED
        }
    }

    private fun paint(clothes: Clothes, order: ClothesOrder): ClothesPicture {
        val cell = order.cellPx
        val columns = ceil(order.card.width / cell).toInt()
        val rows = ceil(order.card.height / cell).toInt()
        // Coarse cells are looked at more often, or cloth would be made of steps and not of folds
        clothes.picture(columns, rows, order.density / cell, if (cell < 4f) 1 else if (cell < 7f) 2 else 3)
        val cells = ClothesThread.space.cells(columns * rows)
        clothes.paint(checkNotNull(order.light), cells)
        var picture = pictures[next]
        if (picture == null || picture.bitmap.width < columns || picture.bitmap.height < rows) {
            // For the largest card at once: two columns and the gap, and what a finger pulls it beyond that
            val most = ceil((2 * order.column + ROOM_DP * order.density) / cell).toInt()
            val bitmap = Bitmap.createBitmap(maxOf(most, columns), maxOf(most, rows), Bitmap.Config.ARGB_8888)
            picture = ClothesPicture(bitmap.asImageBitmap(), bitmap)
            pictures[next] = picture
        }
        next = (next + 1) % pictures.size
        picture.bitmap.setPixels(cells, 0, columns, 0, 0, columns, rows)
        // Another object each time, by which the screen sees that it is a new one
        return picture.copyOf().also {
            it.outfit = clothes.outfit
            it.card = order.card
            it.columns = columns
            it.rows = rows
            it.cellPx = cell
            it.arrowDp = clothes.arrowDp
            it.folded = clothes.folded
            it.dueAt = order.dueAt
        }
    }

    fun close() {
        clothes?.close()
        clothes = null
        if (isOpen) ClothesThread.space.close()
        isOpen = false
    }

    private companion object {
        const val PICTURES = 4
        const val ROOM_DP = 80f
        const val AVERAGED = 0.05f

        /** The picture is painted in bands at the same time, but never by all the cores there are. */
        val HELPERS = (Runtime.getRuntime().availableProcessors() / 2 - 1).coerceIn(0, 2)
    }
}

/** The one thread all clothes are worked out on, started with the first of them. */
internal object ClothesThread {
    private val handler: Handler by lazy {
        Handler(HandlerThread("clothes", Process.THREAD_PRIORITY_DEFAULT).apply { start() }.looper)
    }

    /** Where all of them are painted, one after the other. Only for this thread. */
    val space = LifeSpace()

    fun post(work: Runnable) {
        handler.post(work)
    }
}
