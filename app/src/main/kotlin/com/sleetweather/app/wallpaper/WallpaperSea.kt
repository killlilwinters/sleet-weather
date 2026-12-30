package com.sleetweather.app.wallpaper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Process
import android.util.Log
import com.sleetweather.app.widget.FilmStamp
import com.sleetweather.app.widget.SeaLoop
import com.sleetweather.app.widget.SeaWindow
import com.sleetweather.app.widget.WidgetFilm
import com.sleetweather.core.shaders.DiscSpot
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** What a film of the sea shows. The same number in every run of the app, see [FilmStamp.numberOf]. */
internal object SeaKey {
    fun of(content: WallpaperContent, sea: SeaReading, layout: WallpaperLayout): Int = FilmStamp.numberOf(
        WidgetFilm.EDITION, EDITION, layout.columns, layout.rows, (layout.cell / layout.density * 100f).roundToInt(), seedOf(content), SeaLoop.steady(sea.heightM), FilmStamp.lightStep(sea.light),
        // What the water mirrors is the sky, with the clouds and the daylight in coarse steps
        content.scene.condition.name, (content.scene.cloudCover * CLOUD_STEPS).roundToInt(), (content.scene.solarElevationDeg.coerceIn(-DUSK_DEG, DUSK_DEG) / DUSK_STEP_DEG).roundToInt()
    )

    /** Each city has waves of its own. */
    fun seedOf(content: WallpaperContent): Int = content.place.name.hashCode()

    /** To be raised when the wallpaper's sea is seen in another way. The water itself counts by [WidgetFilm.EDITION]. */
    private const val EDITION = 1
    private const val CLOUD_STEPS = 5
    private const val DUSK_DEG = 14f
    private const val DUSK_STEP_DEG = 4f
}

/**
 * The widget's sea behind the home screen: the same loop of eight seconds, painted once into a [SeaReel] and then only
 * read. While a new one is made, because the waves or the light have changed, the old one goes on, and then turns into
 * it. It is made only while the wallpaper is seen, and goes on from where it was stopped.
 *
 * Everything here belongs to the player's thread, which [onThread] leads back to.
 */
internal class WallpaperSea(private val directory: File, private val onThread: (() -> Unit) -> Unit, private val onNews: () -> Unit) {
    /** One picture on the screen, made of one film. */
    private class Showing(val reel: SeaReel, val layout: WallpaperLayout) {
        private val cells = IntArray(reel.columns * reel.rows)
        private val bitmap = Bitmap.createBitmap(reel.columns, reel.rows, Bitmap.Config.ARGB_8888)
        private var picture = -1

        fun bitmapOf(i: Int): Bitmap {
            val wanted = i.mod(reel.pictures)
            if (wanted != picture) {
                picture = wanted
                reel.read(wanted, cells)
                bitmap.setPixels(cells, 0, reel.columns, 0, 0, reel.columns, reel.rows)
            }
            return bitmap
        }

        val isWhole get() = reel.pictures >= SeaWindow.FRAMES

        fun tone(): Int {
            bitmapOf(0)
            var n = 0
            val sums = LongArray(3)
            for (c in cells) if (c != 0) {
                n++
                for (k in 0..2) sums[k] += (c ushr k * 8 and 0xFF).toLong()
            }
            return if (n == 0) 0 else (0xFF shl 24) or ((sums[2] / n).toInt() shl 16) or ((sums[1] / n).toInt() shl 8) or (sums[0] / n).toInt()
        }
    }

    private class Making(val key: Int, val isStill: Boolean) {
        @Volatile
        var isWanted = true
    }

    private var now: Showing? = null
    private var before: Showing? = null

    /** 1 once [now] has taken over from what was there before. */
    private var share = 1f
    private var picture = 0
    private var making: Making? = null

