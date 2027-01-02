package com.sleetweather.core.shaders

import android.graphics.Bitmap
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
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
import com.sleetweather.core.shaders.gpu.PictureWindow
import com.sleetweather.core.shaders.gpu.SharedWorkshop
import com.sleetweather.core.shaders.wardrobe.Clothes
import com.sleetweather.core.shaders.wardrobe.ClothesWorkshop
import com.sleetweather.core.shaders.wardrobe.GpuClothesPainter
import com.sleetweather.core.shaders.wardrobe.LifeSpace
import com.sleetweather.core.shaders.wardrobe.Outfit
import com.sleetweather.core.shaders.wardrobe.RoomLight
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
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
    private val pace = PicturePace()
    private val maker = ClothesMaker()

    /** The last order and the one before it. With the GPU the next one may be given while the last is still worked at, so a picture that takes a little longer costs none. */
    private val orders = Array(2) { ClothesOrder() }
    private val works = Array(2) { i ->
        Runnable { maker.make(orders[i]) { asked.decrementAndGet() } }
    }
    private var last = 0
    private val order get() = orders[last]
    private val asked = AtomicInteger()
    private val isBusy get() = asked.get() > 0

    /** When each of the pictures that the GPU has been asked for should be seen, ns. */
    private val dues = ArrayDeque<Long>()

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
        restart()
        try {
            while (true) {
                if (maker.isAsleep && !pull.isBusy && !isBusy && !maker.isAwaited && !maker.hasMissed && maker.made.isEmpty() && order.isLike(this)) {
                    // Everything hangs still: now and then somebody looks whether the phone is held as before
                    delay(LOOKS_MS)
                    restart()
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

    private fun restart() {
        clock = 0L
        frameAt = 0L
        dues.clear()
    }

    private fun frame(nanos: Long, gravity: ScreenGravity) {
        val dt = if (frameAt == 0L) 0f else ((nanos - frameAt) / 1e9f).coerceIn(0f, LONGEST_FRAME_S)
        frameAt = nanos
        pace.frame(nanos, dt * 1000f)
        pace.isOnGpu = maker.isOnGpu
        pull.advance(dt, gravity.read(nanos), gravity.readPush(nanos))
        takeDue(nanos)
        val bump = maker.takeBump()
        if (gate.allows(nanos / 1_000_000L, bump)) onBump(bump)
        // A phone that is too slow for every frame shows every other one, and the clothes keep their speed
        if (asked.get() >= if (maker.isOnGpu && !maker.isAtNew) orders.size else 1) {
            late(maker.isOnGpu)
            return
        }
        if (maker.isTimed) pace.worked(maker.steps, maker.motionMs, maker.paintMs)
        maker.isTimed = false
        val lasts = ((pace.each - 0.5f) * pace.frameMs * 1e6f).toLong()
        if (nanos < orderedAt + lasts) return
        if (clock == 0L) clock = nanos
        val steps = ((nanos - clock) / STEP_NS).toFloat().roundToInt()
        clock += (steps * STEP_NS).roundToLong()
        if (steps <= 0 && picture != null) return
        // It is shown when the next one is begun, also if it is done sooner, so that all of them last as long
        val dueAt = nanos + if (maker.isOnGpu) ((maxOf(pace.each, GPU_FRAMES) - 0.5f) * pace.frameMs * 1e6f).toLong() else lasts
        if (!ask(steps.coerceIn(0, MOST_STEPS), FIRST_STEPS, dueAt = dueAt)) return
        orderedAt = nanos
        if (maker.isOnGpu) dues.addLast(dueAt)
    }

    /** New clothes take their time once, which says nothing of the next pictures. */
    private fun late(isLate: Boolean) {
        if (isLate && !maker.isAtNew) pace.due(isInTime = false)
    }

    private suspend fun standStill(steps: Int) {
        awaitDone()
        takeAll()
        if (isUpToDate && order.isLike(this) && (if (isStill) isAtRest else maker.isOpen || maker.isAsleep)) return
        if (!ask(0, steps, stillFor = steps, isFresh = isStill && !isAtRest)) return
        awaitDone()
        takeAll()
        isAtRest = isStill
    }

    private suspend fun awaitDone() {
        while (isBusy || maker.isAwaited) delay(POLL_MS)
    }

    private fun ask(steps: Int, first: Int, stillFor: Int = 0, isFresh: Boolean = false, dueAt: Long = 0L): Boolean {
        val order = orders[1 - last]
        if (!order.takes(this)) return false
        last = 1 - last
        order.steps = steps
        order.first = first
        order.stillFor = stillFor
        order.isFresh = isFresh
        order.dueAt = dueAt
        order.isStill = isStill
        order.pullX = pull.x
        order.pullY = pull.y
        order.pullZ = pull.z
        // Said at once: the thread may have much to do before it gets to this one
        if (!maker.isOpen || order.outfit != orders[1 - last].outfit || order.cellPx != orders[1 - last].cellPx) maker.isAtNew = true
        asked.incrementAndGet()
        ClothesThread.post(works[last])
        return true
    }

    /** Takes the picture that should be seen in this frame, or the first there is. */
    private fun takeDue(nanos: Long) {
        while (true) {
            val next = maker.made.peek()
            if (picture != null && maker.isOnGpu && dues.isNotEmpty() && dues.first() <= nanos) if (next != null) pace.due(isInTime = true) else late(true)
            if (next == null || (picture != null && next.dueAt > nanos)) return
            take()
        }
    }

    private fun takeAll() {
        while (maker.made.isNotEmpty()) take()
    }

    private fun take() {
        val made = maker.made.poll() ?: return
        made.window?.taken = made.number
        while (dues.isNotEmpty() && dues.first() <= made.dueAt) dues.removeFirst()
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

        /** More time than this is not made up for after a frame that was late: a tenth of a second, the slowest pace there is. */
        const val MOST_STEPS = 12

        /** A GPU gets two frames for a picture, as for the tree ([TreeHost]). */
        const val GPU_FRAMES = 2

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

/** A picture with one pixel for a cell, in the upper left corner of [image]. Another object each time, by which the screen sees that it is a new one. */
internal class ClothesPicture(val image: ImageBitmap, val bitmap: Bitmap, about: About) {
    /** What it shows, in a card of which size, of how many cells and how large they are, and when it should be seen, ns. */
    class About(clothes: Clothes, order: ClothesOrder, val columns: Int, val rows: Int) {
        val outfit = clothes.outfit
        val arrowDp = clothes.arrowDp
        val folded = clothes.folded
        val card = order.card
        val cellPx = order.cellPx
        val dueAt = order.dueAt
    }

    val outfit = about.outfit
    val card = about.card
    val columns = about.columns
    val rows = about.rows
    val cellPx = about.cellPx
    val arrowDp = about.arrowDp
    val folded = about.folded
    val dueAt = about.dueAt

    /** Of one that the GPU paints: where it is from, and which one of those. */
    var window: PictureWindow? = null
    var number = 0
}

/** Moves and paints the clothes of one card, on [ClothesThread]. */
internal class ClothesMaker {
    private var clothes: Clothes? = null
    private var light: RoomLight? = null
    private var card = Size.Zero
    private var cellPx = 0f

    private var painter: GpuClothesPainter? = null
    private var window: PictureWindow? = null
    private var shop: ClothesWorkshop? = null

    /** The GPU paints them, and not the processor. */
    @Volatile
    var isOnGpu = false
        private set

    // One is on the screen, the one before may still be read by the renderer, and one is being made. A page that only
    // waits beside the current one has a single one
    private val bitmaps = arrayOfNulls<Bitmap>(PICTURES)
    private var next = 0

    /** It has clothes that can move on, and not only pictures of them. */
    @Volatile
    var isOpen = false
        private set

    /** The last pictures, until somebody takes them: one from the processor, and up to three from the GPU. */
    val made = ConcurrentLinkedQueue<ClothesPicture>()
    private val awaited = AtomicInteger()

    /** The GPU is still at one or more. */
    val isAwaited: Boolean get() = awaited.get() > 0

    /** New clothes are hung up, or are painted for the first time at this size. Until that is done nothing else is asked for, and nothing is late. */
    @Volatile
    var isAtNew = false


    /** The last picture had to be left out, as the screen and the GPU still had all there are. */
    @Volatile
    var hasMissed = false
        private set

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

    /** How often it has been closed, so that clothes that were still hung up for it then are not taken. */
    private var closed = 0
    private var isHanging = false
    private val later = ArrayList<() -> Unit>()

    /** [done] comes once there is a picture, or there will be none. */
    fun make(order: ClothesOrder, done: () -> Unit) {
        val outfit = order.outfit
        if (outfit == null) return done()
        if (isHanging) {
            // For clothes that somebody has closed since
            later += { make(order, done) }
            return
        }
        val began = System.nanoTime()
        val clothes = clothes
        if (clothes != null && clothes.outfit == outfit && !order.isFresh) {
            isAtNew = cellPx != order.cellPx
            makeIt(order, clothes, isNew = false, began)
            isAtNew = false
            return done()
        }
        isAtNew = true
        isHanging = true
        if (!isOpen) ClothesThread.open()
        isOpen = true
        val round = closed
        ClothesNursery.post {
            val hung = Clothes(outfit, HELPERS, ClothesThread.space)
            hung.shape(order)
            hung.settle(if (order.isStill) order.stillFor else order.first)
            ClothesThread.post {
                isHanging = false
                if (round == closed) {
                    this.clothes?.close()
                    this.clothes = hung
                    painter?.close()
                    painter = null
                    hung.onBump { push, _ -> bump = maxOf(bump, BumpGate.strengthOf(push)) }
                    makeIt(order, hung, isNew = true, began)
                } else hung.close()
                isAtNew = later.isNotEmpty()
                done()
                later.toList().also { later.clear() }.forEach { it() }
            }
        }
    }

    private fun Clothes.shape(order: ClothesOrder) = shape(order.column / order.density, order.card.width / order.density, order.card.height / order.density)

    private fun makeIt(order: ClothesOrder, clothes: Clothes, isNew: Boolean, began: Long) {
        val beganWork = Debug.threadCpuTimeNanos()
        // Before they settle: a swing that ends unseen has to be painted too
        val wasAsleep = clothes.isAsleep && !isNew
        if (!isNew) clothes.shape(order)
        if (order.isStill && !isNew) {
            clothes.settle(order.stillFor)
            bump = 0f
        }
        if (order.steps > 0) clothes.advance(order.steps, order.pullX, order.pullY, order.pullZ)
        val moved = System.nanoTime()
        val movedWork = Debug.threadCpuTimeNanos()
        isAsleep = clothes.isAsleep
        ClothesTimes.isAsleep = isAsleep
        if (!hasMissed && wasAsleep && clothes.isAsleep && light == order.light && card == order.card && cellPx == order.cellPx) return
        light = order.light
        card = order.card
        cellPx = order.cellPx
        hasMissed = !paint(clothes, order)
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

    /** With the GPU, and if there is none for that, or it fails, without. False if this one has to be left out. */
    private fun paint(clothes: Clothes, order: ClothesOrder): Boolean {
        val cell = order.cellPx
        val columns = ceil(order.card.width / cell).toInt()
        val rows = ceil(order.card.height / cell).toInt()
        // Coarse cells are looked at more often, or cloth would be made of steps and not of folds
        clothes.picture(columns, rows, order.density / cell, if (cell < 4f) 1 else if (cell < 7f) 2 else 3)
        // For the largest card at once: two columns and the gap, and what a finger pulls it beyond that
        val most = ceil((2 * order.column + ROOM_DP * order.density) / cell).toInt()
        val wide = maxOf(most, columns)
        val high = maxOf(most, rows)
        val shop = ClothesThread.workshop()
        if (shop !== this.shop) {
            dropPainter()
            this.shop = shop
        }
        isOnGpu = shop != null
        if (shop == null) {
            made += paintByHand(clothes, order, columns, rows, wide, high)
            return true
        }
        return try {
            paintOnGpu(clothes, shop, order, columns, rows, wide, high)
        } catch (e: IllegalStateException) {
            Log.w("Sleet", "The clothes are painted without the GPU for now", e)
            dropPainter()
            ClothesThread.dropWorkshop()
            this.shop = null
            paint(clothes, order)
        }
    }

    private fun paintOnGpu(clothes: Clothes, shop: ClothesWorkshop, order: ClothesOrder, columns: Int, rows: Int, wide: Int, high: Int): Boolean {
        if (window?.columns != wide || window?.rows != high) {
            window?.close()
            window = null
        }
        val window = window ?: checkNotNull(PictureWindow.open(shop.gl, "clothes", wide, high)).also { window = it }
        if (!window.hasRoom()) return false
        check(shop.gl.goTo(window.window))
        val painter = painter ?: GpuClothesPainter(shop).also { painter = it }
        check(clothes.paint(checkNotNull(order.light), painter, wide, high))
        // The order is filled anew before the GPU is done
        val about = ClothesPicture.About(clothes, order, columns, rows)
        awaited.incrementAndGet()
        val isShown = window.show { bitmap, number ->
            if (bitmap != null) made += ClothesPicture(bitmap.asImageBitmap(), bitmap, about).also {
                it.window = window
                it.number = number
            }
            awaited.decrementAndGet()
        }
        if (!isShown) awaited.decrementAndGet()
        check(isShown)
        return true
    }

    private fun paintByHand(clothes: Clothes, order: ClothesOrder, columns: Int, rows: Int, wide: Int, high: Int): ClothesPicture {
        val cells = ClothesThread.space.cells(columns * rows)
        clothes.paint(checkNotNull(order.light), cells)
        val bitmap = bitmaps[next]?.takeIf { it.width >= columns && it.height >= rows } ?: Bitmap.createBitmap(wide, high, Bitmap.Config.ARGB_8888).also { bitmaps[next] = it }
        next = (next + 1) % bitmaps.size
        bitmap.setPixels(cells, 0, columns, 0, 0, columns, rows)
        return ClothesPicture(bitmap.asImageBitmap(), bitmap, ClothesPicture.About(clothes, order, columns, rows))
    }

    private fun dropPainter() {
        painter?.close()
        painter = null
        // It went with its GPU, if that is gone
        if (shop?.gl?.isOpen == false) {
            window?.close()
            window = null
        }
    }

    fun close() {
        closed++
        clothes?.close()
        clothes = null
        if (isOpen) {
            dropPainter()
            window?.close()
            window = null
            shop = null
            ClothesThread.close()
        }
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
        // Before all that nobody sees as it happens, and after the page itself
        Handler(HandlerThread("clothes", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper)
    }

    /** Where all of them are painted without a GPU, one after the other. Only for this thread, as all that follows. */
    val space = LifeSpace()
    private val shared = SharedWorkshop("clothes", ::ClothesWorkshop)
    private var users = 0

    fun open() {
        users++
        space.open()
    }

    /** With the last clothes all of it goes. */
    fun close() {
        space.close()
        if (--users > 0) return
        users = 0
        shared.drop(hasFailed = false)
    }

    /** What the GPU paints with, or null where it cannot, or has failed too often. Made with the first clothes. */
    fun workshop(): ClothesWorkshop? = shared.get()

    /** All clothes have to begin anew. */
    fun dropWorkshop() = shared.drop()

    fun post(work: Runnable) {
        handler.post(work)
    }
}

/**
 * Where new clothes are sewn and hang until the worst of their swing is over, which takes a phone most of a second: on the
 * thread that moves them, those on the screen would stand still meanwhile, as the page beside gets its own.
 */
private object ClothesNursery {
    private val handler: Handler by lazy { Handler(HandlerThread("clothes nursery", Process.THREAD_PRIORITY_DEFAULT).apply { start() }.looper) }

    fun post(work: Runnable) {
        handler.post(work)
    }
}
