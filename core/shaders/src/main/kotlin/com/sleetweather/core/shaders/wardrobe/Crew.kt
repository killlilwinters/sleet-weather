package com.sleetweather.core.shaders.wardrobe

import java.util.concurrent.Semaphore

/**
 * Does one job in [parts] parts at the same time, one of them on the thread that asks. Its helpers sleep
 * between two jobs and end with [close]. Nothing is allocated for a job.
 */
internal class Crew(val parts: Int) {
    private val starts = Array(parts - 1) { Semaphore(0) }
    private val done = Semaphore(0)

    @Volatile
    private var job: ((Int) -> Unit)? = null

    @Volatile
    private var failed: Throwable? = null

    init {
        for (i in 0 until parts - 1) Thread({
            while (true) {
                starts[i].acquireUninterruptibly()
                val now = job ?: break
                try {
                    now(i + 1)
                } catch (e: Throwable) {
                    failed = e
                }
                done.release()
            }
        }, "sleet-clothes-$i").apply { isDaemon = true }.start()
    }

    fun run(job: (Int) -> Unit) {
        this.job = job
        for (s in starts) s.release()
        job(0)
        done.acquireUninterruptibly(parts - 1)
        failed?.let { failed = null; throw it }
    }

    fun close() {
        job = null
        for (s in starts) s.release()
    }
}
