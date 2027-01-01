package com.sleetweather.core.shaders

import android.graphics.Bitmap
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.LifeSpace
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.windtree.Foliage
import com.sleetweather.core.shaders.windtree.Gl
import com.sleetweather.core.shaders.windtree.Glints
import com.sleetweather.core.shaders.windtree.GpuTreePainter
import com.sleetweather.core.shaders.windtree.Backlight
import com.sleetweather.core.shaders.windtree.GrownTree
import com.sleetweather.core.shaders.windtree.Limbs
import com.sleetweather.core.shaders.windtree.LivingTree
import com.sleetweather.core.shaders.windtree.SnowFall
import com.sleetweather.core.shaders.windtree.SnowLight
import com.sleetweather.core.shaders.windtree.ThroughCrown
import com.sleetweather.core.shaders.windtree.TreePainter
import com.sleetweather.core.shaders.windtree.TreeView
import com.sleetweather.core.shaders.windtree.TreeWorkshop
import com.sleetweather.core.shaders.windtree.TreeWind
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first

/** What a forecast says of a tree: its wind in m/s and where that comes from, null where it says nothing, its season and its snow. */
data class TreeWeather(
    val speedMs: Float?,
    val gustMs: Float?,
    val fromDeg: Float?,
    val latitude: Float,
    val dayOfYear: Int,
    val snow: SnowFall = SnowFall.NONE
) {
    internal fun wind() = TreeWind(speedMs, gustMs, fromDeg)

    /** The same tree in another wind just goes on swinging. */
    internal fun isSameTree(other: TreeWeather?) =
        other != null && latitude == other.latitude && dayOfYear == other.dayOfYear && snow == other.snow

    internal fun isSameWind(other: TreeWeather?) =
        other != null && speedMs == other.speedMs && gustMs == other.gustMs && fromDeg == other.fromDeg
}

/** Where the tree stands in a card and what is written there, all in dp from the card's corner. */
data class TreePlace(
    /** The side of the card. */
    val side: Float,
    val cornerRadius: Float,
    /** The foot of the trunk. */
    val footX: Float,
    val footY: Float,
    /** Dp for a meter. */
    val scale: Float,
    /** Left, top, right and bottom of each piece of text that leaves get behind. */
    val words: List<Float>,
    /** The same for what stands where no leaf ever comes: only a light behind the tree is held back there. */
    val beside: List<Float> = emptyList()
)

/**
 * The tree of the wind card, in the [weather] of its city and the light of its [scene]. Lay it over the glass,
 * as large as the card is, and the words over it. It is painted for the whole of a large card, wherever
 * [LocalGlassCardFrame] has its sides, so a card that is pulled shows more or less of the same picture.
 *
 * It moves while it is seen and [WaterStage.mayMove] says so, on a thread of its own, and sleeps where there is
 * no wind. How the phone is held means nothing to it, so no sensor listens. Under Reduce Motion there are still
 * pictures. A higher number of [gusts] than before sends one, for the Display Lab.
 *
 * A sun or moon in the sky behind the card shines through it ([TreeBacklight]). The picture of the tree says only what it
 * lets through; the light is put in as the card is drawn, so it is never behind the disc however fast the page scrolls, and a
 * still tree is lit as well. Without a light near the card, and under Reduce Transparency, there is none of that.
 */
