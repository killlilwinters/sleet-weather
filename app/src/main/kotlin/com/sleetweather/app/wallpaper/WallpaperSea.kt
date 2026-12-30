package com.sleetweather.app.wallpaper

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.os.Process
import android.util.Log
import com.sleetweather.app.widget.FilmStamp
import com.sleetweather.app.widget.SeaLoop
import com.sleetweather.app.widget.SeaWindow
import com.sleetweather.app.widget.WidgetFilm
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.abs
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
 * read. A new one is made because the waves or the light have changed, and while it is, the old one goes on:
 * [WallpaperTurns] says when it gives way. It is made only while the wallpaper is seen, and goes on from where it was
 * stopped.
 *
 * Everything here belongs to the player's thread, which [onThread] leads back to. [onNews] tells of a sea that can be
 * shown now.
 */
internal class WallpaperSea(private val directory: File, private val onThread: (() -> Unit) -> Unit, private val onNews: () -> Unit) : SeaShelf {
    /** One picture on the screen, made of one film. */
    private class Showing(val film: SeaPictures, val layout: WallpaperLayout) {
        private val cells = IntArray(film.columns * film.rows)
        private val bitmap = Bitmap.createBitmap(film.columns, film.rows, Bitmap.Config.ARGB_8888)
        private var picture = -1
        private var shine = 0

        val isWhole get() = film.pictures >= SeaWindow.FRAMES

        /** Picture [i], or the only one. [light] is how much of its sun or moon is there. */
        fun bitmapOf(i: Int, light: Float = 1f): Bitmap {
            val wanted = if (isWhole) i.mod(film.pictures) else 0
            val steps = (light * SHINE_STEPS).roundToInt()
            if (wanted != picture || steps != shine) {
                picture = wanted
                shine = steps
                film.read(wanted, cells, steps / SHINE_STEPS)
                bitmap.setPixels(cells, 0, film.columns, 0, 0, film.columns, film.rows)
            }
            return bitmap
        }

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

    /** What is on the screen, what gives way to it, and what waits for its turn. */
    private var now: Showing? = null
    private var before: Showing? = null
    private var next: Showing? = null

    /** The sea that belongs to the look on the screen, also while it is not painted yet. */
    private var key: Int? = null

    /** 1 once [now] has taken over from what was there before, and how much there is of one that came after its sky. */
    private var share = 1f
    private var rise = 1f
    private var filter: ColorMatrixColorFilter? = null
    private var picture = 0
    private var making: Making? = null

    /** This one cannot be made, and is not tried again before the wallpaper is seen anew. */
    private var failed: Int? = null

    private val to = Rect()
    private val paint = Paint().apply {
        isFilterBitmap = false
        isAntiAlias = false
    }
    private val adding = Paint(paint).apply { blendMode = BlendMode.PLUS }

    /** The color of all the water together, or 0. */
    var tone = 0
        private set

    override val isFlowing: Boolean get() = now?.isWhole == true

    /** It needs a frame of its own time and again. */
    val isMoving: Boolean get() = isFlowing || before?.isWhole == true || isTurning || rise < 1f
    val isTurning: Boolean get() = share < 1f

    override fun stockOf(look: WallpaperLook): SeaStock {
        val there = filmOf(look)
        return when {
            there?.isWhole == true -> SeaStock.FILM
            failed != null && failed == look.key -> SeaStock.NO_MORE
            there != null -> SeaStock.PICTURE
            else -> SeaStock.NONE
        }
    }

    private fun filmOf(look: WallpaperLook): Showing? = listOf(now, next).firstOrNull { it != null && it.film.key == look.key && it.layout == look.layout }

    /** Has the sea of [look] made, if there is not enough of it. Only this one: whatever else was in the making is given up. */
    fun provide(look: WallpaperLook, isSeen: Boolean) {
        if (next?.let { it.film.key != look.key || it.layout != look.layout } == true) dropNext()
        val key = look.key
        val scape = look.scape
        if (key == null || scape == null || isEnough(look)) {
            giveUp()
            return
        }
        if (making?.let { it.key == key && it.isStill == look.isStill } == true) return
        SeaReel.open(fileOf(look.layout, isWhole = true))?.let { kept ->
            if (kept.key == key && kept.columns == look.layout.columns && kept.rows <= look.layout.rows) take(kept, look.layout) else kept.close()
        }
        if (isEnough(look)) giveUp() else if (isSeen) make(key, look.isStill, scape, SeaKey.seedOf(look.content), look.layout)
    }

