package com.sleetweather.core.shaders

/**
 * Every place where the rain and snow around the viewer are not to scale, and why. The physics is in
 * [FallPhysics] and stays as it was measured; what a window of six inches or a screen that must stay
 * readable needs instead is one of these numbers.
 */
internal object FallScales {
    /**
     * How much of the world the window shows from top to bottom, degrees. Held at arm's length a
     * phone covers 28: through that, rain has no depth to speak of. As wide as a phone's camera sees
     * it does, and a turn still carries it past the window as fast as the hand turns.
     */
    const val VIEW_DEG = 60f

    /** Meters to a dp: 160 to an inch. The glass has its true size, so the rain on it does too. */
    const val M_PER_DP = 0.0254f / 160f

    /** Drops smaller than this, mm, are not put on the glass: too small to be seen as one. */
    const val LEAST_DROP_MM = 0.5f

    /** A drop of 1 mm lies on glass as wide as this, dp of radius: its true width there. */
    const val DROP_DP_PER_MM = 5.4f

    /**
     * No single drop is wider than this. The largest drops of a cloudburst would cover a word each,
     * and the drops on the glass are tuned up to here.
     */
    const val WIDEST_DROP_DP = 14f

    /**
     * Drops a second that the glass takes at the very most, spread over it. A cloudburst brings 50
     * and with a storm behind it 150, which nobody could see through. Few drops all land; the more
     * there are, the more of them are left out, and the limit is never quite reached.
     */
    const val MOST_DROPS_PER_S = 30f

    /**
     * So many drops lie on the glass at most in a cloudburst from overhead, beads not counted, where
     * the picture's own rain stops at 60: half of them are under the cards, and what is around one is
     * allowed to be too much.
     */
    const val FULL_AT_CLOUDBURST = 110f

    /** And of the drops left out, those a second that are still seen for a moment as they hit. */
    const val MOST_GRAZES_PER_S = 16f

    /** As [MOST_DROPS_PER_S], for flakes: their slow melting would cover the screen. */
    const val MOST_FLAKES_PER_S = 5f

    /** Flakes a second that are seen to bounce off again: dry snow in a storm brings a hundred. */
    const val MOST_BOUNCES_PER_S = 5f

    /** Flakes smaller than this, mm, are not put on the glass. */
    const val LEAST_FLAKE_MM = 2f

    /** How fast the swirl behind a body goes round, as a share of the wind. */
    const val SWIRL = 0.12f

    /** Flakes in the air are drawn this much wider than they are, or most of them were below one pixel. */
    const val FLAKE_LOOKS_WIDER = 2.2f

    /**
     * Time that a streak of rain is seen for, s, from a short to a long one. A camera or an eye
     * smears a drop for about this long.
     */
    const val STREAK_SHORT_S = 0.014f
    const val STREAK_LONG_S = 0.026f

    /** The wind of a storm is taken up to here, m/s, a full gale: beyond, streaks lie flat anyway. */
    const val MOST_WIND = 28f

    /** How far gusts go above the mean wind where the forecast has no figure for them. */
    const val GUSTS_ABOVE = 0.3f

    /** Droplets a second that fog leaves on the glass, and how much faster than that it can get in moving air. */
    const val FOG_DROPS_PER_S = 2.4f
    const val FOG_MOST_TIMES = 2f
}
