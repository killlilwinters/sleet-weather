package com.sleetweather.app.wallpaper

import android.graphics.Canvas
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import com.sleetweather.core.shaders.WallpaperPace
import com.sleetweather.core.shaders.WallpaperSky
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Draws a wallpaper on a surface, for the service behind the home screen and for the preview in the setup screen
 * alike. All of it happens on a thread of its own, so the app and the launcher never wait for it, and nothing at all
 * happens while it is not [setVisible] or has nothing to show. Everything here is called from the main thread.
 */
internal class WallpaperPlayer(private val density: Float) {
    private val handler = Handler(thread.looper)

    // From here on everything belongs to that thread
    private val sky = WallpaperSky()
    private val city = WallpaperCity()
    private var surface: Surface? = null
    private var width = 0
    private var height = 0
    private var content: WallpaperContent? = null
    private var isVisible = false
    private var mayMove = true
    private var page = WallpaperLayout.MIDDLE

    private var choreographer: Choreographer? = null
    private var isAwaited = false
    private var isMoved = false

    /** When the sky and the rain before it are due again. */
    private var skyDue = 0L
    private var fallDue = 0L
    private var isSkyThere = false
    private var falls = 0
    private val costs = WallpaperCosts()

    private val onFrame = Choreographer.FrameCallback { nanos ->
        isAwaited = false
        draw(nanos)
        plan()
    }

    fun attach(surface: Surface, width: Int, height: Int) = onThread {
        this.surface = surface
        this.width = width
        this.height = height
        startAnew()
        plan()
    }

    /** Returns only once nothing draws on the surface any more. */
    fun detach() = onThreadAndWait {
        surface = null
        stop()
        sky.close()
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
    }

    private fun stop() {
        isAwaited = false
        choreographer?.removeFrameCallback(onFrame)
    }

    /** Asks for the next frame, and only if there is one to come. */
    private fun plan() {
        if (!isVisible || surface == null || content == null) return
        val choreographer = choreographer ?: Choreographer.getInstance().also { choreographer = it }
        val due = if (isMoved) 0L else minOf(skyDue, fallDue)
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
        val layout = WallpaperLayout(width, height, density, content.prefs.pixelSizePx.toInt().coerceAtLeast(1), moves = !content.prefs.reduceMotion)
        val isSkyDue = isForced || !isSkyThere || nanos >= skyDue - EARLY_NS
        val isFallDue = nanos >= fallDue - EARLY_NS
        if (!isSkyDue && !isFallDue && !isMoved) return false
        if (isSkyDue) {
            isSkyThere = sky.paint(content.scene, layout.columns, layout.rows, layout.cell, nanos, isStill = !mayMove) || isSkyThere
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
        next(nanos, isSkyDue, isFallDue)
        costs.countFrame(System.nanoTime() - began)
        return true
    }

    private fun compose(canvas: Canvas, layout: WallpaperLayout, nanos: Long) {
        val left = layout.left(page)
        sky.draw(canvas, left, 0)
        city.draw(canvas, layout, left)
        if (!mayMove) return
        canvas.save()
        canvas.translate(left.toFloat(), 0f)
        sky.drawFall(canvas, (layout.width + layout.spare).toFloat(), layout.height.toFloat(), density, nanos)
        canvas.restore()
    }

    private fun next(nanos: Long, wasSkyDue: Boolean, wasFallDue: Boolean) {
        if (!mayMove) {
            skyDue = NEVER
            fallDue = NEVER
            return
        }
        val pause = sky.pauseMs * 1_000_000L
        if (sky.isFalling && !sky.isEvent) {
            if (wasFallDue) {
                fallDue = nanos + pause
                falls++
            }
            if (wasSkyDue) skyDue = nanos + pause * WallpaperPace.FALLS_PER_SKY
        } else {
            fallDue = NEVER
            if (wasSkyDue) skyDue = nanos + pause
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

    private companion object {
        const val TAG = "SleetWallpaper"
        const val NEVER = Long.MAX_VALUE

        /** A frame comes at the next beat of the display, so it is asked for a little ahead. */
        const val VSYNC_AHEAD_MS = 6L
        const val EARLY_NS = 8_000_000L

        /** Far more than a picture takes. */
        const val LONGEST_WAIT_MS = 2_000L

        /** One for all: the wallpaper and its preview are never on the screen together. */
        val thread: HandlerThread by lazy {
            HandlerThread("wallpaper", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
        }
    }
}