    private fun isEnough(look: WallpaperLook): Boolean = when (stockOf(look)) {
        SeaStock.FILM, SeaStock.NO_MORE -> true
        SeaStock.PICTURE -> look.isStill
        SeaStock.NONE -> false
    }

    /** The same water that has only got its film goes on at once. Another one waits in [next]. */
    private fun take(film: SeaPictures, layout: WallpaperLayout) {
        val showing = Showing(film, layout)
        val shown = now
        when {
            film.key != key -> {
                dropNext()
                next = showing
            }
            shown != null && shown.isWhole -> film.close()
            else -> {
                if (shown == null) rise = 0f
                shown?.film?.close()
                now = showing
                picture = 0
                tone = showing.tone()
            }
        }
    }

    /** Begins to change to the sea of [look], as far as it is there, or to none. [turn] says how far that has come. */
    fun turnTo(look: WallpaperLook) {
        dropBefore()
        key = look.key
        val last = now
        rise = 1f
        if (last != null && last.film.key == look.key && last.layout == look.layout) {
            dropNext()
            return
        }
        if (last?.layout == look.layout) before = last else last?.film?.close()
        now = next?.takeIf { it.film.key == look.key && it.layout == look.layout }
        if (now == null) dropNext() else next = null
        // Two films go on in step, so the same waves only change their light
        if (before?.isWhole != true) picture = 0
        share = if (before == null && now == null) 1f else 0f
        tone = now?.tone() ?: 0
    }

    /** [share] of the change is over. [light] is that of the sky on its way, as factors for red, green and blue. */
    fun turn(share: Float, light: FloatArray) {
        if (!isTurning) return
        this.share = share.coerceIn(0f, 1f)
        filter = if (this.share == 1f || light.all { abs(it - 1f) < 0.01f }) null
        else ColorMatrixColorFilter(ColorMatrix().apply { setScale(light[0], light[1], light[2], 1f) })
        if (this.share == 1f) dropBefore()
    }

    /** There at once, with nothing to see of its coming. */
    fun settle() {
        share = 1f
        filter = null
        dropBefore()
        rise = 1f
    }

    /** The next moment of the loop, [ms] after the last one. */
    fun step(ms: Long) {
        if (isFlowing || before?.isWhole == true) picture = (picture + 1) % SeaWindow.FRAMES
        if (rise < 1f && now != null) rise = (rise + ms / RISES_IN_MS).coerceAtMost(1f)
    }

    /** [oldLight] and [light] are how much of the sun or moon of the sea before and of this one is in the sky. */
    fun draw(canvas: Canvas, left: Int, oldLight: Float, light: Float) {
        val now = now
        val before = before
        val alpha = share * rise * rise * (3f - 2f * rise)
        if (before == null) {
            if (now != null) draw(canvas, now, left, alpha, if (isTurning) light else 1f, paint)
            return
        }
        // Each cell is so much of the one and so much of the other, also where only one of them has a wave
        val cell = before.layout.cell
        val top = (before.layout.rows - maxOf(before.film.rows, now?.film?.rows ?: 0)) * cell
        val layer = canvas.saveLayer(left.toFloat(), top.toFloat(), (left + before.film.columns * cell).toFloat(), (before.layout.rows * cell).toFloat(), null)
        draw(canvas, before, left, 1f - share, oldLight, paint)
        if (now != null) draw(canvas, now, left, alpha, light, adding)
        canvas.restoreToCount(layer)
    }

    private fun draw(canvas: Canvas, sea: Showing, left: Int, alpha: Float, light: Float, paint: Paint) {
        val cell = sea.layout.cell
        val top = (sea.layout.rows - sea.film.rows) * cell
        to.set(left, top, left + sea.film.columns * cell, sea.layout.rows * cell)
        paint.alpha = (alpha * 255f).roundToInt()
        paint.colorFilter = filter
        canvas.drawBitmap(sea.bitmapOf(picture, light), null, to, paint)
    }

