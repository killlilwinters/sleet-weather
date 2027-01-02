package com.sleetweather.core.shaders.wardrobe

import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Does the parts of a job at the same time: the thread that asks and [helpers] others take one part after
 * the other until none is left. So a helper that gets no core at the moment holds nobody up, the others do
 * its share. They sleep between two jobs and end with [close]. Nothing is allocated for a job.
 */
internal class Crew(private val helpers: Int) {
    private val starts = Semaphore(0)
    private val finished = Semaphore(0)

    /** Which job it is, how many parts it has and which is the next one, in one number: so nobody takes a part of a job that is over. */
    private val state = AtomicLong(0L)
    private val done = AtomicInteger(0)

    @Volatile
    private var job: ((Int) -> Unit)? = null

    @Volatile
    private var failed: Throwable? = null

    @Volatile
    private var isClosed = false

    init {
        for (i in 0 until helpers) Thread({
            while (true) {
                starts.acquireUninterruptibly()
                if (isClosed) break
                help()
            }
        }, "clothes-$i").apply {
            isDaemon = true
            // Whoever asks waits for them, so they are as urgent as that thread: [android.os.Process.THREAD_PRIORITY_DISPLAY]
            priority = 7
        }.start()
    }

    /** [parts] of them, each asked for by its number. */
    fun run(parts: Int, job: (Int) -> Unit) {
        if (parts <= 0) return
        this.job = job
        done.set(0)
        val turn = (state.get() ushr TURN_SHIFT) + 1L
        state.set((turn shl TURN_SHIFT) or (parts.toLong() shl PARTS_SHIFT))
        // Whoever has slept through the last job is awake soon enough for this one
        starts.drainPermits()
        starts.release(minOf(helpers, parts - 1))
        help()
        finished.acquireUninterruptibly()
        failed?.let { failed = null; throw it }
    }

    private fun help() {
        while (true) {
            val now = state.get()
            val parts = (now ushr PARTS_SHIFT and MOST).toInt()
            val part = (now and MOST).toInt()
            if (part >= parts) return
            val job = job
            if (!state.compareAndSet(now, now + 1L)) continue
            try {
                job!!(part)
            } catch (e: Throwable) {
                failed = e
            }
            if (done.incrementAndGet() == parts) finished.release()
        }
    }

    fun close() {
        isClosed = true
        starts.release(helpers)
    }

    private companion object {
        const val TURN_SHIFT = 32
        const val PARTS_SHIFT = 16
        const val MOST = 0xFFFFL
    }
}

/** The same without anybody who helps. */
internal fun Crew?.each(parts: Int, job: (Int) -> Unit) {
    if (this == null) for (i in 0 until parts) job(i) else run(parts, job)
}