@Composable
fun TreeInCard(weather: TreeWeather, scene: WeatherSceneState, place: TreePlace, modifier: Modifier = Modifier, gusts: Int = 0) {
    val backdrop = LocalGlassBackdrop.current
    val stage = LocalWaterStage.current
    val style = LocalAccessibilityStyle.current
    val isStill = style.reduceMotion || stage == null
    val graphics = LocalGraphicsContext.current
    val density = LocalDensity.current.density
    val frame = LocalGlassCardFrame.current
    val pin = LocalCardPin.current
    val hdr = LocalHdrLight.current
    val host = remember(frame) { TreeHost(frame) }
    host.weather = weather
    host.light = remember(scene) { TreeLight.of(scene) }
    host.place = place
    host.density = density
    host.cellPx = (backdrop?.pixelSizePx ?: 2f).coerceAtLeast(1f)
    host.gusts = gusts
    host.sky = backdrop?.takeUnless { style.reduceTransparency }
    host.behindWords = if (style.increaseContrast) Backlight.BEHIND_WORDS_CLEAR else Backlight.BEHIND_WORDS
    // A layer holds only the light there was room for when it was made
    val backlight = remember(graphics, hdr.layerEpoch) { TreeBacklight(graphics) }
    DisposableEffect(host) {
        val follower = { corner: Offset, _: Float, size: Size -> host.settle(corner, size) }
        frame?.follow(follower)
        onDispose {
            frame?.unfollow(follower)
            host.close()
        }
    }
    LaunchedEffect(host, isStill, stage) { if (isStill) host.runStill() else host.run(checkNotNull(stage)) }
    val shown = animateFloatAsState(if (host.isUpToDate) 1f else 0f, tween(CHANGES_MS), label = "tree")
    // Only snow glints above white, and only a display with room for it needs the shader
    val hasRoom by remember(hdr) { derivedStateOf { hdr.headroom > 1f } }
    host.hasRoom = hasRoom && weather.snow.isAny
    val glow = remember(hasRoom && weather.snow.isAny) { if (hasRoom && weather.snow.isAny) GlintsAboveWhite() else null }
    Spacer(
        modifier
            .onGloballyPositioned { host.place(it) }
            .graphicsLayer {
                alpha = shown.value
                compositingStrategy = CompositingStrategy.ModulateAlpha
            }
            .drawBehind { host.draw(this, pin, glow, hdr, backlight) }
    )
}

private const val CHANGES_MS = 240

/** How long the last pictures of the tree took, as [ClothesTimes] has it for the clothes. */
object TreeTimes {
    /** For a sixtieth of a second of motion, ms. */
    @Volatile
    var motionMs = 0f
        internal set

    @Volatile
    var paintMs = 0f
        internal set

    /** How many sixtieths of a second went by from one picture to the next. */
    @Volatile
    var framesEach = 0f
        internal set

    /** Until a new tree was grown and could be seen, ms. */
    @Volatile
    var firstMs = 0f
        internal set

    @Volatile
    var isAsleep = true
        internal set
}

/** What a scene gives the tree: the light it stands in, and if there can be a sun or moon behind it. */
internal class TreeLight(val room: RoomLight, val snow: SnowLight, val low: Float, val hasDisc: Boolean) {
    companion object {
        fun of(scene: WeatherSceneState) = TreeLight(RoomLight.of(scene), SnowLight.of(scene), TreePainter.low(scene), SkyDisc.isShown(scene))
    }
}

/** The tree of one card, between the main thread, which says what is wanted and shows pictures, and [TreeThread]. After [ClothesView]. */
@Stable
internal class TreeHost(private val frame: GlassCardFrame?) {
    var weather by mutableStateOf<TreeWeather?>(null)
    var light by mutableStateOf<TreeLight?>(null)
    var place by mutableStateOf<TreePlace?>(null)
    var density by mutableStateOf(1f)
    var cellPx by mutableStateOf(1f)
    var gusts by mutableStateOf(0)

    /** What is behind the glass, or null if nothing of it gets through. */
    var sky by mutableStateOf<LiquidGlassBackdropState?>(null)

    /** How much of a light behind the tree is left behind words. */
    var behindWords by mutableStateOf(1f)
    private val behind = LightBehindTree()
    private val behindNow = LightBehindTree()
    private var isLightNear = false
    private var clearOf: TreePlace? = null
    private var clearCell = 0f
    private var clearIn: TreeBacklight? = null

    /** Where the card is on the screen, px. */
    private var corner by mutableStateOf(Offset.Zero)

    /** Glints of its snow can be shown above white. */
    @Volatile
    var hasRoom = false

    private var picture by mutableStateOf<TreePicture?>(null)
    private var isStill by mutableStateOf(false)

    /** The picture is of this tree, and under Reduce Motion in this wind. */
    val isUpToDate: Boolean
        get() {
            val now = weather
            val seen = picture?.weather ?: return false
            return now != null && now.isSameTree(seen) && (!isStill || now.isSameWind(seen))
        }
    private var isSeen by mutableStateOf(false)
    private var isBeside by mutableStateOf(false)
    private var window = IntSize(1, 1)

    private var clock = 0L
    private var frameAt = 0L
    private var orderedAt = 0L
    private val pace = TreePace()
    private val maker = TreeMaker()

