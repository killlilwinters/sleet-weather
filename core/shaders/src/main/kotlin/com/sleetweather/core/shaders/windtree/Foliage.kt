package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.Dye
import kotlin.math.abs
import kotlin.math.min

/** What the leaves and the wood of a [LivingTree] are colored with: the same kind of tones as the clothes' cloth. */
internal object TreeDyes {
    val LEAF = Dye(0x0E1B1C, 0x2F522D, 0x86A34A, sheen = 0.03f, wrap = 0.30f)
    val LEAF_COOL = Dye(0x0E1C20, 0x2B4F36, 0x779A56, sheen = 0.03f, wrap = 0.30f)
    val LEAF_WARM = Dye(0x121E1B, 0x3B5A2B, 0x9CAF4E, sheen = 0.03f, wrap = 0.30f)

    /** A leaf that hangs between the viewer and the sun: the light comes through it, and has lost its blue. */
    val LEAF_LIT = Dye(0x16240F, 0x4F7A22, 0xBCCB4C, wrap = 0.30f)

    /** The underside of a leaf is dull and pale. */
    val PALE = Dye(0x1C2E2B, 0x5F8060, 0xB3C796, sheen = 0.06f, wrap = 0.40f)
    val FRESH = Dye(0x1D2F1A, 0x6A9138, 0xCFE272, sheen = 0.03f, wrap = 0.40f)
    val FRESH_PALE = Dye(0x33472C, 0x9DB876, 0xE2EDB6, sheen = 0.06f, wrap = 0.45f)

    /** The first weeks of autumn: green that has gone out of the leaf and not yet all of it. */
    val TINGED = Dye(0x25291A, 0x7C8A34, 0xCFCB5C, sheen = 0.03f, wrap = 0.35f)
    val TINGED_WARM = Dye(0x2E2816, 0x96882F, 0xE0C552, sheen = 0.03f, wrap = 0.35f)
    val GOLD = Dye(0x3A2412, 0xB37B24, 0xF2CB55, sheen = 0.03f, wrap = 0.35f)
    val COPPER = Dye(0x32170F, 0x9A4A20, 0xE39245, sheen = 0.03f, wrap = 0.35f)
    val RUST = Dye(0x2B1414, 0x7C3322, 0xC76C3E, sheen = 0.03f, wrap = 0.35f)
    val BROWN = Dye(0x241812, 0x5E3F28, 0x9A7148, wrap = 0.30f)
    val STRAW = Dye(0x3F3122, 0xB4965A, 0xEEDDA2, sheen = 0.05f, wrap = 0.40f)
    val TWIG = Dye(0x1A1715, 0x4A4038, 0x8E8070, wrap = 0.15f)
    val BARK = Dye(0x1A1816, 0x5C5246, 0xB0A48F, wrap = 0.15f)
    val SNOW = Dye(0x4C5A70, 0xB9C6D6, 0xF6FAFF, sheen = 0.05f, wrap = 0.45f)
    val GRASS = Dye(0x18301F, 0x4C7C38, 0xAECB62, wrap = 0.35f)
    val GRASS_PALE = Dye(0x22362A, 0x6D9152, 0xC9DB92, wrap = 0.40f)
    val HAY = Dye(0x2E2A1D, 0x8C7D4B, 0xD3C486, wrap = 0.35f)
}

/**
 * The leaves on one day of the year. A season is a slope: each leaf comes out, turns and falls on a day of its
 * own, always in the same order, so from one day to the next a few of them change and all others stay.
 */
