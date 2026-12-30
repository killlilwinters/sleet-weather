package com.sleetweather.app.wallpaper

import android.content.Context
import android.graphics.Canvas
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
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
 */
internal class WallpaperPlayer(private val context: Context, private val share: Float = 1f, private val onSea: (tone: Int) -> Unit = {}) {
    private val handler = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())

    // From here on everything belongs to that thread
    private val sky = WallpaperSky()
    private val city = WallpaperCity()
    private val sea = WallpaperSea(WallpaperSea.directory(context.cacheDir), ::onThread) {
        isMoved = true
        seaDue = 0L
        plan()
        tellOfSea()
    }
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
    }

    fun show(content: WallpaperContent, mayMove: Boolean) = onThread {
        this.content = content
        if (this.mayMove != mayMove) sky.pause()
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

    private fun tellOfSea() {
        val tone = sea.tone
        main.post { onSea(tone) }
    }

    private fun stop() {
        isAwaited = false
        sea.stop()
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
        val layout = layoutOf(width, height, density, content.prefs, share)
        val isSkyDue = isForced || !isSkyThere || nanos >= skyDue - EARLY_NS
        val isFallDue = nanos >= fallDue - EARLY_NS
        val isSeaDue = nanos >= seaDue - EARLY_NS
        if (!isSkyDue && !isFallDue && !isSeaDue && !isMoved) return false
        if (isSeaDue && mayMove) sea.step(WallpaperPace.SEA_MS)
        if (isSkyDue) {
            val hadSea = sea.isThere
            sea.prepare(content, layout, isStill = !mayMove, isSeen = isVisible)
            if (sea.isThere != hadSea) tellOfSea()
            isSkyThere = sky.paint(content.scene, layout.columns, layout.rows, layout.cell, nanos, isStill = !mayMove, spot = sea.disc) || isSkyThere
            city.prepare(content, layout)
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
            compose(canvas, layout, nanos)
        } finally {
            runCatching { surface.unlockCanvasAndPost(canvas) }
        }
        isMoved = false
        next(nanos, isSkyDue, isFallDue, isSeaDue)
        costs.countFrame(System.nanoTime() - began)
        return true
    }

    private fun compose(canvas: Canvas, layout: WallpaperLayout, nanos: Long) {
        val left = layout.left(page)
        sky.draw(canvas, left, 0)
        city.draw(canvas, layout, left)
        sea.draw(canvas, left)
        if (!mayMove) return
        canvas.save()
        canvas.translate(left.toFloat(), 0f)
        sky.drawFall(canvas, (layout.width + layout.spare).toFloat(), layout.height.toFloat(), density, nanos)
        canvas.restore()
    }

    private fun next(nanos: Long, wasSkyDue: Boolean, wasFallDue: Boolean, wasSeaDue: Boolean) {
        if (!mayMove) {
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