    private val to = Rect()
    private val paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }

    /** Where the sun or moon stands over this sea; null without one, and then it stands where the page has it. */
    var disc: DiscSpot? = null
        private set

    /** The color of all the water together, or 0. */
    var tone = 0
        private set

    val isThere: Boolean get() = now != null
    val isMoving: Boolean get() = now?.isWhole == true || share < 1f

    /** Has the sea of [content] shown, now or as soon as it is painted. [isStill] is its first picture, and needs no film. */
    fun prepare(content: WallpaperContent, layout: WallpaperLayout, isStill: Boolean, isSeen: Boolean) {
        val sea = content.sea
        if (sea == null) {
            clear()
            return
        }
        val scape = SeaScape(layout, sea, content.scene)
        disc = scape.disc
        val key = SeaKey.of(content, sea, layout)
        if (now?.layout?.let { it != layout } == true) drop()
        val shown = now
        if (shown?.reel?.key == key && (shown.isWhole || isStill)) {
            stop()
            return
        }
        val whole = fileOf(layout, isWhole = true)
        if (shown == null || shown.reel.key != key) {
            val kept = SeaReel.open(whole)?.takeIfFor(layout)
            // An older sea is better than none, and better than one that stands still
            if (kept != null && (kept.key == key || shown == null)) show(kept, layout, isSeen) else kept?.close()
        }
        if (now?.let { it.reel.key == key && (it.isWhole || isStill) } == true) {
            stop()
            return
        }
        if (isSeen) make(key, isStill, scape, SeaKey.seedOf(content), layout)
    }

    private fun SeaReel.takeIfFor(layout: WallpaperLayout): SeaReel? = if (columns == layout.columns && rows <= layout.rows) this else null.also { close() }

    private fun show(reel: SeaReel, layout: WallpaperLayout, isSeen: Boolean) {
        val last = now
        before?.reel?.close()
        before = last
        now = Showing(reel, layout)
        // The same water that has only got its film does not have to turn into itself
        share = if (!isSeen || last?.reel?.key == reel.key) 1f else 0f
        if (share == 1f) dropBefore()
        tone = now?.tone() ?: 0
    }

    /** The next moment of the loop, [ms] after the last one. */
    fun step(ms: Long) {
        if (now?.isWhole == true) picture = (picture + 1) % SeaWindow.FRAMES
        if (share < 1f) {
            share = (share + ms / TURNS_IN_MS).coerceAtMost(1f)
            if (share == 1f) dropBefore()
        }
    }

    fun draw(canvas: Canvas, left: Int) {
        val now = now ?: return
        before?.let { draw(canvas, it, left, 1f) }
        draw(canvas, now, left, share * share * (3f - 2f * share))
    }

    private fun draw(canvas: Canvas, sea: Showing, left: Int, alpha: Float) {
        val cell = sea.layout.cell
        val top = (sea.layout.rows - sea.reel.rows) * cell
        to.set(left, top, left + sea.reel.columns * cell, sea.layout.rows * cell)
        paint.alpha = (alpha * 255f).roundToInt()
        canvas.drawBitmap(sea.bitmapOf(picture), null, to, paint)
    }

    private fun make(key: Int, isStill: Boolean, scape: SeaScape, seed: Int, layout: WallpaperLayout) {
        if (making?.let { it.key == key && it.isStill == isStill && it.isWanted } == true) return
        stop()
        val job = Making(key, isStill)
        making = job
        val part = fileOf(layout, isWhole = false)
        val whole = fileOf(layout, isWhole = true)
        workshop.execute {
            try {
                if (job.isWanted) make(job, part, whole, scape, seed, layout)
            } catch (e: Exception) {
                // No room on the disk, or the cache was emptied meanwhile: the sea stands still or goes on as it was
                Log.w(TAG, "No film of the sea", e)
            }
        }
    }

    private fun make(job: Making, part: File, whole: File, scape: SeaScape, seed: Int, layout: WallpaperLayout) {
        // Another engine may have made it since it was asked for
        val isMade = SeaReel.open(whole)?.use { it.key == job.key } == true
        if (!isMade) {
            val began = System.nanoTime()
            var from: Int
            val isDone = SeaReel.Maker.open(part, job.key, scape.columns, scape.rows - scape.top).use { film ->
                from = film.pictures
                val loop = scape.open(seed, from)
                while (film.pictures < (if (job.isStill) 1 else SeaWindow.FRAMES) && job.isWanted) {
                    film.add(loop.next(painters = 1), scape.top)
                    if (film.pictures == 1) tell(job, part, layout)
                }
                if (from > 0) tell(job, part, layout)
                Log.i(TAG, "sea ${scape.columns}x${scape.rows - scape.top}, pictures $from to ${film.pictures} in ${(System.nanoTime() - began) / 1_000_000} ms")
                film.pictures >= SeaWindow.FRAMES
            }
            if (!isDone || !part.renameTo(whole)) return
            tidy(whole)
        }
        tell(job, whole, layout)
    }

    /** Shows what is in [file], if it is still wanted. A single picture gives way to a whole film and never takes its place. */
    private fun tell(job: Making, file: File, layout: WallpaperLayout) = onThread {
        if (making !== job) return@onThread
        val reel = SeaReel.open(file) ?: return@onThread
        val isWhole = reel.pictures >= SeaWindow.FRAMES
        val shown = now
        if (reel.key != job.key || shown != null && !isWhole && (shown.reel.key == job.key || shown.isWhole && !job.isStill)) {
            reel.close()
            return@onThread
        }
        show(reel, layout, isSeen = true)
        onNews()
    }

    /** Each size of the screen has a film of its own; those that were not used for longest go first. */
    private fun tidy(newest: File) {
        val films = directory.listFiles { file -> file.name.startsWith(NAME) }.orEmpty().sortedByDescending { it.lastModified() }
        var bytes = 0L
        films.forEachIndexed { i, film ->
            bytes += film.length()
            if (film != newest && (i >= MOST_FILMS || bytes > MOST_BYTES)) film.delete()
        }
    }

    private fun fileOf(layout: WallpaperLayout, isWhole: Boolean) =
        File(directory, "$NAME${layout.columns}x${layout.rows}${if (isWhole) "" else ".part"}")

    /** Nobody looks: whatever is being made stops after the picture it is at. */
    fun stop() {
        making?.isWanted = false
        making = null
    }

    private fun clear() {
        stop()
        drop()
        disc = null
        tone = 0
    }

    private fun drop() {
        dropBefore()
        now?.reel?.close()
        now = null
        share = 1f
    }

    private fun dropBefore() {
        before?.reel?.close()
        before = null
    }

    fun close() {
        stop()
        drop()
    }

    companion object {
        private const val TAG = "SleetWallpaper"
        private const val NAME = "sea-"

        /** Both sides of a phone that folds, upright and turned. */
        private const val MOST_FILMS = 4
        private const val MOST_BYTES = 48L * 1024 * 1024

        /** One sea turns into another one. */
        private const val TURNS_IN_MS = 900f

        fun directory(cache: File) = File(cache, "wallpaper")

        /** One for all engines, so a film is never made twice at once, and one core is all that it ever takes. */
        private val workshop = Executors.newSingleThreadExecutor { work ->
            Thread({
                // Behind everything that somebody waits for, but not among what Android keeps on its slowest cores
                Process.setThreadPriority(Process.THREAD_PRIORITY_LESS_FAVORABLE * 4)
                work.run()
            }, "wallpaper-sea").apply { isDaemon = true }
        }
    }
}
