package com.sleetweather.core.shaders

/**
 * How often a wallpaper is drawn. It is on the screen all day, so each sky is drawn only as often as
 * something in it really changes. All in milliseconds from one picture to the next.
 */
object WallpaperPace {
    /** Drops cross the screen in half a second: with fewer pictures a streak is seen in single places only. */
    const val RAIN_MS = 33L

    /** Flakes sink slowly. */
    const val SNOW_MS = 50L

    /** As the app's own sky, while a bolt is lit, a star falls or the weather changes: all of that is over in a second or two. */
    const val EVENT_MS = SKY_TICK_MS

    /** Between two strikes. After a longer pause a strike that has been made ready is given up. */
    const val STORM_MS = 100L

    /** As the film of the widget. */
    const val SEA_MS = 100L

    /** A star stands out for a moment. */
    const val FLARE_MS = 100L

    private const val FASTEST_DRIFT_MS = 100L
    private const val SLOWEST_DRIFT_MS = 250L

    /** The shader's clouds: how far they go in a second, and how far a cell is in a sky of one row. */
    private const val CLOUDS_CALM = 0.025f
    private const val CLOUDS_BY_WIND = 0.048f
    private const val CLOUDS_PER_WIDTH = 2.35f
    private const val CLOUDS_STRETCHED = 0.86f

    /** Up to here there are only faint wisps, of which nobody sees a single cell move. No sky is quite without them. */
    private const val CLEAR_COVER = 0.25f

    /** Until clouds have gone on by a cell in a sky of [rows], or by two in a clear one: before that, next to nothing is another picture. */
    fun driftMs(rows: Int, wind: Float, cover: Float = 1f): Long {
        val cell = CLOUDS_PER_WIDTH * CLOUDS_STRETCHED / rows.coerceAtLeast(1)
        val perSecond = CLOUDS_CALM + CLOUDS_BY_WIND * wind.coerceAtLeast(0f)
        val once = (1000f * cell / perSecond).toLong().coerceIn(FASTEST_DRIFT_MS, SLOWEST_DRIFT_MS)
        return if (cover <= CLEAR_COVER) (once * 2).coerceAtMost(SLOWEST_DRIFT_MS) else once
    }

    /**
     * When something is due that comes about [every], but only together with a beat of [beat]s whose next one is at
     * [nextBeat]. Two clocks beside each other would drift apart, and each would have pictures of its own.
     */
    fun onBeat(nextBeat: Long, beat: Long, every: Long): Long =
        nextBeat + ((every + beat / 2) / beat - 1).coerceAtLeast(0L) * beat

    /**
     * Of how many pictures with rain or snow the sky behind them is painted in one. What falls near by is drawn
     * over it and moves farther from one picture to the next than the clouds and the far rain.
     */
    const val FALLS_PER_SKY = 2
}
