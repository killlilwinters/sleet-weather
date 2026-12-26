package com.sparkweather.core.shaders

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.sparkweather.core.model.WeatherSceneState
import com.sparkweather.core.shaders.SkyMath.mix
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Everything about the pictures but what is on them. Another one means other arrays and bitmaps. */
internal data class WaterLook(
    /** Width and height of the largest card there can be, and of the largest one there is to be a picture of, px. */
    val tankPx: Int,
    val mostWidth: Int,
    val mostHeight: Int,
    val density: Float,
    val cellPx: Float,
    val radiusPx: Float
) {
    val isReady: Boolean get() = tankPx > 0 && mostWidth > 0 && mostHeight > 0

    /** The glass has a rim one cell wide, and the water is inside of it. */
    fun cellsOf(px: Float): Int = ceil((px - 2 * cellPx) / cellPx - 0.01f).toInt()

    companion object {
        val None = WaterLook(0, 0, 0, 1f, 1f, 0f)
    }
}

/** A picture with one pixel for each cell, and the card it was made for. */
internal class WaterPicture(columns: Int, rows: Int, val cellPx: Float) {
    val bitmap: Bitmap = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888)
    val image: ImageBitmap = bitmap.asImageBitmap()
    var columns = columns
    var rows = rows

    /** So many columns are beyond the card's left side. */
    var margin = 0

    /** The card's left side, see [WaterPlace.left], and its height, dp. */
    var left = 0f
    var height = 0f
}

/** What the main thread wants from [WaterMaker]. Filled anew for every picture, and left alone until it is prepared. */
internal class WaterOrder {
    var steps = 0
    var pullX = 0f
    var pullY = 1f
    var meters = 0f
    var look = WaterLook.None

    /** The corner of the card with words in it, dp. */
    var quietRight = 0f
    var quietBottom = 0f
    var scene: WeatherSceneState? = null

    /** The water of the card: without its rim. */
    val place = WaterPlace()

    /** Left side of the card and width of the screen, px. */
    var screenLeft = 0f
    var screenWidth = 1f
    var isPictured = true
}

/** Moves the water of one card, on [WaterThread], and paints it, on that and its helpers. */
internal class WaterMaker(private val seed: Int) : WaterBrushes.Picture {
    private var tank: WaveTank? = null
    private var painter: WaterPainter? = null
    private var look = WaterLook.None
    private var colors = IntArray(0)

    /** What each of the threads that paint needs for itself. */
    private var lines = emptyArray<WaterPainter.Lines>()

    // One is on the screen, the one before may still be drawn, one may be on its way there, and one is being painted
    private var pictures = emptyArray<WaterPicture>()
    private var next = 0

    private var scene: WeatherSceneState? = null
    private var disc = 0f
    private var discFrom = 0f
    private var discTo = 0f
    private var from: WaterLight? = null
    private var to: WaterLight? = null
    private var light: WaterLight? = null
    private var turnedAt = 0f

    /** The last picture, until somebody takes it. */
    @Volatile
    var made: WaterPicture? = null

    @Volatile
    var isPainting = false
        private set

    fun make(order: WaterOrder, brushes: WaterBrushes) {
        val look = order.look
        if (look != this.look) {
            brushes.finish()
            setUp(look, order.place, brushes.helpers + 1)
        }
        val tank = tank ?: return
        tank.meters = order.meters
        tank.walls.aim(order.place, order.steps)
        tank.advance(order.steps, order.pullX, order.pullY)
        if (!order.isPictured) return
        // The last picture is still being painted while the water already moves on, but not longer
        brushes.finish()
        turnLight(order.scene ?: return, tank.seconds, isAtOnce = order.steps == 0)
        val painter = painter ?: return
        val picture = pictures[next]
        val place = order.place
        val cell = look.cellPx / look.density
        val margin = if (tank.walls.isMoving || place.isResizing) ceil(MARGIN_DP / cell).toInt() else 0
        val columns = min(ceil(place.width / cell - 0.01f).toInt() + 2 * margin, painter.mostColumns)
        val rows = min(ceil(place.height / cell - 0.01f).toInt(), painter.mostRows)
        painter.keepQuiet(order.quietRight, order.quietBottom)
        painter.frame(tank.walls.cardLeft, place.height, columns, rows, margin)
        val width = place.width * look.density + 2 * look.cellPx
        // The tank can be a little narrower than a card that is being pulled
        val sunAt = ((disc * order.screenWidth - order.screenLeft) / width * place.width + tank.walls.cardLeft) / tank.tank.width
        painter.prepare(checkNotNull(light), sunAt, tank.seconds)
        picture.columns = columns
        picture.rows = rows
        picture.margin = margin
        picture.left = place.left
        picture.height = place.height
        next = (next + 1) % pictures.size
        painted = picture
        isPainting = true
        brushes.begin(this, (rows + BAND - 1) / BAND)
    }

    private var painted: WaterPicture? = null

    override fun paint(band: Int, hand: Int) {
        val painter = checkNotNull(painter)
        painter.paint(colors, lines[hand], band * BAND, min((band + 1) * BAND, painter.rows))
    }