    /** The last order and the one before it. With the GPU the next one may be given while the last is still worked at, so a picture that takes a little longer costs none. */
    private val orders = Array(2) { TreeOrder() }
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
        this.corner = corner
        val isOnPage = corner.x < window.width && corner.x + size.width > 0f
        val isInHeight = corner.y < window.height && corner.y + size.height > 0f
        isSeen = isOnPage && isInHeight
        // No further than the pages next door. Those beyond them are kept ready too, but only their pictures
        isBeside = !isSeen && isInHeight && corner.x < 2f * window.width && corner.x + size.width > -window.width || isOnPage
    }

    fun close() = TreeThread.post { maker.close() }

    suspend fun run(stage: WaterStage) {
        isStill = false
        snapshotFlow {
            when {
                isSeen && stage.mayMove() -> MOVES
                // A page comes in with its tree, and one that is covered takes up what is new on it
                isSeen || isBeside -> WAITS
                else -> RESTS
            } to weather
        }.collectLatest { (now, _) ->
            when (now) {
                MOVES -> move()
                WAITS -> {
                    delay(LATER_MS)
                    standStill()
                }
                // Its last picture stays. A page comes near before it is seen, and gets its tree anew then
                RESTS -> close()
            }
        }
    }

    /** A still picture, and another one for each thing that changes. */
    suspend fun runStill() {
        isStill = true
        snapshotFlow { listOf(weather, light, place, density, cellPx, mayShine) }.collectLatest { standStill() }
    }

    private suspend fun move() {
        restart()
        while (true) {
            if (maker.isAsleep && !isBusy && !maker.isAwaited && maker.made.isEmpty() && order.isLike(this)) {
                snapshotFlow { order.isLike(this) }.first { !it }
                restart()
            }
            withFrameNanos(::frame)
        }
    }

    private fun restart() {
        clock = 0L
        frameAt = 0L
        dues.clear()
    }

    private fun frame(nanos: Long) {
        val dt = if (frameAt == 0L) 0f else ((nanos - frameAt) / 1e9f).coerceIn(0f, LONGEST_FRAME_S)
        frameAt = nanos
        pace.frame(nanos, dt * 1000f)
        pace.isOnGpu = maker.isOnGpu
        takeDue(nanos)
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
        if (!ask(steps.coerceIn(0, MOST_STEPS), dueAt)) return
        orderedAt = nanos
        if (maker.isOnGpu) dues.addLast(dueAt)
    }

    /** A new tree takes its time once, which says nothing of the next pictures. */
    private fun late(isLate: Boolean) {
        if (isLate && !maker.isAtNew) pace.due(isInTime = false)
    }

    private suspend fun standStill() {
        awaitDone()
        takeAll()
        // A page that is swiped away takes its tree past the disc, so sparkles are there everywhere then
        if (isUpToDate && order.isLike(this, mayShine) && order.discSize == 0f && order.isStill == isStill && (isStill || maker.isOpen || maker.isAsleep)) return
        if (!ask(0, seesThrough = mayShine)) return
        awaitDone()
        takeAll()
    }

    private suspend fun awaitDone() {
        while (isBusy || maker.isAwaited) delay(POLL_MS)
    }

    /** There can be a light behind this page, now or as it comes in. A still picture is ready for that, or it would be made anew as the page scrolls. */
    private val mayShine: Boolean get() = sky != null && (light?.hasDisc == true || sky!!.lights.run { revision >= 0 && discShare > 0f })

    /** A light is so near that the next pictures have to say what the tree lets through. Known some way ahead, and not given up at once. */
    private val isLightComing: Boolean
        get() {
            val sky = sky ?: return false
            val side = place?.side ?: return false
            behindNow.look(sky, corner - sky.rootOrigin, cellPx)
            isLightNear = sky.lights.isStriking || behindNow.away(ceil(side * density / cellPx).toInt()) < Backlight.REACH + if (isLightNear) LEAVES_AT else COMES_AT
            return isLightNear
        }

    private fun ask(steps: Int, dueAt: Long = 0L, seesThrough: Boolean = isLightComing): Boolean {
        if (weather == null || light == null || place == null) return false
        last = 1 - last
        val order = order
        order.weather = weather
        order.light = light
        order.place = place
        order.density = density
        order.cellPx = cellPx
        order.gusts = gusts
        order.steps = steps
        order.isStill = isStill
        order.hasRoom = hasRoom
        order.seesThrough = seesThrough
        order.discX = behindNow.x
        order.discY = behindNow.y
        // One still picture is for wherever the page scrolls to
        order.discSize = if (isStill || steps == 0) 0f else behindNow.radius
        order.mayShine = sky != null
        order.dueAt = dueAt
        asked.incrementAndGet()
        TreeThread.post(works[last])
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

    private fun TreeOrder.isLike(of: TreeHost, sees: Boolean = of.isLightComing): Boolean =
        sees == seesThrough && weather == of.weather && light === of.light && place == of.place && density == of.density && cellPx == of.cellPx && gusts == of.gusts

    fun draw(scope: DrawScope, pin: CardPinState?, glow: GlintsAboveWhite?, hdr: HdrLight, backlight: TreeBacklight) = with(scope) {
        val picture = picture ?: return@with
        val card = frame.sizeOr(size)
        val cell = picture.cellPx
        // Below the title of a card that slides under the page's header, as whatever else is on a card
        val padding = pin?.headerPadding?.toPx() ?: 0f
        val shift = pin?.headerShift(padding) ?: 0f
        val from = if (shift > 0f) shift + padding / 2f + pin!!.headerHeightPx else cell
        if (from >= card.height - cell) return@with
        val isLit = picture.seesThrough && look(picture)
        if (isLit && (clearOf !== place || clearCell != cell || clearIn !== backlight)) {
            clearOf = place
            clearIn = backlight
            clearCell = cell
            val words = place?.run { words + beside }.orEmpty()
            backlight.keepClear(FloatArray(words.size) { (words[it] * density / cell).roundToInt().toFloat() })
        }
        val columns = ceil(card.width / cell).toInt().coerceAtMost(picture.side)
        val bright = if (isLit) LightThroughGlass.encoded(behind.level.coerceAtLeast(1f)) else 1f
        // Light in the air goes on behind the title, and up to the edge at which the card is cut
        val top = (pin?.cut ?: 0f) + cell
        if (isLit && from > top) clipRect(cell, top, (card.width - cell).coerceAtLeast(cell), from) {
            translate(frame?.contentX ?: 0f, frame?.contentY ?: 0f) {
                backlight.draw(this, picture, behind, columns, ceil(from / cell).toInt().coerceAtMost(picture.side), density, hasTree = false, behindWords, bright)
            }
        }
        clipRect(cell, from, (card.width - cell).coerceAtLeast(cell), card.height - cell) {
            // With the words on a card that gives way, or they would come apart
            translate(frame?.contentX ?: 0f, frame?.contentY ?: 0f) {
                val side = picture.side
                val shown = (side * cell).roundToInt()
                if (isLit) backlight.draw(this, picture, behind, columns, ceil(card.height / cell).toInt().coerceAtMost(side), density, hasTree = true, behindWords, bright)
                else drawImage(picture.image, IntOffset.Zero, IntSize(side, side), IntOffset.Zero, IntSize(shown, shown), filterQuality = FilterQuality.None)
                glow?.draw(this, picture, hdr)
            }
        }
    }

    /** True if a light gets to the tree as the card is now. */
    private fun look(picture: TreePicture): Boolean {
        val sky = sky ?: return false
        behind.look(sky, corner + Offset(frame?.contentX ?: 0f, frame?.contentY ?: 0f) - sky.rootOrigin, picture.cellPx)
        return behind.away(picture.side) <= Backlight.REACH
    }

    private companion object {
        /** In radii of the disc beyond its reach: some frames of a fling, and a little more until it is given up. */
        const val COMES_AT = 4f
        const val LEAVES_AT = 6f
        const val RESTS = 0
        const val WAITS = 1
        const val MOVES = 2
        const val STEP_NS = Limbs.STEP * 1e9
        const val LONGEST_FRAME_S = 0.05f

        /** More time than this is not made up for after a frame that was late: a tenth of a second, the slowest pace there is. */
        const val MOST_STEPS = 12

        /** A page has other things to do at first. */
        const val LATER_MS = 500L
        const val POLL_MS = 16L

        /**
         * A GPU gets two frames for a picture. It has most of its time for the page, whose frame may be before it, and both
         * frames together hold two of each. So a picture is as old as one that is made in every other frame, but there are twice as many.
         */
        const val GPU_FRAMES = 2
    }
}

