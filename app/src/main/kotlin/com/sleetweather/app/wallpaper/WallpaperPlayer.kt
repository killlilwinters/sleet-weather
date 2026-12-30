package com.sleetweather.app.wallpaper

import android.content.Context
import android.graphics.Canvas
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import com.sleetweather.app.BuildConfig
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.shaders.WallpaperPace
import com.sleetweather.core.shaders.WallpaperSky
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Draws a wallpaper on a surface, for the service behind the home screen and for the preview in the setup screen
 * alike. All of it happens on a thread of its own, so the app and the launcher never wait for it, and nothing at all
 * happens while it is not [setVisible] or has nothing to show. Everything here is called from the main thread.
 *
 * @param share of the screen's size that the surface has at most, see [layoutOf].
 * @param onLook tells on the main thread what is on the screen now, or on its way there, and the color of its sea or 0.
 * What was asked for with [show] may have to wait for that, see [WallpaperTurns].
 */
internal class WallpaperPlayer(
    private val context: Context, private val share: Float = 1f, private val onLook: (WallpaperContent, seaTone: Int) -> Unit = { _, _ -> }
) {
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    // From here on everything belongs to that thread
    private val sky = WallpaperSky()
    private val city = WallpaperCity()
    private val sea = WallpaperSea(WallpaperSea.directory(context.cacheDir), ::onThread) {
        isMoved = true
        startAnew()
        plan()
    }
    private val turns = WallpaperTurns()

    /** The look before the one that is shown, while that is on its way, and since when it is. */
    private var before: WallpaperLook? = null
    private var turnedAt = 0L
    private var askedAt = 0L
    private var turned = 1f
    private var tone = 0
    private val waterLight = floatArrayOf(1f, 1f, 1f)
    private var surface: Surface? = null
    private var width = 0
    private var height = 0
    private var density = 1f
    private var content: WallpaperContent? = null
    private var isVisible = false
    private var mayMove = true
    private var page = WallpaperLayout.MIDDLE

    private var choreographer: Choreographer? = null
    private var isAwaited = false
    private var isMoved = false

    /** When the sky, the rain before it and the sea under it are due again. */
    private var skyDue = 0L
    private var fallDue = 0L
    private var seaDue = 0L
    private var isSkyThere = false
    private val costs = WallpaperCosts()

    private val onFrame = Choreographer.FrameCallback { nanos ->
        isAwaited = false
        draw(nanos)
        plan()
    }

    /** [width] and [height] are those of the screen, also where the surface is smaller. */
    fun attach(surface: Surface, width: Int, height: Int) = onThread {
        this.surface = surface
        this.width = width
        this.height = height
        // Another one after the user has changed the display's size, while the service goes on
        density = context.resources.displayMetrics.density
        startAnew()
        plan()
    }

    /** Returns only once nothing draws on the surface any more. */
    fun detach() = onThreadAndWait {
        surface = null
        stop()
        sky.close()
        sea.close()
        isSkyThere = false
        turns.forget()
        before = null
    }

    fun show(content: WallpaperContent, mayMove: Boolean) = onThread {
        this.content = content
        this.mayMove = mayMove
        startAnew()
        plan()
    }

    fun setVisible(isVisible: Boolean) = onThread {
        if (this.isVisible == isVisible) return@onThread
        this.isVisible = isVisible
        if (isVisible) {
            startAnew()
            plan()
        } else {
            stop()
            sky.pause()
            costs.tell()
        }
    }

    /** The home screen is at [page], 0 to 1 over all of its pages. */
    fun setPage(page: Float) = onThread {
        if (this.page == page) return@onThread
        this.page = page
        isMoved = true
        plan()
    }

    /** Draws right now, for a surface that must not be shown empty. False if there is nothing to draw yet. */
    fun drawNow(): Boolean {
        var isDrawn = false
        onThreadAndWait {
            if (content != null) isDrawn = draw(System.nanoTime(), isForced = true)
        }
        return isDrawn
    }

    private fun startAnew() {
        skyDue = 0L
        fallDue = 0L
        seaDue = 0L
    }

    private fun tell() {
        val content = turns.shown?.content ?: return
        tone = sea.tone
        val tone = tone
        main.post { onLook(content, tone) }
    }

    /** A change that nobody sees is over, and one that waits for its sea goes on waiting. */
    private fun stop() {
        isAwaited = false
        sea.stop()
        endTurn()
        choreographer?.removeFrameCallback(onFrame)
    }

    /** Asks for the next frame, and only if there is one to come. */
    private fun plan() {
        if (!isVisible || surface == null || content == null) return
        val choreographer = choreographer ?: Choreographer.getInstance().also { choreographer = it }
        val due = if (isMoved) 0L else minOf(skyDue, fallDue, seaDue)
        if (due == NEVER) return
        if (isAwaited) choreographer.removeFrameCallback(onFrame)
        isAwaited = true
        val waitMs = (due - System.nanoTime()) / 1_000_000L - VSYNC_AHEAD_MS
        choreographer.postFrameCallbackDelayed(onFrame, waitMs.coerceAtLeast(0L))
    }

    private fun draw(nanos: Long, isForced: Boolean = false): Boolean {
        val surface = surface?.takeIf { it.isValid } ?: return false
        val content = content ?: return false
        val began = System.nanoTime()
        val isSkyDue = isForced || !isSkyThere || nanos >= skyDue - EARLY_NS
        val isFallDue = nanos >= fallDue - EARLY_NS
        val isSeaDue = nanos >= seaDue - EARLY_NS
        if (!isSkyDue && !isFallDue && !isSeaDue && !isMoved) return false
        if (isSkyDue) ask(content)
        val look = turns.shown ?: return false
        val isStill = look.isStill
        // A sea that comes after a still sky has no frames to come up in
        if (isStill) sea.settle() else if (isSeaDue) sea.step(WallpaperPace.SEA_MS)
        if (isSkyDue) sky.advance(look.content.scene, nanos, isStill)
        turn(look, nanos)
        if (isSkyDue) {
            val layout = look.layout
            val spot = sky.spotBetween((before ?: look).disc, look.disc, turned)
            isSkyThere = sky.paint(layout.columns, layout.rows, layout.cell, isStill, spot) || isSkyThere
            city.prepare(look.content, layout)
            costs.countSky()
        }
        val canvas = try {
            surface.lockHardwareCanvas()
        } catch (e: RuntimeException) {
            // Gone between the question and the answer
            Log.i(TAG, "No surface to draw on: ${e.message}")
            return false
        }
        try {
            compose(canvas, look, nanos)
        } finally {
            runCatching { surface.unlockCanvasAndPost(canvas) }
        }
        isMoved = false
        next(nanos, isSkyDue, isFallDue, isSeaDue)
        costs.countFrame(System.nanoTime() - began)
        return true
    }

    /** Notes what is asked for now, has its sea made, and begins to change to it once it may. */
    private fun ask(content: WallpaperContent) {
        val layout = layoutOf(width, height, density, content.prefs, share)
        val last = turns.wanted
        if (last == null || last.content !== content || last.layout != layout || last.isStill == mayMove) {
            turns.ask(WallpaperLook(content, layout, isStill = !mayMove))
            askedAt = SystemClock.elapsedRealtime()
        }
        val wanted = turns.wanted ?: return
        sea.provide(wanted, isSeen = isVisible)
        val from = turns.shown
        if (from === wanted) {
            // Its sea has come after it
            if (tone != sea.tone) tell()
            return
        }
        if (turns.begin(sea)) {
            sea.turnTo(wanted)
            before = from
            turned = 0f
            turnedAt = 0L
            // Nothing to see of a change to or from a still picture, to another size, or to the very first one
            if (from == null || from.layout != wanted.layout || from.isStill || wanted.isStill) sky.pause()
            if (sky.isPaused) endTurn()
            if (BuildConfig.HAS_DISPLAY_LAB) Log.i(TAG, "${wanted.content.scene.condition} after ${SystemClock.elapsedRealtime() - askedAt} ms, sea ${sea.stockOf(wanted)}")
        }
        if (turns.shown === wanted) tell()
    }

    /** Brings a change as far as the sky has come with it, or on a clock of its own if the sky is the same. */
    private fun turn(look: WallpaperLook, nanos: Long) {
        if (!turns.isTurning) return
        val isSameSky = before?.content?.scene == look.content.scene
        if (turnedAt == 0L) turnedAt = nanos
        turned = if (isSameSky) ((nanos - turnedAt) / TURNS_IN_NS).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) } else sky.look
        if (sea.isTurning) {
            before?.let { sky.lightOnWater(it.content.scene, look.content.scene, turned, waterLight) }
            sea.turn(turned, waterLight)
        }
        if (if (isSameSky) turned >= 1f else !sky.isChanging) endTurn()
    }

    private fun endTurn() {
        turned = 1f
        before = null
        sea.settle()
        turns.end()
    }

    private fun compose(canvas: Canvas, look: WallpaperLook, nanos: Long) {
        val layout = look.layout
        val left = layout.left(page)
        sky.draw(canvas, left, 0)
        city.draw(canvas, layout, left)
        val old = before
        sea.draw(canvas, left, oldLight = if (old == null) 0f else lightOver(old), light = lightOver(look))
        if (look.isStill) return
        canvas.save()
        canvas.translate(left.toFloat(), 0f)
        sky.drawFall(canvas, (layout.width + layout.spare).toFloat(), layout.height.toFloat(), density, nanos)
        canvas.restore()
    }

    /** No glint without its sun or moon: how much of that is left, or there already. */
    private fun lightOver(look: WallpaperLook): Float {
        if (!turns.isTurning) return 1f
        val disc = look.disc ?: return 1f
        return sky.discLight(disc.isSun, look.content.scene)
    }

    private fun next(nanos: Long, wasSkyDue: Boolean, wasFallDue: Boolean, wasSeaDue: Boolean) {
        if (turns.shown?.isStill == true) {
            skyDue = NEVER
            fallDue = NEVER
            seaDue = NEVER
            return
        }
        val pause = sky.pauseMs * NS_PER_MS
        val seaPause = WallpaperPace.SEA_MS * NS_PER_MS
        if (sky.isFalling && !sky.isEvent) {
            // It may have begun to rain just now. The sky and the sea come with one of its pictures, never between two
            if (wasFallDue || fallDue == NEVER) fallDue = nanos + pause
            if (wasSkyDue) skyDue = WallpaperPace.onBeat(fallDue, pause, pause * WallpaperPace.FALLS_PER_SKY)
            if (!sea.isMoving) seaDue = NEVER else if (wasSeaDue || seaDue == NEVER) seaDue = WallpaperPace.onBeat(fallDue, pause, seaPause)
        } else {
            fallDue = NEVER
            if (!sea.isMoving) seaDue = NEVER else if (wasSeaDue || seaDue == NEVER) seaDue = nanos + seaPause
            if (!wasSkyDue) return
            skyDue = if (sea.isMoving && !sky.isEvent) WallpaperPace.onBeat(seaDue, seaPause, pause) else nanos + pause
        }
    }

    private fun onThread(block: () -> Unit) {
        handler.post(block)
    }

    private fun onThreadAndWait(block: () -> Unit) {
        val done = CountDownLatch(1)
        handler.post {
            try {
                block()
            } finally {
                done.countDown()
            }
        }
        done.await(LONGEST_WAIT_MS, TimeUnit.MILLISECONDS)
    }

    companion object {
        fun layoutOf(width: Int, height: Int, density: Float, prefs: AppPreferences, share: Float = 1f): WallpaperLayout =
            WallpaperLayout(width, height, density, prefs.pixelSizePx.toInt().coerceAtLeast(1), moves = !prefs.reduceMotion)
                .let { if (share < 1f) it.within(share) else it }

        private const val TAG = "SleetWallpaper"
        private const val NEVER = Long.MAX_VALUE
        private const val NS_PER_MS = 1_000_000L

        /** One sea turns into another one under the same sky. */
        private const val TURNS_IN_NS = 900_000_000f

        /** A frame comes at the next beat of the display, so it is asked for a little ahead. */
        private const val VSYNC_AHEAD_MS = 6L
        private const val EARLY_NS = 8_000_000L

        /** Far more than a picture takes. */
        private const val LONGEST_WAIT_MS = 2_000L

        /** One for all: the wallpaper and its preview are never on the screen together. */
        private val thread: HandlerThread by lazy {
            HandlerThread("wallpaper", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        }
    }
}
