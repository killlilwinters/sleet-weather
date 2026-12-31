package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.Dye
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/** What the leaves and the wood of a [LivingTree] are colored with: the same kind of tones as the clothes' cloth. */
internal object TreeDyes {
    val LEAF = Dye(0x0E1B1C, 0x2F522D, 0x86A34A, sheen = 0.03f, wrap = 0.30f)
    val LEAF_COOL = Dye(0x0E1C20, 0x2B4F36, 0x779A56, sheen = 0.03f, wrap = 0.30f)
    val LEAF_WARM = Dye(0x121E1B, 0x3B5A2B, 0x9CAF4E, sheen = 0.03f, wrap = 0.30f)

    /** The underside of a leaf is dull and pale. */
    val PALE = Dye(0x1C2E2B, 0x5F8060, 0xB3C796, sheen = 0.06f, wrap = 0.40f)
    val FRESH = Dye(0x1D2F1A, 0x6A9138, 0xCFE272, sheen = 0.03f, wrap = 0.40f)
    val FRESH_PALE = Dye(0x33472C, 0x9DB876, 0xE2EDB6, sheen = 0.06f, wrap = 0.45f)
    val GOLD = Dye(0x3A2412, 0xB37B24, 0xF2CB55, sheen = 0.03f, wrap = 0.35f)
    val COPPER = Dye(0x32170F, 0x9A4A20, 0xE39245, sheen = 0.03f, wrap = 0.35f)
    val RUST = Dye(0x2B1414, 0x7C3322, 0xC76C3E, sheen = 0.03f, wrap = 0.35f)
    val STRAW = Dye(0x3F3122, 0xB4965A, 0xEEDDA2, sheen = 0.05f, wrap = 0.40f)
    val TWIG = Dye(0x1A1715, 0x4A4038, 0x8E8070, wrap = 0.15f)
    val BARK = Dye(0x1A1816, 0x5C5246, 0xB0A48F, wrap = 0.15f)
    val SNOW = Dye(0x4C5A70, 0xB9C6D6, 0xF6FAFF, sheen = 0.05f, wrap = 0.45f)
    val GRASS = Dye(0x18301F, 0x4C7C38, 0xAECB62, wrap = 0.35f)
    val GRASS_PALE = Dye(0x22362A, 0x6D9152, 0xC9DB92, wrap = 0.40f)
    val HAY = Dye(0x2E2A1D, 0x8C7D4B, 0xD3C486, wrap = 0.35f)
}

/**
 * The leaves in a season: [leaves] is how many of them there are, [colors] what they look like from above and
 * [pale] from below. Each kind stands for an equal share of the leaves.
 */
class Foliage internal constructor(val leaves: Float, internal val colors: List<Dye>, internal val pale: Dye, internal val meadow: List<Dye>, internal val loose: Float = 0.35f) {
    /** For each color a few tones, darker and lighter, side by side, and the same for the underside. */
    internal val art = Art(0f, 0f, TEXEL * (colors.size + 1) * TONES, TEXEL, TEXEL) { x, _ ->
        val n = (x / TEXEL).toInt().coerceIn(0, (colors.size + 1) * TONES - 1)
        dye = if (n / TONES < colors.size) colors[n / TONES] else pale
        tone = (n % TONES - (TONES - 1) / 2f) * 0.055f
    }

    internal fun top(kind: Float, tone: Int): Float = ((kind * colors.size).toInt().coerceAtMost(colors.size - 1) * TONES + tone + 0.5f) * TEXEL
    internal fun under(tone: Int): Float = (colors.size * TONES + tone + 0.5f) * TEXEL

    companion object {
        internal const val TONES = 7
        private const val TEXEL = 0.003f

        val SUMMER = Foliage(1f, listOf(TreeDyes.LEAF, TreeDyes.LEAF, TreeDyes.LEAF_COOL, TreeDyes.LEAF_WARM), TreeDyes.PALE, listOf(TreeDyes.GRASS, TreeDyes.GRASS_PALE))
        val SPRING = Foliage(0.62f, listOf(TreeDyes.FRESH, TreeDyes.FRESH, TreeDyes.LEAF_WARM), TreeDyes.FRESH_PALE, listOf(TreeDyes.GRASS, TreeDyes.GRASS_PALE))
        val AUTUMN = Foliage(0.80f, listOf(TreeDyes.GOLD, TreeDyes.COPPER, TreeDyes.COPPER, TreeDyes.RUST, TreeDyes.GOLD), TreeDyes.STRAW, listOf(TreeDyes.HAY, TreeDyes.GRASS_PALE), loose = 1f)
        val WINTER = Foliage(0f, listOf(TreeDyes.STRAW), TreeDyes.STRAW, listOf(TreeDyes.HAY, TreeDyes.GRASS))

        /** Nearer to the equator than this a tree keeps its leaves. */
        private const val EVERGREEN_DEG = 35f

        /** The season of a place: the north's, half a year later in the south, and always summer in the warm belt between them. */
        fun of(latitudeDeg: Float, dayOfYear: Int): Foliage {
            if (abs(latitudeDeg) < EVERGREEN_DEG) return SUMMER
            val day = Math.floorMod(dayOfYear + if (latitudeDeg < 0f) 183 else 0, 365)
            return when {
                day < 95 || day >= 330 -> WINTER
                day < 135 -> SPRING
                day < 275 -> SUMMER
                else -> AUTUMN
            }
        }
    }
}