/** What the main thread wants. Left alone until it is made. */
internal class TreeOrder {
    var weather: TreeWeather? = null
    var light: TreeLight? = null
    var place: TreePlace? = null
    var density = 1f
    var cellPx = 1f
    var gusts = 0
    var steps = 0
    var isStill = false
    var hasRoom = false

    /** It says what it lets through of a light behind it, and if there ever can be one. */
    var seesThrough = false

    var mayShine = false

    /** Where that light is, in cells, and how large: 0 if the page scrolls on under this picture. */
    var discX = 0f
    var discY = 0f
    var discSize = 0f

    /** Not before this frame it is to be seen, ns. */
    var dueAt = 0L
}

/** A picture with one pixel for a cell, and the few cells of it that shine above white. */
internal class TreePicture(val image: ImageBitmap, val bitmap: Bitmap, glints: Int = Glints.MOST) {
    /** What it shows, of how many cells a side and how large they are, and when it should be seen, ns. */
    class About(val weather: TreeWeather?, val side: Int, val cellPx: Float, val dueAt: Long, val seesThrough: Boolean = false)

    var about = NOTHING
    val weather get() = about.weather
    val side get() = about.side
    val cellPx get() = about.cellPx
    val dueAt get() = about.dueAt

    /** Below the tree are the two pictures of what it lets through, see [ThroughCrown]. */
    val seesThrough get() = about.seesThrough
    var glints = 0
    var glintAt = IntArray(glints)
    var glintColor = IntArray(glints)
    var glintLevel = FloatArray(glints)

