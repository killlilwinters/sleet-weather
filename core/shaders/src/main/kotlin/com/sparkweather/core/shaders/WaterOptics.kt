package com.sparkweather.core.shaders

/**
 * How the water in the wave card is seen and lit: the numbers that [WaterField], [WATER_AGSL] and
 * [WaterPainter] go by, all three of them, so that they show the same sea.
 */
internal object WaterOptics {
    /**
     * What lies behind the card is seen through water that is thin or near the light. Of it so much is left
     * at the most, and after every so many dp of water a third of that.
     */
    const val CLEAREST = 0.8f
    const val CLEAR_DP = 8f

    /** Water is a lens at its edge: there one sees what is so far further in, dp, and less within so many dp from it. */
    const val EDGE_BENDS_DP = 22f
    const val EDGE_DP = 8f

    /** How far the small waves bend it, dp for a slope of 1. */
    const val WAVES_BEND_DP = 44f

    /** Water that has been thrown up is clear as long as it is a sheet no thicker than this, dp. */
    const val SHEET_DP = 8f

    /** A flying drop shows what is behind it upside down and so many times smaller. */
    const val DROP_BENDS = 9f

    /** What water leaves of red, green and blue where most of the light is swallowed. */
    const val LEAVES_RED = 0.8f
    const val LEAVES_GREEN = 0.96f
    const val LEAVES_BLUE = 0.9f

    /** The steps in which it shows through. */
    const val CLEAR_STEPS = 4f

    /** Looks into the depth of the tank, its thickness and the distance of the eye, dp. */
    const val LOOKS = 8
    const val THICK = 80f
    const val EYE_AWAY = 300f

    /** Water can be as thin as this, dp. */
    const val THIN_DP = 2.2f

    /** Water that lies on the sand is looked for so far over it, dp. */
    const val FILM_DP = 1.75f

    /** The waves come a little askew: at the back they are this much ahead, dp. */
    const val SKEW = 14f

    /** The small waves: how high, dp, and how many of their sheets there are to a dp. */
    const val LONG_DP = 1.9f
    const val LONG_X = 0.0040f
    const val LONG_Z = 0.0085f
    const val SHORT_DP = 0.9f
    const val SHORT_X = 0.0091f
    const val SHORT_Z = 0.0170f
    const val RIPPLES_DP = LONG_DP + SHORT_DP

    /** How far slopes may be off the one that mirrors the sun and still do, squared. */
    const val GLITTERS = 0.012f

    /** The share of the sky's light that is left after the front glass, twice. */
    const val MIRRORS = 0.86f
    const val FLECK_DP = 1.0f

    /** Bubbles that last so many seconds are large enough to be seen one by one. */
    const val LARGE_FROM = 3.2f

    /** How deep foam hangs into the water, and how wide its holes are. */
    const val FOAM_DEEP_DP = 5f
    const val HOLE_DP = 13f

    /** The lobes of a patch: how many sheets of them to a dp, how far they reach out of it and how uneven it is. */
    const val PATCH_X = 0.0052f
    const val PATCH_Z = 0.0061f
    const val RAGGED_DP = 16f
    const val PATCHY = 1.25f

    /** From this much green on a color is too bright behind white words, and how soft the edge of theirs is. */
    const val BRIGHT = 176
    const val QUIET_EDGE_DP = 18f

    /** Of what is thrown up so much is lost at the most to the gaps, and over how much of its way, dp. */
    const val TORN_DP = 15f
    const val TORN_OVER_DP = 34f

    /** A breaking crest stands so far above the sea around it and is whole, dp, and a jet is narrower than so many columns to each side. */
    const val KEEPS_DP = 9f

    /** Under this much water sand looks wet all over, and so far beside it still somewhat, dp. */
    const val WET_DP = 16f
    const val WETS_DP = 9f
    const val GRAIN_ROWS = 64
    const val GRAIN_COLUMNS = 256

    /** So many points of the surface's grid between water and sand are no air. */
    const val GAP_POINTS = 4

    /** How high the eye is, from the top of the tank. */
    const val EYE_AT = 0.08f
    const val DIFFUSE_DP = 46f
    const val BEAM_DP = 60f
    const val MOST_WATER_DP = 256f
    const val FADES = 256

    /** Every so many dp further down the rays are spread by one more point to each side. */
    const val SOFTER_DP = 43f
    const val JET_COLUMNS = 9

    /** Sand lies on the bottom everywhere, and waves have left marks in it so far apart. */
    const val LEAST_SAND_DP = 4f
    const val MARKS_DP = 19f
}
