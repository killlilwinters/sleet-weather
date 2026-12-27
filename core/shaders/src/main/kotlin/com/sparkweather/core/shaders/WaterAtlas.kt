package com.sparkweather.core.shaders

import com.sparkweather.core.shaders.WaterOptics.APRON_DP
import com.sparkweather.core.shaders.WaterOptics.EYE_AWAY
import com.sparkweather.core.shaders.WaterOptics.LARGE_FROM
import com.sparkweather.core.shaders.WaterOptics.LOOKS
import com.sparkweather.core.shaders.WaterOptics.SKEW
import com.sparkweather.core.shaders.WaterOptics.THICK
import com.sparkweather.core.shaders.WaterOptics.WETS_DP
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * All that [WATER_AGSL] has to know of the water at one moment, as a small picture of numbers: four of
 * them to a texel, each half as long as a float. It goes by the grid of the [WaterField] and knows
 * nothing of the cells it will be seen in, so a finer Pixel Size costs nothing here.
 *
 * From the top: the colors of the light, then rows with something for each place across, then the grid
 * of the surface, and at last the foam in the cells of the tank.
 *
 *     COLORS   deep, mirror, sand, dry sand, single ones, see [Tone]
 *     SAND     height of the sand; water over it, dp; sun on it; over which height there is nothing
 *     SKIN     drift of the foam; 1 where some is near; height of the sea; water over the sand around
 *     RIPPLES  small waves where the looks go, 1 to 4
 *     RIPPLES  5 to 8
 *     RIPPLES  0; how thick the water lies on the beach and how wet the sand is, from beyond one wall to beyond the other
 *     surface  distance to it; brightness of the water; how much of it light has come through, dp; a drop near here, see [scatter]
 *     foam     slices 0 to 3, and beside them 4 to 6
 *
 * Heights are counted from the floor, dp: so they stay small, and numbers of this length exact.
 */
class WaterAtlas(private val tank: WaterTank, private val field: WaterField) {
    private val froth = field.froth
    private val wide = field.wide
    private val pitch = field.pitch
    val columns = max(wide, 2 * tank.nx)
    val mostRows = HEAD + field.high + tank.ny

    /** So many rows are in use now. */
    var rows = 0
        private set
    val halves = ShortArray(columns * mostRows * 4)

    /** Row of the atlas in which the foam begins. */
    internal var foamRow = 0
        private set

    /** No drop is seen above this, dp in the tank. */
    internal var dropsFrom = 0f
        private set
    private val nearest = FloatArray(wide * field.high)

    /** Takes over [field], which has to be prepared, and the colors of [light]. */
    fun fill(light: WaterLight) {
        val points = field.points
        color(light)
        lay(points)
        surface(points)
        scatter(points)
        foamRow = HEAD + field.high - field.topPoint
        froth.write(halves, columns, foamRow, points)
        rows = foamRow + tank.ny - tank.topRow
    }

    private fun color(light: WaterLight) {
        put(light.deep, Tone.DEEP)
        put(light.mirror, Tone.MIRROR)
        put(light.sand, Tone.SAND)
        put(light.drySand, Tone.DRY_SAND)
        color(Tone.FOAM, light.foam)
        color(Tone.FOAM_SHADE, light.foamShade)
        color(Tone.FOAM_DEEP, light.foamDeep)
        color(Tone.GLOW, light.glow)
        color(Tone.GLOW_SOFT, light.glowSoft)
    }

    private fun put(colors: IntArray, from: Int) {
        for (i in colors.indices) color(from + i, colors[i])
    }

    private fun color(at: Int, color: Int) =
        put(at, (color ushr 16 and 0xFF) / 255f, (color ushr 8 and 0xFF) / 255f, (color and 0xFF) / 255f, 1f)

    /** What there is one of for each place across. */
    private fun lay(points: Int) {
        val floor = tank.floor
        val eyeX = field.eyeX
        val eyeY = field.eyeY
        val last = points - 1
        for (i in 0 until points) {
            val x = i * pitch
            val sand = field.sandAt(x)
            val inTank = field.mirrored(x)
            val y = sand - pitch
            val water = field.sample(field.under, inTank, y)
            val around = (water + field.sample(field.under, inTank - WETS_DP, y) + field.sample(field.under, inTank + WETS_DP, y)) / 3f

            // Over which height no look from here can meet water, nor sand without any
            val far = eyeX + (x - eyeX) * AT_BACK + SKEW
            // Beyond a wall it comes back to where its mirror image is
            val back = field.mirrored(far)
            val from = if (far < 0f) 0 else clamp((min(x, back) / pitch).toInt() - 1, 0, last)
            val to = if (far > field.width) last else min((max(x, back) / pitch).toInt() + 2, last)
            var top = min(sand, field.beachAt(far))
            for (k in from..to) top = min(top, field.crowns[k])
            if (top > eyeY) top = eyeY + (top - eyeY) / AT_BACK

            put(columns * SAND + i, floor - sand, water, field.sample(field.beam, inTank, y), floor - top + pitch)
            put(columns * SKIN + i, froth.driftAt(x), if (froth.hasFoamAt(x)) 1f else 0f, floor - field.sea[i], around)
            val apart = ((x - eyeX) * (AT_BACK - 1f) + SKEW) / LOOKS
            put(columns * RIPPLES + i, small(x, apart, 1), small(x, apart, 2), small(x, apart, 3), small(x, apart, 4))
            put(columns * (RIPPLES + 1) + i, small(x, apart, 5), small(x, apart, 6), small(x, apart, 7), small(x, apart, 8))
            val shore = i * (field.width + 2f * APRON_DP) / last - APRON_DP
            put(columns * (RIPPLES + 2) + i, small(x, apart, 0), field.liesAt(shore), field.dampAt(shore), 0f)
        }
    }