    /** Of one that the GPU paints: where it is from, and which one of those. */
    var window: TreeWindow? = null
    var number = 0

    fun copyOf() = TreePicture(image, bitmap, 0).also {
        it.glintAt = glintAt
        it.glintColor = glintColor
        it.glintLevel = glintLevel
    }

    private companion object {
        val NOTHING = About(null, 0, 1f, 0L)
    }
}

/** Grows, moves and paints the tree of one card, on [TreeThread]. */
internal class TreeMaker {
    private var tree: LivingTree? = null
    private var painter: TreePainter? = null
    private var gpuPainter: GpuTreePainter? = null
    private var window: TreeWindow? = null
    private var shop: TreeWorkshop? = null

    /** The GPU paints it, and not the processor. */
    @Volatile
    var isOnGpu = false
        private set
    private var crew: Crew? = null
    private var weather: TreeWeather? = null
    private var light: TreeLight? = null
    private var place: TreePlace? = null
    private var cellPx = 0f
    private var density = 0f
    /** What is known of a new [tree], until there is a painter for it. */
    private var grown: GrownTree? = null
    private var gusts = 0
    private var isStill = false

    // One is on the screen, the one before may still be read by the renderer, and one is being made. A page that only
    // waits beside the current one has a single one
    private val pictures = arrayOfNulls<TreePicture>(PICTURES)
    private var next = 0

    /** It has a tree that can move on, and not only pictures of one. */
    @Volatile
    var isOpen = false
        private set
    private var view = TreeView(0f, 0f, 1f)
    private var isLaidOut = false
    private var seesThrough = false

    /** The last pictures, until somebody takes them: one from the processor, and up to three from the GPU. */
    val made = ConcurrentLinkedQueue<TreePicture>()
    private val awaited = AtomicInteger()

    /** The GPU is still at one or more. */
    val isAwaited: Boolean get() = awaited.get() > 0

    /** A tree is being grown or is painted for the first time at this size. Until that is done an order that comes after it is left out. */
    @Volatile
    var isAtNew = false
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

    /** How often it has been closed, so that a tree that was still grown for it then is not taken. */
    private var closed = 0
    private var isGrowing = false

    /** [done] comes once there is a picture, or there will be none. */
    fun make(order: TreeOrder, done: () -> Unit) {
        val wanted = order.weather
        if (wanted == null || isGrowing) return done()
        // A still picture is always of a tree that has just been left alone
        val isNew = tree == null || !wanted.isSameTree(weather) || isStill != order.isStill || order.isStill && !wanted.isSameWind(weather)
        if (!isNew) {
            makeIt(order, wanted, null, System.nanoTime())
            isAtNew = false
            return done()
        }
        isAtNew = true
        isGrowing = true
        if (!isOpen) TreeThread.open()
        isOpen = true
        val began = System.nanoTime()
        val isForGpu = TreeThread.workshop() != null
        val round = closed
        TreeNursery.post {
            val tree = grow(order, wanted)
            val grown = if (isForGpu) GrownTree(tree).also { lightUp(it, order) } else null
            TreeThread.post {
                isGrowing = false
                if (round == closed) {
                    dropPainter()
                    this.tree = tree
                    this.grown = grown
                    makeIt(order, wanted, tree, began)
                }
                isAtNew = false
                done()
            }
        }
    }