    override fun finish() {
        val picture = checkNotNull(painted)
        val width = checkNotNull(painter).mostColumns
        if (picture.margin == 0) cutCorners(picture.columns, picture.rows, width)
        val bitmap = picture.bitmap
        // Within what it was made with, so nothing is allocated for a card that is pulled
        if (bitmap.width != picture.columns || bitmap.height != picture.rows) {
            bitmap.reconfigure(picture.columns, picture.rows, Bitmap.Config.ARGB_8888)
        }
        bitmap.setPixels(colors, 0, width, 0, 0, picture.columns, picture.rows)
        made = picture
        isPainting = false
    }

    private fun setUp(look: WaterLook, place: WaterPlace, hands: Int) {
        val old = this.look
        this.look = look
        // Another Pixel Size, or room for a larger picture, is another picture of the same water
        if (tank == null || old.tankPx != look.tankPx || old.density != look.density) {
            val most = look.tankPx / look.density
            tank = WaveTank(min(place.width, most), min(place.height, most), seed, most, most)
        }
        val cell = look.cellPx / look.density
        val margin = if (look.mostWidth > look.tankPx) 2 * ceil(MARGIN_DP / cell).toInt() else 0
        val columns = look.cellsOf(look.mostWidth.toFloat()) + margin
        val rows = look.cellsOf(look.mostHeight.toFloat())
        val painter = checkNotNull(tank).painter(columns, rows, cell)
        this.painter = painter
        lines = Array(hands) { painter.Lines() }
        colors = IntArray(columns * rows)
        pictures = Array(PICTURES) { WaterPicture(columns, rows, look.cellPx) }
        next = 0
    }

    /** The light of the city's sky. When its weather changes the water takes a moment to take it on. */
    private fun turnLight(scene: WeatherSceneState, seconds: Float, isAtOnce: Boolean) {
        if (scene != this.scene) {
            this.scene = scene
            from = light
            discFrom = disc
            to = WaterLight(scene)
            discTo = SkyFrame().apply { set(scene) }.discX
            turnedAt = seconds
        }
        val goal = checkNotNull(to)
        val start = from
        val t = (seconds - turnedAt) / LIGHT_TURNS_S
        // A new tank begins its time anew
        if (start == null || t !in 0f..1f || isAtOnce) {
            from = null
            light = goal
            disc = discTo
        } else {
            light = WaterLight(start, goal, t)
            disc = mix(discFrom, discTo, t)
        }
    }

    /** The corners of the card without its rim, in steps of whole cells. */
    private fun cutCorners(columns: Int, rows: Int, width: Int) {
        val cell = look.cellPx
        val radius = look.radiusPx
        val count = ceil(radius / cell).toInt()
        for (row in 0 until min(count, rows)) {
            // Of the card's row that this one is on; the rim is as wide there as it takes to the row above
            val inset = min(max(insetOf(row + 1, radius, cell) + 1, insetOf(row, radius, cell)) - 1, columns)
            if (inset <= 0) continue
            cutRow(row * width, columns, inset)
            cutRow((rows - 1 - row) * width, columns, inset)
        }
    }

    private fun cutRow(start: Int, columns: Int, inset: Int) {
        colors.fill(0, start, start + inset)
        colors.fill(0, start + columns - inset, start + columns)
    }

    private fun insetOf(row: Int, radius: Float, cell: Float): Int {
        val dy = radius - (row + 0.5f) * cell
        if (dy <= 0f) return 0
        return ((radius - sqrt((radius * radius - dy * dy).coerceAtLeast(0f))) / cell).roundToInt()
    }

    private companion object {
        const val PICTURES = 4
        const val LIGHT_TURNS_S = 1.6f

        /** Rows that are painted in one go. */
        const val BAND = 8

        /** So much more is painted at each side of a card that is just being pulled, dp. */
        const val MARGIN_DP = 14f
    }
}

/**
 * The one thread all water is worked out on, and its helpers, started with the first of it. The finger
 * and the page come before them.
 */
internal object WaterThread {
    private val handler: Handler by lazy {
        Handler(HandlerThread("water", Process.THREAD_PRIORITY_DEFAULT).apply { start() }.looper)
    }
    private val brushes by lazy {
        // The screen itself needs two
        WaterBrushes(((Runtime.getRuntime().availableProcessors() - 2) / 2).coerceIn(0, MOST_HELPERS)) { name, work ->
            Thread({
                Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT)
                work()
            }, name).apply { isDaemon = true }.start()
        }
    }

    /** Orders that wait. */
    private val waiting = AtomicInteger(0)

    fun post(work: Runnable) {
        waiting.incrementAndGet()
        handler.post(work)
    }

    /** One order, and then the picture of it as long as there is no other one. */
    fun run(maker: WaterMaker, order: WaterOrder, onPrepared: () -> Unit) {
        waiting.decrementAndGet()
        maker.make(order, brushes)
        onPrepared()
        while (waiting.get() == 0 && brushes.lendHand()) Unit
    }

    private const val MOST_HELPERS = 2
}
