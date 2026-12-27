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

    /*
     * The light of a sun or moon that stands behind the card, on its way through all of the tank: what a dp
     * of water takes of its red, green and blue, first between the back and the front, then of what is over it.
     * Clear water at a sandy coast takes 0.36, 0.055 and 0.045 of them on a meter and throws another 0.2 out
     * of their way. The tank is then some 3 m thick and 10 m deep, both to be seen in 80 and 150 dp, and of
     * the red it takes half as much here, or the sea would be green in front of every light. The sea under a
     * low sun is red and violet in this app, and what it takes from that sun goes with it.
     */
    val TAKES = floatArrayOf(0.0120f, 0.0062f, 0.0058f)
    val DEEP_TAKES = floatArrayOf(0.0085f, 0.0024f, 0.0014f)
    val LOW_SUN_TAKES = floatArrayOf(0.0060f, 0.0095f, 0.0120f)
    val LOW_SUN_DEEP_TAKES = floatArrayOf(0.0024f, 0.0045f, 0.0060f)

    /** Just under the surface a look passes only through a crest, and from about twice this depth on, dp, through all of the tank. */
    const val DEEPENS_DP = 34f

    /** Water throws light forward mostly: the edge of the disc is this soft, and more for every dp of water. */
    const val SOFT_DP = 2f
    const val SOFTENS = 0.30f

    /** How far the small waves bend it for a slope of 1 and each dp of water, by the long ones and the short ones. */
    const val LONG_BENDS = 1.5f
    const val SHORT_BENDS = 0.9f

    /** How much darker it is where they spread it. */
    const val GATHERS = 1.1f

    /** What is thrown out of its way glows around the disc: how much of it near and far, and how far that is, dp. */
    const val HALO_NEAR = 0.26f
    const val HALO_FAR = 0.075f
    const val HALO_DP = 58f
    const val SCATTERS_DP = 26f
    const val GLOW_STEPS = 9f

    /** Of the light in the water so much is seen on the sand in it, at the top of the sand before it, and in the waves on it. */
    /** What water throws out of the way of a light is missing in it: this much where there is a lot of water. */
    const val THROWS_OUT = 0.50f
    const val SAND_SHINES = 0.55f
    const val GROUND_SHINES = 0.4f
    const val GROUND_SHINES_DP = 14f
    const val WAVES_SHINE = 0.9f

    /** The waves break the disc itself into pieces, and of those little comes this way. */
    const val WAVES_STRAIGHT = 0.35f

    /** Dp of water that the light goes through in a wave seen from above. */
    const val CREST_DP = 26f

    /** Looks into the depth of the tank, its thickness and the distance of the eye, dp. */
    const val LOOKS = 8
    const val THICK = 80f
    const val EYE_AWAY = 300f

    /** Water can be as thin as this, dp. */
    const val THIN_DP = 2.2f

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

    /**
     * With HDR the image of the sun or moon on a wave is brighter than white. It is a small and broken one, so
     * of what the disc is over white it has only this much, and a moon's less than that: see [LightBehind].
     */
    const val GLINT_MIRRORS = 0.60f

    /** One that is not quite in line has so much of that. */
    const val SOFT_GLINT = 0.35f

    /** Light from behind the card gets no brighter than this behind words. */
    const val QUIET_MOST = 0.64f

    /** Lightning is seen in the water by its light alone, and that is blue as in the clouds. */
    const val FLASH_RED = 0.62f
    const val FLASH_GREEN = 0.76f
    const val FLASH_BLUE = 1f

    /** Of what is thrown up so much is lost at the most to the gaps, and over how much of its way, dp. */
    const val TORN_DP = 15f
    const val TORN_OVER_DP = 34f

    /** A breaking crest stands so far above the sea around it and is whole, dp, and a jet is narrower than so many columns to each side. */
    const val KEEPS_DP = 9f

    /** Under this much water sand looks wet all over, and so far beside it still somewhat, dp. */
    const val WET_DP = 16f
    const val WETS_DP = 9f
    const val GRAIN_ROWS = 64

    /**
     * The sand of a clean beach is the ground of coral and shells: pale, a little golden. It has no other color
     * under water, but the light has. What a dp of water over it takes of the red, green and blue is as in the
     * sea itself, see [TAKES], so where it is shallow the sand is turquoise and further down as blue as the water.
     */
    val SAND = floatArrayOf(0.97f, 0.90f, 0.79f)
    val SAND_TAKES = floatArrayOf(0.0300f, 0.0036f, 0.0014f)

    /** Under a closed sky the light has no color of its own to begin with, and neither has the sea. */
    val GRAY_SAND_TAKES = floatArrayOf(0.0170f, 0.0080f, 0.0062f)
    val LOW_SUN_SAND_TAKES = floatArrayOf(0.0060f, 0.0110f, 0.0095f)

    /** The water throws in light of its own, so much of it for every dp. */
    const val SAND_VEILS = 0.0190f

    /** That light is turquoise at first and goes into the blue of the sea within so many dp. */
    const val VEIL_DEEPENS_DP = 62f

    /** Down in the bank it is as if water were added: nothing at its top, and with every dp a larger share of a dp. */
    const val SAND_DEEPENS = 0.78f
    const val SAND_DEEPENS_DP = 34f

    /** Behind the edge of the water one looks at the sand through this much of the way there as if it were depth. */
    const val SAND_BEHIND = 1.1f
    const val MOST_OVER_SAND_DP = 200f
    const val SAND_STEPS = 14f

    /** A net of light that waves gather on the sand in clear water: how large, in sheets of ripples to a dp, and how bright. */
    const val NET_X = 0.0125f
    const val NET_Z = 0.0210f
    const val NET_LIGHT = 1.15f

    /** Here and there lies a paler grain or a bit of shell. */
    const val SHELLS_ACROSS = 29f / 256f
    const val SHELLS_DOWN = 0.0871f
    const val MORE_SHELLS_ACROSS = 21f / 256f
    const val MORE_SHELLS_DOWN = 0.0617f
    const val SHELLS_FROM = 0.93f

    /** It throws back more of the light than the sand around it, as if there were only so much of the water over it. */
    const val SHELL_WET = 0.55f
    const val GRAIN_LIGHT = 0.15f

    /** So much of its light pale sand sends back up into the water, which is why shallow water is turquoise. */
    const val SAND_SENDS = 0.46f
    const val SAND_REACHES = 1.3f
    const val MOST_FROM_SAND = 0.88f
    const val GRAIN_COLUMNS = 256

    /*
     * Where waves run up the beach the water is a sheet. It is as thick as the parcels that lie there, found
     * out over so many points to either side, and what flies higher than so many dp over the sand is none of it.
     */
    const val SHEET_POINTS = 4
    const val LIES_DP = 16f

    /** The sand is drawn a little over the bed of the tank. A sheet lies on top of it, and from this height on, dp, water is as high as it is. */
    const val LAID_DP = 12f

    /** Behind a sheet of 1 dp water is no thicker than the first and the second together, and thicker the more it is. */
    const val HOLDS = 4f
    const val HOLDS_MORE = 2f

    /** From the first on what lies on the sand begins to be a sea of its own, and from the second on it is one, dp. */
    const val SEA_FROM_DP = 12f
    const val SEA_TO_DP = 16f

    /** And water that stands so high over the sand is less and less of a sheet, dp. */
    const val STANDS_FROM_DP = 30f
    const val STANDS_TO_DP = 44f

    /** Beyond a wall the beach goes on for as far as one can see there, dp, and rises by this much with every dp. */
    const val APRON_DP = 36f
    const val APRON_RISES = 0.25f

    /**
     * Further back a wave is ahead here and behind there. The tongues and bays of its edge: how far they reach, dp,
     * and how many sheets of ripples there are to a dp along the beach and up it. They change as they go and with the time.
     */
    const val TONGUES_DP = 26f
    const val TONGUES_X = 0.0011f
    const val TONGUES_Z = 0.0050f

    /** A sheet this thick is clear, and from the second on it is as any water, dp. A look goes through it askew. */
    const val THIN_FROM_DP = 0.8f
    const val THIN_TO_DP = 11f
    const val THROUGH_SHEET = 3.4f
    const val COVER_STEPS = 6f

    /** What stands higher over the beach than the first is less of a sheet, and over the second none, dp. */
    const val THROWN_FROM_DP = 12f
    const val THROWN_TO_DP = 17f

    /** Foam on a sheet with next to no water has this share of itself left, so it tears into a lace. */
    const val LACE = 0.3f

    /** Sand is wet all over under this much water, dp, and dries within so many seconds. */
    const val DAMPS_DP = 0.5f
    const val DRIES_S = 2.6f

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
