package com.sparkweather.core.shaders

import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger

/**
 * Paints a picture on a few threads at once, some rows at a time. There is one picture at a time. The
 * thread that moves the water begins it and goes on with that, and lends a hand while it has to wait.
 *
 * Nothing is allocated for a picture.
 */
internal class WaterBrushes(val helpers: Int, start: (name: String, work: () -> Unit) -> Unit) {
    interface Picture {
        /** Paints one of its bands. No other thread has the same [hand] meanwhile. */
        fun paint(band: Int, hand: Int)

        /** All of it is painted. On whichever thread did the last of it. */
        fun finish()
    }

    /** How many bands nobody has begun. Counted down, so whoever comes late to a picture finds nothing to do. */
    private val open = AtomicInteger(0)
    private val unfinished = AtomicInteger(0)
    private var picture: Picture? = null
    private val wake = Semaphore(0)
    private val done = Semaphore(0)
    private var isBegun = false

    init {
        for (hand in 1..helpers) start("water $hand") {
            while (true) {
                wake.acquireUninterruptibly()
                while (paintSome(hand)) Unit
            }
        }
    }

    /** Only the thread that moves the water calls this and [finish]. */
    fun begin(picture: Picture, bands: Int) {
        finish()
        if (bands <= 0) return
        this.picture = picture
        unfinished.set(bands)
        isBegun = true
        // From here on the others may begin
        open.set(bands)
        if (helpers > 0) wake.release(minOf(helpers, bands))
    }

    /** Paints one band, if there is still one. */
    fun lendHand(): Boolean = paintSome(0)

    /** Returns once the last picture is painted. */
    fun finish() {
        if (!isBegun) return
        while (paintSome(0)) Unit
        done.acquireUninterruptibly()
        isBegun = false
        picture = null
    }

    private fun paintSome(hand: Int): Boolean {
        val band = open.decrementAndGet()
        if (band < 0) return false
        val picture = checkNotNull(picture)
        picture.paint(band, hand)
        if (unfinished.decrementAndGet() == 0) {
            picture.finish()
            done.release()
        }
        return true
    }
}