    private fun grow(order: TreeOrder, wanted: TreeWeather): LivingTree {
        val tree = LivingTree(wanted.wind(), Foliage.of(wanted.latitude, wanted.dayOfYear), wanted.snow)
        tree.isFlurrySeen = !order.isStill
        tree.settle(FIRST_S)
        return tree
    }

    private fun lightUp(grown: GrownTree, order: TreeOrder) {
        val light = order.light ?: return
        val cellDp = order.cellPx / order.density
        grown.light(light.room, light.low, viewOf(order.place ?: return, grown.tree, cellDp), cellDp)
    }

    private fun viewOf(place: TreePlace, tree: LivingTree, cellDp: Float) = TreeView(place.footX, place.footY, place.scale).inWind(tree.wind, cellDp)

    private fun makeIt(order: TreeOrder, wanted: TreeWeather, new: LivingTree?, began: Long) {
        val isNew = new != null
        val isSameWind = wanted.isSameWind(weather)
        val isLit = light === order.light && place == order.place && cellPx == order.cellPx && density == order.density
        if (!isLit) isAtNew = true
        val tree = checkNotNull(tree)
        if (isNew) gusts = order.gusts else if (!isSameWind) {
            tree.wind = wanted.wind()
            isLaidOut = false
        }
        val wasAsleep = !isNew && isSameWind && tree.isResting
        weather = wanted
        isStill = order.isStill
        if (order.gusts != gusts) {
            gusts = order.gusts
            tree.wind.send(GUST_IN_S, WHOLE_GUST)
        }
        if (order.steps > 0) tree.advance(order.steps)
        val moved = System.nanoTime()
        isAsleep = tree.isResting
        TreeTimes.isAsleep = isAsleep
        if (wasAsleep && isAsleep && isLit && seesThrough == order.seesThrough) return
        seesThrough = order.seesThrough
        if (!isLit) isLaidOut = false
        light = order.light
        place = order.place
        cellPx = order.cellPx
        density = order.density
        if (!paint(tree, order)) return
        val done = System.nanoTime()
        if (isNew) TreeTimes.firstMs = (done - began) / 1e6f
        if (isNew || order.steps == 0) return
        steps = order.steps
        motionMs = (moved - began) / 1e6f
        paintMs = (done - moved) / 1e6f
        isTimed = true
        val frames = order.steps / 2f
        with(TreeTimes) {
            motionMs += ((moved - began) / 1e6f / frames - motionMs) * AVERAGED
            paintMs += ((done - moved) / 1e6f - paintMs) * AVERAGED
            framesEach += (frames - framesEach) * AVERAGED
        }
    }

    /** With the GPU, and if there is none for that, or it fails, without. False if this one has to be left out. */
    private fun paint(tree: LivingTree, order: TreeOrder): Boolean {
        val place = checkNotNull(order.place)
        val cellDp = order.cellPx / order.density
        val side = ceil(place.side / cellDp).toInt()
        val shop = TreeThread.workshop()
        if (shop !== this.shop) {
            dropPainter()
            this.shop = shop
        }
        val words = if (isLaidOut) null else IntArray(place.words.size) { (place.words[it] / cellDp).roundToInt() }
        if (words != null) view = viewOf(place, tree, cellDp)
        isLaidOut = true
        isOnGpu = shop != null
        if (shop != null) {
            try {
                return paintOnGpu(tree, shop, order, side, cellDp, words)
            } catch (e: IllegalStateException) {
                Log.w("Sleet", "The tree is painted without the GPU for now", e)
                dropPainter()
                TreeThread.dropWorkshop()
                this.shop = null
                return paint(tree, order)
            }
        }
        val painter = painter ?: TreePainter(tree, crew ?: Crew(HELPERS).also { crew = it }, TreeThread.space).also { painter = it }
        if (words != null) painter.keepClear(words)
        made += paintByHand(painter, order, side, cellDp)
        return true
    }

