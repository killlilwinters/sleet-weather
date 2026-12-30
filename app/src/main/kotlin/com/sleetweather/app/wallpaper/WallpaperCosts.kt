package com.sleetweather.app.wallpaper

import android.os.Debug
import android.os.SystemClock
import android.util.Log
import com.sleetweather.app.BuildConfig

/** Counts what a wallpaper costs while it is seen, and writes it to the log of builds with the Display Lab. */
internal class WallpaperCosts {
    private var sinceMs = 0L
    private var cpuNs = 0L
    private var frames = 0
    private var skies = 0
    private var spentNs = 0L
    private var longestNs = 0L

    fun countSky() {
        if (sinceMs == 0L) begin()
        skies++
    }

    fun countFrame(ns: Long) {
        if (!BuildConfig.HAS_DISPLAY_LAB) return
        if (sinceMs == 0L) begin()
        frames++
        spentNs += ns
        longestNs = maxOf(longestNs, ns)
        if (SystemClock.elapsedRealtime() - sinceMs >= EVERY_MS) tell()
    }

    private fun begin() {
        sinceMs = SystemClock.elapsedRealtime()
        cpuNs = Debug.threadCpuTimeNanos()
        frames = 0
        skies = 0
        spentNs = 0L
        longestNs = 0L
    }

    fun tell() {
        if (sinceMs == 0L || frames == 0) return
        val seconds = (SystemClock.elapsedRealtime() - sinceMs) / 1000f
        Log.i(
            "SleetWallpaper",
            "%.1f s: %.1f frames and %.1f skies a second, %.1f ms each, %.1f at most, thread busy %.1f%%".format(
                java.util.Locale.ROOT, seconds, frames / seconds, skies / seconds, spentNs / 1e6 / frames, longestNs / 1e6,
                (Debug.threadCpuTimeNanos() - cpuNs) / 1e7 / seconds
            )
        )
        sinceMs = 0L
    }

    private companion object {
        const val EVERY_MS = 10_000L
    }
}
