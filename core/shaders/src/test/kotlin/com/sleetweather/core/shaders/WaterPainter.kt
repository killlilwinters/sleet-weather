package com.sleetweather.core.shaders

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.WaterOptics.BRIGHT
import com.sleetweather.core.shaders.WaterOptics.CLEAREST
import com.sleetweather.core.shaders.WaterOptics.CLEAR_DP
import com.sleetweather.core.shaders.WaterOptics.CLEAR_STEPS
import com.sleetweather.core.shaders.WaterOptics.COVER_STEPS
import com.sleetweather.core.shaders.WaterOptics.CREST_DP
import com.sleetweather.core.shaders.WaterOptics.DEEPENS_DP
import com.sleetweather.core.shaders.WaterOptics.DIFFUSE_DP
import com.sleetweather.core.shaders.WaterOptics.DROP_BENDS
import com.sleetweather.core.shaders.WaterOptics.EDGE_BENDS_DP
import com.sleetweather.core.shaders.WaterOptics.EDGE_DP
import com.sleetweather.core.shaders.WaterOptics.EYE_AWAY
import com.sleetweather.core.shaders.WaterOptics.FLECK_DP
import com.sleetweather.core.shaders.WaterOptics.FOAM_DEEP_DP
import com.sleetweather.core.shaders.WaterOptics.GATHERS
import com.sleetweather.core.shaders.WaterOptics.GLITTERS
import com.sleetweather.core.shaders.WaterOptics.GLOW_STEPS
import com.sleetweather.core.shaders.WaterOptics.GRAIN_COLUMNS
import com.sleetweather.core.shaders.WaterOptics.GRAIN_LIGHT
import com.sleetweather.core.shaders.WaterOptics.GRAIN_ROWS
import com.sleetweather.core.shaders.WaterOptics.GROUND_SHINES
import com.sleetweather.core.shaders.WaterOptics.GROUND_SHINES_DP
import com.sleetweather.core.shaders.WaterOptics.HALO_DP
import com.sleetweather.core.shaders.WaterOptics.HALO_FAR
import com.sleetweather.core.shaders.WaterOptics.HALO_NEAR
import com.sleetweather.core.shaders.WaterOptics.HOLE_DP
import com.sleetweather.core.shaders.WaterOptics.KEEPS_DP
import com.sleetweather.core.shaders.WaterOptics.LACE
import com.sleetweather.core.shaders.WaterOptics.LARGE_FROM
import com.sleetweather.core.shaders.WaterOptics.LEAVES_BLUE
import com.sleetweather.core.shaders.WaterOptics.LEAVES_GREEN
import com.sleetweather.core.shaders.WaterOptics.LEAVES_RED
import com.sleetweather.core.shaders.WaterOptics.LONG_BENDS
import com.sleetweather.core.shaders.WaterOptics.LONG_DP
import com.sleetweather.core.shaders.WaterOptics.LONG_X
import com.sleetweather.core.shaders.WaterOptics.LONG_Z
import com.sleetweather.core.shaders.WaterOptics.LOOKS
import com.sleetweather.core.shaders.WaterOptics.MIRRORS
import com.sleetweather.core.shaders.WaterOptics.MORE_SHELLS_ACROSS
import com.sleetweather.core.shaders.WaterOptics.MORE_SHELLS_DOWN
import com.sleetweather.core.shaders.WaterOptics.MOST_OVER_SAND_DP
import com.sleetweather.core.shaders.WaterOptics.NET_LIGHT
import com.sleetweather.core.shaders.WaterOptics.NET_X
import com.sleetweather.core.shaders.WaterOptics.NET_Z
import com.sleetweather.core.shaders.WaterOptics.PATCHY
import com.sleetweather.core.shaders.WaterOptics.PATCH_X
import com.sleetweather.core.shaders.WaterOptics.PATCH_Z
import com.sleetweather.core.shaders.WaterOptics.QUIET_EDGE_DP
import com.sleetweather.core.shaders.WaterOptics.QUIET_MOST
import com.sleetweather.core.shaders.WaterOptics.RAGGED_DP
import com.sleetweather.core.shaders.WaterOptics.SAND_BEHIND
import com.sleetweather.core.shaders.WaterOptics.SAND_DEEPENS
import com.sleetweather.core.shaders.WaterOptics.SAND_DEEPENS_DP
import com.sleetweather.core.shaders.WaterOptics.SAND_SHINES
import com.sleetweather.core.shaders.WaterOptics.SAND_STEPS
import com.sleetweather.core.shaders.WaterOptics.SAND_VEILS
import com.sleetweather.core.shaders.WaterOptics.SCATTERS_DP
import com.sleetweather.core.shaders.WaterOptics.SHEET_DP
import com.sleetweather.core.shaders.WaterOptics.SHELLS_ACROSS
import com.sleetweather.core.shaders.WaterOptics.SHELLS_DOWN
import com.sleetweather.core.shaders.WaterOptics.SHELLS_FROM
import com.sleetweather.core.shaders.WaterOptics.SHELL_WET
import com.sleetweather.core.shaders.WaterOptics.SHORT_BENDS
import com.sleetweather.core.shaders.WaterOptics.SHORT_DP
import com.sleetweather.core.shaders.WaterOptics.SHORT_X
import com.sleetweather.core.shaders.WaterOptics.SHORT_Z
import com.sleetweather.core.shaders.WaterOptics.SKEW
import com.sleetweather.core.shaders.WaterOptics.SOFTENS
import com.sleetweather.core.shaders.WaterOptics.SOFT_DP
import com.sleetweather.core.shaders.WaterOptics.THICK
import com.sleetweather.core.shaders.WaterOptics.THIN_DP
import com.sleetweather.core.shaders.WaterOptics.THIN_FROM_DP
import com.sleetweather.core.shaders.WaterOptics.THIN_TO_DP
import com.sleetweather.core.shaders.WaterOptics.THROUGH_SHEET
import com.sleetweather.core.shaders.WaterOptics.THROWN_FROM_DP
import com.sleetweather.core.shaders.WaterOptics.THROWN_TO_DP
import com.sleetweather.core.shaders.WaterOptics.THROWS_OUT
import com.sleetweather.core.shaders.WaterOptics.TORN_DP
import com.sleetweather.core.shaders.WaterOptics.TORN_OVER_DP
import com.sleetweather.core.shaders.WaterOptics.VEIL_DEEPENS_DP
import com.sleetweather.core.shaders.WaterOptics.WAVES_BEND_DP
import com.sleetweather.core.shaders.WaterOptics.WAVES_SHINE
import com.sleetweather.core.shaders.WaterOptics.WAVES_STRAIGHT
import com.sleetweather.core.shaders.WaterOptics.WETS_DP
import com.sleetweather.core.shaders.WaterOptics.WET_DP
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The picture that [WATER_AGSL] makes of the water, made without a GPU: a color for each cell of the pixel
 * grid, and 0 where there is none. For previews and tests, and to compare the shader with. The two follow
 * each other: change one and you change the other.
 *
 * How light goes into the water is in [WaterField]. First [frame] says what is to be seen, then [prepare]
 * works out the light, and [paint] makes some of the rows with [Lines] to work in.
 */