    private fun paintOnGpu(tree: LivingTree, shop: TreeWorkshop, order: TreeOrder, side: Int, cellDp: Float, words: IntArray?): Boolean {
        val light = checkNotNull(order.light)
        val cell = order.cellPx
        val rows = if (order.seesThrough) side * ThroughCrown.PICTURES else side
        if (window?.side != side || window?.rows != rows) {
            window?.close()
            window = null
        }
        val window = window ?: checkNotNull(TreeWindow.open(shop.gl, side, rows)).also { window = it }
        if (!window.hasRoom()) {
            if (words != null) isLaidOut = false
            return false
        }
        check(shop.gl.goTo(window.window))
        val painter = gpuPainter ?: GpuTreePainter(grown ?: GrownTree(tree), shop).also {
            gpuPainter = it
            grown = null
        }
        if (words != null) painter.keepClear(words)
        painter.isShutterOpen = TreePainter.isBlurred(cell)
        if (order.discSize > 0f && !isAsleep) painter.sparkleAround(order.discX, order.discY, order.discSize) else painter.sparkleEverywhere()
        check(painter.paint(view, side, side, cellDp, fine(cell), light.room, light.snow, light.low, (checkNotNull(order.place).cornerRadius / cellDp).roundToInt(), order.hasRoom, order.seesThrough))
        // The order is filled anew before the GPU is done
        val about = TreePicture.About(order.weather, side, cell, order.dueAt, order.seesThrough)
        val colors = IntArray(if (order.hasRoom) Glints.MOST else 0)
        if (order.hasRoom) painter.readGlints(colors)
        val many = if (order.hasRoom) painter.glints.count else 0
        val cells = painter.glints.cell.copyOf(many)
        val levels = painter.glints.level.copyOf(many)
        awaited.incrementAndGet()
        val isShown = window.show { bitmap, number ->
            if (bitmap != null) made += TreePicture(bitmap.asImageBitmap(), bitmap, 0).also {
                it.window = window
                it.number = number
                it.about = about
                it.glints = many
                it.glintAt = cells
                it.glintColor = colors
                it.glintLevel = levels
            }
            awaited.decrementAndGet()
        }
        if (!isShown) awaited.decrementAndGet()
        check(isShown)
        if (order.mayShine && !order.seesThrough) shop.rehearseOnce(cell) { painter.rehearse(view, side, side, cellDp, fine(cell)) }
        return true
    }

    private fun paintByHand(painter: TreePainter, order: TreeOrder, side: Int, cellDp: Float): TreePicture {
        val place = checkNotNull(order.place)
        val light = checkNotNull(order.light)
        val cell = order.cellPx
        val cells = TreeThread.space.cells(side * side)
        painter.isShutterOpen = TreePainter.isBlurred(cell)
        if (order.seesThrough) painter.seeThrough() else painter.seeNothing()
        painter.paint(view, side, side, cellDp, fine(cell), light.room, cells, light.snow, light.low)
        roundCorners(cells, side, (place.cornerRadius / cellDp).roundToInt())
        val rows = if (order.seesThrough) side * ThroughCrown.PICTURES else side
        val kept = pictures[next]?.takeIf { it.bitmap.width == side && it.bitmap.height == rows } ?: Bitmap.createBitmap(side, rows, Bitmap.Config.ARGB_8888)
            .let { TreePicture(it.asImageBitmap(), it) }.also { pictures[next] = it }
        val picture = kept.copyOf()
        next = (next + 1) % pictures.size
        picture.bitmap.setPixels(cells, 0, side, 0, 0, side, side)
        painter.behind?.let { through ->
            val numbers = IntArray(side * side)
            for (k in 1 until ThroughCrown.PICTURES) picture.bitmap.setPixels(through.asPicture(k, numbers), 0, side, 0, side * k, side, side)
        }
        picture.about = TreePicture.About(order.weather, side, cell, order.dueAt, order.seesThrough)
        val glints = painter.glints
        var n = 0
        for (i in 0 until glints.count) {
            val color = cells[glints.cell[i]]
            if (color == 0) continue
            picture.glintAt[n] = glints.cell[i]
            picture.glintColor[n] = color
            picture.glintLevel[n++] = glints.level[i]
        }
        picture.glints = n
        return picture
    }

    private fun dropPainter() {
        painter = null
        gpuPainter?.close()
        gpuPainter = null
        // It went with its GPU, if that is gone
        if (shop?.gl?.isOpen == false) {
            window?.close()
            window = null
        }
        isLaidOut = false
    }

    fun close() {
        closed++
        crew?.close()
        crew = null
        tree = null
        grown = null
        if (isOpen) {
            dropPainter()
            window?.close()
            window = null
            shop = null
        }
        weather = null
        pictures.fill(null)
        if (isOpen) TreeThread.close()
        isOpen = false
    }