    private fun make(key: Int, isStill: Boolean, scape: SeaScape, seed: Int, layout: WallpaperLayout) {
        giveUp()
        val job = Making(key, isStill)
        making = job
        val part = fileOf(layout, isWhole = false)
        val whole = fileOf(layout, isWhole = true)
        workshop.execute {
            if (!job.isWanted) return@execute
            try {
                make(job, part, whole, scape, seed, layout)
            } catch (e: Exception) {
                // No room on the disk, or the cache was emptied meanwhile. The sky cannot wait for it for ever
                Log.w(TAG, "No film of the sea", e)
                if (job.isWanted) tellOfFailure(job, scape, seed, layout)
            }
        }
    }

    private fun make(job: Making, part: File, whole: File, scape: SeaScape, seed: Int, layout: WallpaperLayout) {
        // Another engine may have made it since it was asked for
        val isMade = SeaReel.open(whole)?.use { it.key == job.key } == true
        if (!isMade) {
            val began = System.nanoTime()
            val isDone = SeaReel.Maker.open(part, job.key, scape.columns, scape.rows - scape.top).use { film ->
                val from = film.pictures
                if (from > 0) tell(job, part, layout)
                val loop = scape.open(seed, from)
                while (film.pictures < (if (job.isStill) 1 else SeaWindow.FRAMES) && job.isWanted) {
                    val water = loop.next(painters = 1)
                    film.add(water, scape.top, loop.glints)
                    if (film.pictures == 1) tell(job, part, layout)
                }
                Log.i(TAG, "sea ${scape.columns}x${scape.rows - scape.top}, pictures $from to ${film.pictures} in ${(System.nanoTime() - began) / 1_000_000} ms")
                film.pictures >= SeaWindow.FRAMES
            }
            if (!isDone) return
            if (!part.renameTo(whole)) throw IOException("The film was not to be moved")
            tidy(whole)
        }
        tell(job, whole, layout)
    }

    /** Hands over what is in [file], if it is still wanted. */
    private fun tell(job: Making, file: File, layout: WallpaperLayout) {
        val film = SeaReel.open(file)
        if (film?.key != job.key) {
            film?.close()
            throw IOException("The film is gone")
        }
        hand(job, film, layout)
    }

    private fun hand(job: Making, film: SeaPictures?, layout: WallpaperLayout, isLast: Boolean = false) = onThread {
        if (making !== job) {
            film?.close()
            return@onThread
        }
        if (isLast) failed = job.key
        if (film != null) take(film, layout)
        onNews()
    }

    /** One picture of the right sea does without a disk, and if not even that is to be had, the sky comes alone. */
    private fun tellOfFailure(job: Making, scape: SeaScape, seed: Int, layout: WallpaperLayout) {
        val picture = try {
            val loop = scape.open(seed, from = 0)
            val water = loop.next(painters = 1)
            SeaPicture(job.key, scape.columns, water.copyOfRange(scape.top * scape.columns, water.size), loop.glints)
        } catch (e: Exception) {
            Log.w(TAG, "No picture of the sea", e)
            null
        }
        hand(job, picture, layout, isLast = true)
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

    private fun giveUp() {
        making?.isWanted = false
        making = null
    }

    /** Nobody looks: whatever is being made stops after the picture it is at, and what failed may be tried again. */
    fun stop() {
        giveUp()
        failed = null
        settle()
    }

    private fun dropBefore() {
        before?.film?.close()
        before = null
    }

    private fun dropNext() {
        next?.film?.close()
        next = null
    }

    fun close() {
        stop()
        dropNext()
        now?.film?.close()
        now = null
        key = null
        tone = 0
    }

    companion object {
        private const val TAG = "SleetWallpaper"
        private const val NAME = "sea-"

        /** Both sides of a phone that folds, upright and turned. */
        private const val MOST_FILMS = 4
        private const val MOST_BYTES = 48L * 1024 * 1024

        /** A sea that comes after its sky, as at the very first start. */
        private const val RISES_IN_MS = 900f

        /** The light of glints goes in steps, like all light here. */
        private const val SHINE_STEPS = 12f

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