class WaterPainter(
    private val tank: WaterTank,
    private val field: WaterField,
    /** The largest picture there will be. */
    val mostColumns: Int,
    val mostRows: Int,
    /** Size of a cell, dp. */
    private val cell: Float
) {
    var columns = 0
        private set
    var rows = 0
        private set

    private val froth = field.froth
    private val wide = field.wide
    private val high = field.high
    private val pitch = field.pitch
    private val points get() = field.points
    private val skin = field.skin
    private val under = field.under
    private val beam = field.beam
    private val lit = field.lit
    private val sea = field.sea
    private val crowns = field.crowns
    private val width get() = field.width
    private val middle get() = field.middle
    private val travelled get() = field.travelled
    private val eyeX get() = field.eyeX
    private val eyeY get() = field.eyeY
    private val sunAt get() = field.sunAt
    private val seconds get() = field.seconds

    private val bubbles = FloatArray(mostColumns * mostRows)
    private val spray = FloatArray(mostColumns * mostRows)

    /** The rows that have any of them. */
    private val hasBubbles = BooleanArray(mostRows)
    private val hasSpray = BooleanArray(mostRows)

    /** Where the picture begins, dp in the tank: it can begin beyond a wall. */
    private var fromX = 0f
    private var fromY = 0f
    private var shape = -1
    private val shrink = FloatArray(LOOKS + 1) { 1f / (1f + it / LOOKS.toFloat() * THICK / EYE_AWAY) }

    // Where the looks through each column go, one after the other into the tank
    private val lookX = FloatArray(mostColumns * (LOOKS + 1))
    private val lookAt = IntArray(lookX.size)
    private val lookPart = FloatArray(lookX.size)

    /** The small waves there, dp. */
    private val ripples = FloatArray(lookX.size)

    // The first look of each once more, one beside the other: most of the picture needs no other
    private val frontAt = IntArray(mostColumns)
    private val frontPart = FloatArray(mostColumns)

    /** Where the sand begins in each column: over the bed of the tank, with the marks waves leave in it. */
    private val sandTop = FloatArray(mostColumns)

    /** From here on the sand further back can be seen through the water. */
    private val sandBehind = FloatArray(mostColumns)

    // The grain of the sand comes again after so many columns, without a seam
    private val grains = FloatArray(GRAIN_COLUMNS * GRAIN_ROWS).also {
        val across = max(1, (GRAIN_COLUMNS * cell * 0.013f).roundToInt()) / GRAIN_COLUMNS.toFloat()
        for (at in it.indices) it[at] = WaterRipples.at(at % GRAIN_COLUMNS * across, at / GRAIN_COLUMNS * cell * 0.031f) * GRAIN_LIGHT
    }

    /** Dp of water that the light on the sand in the cell in work has come through. */
    private var wet = 0f

    /** The color of that water itself, or 0 for that of the shallows. */
    private var wetColor = 0
    private var isSand = false
    private var grainAt = 0

    /** In each column the row over which there is no water to be seen. */
    private val firstRows = IntArray(mostColumns)
    private var firstRow = 0
    private var light: WaterLight? = null

    /** The color of what lies behind a cell of the picture, or none for water that is opaque. */
    var behindCell: ((column: Int, row: Int) -> Int)? = null

    /** The sun or moon behind the card: where it stands, dp from the card's upper left corner, how large it is and how bright, 0 for none. */
    fun shineFrom(x: Float, y: Float, radius: Float, level: Float) {
        discX = x
        discY = y
        discRadius = radius
        discLevel = level
    }

    private var discX = 0f
    private var discY = 0f
    private var discRadius = 1f
    private var discLevel = 0f

    /** Dp of water over the cell in work, less than 0 where its light from behind does not come through. */
    private var over = -1f

    /** How much of what is glowing there is seen in it, and of what comes straight. */
    private var shines = 1f
    private var straightShines = 1f

    private fun shine(over: Float, glowing: Float, straight: Float) {
        if (behindCell == null) return
        this.over = over
        shines = glowing
        straightShines = straight
    }

    // What shows through the cell in work: from how far away, dp, and how much of it is left
    private var fromAcross = 0f
    private var fromDown = 0f
    private var left = 0f

    /** 0 to 1 how much of the water in the last look has been thrown up. */
    private var torn = 0f

    // The way from a cell to the drop in it, dp
    private val dropAcross = FloatArray(mostColumns * mostRows)
    private val dropDown = FloatArray(mostColumns * mostRows)

    /** Rows of the grid between which a row of the picture lies, put together once for all of its cells. */
    inner class Lines {
        internal val distance = Array(LOOKS + 1) { FloatArray(wide) }
        internal val lit = FloatArray(wide)

        /** As many of [distance] are for this row. */
        internal var looks = 0
    }

    /** What the next picture shows: a card [height] dp high whose left side is at [left] in the tank. */
    fun frame(left: Float, height: Float, columns: Int, rows: Int) {
        val y = tank.floor - height
        if (shape == tank.shape && left == fromX && y == fromY && columns == this.columns && rows == this.rows) return
        shape = tank.shape
        fromX = left
        fromY = y
        this.columns = min(columns, mostColumns)
        this.rows = min(rows, mostRows)
        field.frame()
        for (column in 0 until this.columns) {
            val across = fromX + (column + 0.5f) * cell
            val at = column * (LOOKS + 1)
            for (k in 0..LOOKS) {
                val there = eyeX + (across - eyeX) / shrink[k] + k / LOOKS.toFloat() * SKEW
                lookX[at + k] = there
                val g = clamp(field.mirrored(there) / pitch, 0f, points - 1.001f)
                lookAt[at + k] = g.toInt()
                lookPart[at + k] = g - g.toInt()
            }
            val sand = field.sandAt(across)
            sandTop[column] = sand
            sandBehind[column] = sand - (sand - eyeY) * (1f - shrink[LOOKS])
            frontAt[column] = lookAt[at]
            frontPart[column] = lookPart[at]
        }
        quietColumns = min(ceil(quietRight / cell).toInt(), this.columns)
        quietRows = min(ceil(quietBottom / cell).toInt(), this.rows)
        grainAt = ((fromX + tank.travelled) / cell).roundToInt() and (GRAIN_COLUMNS - 1)
    }

    /** The sun or moon stands at [sunX], as a share of the tank's width; it can be outside. */
    fun prepare(light: WaterLight, sunX: Float, seconds: Float) {
        this.light = light
        field.prepare(light, sunX, seconds)
        scatter()
        val moved = travelled
        for (at in 0 until columns * (LOOKS + 1)) ripples[at] = field.carries(lookX[at], at % (LOOKS + 1) * (THICK / LOOKS)) * field.ripple(lookX[at] + moved, at % (LOOKS + 1) * (THICK / LOOKS))
        findFirstRows()
    }

    /** Rows from [fromRow] until [untilRow] into [out], which has [mostColumns] to a row. */
    fun paint(out: IntArray, lines: Lines, fromRow: Int = 0, untilRow: Int = rows) {
        val light = light ?: return
        val bodyRow = lines.distance[0]
        val litRow = lines.lit
        val firstRows = firstRows
        val frontAt = frontAt
        val frontPart = frontPart
        val sandBehind = sandBehind
        val deep = light.deep
        val bayer = BAYER
        for (y in fromRow until untilRow) {
            val start = y * mostColumns
            val isSprayed = hasSpray[y]
            if (y < firstRow && !isSprayed) {
                out.fill(0, start, start + columns)
                continue
            }
            val ty = fromY + (y + 0.5f) * cell
            val gy = clamp(ty / pitch, 0f, high - 1.001f)
            line(skin, gy, bodyRow)
            line(lit, gy, litRow)
            lines.looks = 1
            val isBubbled = hasBubbles[y]
            val grains = (y and 7) * 8
            for (x in 0 until columns) {
                val at = start + x
                val grain = bayer[grains + (x and 7)]
                if (isSprayed) {
                    val drop = spray[at]
                    if (drop > 0.25f + 0.5f * grain) {
                        out[at] = if (behindCell == null || FLECK_DP <= 0.75f * cell || dropDown[at] > -0.15f) {
                            if (drop > 0.7f + 0.5f * grain) light.foam else light.foamShade
                        } else {
                            through(dropAcross[at] * (DROP_BENDS + 1f), dropDown[at] * (DROP_BENDS + 1f), CLEAREST)
                            seen(light.foamShade, x, y, grain)
                        }
                        continue
                    }
                }
                if (y < firstRows[x]) {
                    out[at] = 0
                    continue
                }
                val i = frontAt[x]
                val part = frontPart[x]
                val d = bodyRow[i] + (bodyRow[i + 1] - bodyRow[i]) * part
                left = 0f
                over = -1f
                wet = 0f
                wetColor = 0
                isSand = false
                filmShare = 0f
                if (d < 0f && ty <= sandTop[x]) {
                    val l = litRow[i] + (litRow[i + 1] - litRow[i]) * part
                    // Most of it is only water
                    val color = if (d <= -FOAM_DEEP_DP && l <= 1f && ty <= sandBehind[x] && !isBubbled) {
                        if (behindCell != null) {
                            clear(x, ty, d)
                            shine(field.sample(under, field.mirrored(lookX[x * (LOOKS + 1)]), ty), 1f, 1f)
                        }
                        deep[(min(l, 0.999f) * (WaterLight.DEPTHS - 1) + grain).toInt()]
                    } else {
                        inside(x, ty, d, at, l, light, grain)
                    }
                    out[at] = lit(seen(calmed(wetted(color, light, grain), x, y, grain), x, y, grain), x, y, ty, light, grain)
                    continue
                }
                val color = if (ty > sandTop[x]) ground(x, y, ty, light, grain) else behind(x, y, ty, d, lines, light, grain)
                out[at] = lit(seen(calmed(wetted(color, light, grain), x, y, grain), x, y, grain), x, y, ty, light, grain)
            }
            if (y < quietRows) keepQuiet(out, start, y, light)
        }
    }

    private fun through(across: Float, down: Float, left: Float) {
        fromAcross = across
        fromDown = down
        this.left = left
    }

    /**
     * Through how much of the water one sees what is behind it, and from where. At its edge the surface is
     * round, as that of a drop: there it turns what is behind it upside down.
     */
    private fun clear(column: Int, y: Float, d: Float) {
        val x = field.mirrored(lookX[column * (LOOKS + 1)])
        val left = exp(-field.sample(under, x, y) / CLEAR_DP) * CLEAREST
        if (left < 0.02f) return
        val u = (x + travelled) * LONG_X - seconds * 0.055f
        val v = y * LONG_Z + seconds * 0.012f
        var across = WaterRipples.read(WaterRipples.across, u, v) * (LONG_DP * LONG_X * WAVES_BEND_DP)
        var down = WaterRipples.read(WaterRipples.along, u, v) * (LONG_DP * LONG_Z * WAVES_BEND_DP)
        val edge = 1f + d / EDGE_DP
        if (edge > 0f) {
            val gx = clamp(x / pitch, 1f, points - 2.001f) * pitch
            val gy = clamp(y / pitch, 1f, high - 2.001f) * pitch
            val awayX = field.sample(skin, gx + pitch, gy) - field.sample(skin, gx - pitch, gy)
            val awayY = field.sample(skin, gx, gy + pitch) - field.sample(skin, gx, gy - pitch)
            val bend = edge * edge * EDGE_BENDS_DP / max(sqrt(awayX * awayX + awayY * awayY), 0.5f)
            across -= awayX * bend
            down -= awayY * bend
        }
        through(across, down, left)
    }

    /** The color of a cell with what shows through it. */
    private fun seen(color: Int, column: Int, row: Int, grain: Float): Int {
        val behind = behindCell ?: return color
        if (color == 0) return 0
        val share = floor(left * CLEAR_STEPS + grain) / CLEAR_STEPS
        if (share <= 0f) return color
        val from = behind(
            clamp(column + floor(fromAcross / cell + 0.5f).toInt(), 0, columns - 1),
            clamp(row + floor(fromDown / cell + 0.5f).toInt(), 0, rows - 1)
        )
        fun channel(shift: Int, leaves: Float): Int {
            val water = color ushr shift and 0xFF
            return (water + ((from ushr shift and 0xFF) * mix(leaves, 1f, share) - water) * share + 0.5f).toInt() shl shift
        }
        return OPAQUE or channel(16, LEAVES_RED) or channel(8, LEAVES_GREEN) or channel(0, LEAVES_BLUE)
    }

    /**
     * The color of a cell of water with the light in it of the sun or moon behind the card. What comes
     * straight is the sky itself as the waves bend it, softer and with less of its red the more water there
     * is. What the water has thrown out of its way glows around it.
     */
    private fun lit(color: Int, column: Int, row: Int, y: Float, light: WaterLight, grain: Float): Int {
        val behind = behindCell
        if (behind == null || over < 0f || discLevel <= 0f) return color
        val x = fromX + (column + 0.5f) * cell
        val water = THICK * (1f - exp(-over / DEEPENS_DP))
        val there = x + travelled
        val u = there * LONG_X - seconds * 0.055f
        val v = y * (LONG_Z * 2f) + seconds * 0.012f
        val s = there * SHORT_X + seconds * 0.043f + 0.4f
        val t = y * (SHORT_Z * 2f) - seconds * 0.031f
        val longBends = water * LONG_BENDS * LONG_DP
        val shortBends = water * SHORT_BENDS * SHORT_DP
        val across = WaterRipples.read(WaterRipples.across, u, v) * LONG_X * longBends + WaterRipples.read(WaterRipples.across, s, t) * SHORT_X * shortBends
        val down = WaterRipples.read(WaterRipples.along, u, v) * LONG_Z * longBends + WaterRipples.read(WaterRipples.along, s, t) * SHORT_Z * shortBends
        val dx = x + across - fromX - discX
        val dy = y + down - fromY - discY
        val away = sqrt(dx * dx + dy * dy)
        val soft = SOFT_DP + SOFTENS * water
        val gathers = clamp(1f + GATHERS * water / THICK * (WaterRipples.at(u, v) + WaterRipples.at(s, t)), 0.2f, 1f)
        val thrown = 1f - exp(-water / SCATTERS_DP)
        val straight = floor((1f - smoothstep(discRadius - soft, discRadius + soft, away)) * gathers * GLOW_STEPS + grain) / GLOW_STEPS * (1f - left) * straightShines * (1f - THROWS_OUT * thrown)
        val wide = discRadius + 1.5f * soft
        val around = thrown * discLevel * light.discShare * (HALO_NEAR * exp(-away * away / (2f * wide * wide)) + HALO_FAR * exp(-max(away - discRadius, 0f) / HALO_DP)) * (0.6f + 0.4f * gathers)
        // In steps as the eye sees them
        val glow = floor(sqrt(around * shines) * GLOW_STEPS * 2f + grain) / (GLOW_STEPS * 2f)
        if (straight <= 0f && glow <= 0f) return color
        val from = behind(
            clamp(column + floor(across / cell + 0.5f).toInt(), 0, columns - 1),
            clamp(row + floor(down / cell + 0.5f).toInt(), 0, rows - 1)
        )
        fun channel(k: Int): Float {
            val c = (color ushr 16 - 8 * k and 0xFF) / 255f
            val sky = (from ushr 16 - 8 * k and 0xFF) / 255f
            val lamp = (light.glow ushr 16 - 8 * k and 0xFF) / 255f
            return sqrt(c * c + exp(-light.takes[k] * water - light.deepTakes[k] * over) * (sky * sky * straight + lamp * lamp * glow * glow))
        }
        val red = channel(0)
        val green = channel(1)
        val blue = channel(2)
        // Behind white words it stays darker than they are
        val most = if (isQuiet(column, row, grain)) QUIET_MOST else 1f
        val keeps = min(most / max(red, max(green, blue)), 1f) * 255f
        return OPAQUE or ((red * keeps + 0.5f).toInt() shl 16) or ((green * keeps + 0.5f).toInt() shl 8) or (blue * keeps + 0.5f).toInt()
    }

    private fun keepQuiet(out: IntArray, start: Int, y: Int, light: WaterLight) {
        for (x in 0 until quietColumns) {
            val color = out[start + x]
            if ((color shr 8 and 0xFF) >= BRIGHT && isQuiet(x, y, BAYER[(y and 7) * 8 + (x and 7)])) out[start + x] = quiet(color, light)
        }
    }

    /** One row of [of] at [gy], which is between two of its own. */
    private fun line(of: FloatArray, gy: Float, to: FloatArray) {
        val row = gy.toInt()
        val part = gy - row
        val a = row * wide
        val b = a + wide
        for (i in 0 until points) to[i] = of[a + i] + (of[b + i] - of[a + i]) * part
    }

    /** Below the edge of the water: what comes back from its depth. [d] is how far the edge is, less than 0. */
    private fun inside(column: Int, y: Float, d: Float, at: Int, shine: Float, light: WaterLight, grain: Float): Int {
        // Foam at the front glass, with its lower side in the water
        if (d > -FOAM_DEEP_DP) {
            val x = field.mirrored(lookX[column * (LOOKS + 1)])
            val white = foam(x, y, 0f, 0f, ripples[column * (LOOKS + 1)], 1f + d / FOAM_DEEP_DP * 0.8f)
            if (white > 0.15f + 0.6f * grain) return if (white > 0.65f + 0.4f * grain) light.foam else light.foamShade
        }
        val l = if (bubbles[at] > 0.5f) shine + 0.16f else shine
        if (l > 1f && l - 1f > 0.5f * grain) return light.foamDeep
        // Low down one sees the sand that lies further back, and the water in between
        val top = sandTop[column]
        val up = top - y
        val back = (top - eyeY) * (1f - shrink[LOOKS])
        val across = field.mirrored(lookX[column * (LOOKS + 1)])
        val water = field.sample(under, across, y)
        if (behindCell != null) {
            clear(column, y, d)
            shine(water, 1f, 1f)
        }
        val color = light.deep[min((clamp(l, 0f, 0.999f) * (WaterLight.DEPTHS - 1) + grain).toInt(), WaterLight.DEPTHS - 1)]
        if (up >= back) return color
        val sun = field.sample(beam, across, top - pitch)
        val deep = up / back * THICK
        val bright = 0.34f + l * 0.45f + light.strength * (0.10f * min(sun, 2.4f) + NET_LIGHT * exp(-water / DIFFUSE_DP) * lightNet(across + travelled, deep))
        isSand = true
        wet = water + deep * SAND_BEHIND
        wetColor = color
        val seen = exp(-SAND_VEILS * deep)
        left *= 1f - seen
        shine(water, 1f + (SAND_SHINES - 1f) * seen, 1f - seen)
        return light.sand[min((clamp(bright, 0f, 0.999f) * (WaterLight.SANDS - 1) + grain).toInt(), WaterLight.SANDS - 1)]
    }

    private fun grainOf(column: Int, row: Int): Float = grains[(rows - 1 - row) % GRAIN_ROWS * GRAIN_COLUMNS + (column + grainAt and (GRAIN_COLUMNS - 1))]

    private fun isShell(column: Int, row: Int): Boolean {
        val x = (column + grainAt).toFloat()
        val y = (rows - 1 - row).toFloat()
        return WaterRipples.at(x * SHELLS_ACROSS, y * SHELLS_DOWN) + WaterRipples.at(y * MORE_SHELLS_DOWN, x * MORE_SHELLS_ACROSS) > SHELLS_FROM
    }

    /** The net of light on sand under water, 0 to 1. */
    private fun lightNet(x: Float, deep: Float): Float {
        val u = x * NET_X
        val v = deep * NET_Z
        val sum = WaterRipples.at(u - seconds * 0.11f, v + seconds * 0.024f) + WaterRipples.at(v * 0.83f + seconds * 0.086f + 0.8f, u * 0.83f - seconds * 0.062f)
        val line = 1f - min(abs(sum) * 2.4f, 1f)
        return line * line
    }

    /** Pale sand stays darker than the white words before it. */
    private fun calmed(color: Int, column: Int, row: Int, grain: Float): Int {
        if (!isSand || !isQuiet(column, row, grain)) return color
        val red = color ushr 16 and 0xFF
        val green = color ushr 8 and 0xFF
        val blue = color and 0xFF
        val keeps = min(QUIET_MOST * 255f / max(red, max(green, blue)), 1f)
        return OPAQUE or ((red * keeps + 0.5f).toInt() shl 16) or ((green * keeps + 0.5f).toInt() shl 8) or (blue * keeps + 0.5f).toInt()
    }

    /** Clear water over sand takes the red of its light first, and has some light of its own. */
    private fun wetted(color: Int, light: WaterLight, grain: Float): Int {
        val sand = soaked(color, light, grain)
        if (filmShare <= 0f) return sand
        fun channel(shift: Int): Int {
            val c = sand ushr shift and 0xFF
            return (c + ((film ushr shift and 0xFF) - c) * filmShare + 0.5f).toInt() shl shift
        }
        return OPAQUE or channel(16) or channel(8) or channel(0)
    }

    private fun soaked(color: Int, light: WaterLight, grain: Float): Int {
        if (wet <= 0f || color == 0) return color
        val step = floor(sqrt(min(wet / MOST_OVER_SAND_DP, 1f)) * SAND_STEPS + grain) / SAND_STEPS
        val over = step * step * MOST_OVER_SAND_DP
        val veiled = exp(-SAND_VEILS * over)
        val shallow = exp(-over / VEIL_DEEPENS_DP)
        fun channel(k: Int): Int {
            val c = (color ushr 16 - 8 * k and 0xFF) * exp(-light.sandTakes[k] * over)
            val own = if (wetColor != 0) (wetColor ushr 16 - 8 * k and 0xFF).toFloat() else (light.veil[k + 3] + (light.veil[k] - light.veil[k + 3]) * shallow) * 255f
            return (own + (c - own) * veiled + 0.5f).toInt() shl 16 - 8 * k
        }
        return OPAQUE or channel(0) or channel(1) or channel(2)
    }

    /** The sand at the front glass, lit through the water over it. */
    private fun ground(column: Int, row: Int, y: Float, light: WaterLight, grain: Float): Int {
        val top = sandTop[column]
        val deep = y - top
        val x = field.mirrored(lookX[column * (LOOKS + 1)])
        val water = field.sample(under, x, top - pitch)
        val sun = field.sample(beam, x, top - pitch)
        // Its upper edge catches the light
        val edge = if (deep < 2.2f) 0.14f else 0f
        var l = (0.44f + 0.40f * exp(-water / DIFFUSE_DP) + light.strength * 0.30f * min(sun, 2.2f)) * (0.62f + 0.38f * exp(-deep / 40f)) + grainOf(column, row) + edge
        isSand = true
        wet = water * exp(-deep / 40f) + deep * deep / (deep + SAND_DEEPENS_DP) * SAND_DEEPENS
        if (isShell(column, row)) {
            l = 1f
            wet *= SHELL_WET
        }
        val tone = min((clamp(l, 0f, 0.999f) * (WaterLight.SANDS - 1) + grain).toInt(), WaterLight.SANDS - 1)
        if (water > 0f) shine(water, GROUND_SHINES * exp(-deep / GROUND_SHINES_DP) * min(water / WET_DP, 1f), 0f)
        // Beside the water the sand is still wet for some way
        val around = (water + field.sample(under, x - WETS_DP, top - pitch) + field.sample(under, x + WETS_DP, top - pitch)) / 3f
        return if (around > WET_DP * grain) light.sand[tone] else light.drySand[tone]
    }

    /** The top of the sand behind its edge, 0 to 1 of the way to its end. It is darker where it is wet. */
    private fun beach(column: Int, row: Int, far: Float, damp: Float, light: WaterLight, grain: Float): Int {
        isSand = true
        val l = 0.88f - 0.34f * far + grainOf(column, row) * 1.6f
        return (if (damp > grain) light.sand else light.drySand)[clamp((l * (WaterLight.SANDS - 1) + grain).toInt(), 0, WaterLight.SANDS - 1)]
    }

    /** White foam behind white words would hide them, so there it has little of its light. Dp from the corner of the card. */
    fun keepQuiet(rightDp: Float, bottomDp: Float) {
        if (rightDp == quietRight && bottomDp == quietBottom) return
        quietRight = rightDp
        quietBottom = bottomDp
        shape = -1
    }

    private var quietRight = 0f
    private var quietBottom = 0f
    private var quietColumns = 0
    private var quietRows = 0

    private fun isQuiet(x: Int, y: Int, grain: Float): Boolean =
        min(quietColumns - x, quietRows - y) * cell > QUIET_EDGE_DP * grain

    private fun quiet(color: Int, light: WaterLight): Int {
        // A quarter of it, and the rest the water it floats on
        val water = light.deep[WaterLight.DEPTHS / 2]
        return OPAQUE or ((color shr 2 and 0x3F3F3F) + (water shr 1 and 0x7F7F7F) + (water shr 2 and 0x3F3F3F))
    }

    /**
     * How white it is at a place on the surface, [deep] dp into the tank and with [falls] more for foam
     * that hangs down a fall. Fresh foam is a closed cover. As it gets less it tears into a net, and then
     * into flecks. Its patches have ragged edges, and there is more of it here than there.
     */
    private fun foam(x: Float, y: Float, deep: Float, falls: Float, ripple: Float, share: Float): Float {
        if (!froth.hasFoamAt(x)) return 0f
        val from = froth.origin(x)
        val ragged = WaterRipples.at(from * PATCH_X, deep * PATCH_Z + 0.21f)
        val amount = froth.foamAt(x + ripple * 5f + ragged * RAGGED_DP, y, deep / THICK) * share * max(0f, 1f + ragged * PATCHY)
        if (amount <= 0.02f) return 0f
        val u = from / HOLE_DP
        val v = (deep + falls) / HOLE_DP
        val fine = FoamNet.at(u * 2.7f + 0.37f, v * 2.7f)
        val holes = FoamNet.at(u, v) * 0.65f + fine * 0.35f
        val much = min(amount, 1.3f)
        return smoothstep(holes - 0.16f, holes + 0.16f, much * (1.42f - 0.40f * much) * 1.25f - 0.12f) * (0.70f + 0.30f * (1f - fine))
    }

    /** How far a look from [y] at the front goes until it comes to the sand, 1 for as far as the back glass. */
    private fun landing(looks: Int, top: Float, y: Float): Float {
        val across = lookX[looks + LOOKS] - lookX[looks]
        val down = (y - eyeY) * THICK / EYE_AWAY
        val there = clamp((top - y) / max(down + top - field.beachAt(lookX[looks + LOOKS]), 0.1f), 0.05f, 1f)
        // The beach is not quite even
        return max((top - y) / max(down + (top - field.beachAt(lookX[looks] + across * there)) / there, 0.1f), 0f)
    }

    /** The color of a thin sheet of water on the beach, and how much of it is seen. */
    private var film = 0
    private var filmShare = 0f

    /** Above the edge: the surface behind it, if the look meets it before the back glass, and else the beach. Where the water on that is thin both are seen. */
    private fun behind(column: Int, row: Int, y: Float, front: Float, lines: Lines, light: WaterLight, grain: Float): Int {
        val looks = column * (LOOKS + 1)
        var before = max(front, 0.01f)
        var k = 1
        while (true) {
            if (k >= lines.looks) {
                line(skin, clamp((eyeY + (y - eyeY) / shrink[k]) / pitch, field.topPoint.toFloat(), high - 1.001f), lines.distance[k])
                lines.looks = k + 1
            }
            val row = lines.distance[k]
            val i = lookAt[looks + k]
            var d = row[i] + (row[i + 1] - row[i]) * lookPart[looks + k] + ripples[looks + k]
            if (d < 0f) d += tatters(k.toFloat(), eyeY + (y - eyeY) / shrink[k], i)
            if (d < 0f) {
                before /= before - d
                break
            }
            val apart = abs(lookX[looks + k] - lookX[looks + k - 1])
            if (apart > THIN_DP && before + d < apart + THIN_DP) {
                val met = thin(looks + k, k, y, apart)
                if (met >= 0f) {
                    before = met
                    break
                }
            }
            before = d
            if (++k > LOOKS) break
        }
        val far = landing(looks, sandTop[column], y)
        var lands = k > LOOKS
        if (lands && far > 1f) return 0
        var z = if (lands) far else (k - 1 + before) / LOOKS
        fun across(z: Float) = lookX[looks] + (lookX[looks + LOOKS] - lookX[looks]) * z
        var x = across(z)
        var hitY = eyeY + (y - eyeY) * (1f + z * THICK / EYE_AWAY)
        val small = if (lands) 0f else ripples[looks + k - 1] + (ripples[looks + k] - ripples[looks + k - 1]) * before
        if (lands) torn = 0f
        val sand = field.beachAt(x)
        if (!lands && hitY > sand) {
            // It has gone into the sand on its way
            lands = true
            z = max(z - (hitY - sand) / ((y - eyeY) * THICK / EYE_AWAY), 0f)
            x = across(z)
            hitY = eyeY + (y - eyeY) * (1f + z * THICK / EYE_AWAY)
        }
        val shore = field.shoreAt(x, z * THICK)
        val thick = field.liesAt(shore)
        var covers = smoothstep(THIN_FROM_DP, THIN_TO_DP, thick)
        if (!lands) covers = max(covers, smoothstep(THROWN_FROM_DP, THROWN_TO_DP, sand - hitY))
        if (covers >= 1f) return shade(x, hitY, z * THICK, small, 1f, light, grain)
        // Over the far end of the beach there is no sand behind it
        if (far > 1f && !lands) return if (covers < grain) 0 else shade(x, hitY, z * THICK, small, LACE + (1f - LACE) * covers, light, grain)
        if (covers > 0f) {
            film = shade(x, hitY, z * THICK, small, LACE + (1f - LACE) * covers, light, grain)
            filmShare = floor(covers * COVER_STEPS + grain) / COVER_STEPS
            left *= covers
            shines *= covers
            straightShines *= covers
        }
        wet = max(thick, 0f) * THROUGH_SHEET
        return beach(column, row, min(far, 1f), field.dampAt(shore), light, grain)
    }

    /** The surface of the water at a place, as it is seen from the eye. */
    private fun shade(x: Float, y: Float, deep: Float, small: Float, foams: Float, light: WaterLight, grain: Float): Int {
        val inTank = field.mirrored(x)
        // How the surface lies there: the large waves and the small ones on them
        val distance = skin
        val gx = clamp(inTank / pitch, 1f, points - 2.001f)
        val gy = clamp(y / pitch, 1f, high - 2.001f)
        val i = gx.toInt()
        val j = gy.toInt()
        val tx = gx - i
        val ty = gy - j
        val b = j * wide + i
        val a = b - wide
        val c = b + wide
        val e = c + wide
        val b0 = distance[b]
        val b1 = distance[b + 1]
        val c0 = distance[c]
        val c1 = distance[c + 1]
        val upper = b1 - distance[b - 1] + (distance[b + 2] - b0 - b1 + distance[b - 1]) * tx
        val lower = c1 - distance[c - 1] + (distance[c + 2] - c0 - c1 + distance[c - 1]) * tx
        val before = c0 - distance[a] + (c1 - distance[a + 1] - c0 + distance[a]) * tx
        val after = distance[e] - b0 + (distance[e + 1] - b1 - distance[e] + b0) * tx
        val steepX = (upper + (lower - upper) * ty) / (if (inTank == x) 2f * pitch else -2f * pitch)
        val away = -1f / min((before + (after - before) * ty) / (2f * pitch), -0.25f)
        val rise = clamp(steepX * away, -2f, 2f)
        // Where water falls the foam on it hangs down the fall, and elsewhere it lies on the surface
        val falls = smoothstep(0.9f, 1.8f, abs(steepX) * away) * (y - middle)
        val white = foam(inTank, y, deep, falls, small, foams)
        val there = x + travelled
        val slowX = there * LONG_X - seconds * 0.055f
        val slowZ = deep * LONG_Z + seconds * 0.012f
        val quickX = there * SHORT_X + seconds * 0.043f + 0.4f
        val quickZ = deep * SHORT_Z - seconds * 0.031f
        val sx = -rise + 2f * (WaterRipples.read(WaterRipples.across, slowX, slowZ) * (LONG_DP * LONG_X) +
            WaterRipples.read(WaterRipples.across, quickX, quickZ) * (SHORT_DP * SHORT_X))
        val sz = 2.5f * (WaterRipples.read(WaterRipples.along, slowX, slowZ) * (LONG_DP * LONG_Z) +
            WaterRipples.read(WaterRipples.along, quickX, quickZ) * (SHORT_DP * SHORT_Z))
        val sunAt = sunAt
        if (white > 0.15f + 0.6f * grain) {
            // The side towards the light is white, the other one takes the color of the sky
            val sunny = 0.62f - 0.55f * sx * clamp((sunAt - x) / width, -1f, 1f) + 0.5f * sz + 0.35f * (white - 0.7f)
            return if (sunny > 0.38f + 0.3f * grain) light.foam else light.foamShade
        }
        var vx = eyeX - x
        var vy = y - eyeY
        var vz = -(EYE_AWAY + deep)
        val long = 1f / sqrt(vx * vx + vy * vy + vz * vz)
        vx *= long
        vy *= long
        vz *= long
        val n = 1f / sqrt(1f + sx * sx + sz * sz)
        val facing = clamp((-sx * vx + vy - sz * vz) * n, 0f, 1f)
        val f = 1f - facing
        val fresnel = 0.02f + 0.98f * f * f * f * f * f
        val upward = abs(2f * facing * n - vy)
        val sky = mix(light.skyLow, light.skyHigh, min(upward, 1f))
        val water = light.bodyLight * (1.25f - 0.5f * deep / THICK)
        val brightness = mix(water, sky * MIRRORS, min(1f, fresnel * 1.7f))
        if (light.strength > 0f) {
            val glint = glitter((x - sunAt) / EYE_AWAY, light, vy, vz, sx, sz)
            if (glint > 0.2f + 0.8f * grain) return if (glint > 0.9f + grain) light.glow else light.glowSoft
        }
        if (torn > 0f && behindCell != null) torn *= clamp(1f + field.sample(skin, inTank, y + SHEET_DP) / SHEET_DP, 0f, 1f)
        through(sx * WAVES_BEND_DP, sz * WAVES_BEND_DP, torn * CLEAREST)
        // Waves let through what they do not mirror
        val opens = WAVES_SHINE * (1f - min(1f, fresnel * 1.7f))
        shine(CREST_DP, opens, opens * WAVES_STRAIGHT)
        val tones = light.mirrorLight
        var k = 0
        while (k < tones.size - 2 && brightness > tones[k + 1]) k++
        val t = (brightness - tones[k]) / max(tones[k + 1] - tones[k], 0.004f)
        return if (t > 0.1f + 0.8f * grain) light.mirror[k + 1] else light.mirror[k]
    }

    /**
     * Towards the sides two looks are further apart than the water that runs down a wall is thick. It would
     * be seen by some of them and missed by the next, in even bars. How far from the look before [look] to
     * this one there is water, 0 to 1, or -1 if there is none.
     */
    private fun thin(at: Int, look: Int, y: Float, apart: Float): Float {
        val parts = ceil(apart / THIN_DP).toInt()
        for (i in 1 until parts) {
            val t = i / parts.toFloat()
            val there = clamp(eyeY + (y - eyeY) * (1f + (look - 1 + t) / LOOKS * THICK / EYE_AWAY), field.topPoint * pitch, high * pitch)
            val x = field.mirrored(lookX[at - 1] + (lookX[at] - lookX[at - 1]) * t)
            var d = field.sample(skin, x, there)
            d += ripples[at - 1] + (ripples[at] - ripples[at - 1]) * t
            if (d < 0f) d += tatters(look - 1 + t, there, min((x / pitch).toInt(), points - 1))
            if (d < 0f) return t
        }
        return -1f
    }

    /** Water that is thrown up does not fly as one sheet from the front to the back: it is torn into pieces. */
    private fun tatters(look: Float, y: Float, point: Int): Float {
        val above = sea[point] - KEEPS_DP - y
        torn = clamp(above / TORN_OVER_DP, 0f, 1f)
        if (torn == 0f) return 0f
        val deep = look / LOOKS * THICK
        return torn * TORN_DP *
            (0.55f + WaterRipples.at(deep * 0.0135f + seconds * 0.05f, y * 0.0105f - seconds * 0.35f))
    }

    /** Over which row no look through a column can meet water, nor sand without any. */
    private fun findFirstRows() {
        firstRow = rows
        for (column in 0 until columns) {
            val at = column * (LOOKS + 1)
            var highest = min(crowns[lookAt[at]], crowns[lookAt[at] + 1])
            for (k in 1..LOOKS) {
                val a = min(lookAt[at + k], lookAt[at + k - 1])
                val b = max(lookAt[at + k], lookAt[at + k - 1]) + 1
                // Near a wall a look can go to it and back
                val first = if (lookX[at + k] < 0f) 0 else a
                val last = if (lookX[at + k] > width) points - 1 else b
                var top = crowns[first]
                for (i in first + 1..last) top = min(top, crowns[i])
                if (top > eyeY) top = eyeY + (top - eyeY) * shrink[LOOKS]
                highest = min(highest, top)
            }
            val sand = sandTop[column]
            highest = min(highest, sand - max(0f, sand - eyeY) * (1f - shrink[LOOKS]))
            firstRows[column] = max(((highest - fromY) / cell).toInt() - 1, 0)
            firstRow = min(firstRow, firstRows[column])
        }
    }

    /** As in [StillSea]: how near the slope is to the one that mirrors the sun or moon. */
    private fun glitter(side: Float, light: WaterLight, vy: Float, vz: Float, sx: Float, sz: Float): Float {
        val low = light.height * 0.6f
        val along = light.lowAlong / sqrt(1f + side * side)
        val hy = low + max(vy, 0f)
        val dx = sx - side * along / hy
        val dz = sz + (along + vz) / hy
        val off = (dx * dx + dz * dz) / (2f * GLITTERS)
        return if (off > 2.2f) 0f else exp(-off) * light.strength * 1.6f
    }

    /** Lays single drops, and now and then a larger bubble, on the cells they are seen in. */
    private fun scatter() {
        for (y in 0 until rows) {
            bubbles.fill(0f, y * mostColumns, y * mostColumns + columns)
            spray.fill(0f, y * mostColumns, y * mostColumns + columns)
            hasBubbles[y] = false
            hasSpray[y] = false
        }
        for (n in 0 until froth.count) {
            val kind = froth.kind[n]
            if (kind == WaterFroth.FOAM || (kind == WaterFroth.BUBBLE && froth.whole[n] < LARGE_FROM)) continue
            val s = 1f / (1f + froth.z[n] * THICK / EYE_AWAY)
            val x = (eyeX + (froth.x[n] - eyeX) * s - fromX) / cell
            val y = (eyeY + (froth.y[n] - eyeY) * s - fromY) / cell
            if (x < 0f || y < 0f) continue
            val to = if (kind == WaterFroth.SPRAY) spray else bubbles
            val amount = if (kind == WaterFroth.SPRAY) 0.9f else 0.6f
            val r = FLECK_DP / cell
            if (r <= 0.75f) {
                put(to, x.toInt(), y.toInt(), x, y, amount)
            } else {
                for (j in max(0, (y - r).toInt())..(y + r).toInt() + 1) for (i in max(0, (x - r).toInt())..(x + r).toInt() + 1) {
                    val dx = i + 0.5f - x
                    val dy = j + 0.5f - y
                    if (dx * dx + dy * dy < r * r) put(to, i, j, x, y, amount)
                }
            }
        }
    }

    private fun put(to: FloatArray, i: Int, j: Int, x: Float, y: Float, amount: Float) {
        if (i < 0 || i >= columns || j < 0 || j >= rows) return
        val at = j * mostColumns + i
        to[at] = min(1.6f, to[at] + amount)
        if (to === spray) {
            hasSpray[j] = true
            dropAcross[at] = (x - i - 0.5f) * cell
            dropDown[at] = (y - j - 0.5f) * cell
        } else {
            hasBubbles[j] = true
        }
    }

    private companion object {
        const val OPAQUE = 0xFF000000.toInt()
        val BAYER = FloatArray(64) { bayer8(it % 8, it / 8) }
    }
}