    internal companion object {
        const val PICTURES = 4
        const val AVERAGED = 0.05f

        /** How long a new tree stands unseen, s: so long the wood needs to lean into a wind that was not there before. */
        const val FIRST_S = 3f

        /** The Display Lab's gust comes once its drawer can be away, and is as strong as the forecast says. */
        const val GUST_IN_S = 1.5f
        const val WHOLE_GUST = 1.2f

        /** As for the clothes: never all the cores there are. */
        val HELPERS = (Runtime.getRuntime().availableProcessors() / 2 - 1).coerceIn(0, 2)

        /** Samples to a cell. Coarse cells are looked at more often, as with the clothes. */
        fun fine(cellPx: Float) = if (cellPx < 4f) 1 else if (cellPx < 7f) 2 else 3

        /** Flakes fly as far as the glass goes, and that has round corners. */
        fun roundCorners(cells: IntArray, side: Int, radius: Int) {
            for (r in 0 until radius) for (c in 0 until radius) {
                val dx = radius - c - 0.5f
                val dy = radius - r - 0.5f
                if (dx * dx + dy * dy <= (radius - 0.5f) * (radius - 0.5f)) continue
                for (row in intArrayOf(r, side - 1 - r)) {
                    cells[row * side + c] = 0
                    cells[row * side + side - 1 - c] = 0
                }
            }
        }
    }
}

/** Puts the glints of a picture over it once more, above white as far as the display has room. Nothing of it exists without HDR. */
internal class GlintsAboveWhite {
    private val shader = hdrAwareShader(GLINT_AGSL)
    private val brush = ShaderBrush(shader)

    fun draw(scope: DrawScope, picture: TreePicture, hdr: HdrLight) {
        val room = hdr.headroom
        if (room <= 1f) return
        val cell = picture.cellPx
        for (i in 0 until picture.glints) {
            val gain = LightLevel.shown(picture.glintLevel[i], room, hdr.intensity)
            if (gain <= 1f) continue
            val color = picture.glintColor[i]
            shader.setFloatUniform("uLight", lit(color shr 16 and 255, gain), lit(color shr 8 and 255, gain), lit(color and 255, gain))
            val at = picture.glintAt[i]
            scope.drawRect(brush, Offset(at % picture.side * cell, at / picture.side * cell), Size(cell, cell))
        }
    }

    internal companion object {
        /** A part of a color with [gain] times its light, encoded as in sRGB, which goes on above 1. */
        fun lit(part: Int, gain: Float): Float {
            val c = part / 255f
            val light = gain * if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
            return if (light <= 0.0031308f) 12.92f * light else LightThroughGlass.encoded(light)
        }

        private const val GLINT_AGSL = """
uniform float3 uLight;
half4 main(float2 p) {
    return half4(half3(uLight), 1.0);
}
"""
    }
}

/** The one thread all trees are worked out on, started with the first of them. Beside that of the clothes, so that both can live on one page. */
internal object TreeThread {
    private val handler: Handler by lazy {
        Handler(HandlerThread("tree", Process.THREAD_PRIORITY_DEFAULT).apply { start() }.looper)
    }

    /** Where all trees are painted without a GPU, one after the other. Only for this thread, as all that follows. */
    val space = LifeSpace()
    private var workshop: TreeWorkshop? = null
    private var users = 0
    private var failures = 0

    fun open() {
        users++
        space.open()
    }

    /** With the last tree all of it goes. */
    fun close() {
        space.close()
        if (--users > 0) return
        users = 0
        dropWorkshop(hasFailed = false)
    }

    /** What the GPU paints with, or null where it cannot, or has failed too often. Made with the first tree. */
    fun workshop(): TreeWorkshop? {
        workshop?.let { return it }
        if (failures >= MOST_FAILURES) return null
        workshop = try {
            Gl.open()?.let { TreeWorkshop(it) }
        } catch (e: IllegalStateException) {
            Log.w("Sleet", "No GPU for the tree", e)
            null
        }
        if (workshop == null) failures = MOST_FAILURES
        return workshop
    }

    /** All trees have to begin anew. In the background Android may take the GPU away, so that is no reason to give up at once. */
    fun dropWorkshop(hasFailed: Boolean = true) {
        if (hasFailed) failures++
        workshop?.close()
        workshop = null
    }

    private const val MOST_FAILURES = 3

    fun post(work: Runnable) {
        handler.post(work)
    }
}

/**
 * Where trees are grown. It takes a phone half a second, in which [TreeThread] would move none of the others: a page gets
 * its tree while the one beside it is looked at.
 */
private object TreeNursery {
    private val handler: Handler by lazy { Handler(HandlerThread("tree nursery", Process.THREAD_PRIORITY_DEFAULT).apply { start() }.looper) }

    fun post(work: Runnable) {
        handler.post(work)
    }
}