class Foliage internal constructor(
    /** The share of all leaves that hang on the tree. */
    val leaves: Float,
    /** The share that never turns and never falls: all of it where winters are warm. */
    internal val stays: Float = 0f,
    /** Those of the others that have left their green, 0 to 1 + [TINGE]: each is tinged first and then has its color. */
    internal val turned: Float = 0f,
    /** Those that still have the green of spring. */
    internal val fresh: Float = 0f,
    /** How long a leaf of this spring is of what it will be. */
    internal val size: Float = 1f,
    /** How much of the grass is hay. */
    internal val dry: Float = 0f,
    /** Fallen leaves on the grass, and how many of those are brown by now. */
    internal val lying: Float = 0f,
    internal val browned: Float = 0f
) {
    /** How many of the leaves on the tree have turned. */
    private val dead: Float get() = if (leaves <= 0f) 0f else min(turned, 1f) * (leaves - stays) / leaves

    /** How easily a gust tears a leaf off: an autumn one more than a green one, and where few are left, few can go. */
    internal val loose: Float get() = mix(0.35f, 1f, dead) * (leaves / 0.6f).coerceIn(0f, 1f)

    /** The air's speed from which on leaves are torn off, m/s. Green ones hold on until twigs break (Beaufort 8), dead ones hardly. */
    internal val holds: Float get() = mix(11f, 5f, dead)

    /** What counts of the leaves for the wind and for their weight. */
    internal val load: Float get() = stays + (leaves - stays) * size * size

    /** How long a leaf is. */
    internal fun long(isStaying: Boolean): Float = if (isStaying) 1f else size

    /** Where [ART] has the upper side of a leaf. [kind] is its lot among the colors, [turns] and [greens] say when it turns, in autumn and after spring. */
    internal fun top(kind: Float, turns: Float, greens: Float, isStaying: Boolean, tone: Int): Float = (topAt(kind, turns, greens, isStaying, tone) + 0.5f) * TEXEL

    /** The same as its place among [COLORS] and [LIGHTER]. */
    internal fun topAt(kind: Float, turns: Float, greens: Float, isStaying: Boolean, tone: Int): Int {
        val from: Int
        val many: Int
        if (!isStaying && turns < turned) {
            val isTinged = turned - turns < TINGE
            from = if (isTinged) TINGED else AUTUMNAL
            many = if (isTinged) 2 else 5
        } else if (!isStaying && greens < fresh) {
            from = FRESH
            many = 3
        } else {
            from = 0
            many = FRESH
        }
        return (from + (kind * many).toInt().coerceAtMost(many - 1)) * TONES + tone
    }

    /** True for a leaf in the green of summer. */
    internal fun isGreen(turns: Float, greens: Float, isStaying: Boolean) = isStaying || (turns >= turned && greens >= fresh)

    /** And where its underside is. */
    internal fun under(turns: Float, greens: Float, isStaying: Boolean, tone: Int): Float = (underAt(turns, greens, isStaying, tone) + 0.5f) * TEXEL

    internal fun underAt(turns: Float, greens: Float, isStaying: Boolean, tone: Int): Int {
        val at = if (!isStaying && turns < turned - TINGE) STRAW_AT else if (!isStaying && greens < fresh) FRESH_PALE_AT else PALE_AT
        return at * TONES + tone
    }

    companion object {
        internal const val TONES = 7
        internal const val TEXEL = 0.003f

        /** How much of the turning is over between a leaf's first tint and its full color. */
        internal const val TINGE = 0.16f

        private val DYES = listOf(
            TreeDyes.LEAF, TreeDyes.LEAF, TreeDyes.LEAF_COOL, TreeDyes.LEAF_WARM,
            TreeDyes.FRESH, TreeDyes.FRESH, TreeDyes.LEAF_WARM,
            TreeDyes.TINGED, TreeDyes.TINGED_WARM,
            TreeDyes.GOLD, TreeDyes.COPPER, TreeDyes.COPPER, TreeDyes.RUST, TreeDyes.GOLD,
            TreeDyes.PALE, TreeDyes.FRESH_PALE, TreeDyes.STRAW, TreeDyes.BROWN, TreeDyes.LEAF_LIT
        )
        private const val FRESH = 4
        private const val TINGED = 7
        private const val AUTUMNAL = 9
        private const val PALE_AT = 14
        private const val FRESH_PALE_AT = 15
        private const val STRAW_AT = 16
        private const val BROWN_AT = 17

        /** Green leaves that the sun shines through. */
        internal const val LIT_AT = 18

        /** Every color a leaf can have, each in a few tones, darker and lighter, side by side. */
        internal val ART = Art(0f, 0f, TEXEL * DYES.size * TONES, TEXEL, TEXEL) { x, _ ->
            val n = (x / TEXEL).toInt().coerceIn(0, DYES.size * TONES - 1)
            dye = DYES[n / TONES]
            tone = (n % TONES - (TONES - 1) / 2f) * 0.055f
        }

        /** The same as two lists. */
        internal val COLORS: Array<Dye> = Array(DYES.size * TONES) { DYES[it / TONES] }
        internal val LIGHTER = FloatArray(DYES.size * TONES) { (it % TONES - (TONES - 1) / 2f) * 0.055f }

        /** A leaf that has lain for some weeks. */
        internal fun brown(tone: Int): Float = (BROWN_AT * TONES + tone + 0.5f) * TEXEL

        /** An autumn leaf, whatever the day. */
        internal fun fallen(kind: Float, tone: Int): Float = ((AUTUMNAL + (kind * 5).toInt().coerceAtMost(4)) * TONES + tone + 0.5f) * TEXEL

        /** Between these latitudes more and more of the leaves stay all year. */
        private const val WARM_DEG = 31f
        private const val COLD_DEG = 39f

        /** The days of the year below are those of this latitude in the north. */
        private const val HOME_DEG = 42f

        /** By so many days spring comes later and autumn earlier for each degree further from the equator: judged by leaf colors in Chicago and Stockholm. */
        private const val DAYS_A_DEG = 1.5f

        /**
         * The leaves of a place on a day: the north's seasons, half a year later in the south. The days are those
         * of maples and oaks in Chicago: first tints in the middle of September, gold about October 20, bare in December,
         * first leaves in April and all of them in the middle of May.
         */
        fun of(latitudeDeg: Float, dayOfYear: Int): Foliage {
            val away = abs(latitudeDeg)
            val stays = 1f - smoothstep(WARM_DEG, COLD_DEG, away)
            val day = Math.floorMod(dayOfYear + if (latitudeDeg < 0f) 183 else 0, 365).toFloat()
            val shift = ((away - HOME_DEG) * DAYS_A_DEG).coerceIn(-20f, 30f)
            val fall = day + shift
            val spring = day - shift
            val isYoung = day < 200f
            val gone = if (isYoung) 1f - smoothstep(92f, 136f, spring) else smoothstep(278f, 336f, fall)
            val out = 1f - gone
            return Foliage(
                leaves = stays + (1f - stays) * out,
                stays = stays,
                turned = if (isYoung) 0f else (1f + TINGE) * smoothstep(250f, 302f, fall),
                fresh = if (isYoung) 1f - smoothstep(128f, 165f, spring) else 0f,
                size = if (isYoung) mix(0.5f, 1f, smoothstep(92f, 140f, spring)) else 1f,
                dry = (1f - stays) * if (isYoung) 1f - smoothstep(84f, 128f, spring) else smoothstep(236f, 294f, fall),
                // They rot and are blown away until spring
                lying = (1f - stays) * if (isYoung) 0.55f * (1f - smoothstep(0f, 80f, day)) else min(1f, gone * 1.5f) * (1f - 0.45f * smoothstep(336f, 365f, day)),
                browned = if (isYoung) 1f else smoothstep(300f, 362f, day)
            )
        }

        val SUMMER = Foliage(1f)
        val SPRING = of(HOME_DEG, 116)
        val AUTUMN = of(HOME_DEG, 293)
        val WINTER = of(HOME_DEG, 20)
    }
}