    private fun small(x: Float, apart: Float, look: Int): Float =
        field.carries(x + look * apart, look * (THICK / LOOKS)) * field.ripple(x + look * apart + field.travelled, look * (THICK / LOOKS))

    private fun surface(points: Int) {
        val skin = field.skin
        val lit = field.lit
        val under = field.under
        for (j in field.topPoint until field.high) {
            val from = j * wide
            var to = (HEAD + j - field.topPoint) * columns * 4
            for (at in from until from + points) {
                halves[to] = half(skin[at])
                halves[to + 1] = half(lit[at])
                halves[to + 2] = half(under[at])
                halves[to + 3] = 0
                to += 4
            }
        }
    }

    /**
     * Each point near a drop, or near a bubble large enough to be seen, gets the way to the nearest one, as
     * it is seen through the front glass: in steps across and down, with [IS_BUBBLE] more for a bubble, and
     * all of it in one whole number from 1 on. 0 is none.
     */
    private fun scatter(points: Int) {
        nearest.fill(Float.MAX_VALUE, field.topPoint * wide)
        var highest = tank.floor
        for (n in 0 until froth.count) {
            val kind = froth.kind[n]
            if (kind == WaterFroth.FOAM || (kind == WaterFroth.BUBBLE && froth.whole[n] < LARGE_FROM)) continue
            val s = 1f / (1f + froth.z[n] * THICK / EYE_AWAY)
            val x = field.eyeX + (froth.x[n] - field.eyeX) * s
            val y = field.eyeY + (froth.y[n] - field.eyeY) * s
            highest = min(highest, y)
            val sort = if (kind == WaterFroth.SPRAY) 1 else 1 + IS_BUBBLE
            for (j in max(ceil((y - DROP_REACH_DP) / pitch).toInt(), field.topPoint)..min(((y + DROP_REACH_DP) / pitch).toInt(), field.high - 1)) {
                for (i in max(ceil((x - DROP_REACH_DP) / pitch).toInt(), 0)..min(((x + DROP_REACH_DP) / pitch).toInt(), points - 1)) {
                    val dx = x - i * pitch
                    val dy = y - j * pitch
                    val away = dx * dx + dy * dy
                    val at = j * wide + i
                    if (away >= nearest[at]) continue
                    nearest[at] = away
                    val code = sort + stepsOf(dx) + DROP_STEPS * stepsOf(dy)
                    halves[((HEAD + j - field.topPoint) * columns + i) * 4 + 3] = half(code.toFloat())
                }
            }
        }
        dropsFrom = highest - DROP_REACH_DP
    }

    private fun stepsOf(way: Float): Int = clamp(((way / DROP_REACH_DP + 1f) * 0.5f * (DROP_STEPS - 1) + 0.5f).toInt(), 0, DROP_STEPS - 1)

    private fun put(texel: Int, r: Float, g: Float, b: Float, a: Float) {
        val at = texel * 4
        halves[at] = half(r)
        halves[at + 1] = half(g)
        halves[at + 2] = half(b)
        halves[at + 3] = half(a)
    }

    companion object {
        internal const val SAND = 1
        internal const val SKIN = 2
        internal const val RIPPLES = 3

        /** Rows before those of the surface. */
        internal const val HEAD = 6

        /** Steps of the way to a drop. Two of them and one bit are as many whole numbers as half a float can hold. */
        internal const val DROP_STEPS = 32
        internal const val IS_BUBBLE = DROP_STEPS * DROP_STEPS

        /** A drop is looked for this far from it, across and down, dp: half of the largest cell and of the way between two points. */
        internal const val DROP_REACH_DP = 3f

        /** How much further from the eye's own line a look is at the back of the tank than at its front. */
        private const val AT_BACK = 1f + THICK / EYE_AWAY

        /** The bits of half a float. Good for what is less than 65504, which all here is. */
        internal fun half(value: Float): Short {
            val bits = (value * SMALLER).toRawBits()
            return ((bits ushr 16 and 0x8000) or ((bits and 0x7FFFFFFF) + 0x1000 ushr 13)).toShort()
        }

        /** 2 to the -112: the exponents of the two then have the same bits. */
        private const val SMALLER = 1.92592994e-34f
    }
}

/** Where the colors of a [WaterLight] are in the first row of [WaterAtlas]. */
internal object Tone {
    const val DEEP = 0
    const val MIRROR = DEEP + WaterLight.DEPTHS
    const val SAND = MIRROR + WaterLight.MIRRORS
    const val DRY_SAND = SAND + WaterLight.SANDS
    const val FOAM = DRY_SAND + WaterLight.SANDS
    const val FOAM_SHADE = FOAM + 1
    const val FOAM_DEEP = FOAM + 2
    const val GLOW = FOAM + 3
    const val GLOW_SOFT = FOAM + 4
}
