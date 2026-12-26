package com.sparkweather.core.shaders

import com.sparkweather.core.shaders.SkyMath.mix
import com.sparkweather.core.shaders.SkyMath.smoothstep
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * One picture of the water in a [WaterTank], a color for each cell of the pixel grid and 0 where there
 * is none. Seen through the front glass from a little above, so behind the edge of the water there is
 * its surface as far as the back of the tank, and below it one looks into the water.
 *
 * Into the water light goes as it really does: each ray of the sun is bent where it meets the surface
 * (Snell), so under a crest they come together and under a trough apart, and on its way down the water
 * takes from it (Beer and Lambert). On the surface it is Fresnel who says how much of the sky it mirrors.
 *
 * First [frame] says what is to be seen, then [prepare] works out the light, and [paint] makes some of
 * the rows, which several threads may do at once, each with [Lines] of its own. The water must not move
 * during the first two, but may during the last.
 */
class WaterPainter(
    private val tank: WaterTank,
    private val surface: WaterSurface,
    private val froth: WaterFroth,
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

    // The points of the surface's grid: so many in a row, of which only some are in the tank now
    private val wide = surface.columns
    private val high = surface.rows
    private val pitch = surface.pitch
    private var points = wide
    private var topPoint = 0

    /** The surface as it was at [prepare]: the water itself may move on while it is painted. */
    private val skin = FloatArray(wide * high)
    private var width = tank.width
    private var middle = 0f
    private var travelled = 0f

    /** How much water light from all of the sky has come through at each point of the surface's grid, dp. */
    private val under = FloatArray(wide * high)

    /** The rays of the sun there, 1 below a level surface. */
    private val beam = FloatArray(wide * high)

    /** How bright the water is there. */
    private val lit = FloatArray(wide * high)
    private val tops = FloatArray(wide)
    private val softTops = FloatArray(wide)

    private val bubbles = FloatArray(mostColumns * mostRows)
    private val spray = FloatArray(mostColumns * mostRows)

    /** The rows that have any of them. */
    private val hasBubbles = BooleanArray(mostRows)
    private val hasSpray = BooleanArray(mostRows)

    /** Where the picture begins, dp in the tank: it can begin beyond a wall. */
    private var fromX = 0f
    private var fromY = 0f
    private var eyeX = 0f
    private var eyeY = 0f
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
        for (at in it.indices) it[at] = WaterRipples.at(at % GRAIN_COLUMNS * across, at / GRAIN_COLUMNS * cell * 0.031f) * 0.12f
    }
    private var grainAt = 0

    /** What water leaves of the light, by how much of it there is. */
    private val fades = FloatArray(FADES + 1) { exp(-it / FADES.toFloat() * MOST_WATER_DP / DIFFUSE_DP) }

    /** The top of the sea itself, dp: what is far above it has been thrown there. */
    private val sea = FloatArray(wide)

    /** The highest water at each point, thrown or not, and in each column the row over which there is none to be seen. */
    private val crowns = FloatArray(wide)
    private val firstRows = IntArray(mostColumns)
    private var firstRow = 0
    private var seconds = 0f
    private var light: WaterLight? = null

    /** Rows of the grid between which a row of the picture lies, put together once for all of its cells. */
    inner class Lines {
        internal val distance = Array(LOOKS + 1) { FloatArray(wide) }
        internal val lit = FloatArray(wide)

        /** As many of [distance] are for this row. */
        internal var looks = 0
    }

    /**
     * What the next picture shows: a card [height] dp high whose left side is at [left] in the tank, with
     * [margin] more cells to each side for one that will have grown until it is shown.
     */
    fun frame(left: Float, height: Float, columns: Int, rows: Int, margin: Int = 0) {
        val x = left - margin * cell
        val y = tank.floor - height
        if (shape == tank.shape && x == fromX && y == fromY && columns == this.columns && rows == this.rows) return
        shape = tank.shape
        fromX = x
        fromY = y
        this.columns = min(columns, mostColumns)
        this.rows = min(rows, mostRows)
        points = surface.points
        topPoint = surface.top
        width = tank.width
        middle = tank.top + tank.height * 0.4f
        eyeX = tank.width / 2f
        eyeY = tank.top + tank.height * EYE_AT
        for (column in 0 until this.columns) {
            val across = fromX + (column + 0.5f) * cell
            val at = column * (LOOKS + 1)
            for (k in 0..LOOKS) {
                val there = eyeX + (across - eyeX) / shrink[k] + k / LOOKS.toFloat() * SKEW
                lookX[at + k] = there
                val g = clamp(mirrored(there) / pitch, 0f, points - 1.001f)
                lookAt[at + k] = g.toInt()
                lookPart[at + k] = g - g.toInt()
            }
            val inTank = mirrored(across)
            val place = inTank + tank.travelled
            val marks = abs(((place / MARKS_DP + 0.8f * WaterRipples.at(place * 0.004f, 0.3f)) % 1f + 1f) % 1f - 0.4f) * 2.6f
            val sand = tank.groundAt(inTank) - LEAST_SAND_DP + marks + 1.6f * WaterRipples.at(place * 0.0031f, 0.7f)
            sandTop[column] = sand
            sandBehind[column] = sand - (sand - eyeY) * (1f - shrink[LOOKS])
            frontAt[column] = lookAt[at]
            frontPart[column] = lookPart[at]
        }
        quietColumns = min(margin + ceil(quietRight / cell).toInt(), this.columns)
        quietRows = min(ceil(quietBottom / cell).toInt(), this.rows)
        grainAt = ((fromX + tank.travelled) / cell).roundToInt() and (GRAIN_COLUMNS - 1)
    }

    /** The sun or moon stands at [sunX], as a share of the tank's width; it can be outside. */
    fun prepare(light: WaterLight, sunX: Float, seconds: Float) {
        this.light = light
        sunAt = sunX * tank.width
        this.seconds = seconds
        travelled = tank.travelled
        surface.distance.copyInto(skin, topPoint * wide, topPoint * wide)
        closeGaps()
        findSea()
        shine(light)
        froth.gather()
        glow()
        scatter()
        val moved = travelled
        for (at in 0 until columns * (LOOKS + 1)) ripples[at] = ripple(lookX[at] + moved, at % (LOOKS + 1) * (THICK / LOOKS))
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
                        out[at] = if (drop > 0.7f + 0.5f * grain) light.foam else light.foamShade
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
                if (d < 0f && ty <= sandTop[x]) {
                    val l = litRow[i] + (litRow[i + 1] - litRow[i]) * part
                    // Most of it is only water
                    out[at] = if (d <= -FOAM_DEEP_DP && l <= 1f && ty <= sandBehind[x] && !isBubbled) {
                        deep[(min(l, 0.999f) * (WaterLight.DEPTHS - 1) + grain).toInt()]
                    } else {
                        inside(x, ty, d, at, l, light, grain)
                    }
                    continue
                }
                var color = if (ty > sandTop[x]) ground(x, y, ty, light, grain) else if (ty > eyeY) behind(x, ty, d, lines, light, grain) else 0
                if (color == 0 && ty > eyeY) color = bareSand(x, y, ty, light, grain)
                out[at] = color
            }
            if (y < quietRows) keepQuiet(out, start, y, light)
        }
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
            val x = mirrored(lookX[column * (LOOKS + 1)])
            val white = foam(x, y, 0f, 0f, ripples[column * (LOOKS + 1)], 1f + d / FOAM_DEEP_DP * 0.8f)
            if (white > 0.15f + 0.6f * grain) return if (white > 0.65f + 0.4f * grain) light.foam else light.foamShade
        }
        val l = if (bubbles[at] > 0.5f) shine + 0.16f else shine
        if (l > 1f && l - 1f > 0.5f * grain) return light.foamDeep
        // Low down one sees the sand that lies further back, and the water in between
        val top = sandTop[column]
        val up = top - y
        val back = (top - eyeY) * (1f - shrink[LOOKS])
        if (up < back) {
            val near = 1f - up / back
            if (near * near * min(0.25f + 1.4f * l, 0.85f) > 1f - grain) {
                val sun = sample(beam, mirrored(lookX[column * (LOOKS + 1)]), top - pitch)
                val tone = (clamp(l * 0.55f + 0.14f + light.strength * 0.16f * min(sun, 2.4f), 0f, 0.999f) * (WaterLight.SANDS - 1) + grain * near).toInt()
                return light.sand[min(tone, WaterLight.SANDS - 1)]
            }
        }
        return light.deep[min((clamp(l, 0f, 0.999f) * (WaterLight.DEPTHS - 1) + grain).toInt(), WaterLight.DEPTHS - 1)]
    }

    private fun grainOf(column: Int, row: Int): Float =
        grains[row % GRAIN_ROWS * GRAIN_COLUMNS + (column + grainAt and (GRAIN_COLUMNS - 1))]

    /** The sand at the front glass, lit through the water over it. */
    private fun ground(column: Int, row: Int, y: Float, light: WaterLight, grain: Float): Int {
        val top = sandTop[column]
        val deep = y - top
        val x = mirrored(lookX[column * (LOOKS + 1)])
        val water = sample(under, x, top - pitch)
        val dark = fade(water)
        val sun = sample(beam, x, top - pitch)
        // Its upper edge catches the light
        val edge = if (deep < 2.2f) 0.16f else 0f
        val l = (0.40f + 0.46f * dark + light.strength * 0.34f * min(sun, 2.2f)) * exp(-deep / 30f) + grainOf(column, row) + edge
        val tone = min((clamp(l, 0f, 0.999f) * (WaterLight.SANDS - 1) + grain).toInt(), WaterLight.SANDS - 1)
        // Beside the water the sand is still wet for some way
        val around = (water + sample(under, x - WETS_DP, top - pitch) + sample(under, x + WETS_DP, top - pitch)) / 3f
        return if (around > WET_DP * grain) light.sand[tone] else light.drySand[tone]
    }

    /** The top of the sand behind its edge, where the water has gone away from it. */
    private fun bareSand(column: Int, row: Int, y: Float, light: WaterLight, grain: Float): Int {
        val up = sandTop[column] - y
        val back = (sandTop[column] - eyeY) * (1f - shrink[LOOKS])
        if (up < 0f || up > back) return 0
        val l = 0.80f - 0.35f * up / back + grainOf(column, row) * 2f
        return light.drySand[clamp((l * (WaterLight.SANDS - 1) + grain).toInt(), 0, WaterLight.SANDS - 1)]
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

    /** Above the edge: the surface behind it, if the look meets it before the back glass. */
    private fun behind(column: Int, y: Float, front: Float, lines: Lines, light: WaterLight, grain: Float): Int {
        val looks = column * (LOOKS + 1)
        var before = max(front, 0.01f)
        var k = 1
        while (true) {
            if (k >= lines.looks) {
                line(skin, min((eyeY + (y - eyeY) / shrink[k]) / pitch, high - 1.001f), lines.distance[k])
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
            if (++k > LOOKS) return 0
        }
        val z = (k - 1 + before) / LOOKS
        val x = lookX[looks + k - 1] + (lookX[looks + k] - lookX[looks + k - 1]) * before
        val hitY = eyeY + (y - eyeY) * (1f + z * THICK / EYE_AWAY)
        val small = ripples[looks + k - 1] + (ripples[looks + k] - ripples[looks + k - 1]) * before
        return shade(x, hitY, z * THICK, small, light, grain)
    }

    /** The surface of the water at a place, as it is seen from the eye. */
    private fun shade(x: Float, y: Float, deep: Float, small: Float, light: WaterLight, grain: Float): Int {
        val inTank = mirrored(x)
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
        val white = foam(inTank, y, deep, falls, small, 1f)
        val there = x + travelled
        var sx = 0f
        var sz = 0f
        WaterRipples.steepAt(there * LONG_X - seconds * 0.055f, deep * LONG_Z + seconds * 0.012f) { across, along ->
            sx = across * (LONG_DP * LONG_X)
            sz = along * (LONG_DP * LONG_Z)
        }
        WaterRipples.steepAt(there * SHORT_X + seconds * 0.043f + 0.4f, deep * SHORT_Z - seconds * 0.031f) { across, along ->
            sx += across * (SHORT_DP * SHORT_X)
            sz += along * (SHORT_DP * SHORT_Z)
        }
        sx = -rise + 2f * sx
        sz *= 2.5f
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
        val tones = light.mirrorLight
        var k = 0
        while (k < tones.size - 2 && brightness > tones[k + 1]) k++
        val t = (brightness - tones[k]) / max(tones[k + 1] - tones[k], 0.004f)
        return if (t > 0.1f + 0.8f * grain) light.mirror[k + 1] else light.mirror[k]
    }

    /** Where the sun or moon stands, dp in the tank. */
    private var sunAt = 0f

    /**
     * Towards the sides two looks are further apart than the water that runs down a wall is thick. It would
     * be seen by some of them and missed by the next, in even bars. How far from the look before [look] to
     * this one there is water, 0 to 1, or -1 if there is none.
     */
    private fun thin(at: Int, look: Int, y: Float, apart: Float): Float {
        val parts = ceil(apart / THIN_DP).toInt()
        for (i in 1 until parts) {
            val t = i / parts.toFloat()
            val there = min(eyeY + (y - eyeY) * (1f + (look - 1 + t) / LOOKS * THICK / EYE_AWAY), high * pitch)
            val x = mirrored(lookX[at - 1] + (lookX[at] - lookX[at - 1]) * t)
            var d = sample(skin, x, there)
            d += ripples[at - 1] + (ripples[at] - ripples[at - 1]) * t
            if (d < 0f) d += tatters(look - 1 + t, there, min((x / pitch).toInt(), points - 1))
            if (d < 0f) return t
        }
        return -1f
    }

    /** Water that is thrown up does not fly as one sheet from the front to the back: it is torn into pieces. */
    private fun tatters(look: Float, y: Float, point: Int): Float {
        val above = sea[point] - KEEPS_DP - y
        if (above <= 0f) return 0f
        val deep = look / LOOKS * THICK
        return min(above / TORN_OVER_DP, 1f) * TORN_DP *
            (0.55f + WaterRipples.at(deep * 0.0135f + seconds * 0.05f, y * 0.0105f - seconds * 0.35f))
    }

    /**
     * The sand sinks and rises with the size of the card, and for a moment the water does not lie on all
     * of it. No eye would find air there, but it would find foam.
     */
    private fun closeGaps() {
        for (i in 0 until points) {
            val ground = min((tank.groundAt(i * pitch) / pitch).toInt(), high - 1)
            if (skin[ground * wide + i] < 0f && skin[max(ground - 1, 0) * wide + i] < 0f) continue
            var j = ground
            val until = max(ground - GAP_POINTS, topPoint)
            while (j > until && skin[j * wide + i] >= 0f) j--
            if (skin[j * wide + i] >= 0f) continue
            for (k in j..ground) skin[k * wide + i] = min(skin[k * wide + i], -FOAM_DEEP_DP - 1f)
        }
    }

    /** From the bottom up to the first air, and what is as narrow as a jet does not count. */
    private fun findSea() {
        val distance = skin
        val top = topPoint
        for (i in 0 until points) {
            var j = high - 1
            // Below the sand there is no water
            val sand = tank.groundAt(i * pitch) - LEAST_SAND_DP
            while (j > top && distance[j * wide + i] >= 0f && j * pitch > sand) j--
            while (j > top && distance[j * wide + i] < 0f) j--
            tops[i] = j * pitch
            j = top
            while (j < high - 1 && distance[j * wide + i] > RIPPLES_DP) j++
            crowns[i] = (j - 1) * pitch
        }
        val beside = min(JET_COLUMNS, (points - 1) / 2)
        for (i in 0 until points) {
            // At a wall it looks inward, or a jet that climbs it would count twice
            val middle = clamp(i, beside, points - 1 - beside)
            var sum = 0f
            for (k in middle - beside..middle + beside) sum += tops[k]
            sea[i] = sum / (2 * beside + 1)
        }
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

    /** The side walls of a full tank are mirrors to whoever looks through its front. */
    private fun mirrored(x: Float): Float = if (x < 0f) min(-x, width) else if (x > width) max(2f * width - x, 0f) else x

    /** As in [StillSea]: how near the slope is to the one that mirrors the sun or moon. */
    private fun glitter(side: Float, light: WaterLight, vy: Float, vz: Float, sx: Float, sz: Float): Float {
        val low = light.height * 0.6f
        val along = light.lowAlong / sqrt(1f + side * side)
        val hy = low + vy
        val dx = sx - side * along / hy
        val dz = sz + (along + vz) / hy
        val off = (dx * dx + dz * dz) / (2f * GLITTERS)
        return if (off > 2.2f) 0f else exp(-off) * light.strength * 1.6f
    }

    /** Small waves on the large ones, dp. */
    private fun ripple(x: Float, deep: Float): Float {
        val a = WaterRipples.at(x * LONG_X - seconds * 0.055f, deep * LONG_Z + seconds * 0.012f)
        val b = WaterRipples.at(x * SHORT_X + seconds * 0.043f + 0.4f, deep * SHORT_Z - seconds * 0.031f)
        return a * LONG_DP + b * SHORT_DP
    }

    private fun sample(of: FloatArray, x: Float, y: Float): Float {
        val gx = clamp(x / pitch, 0f, points - 1.001f)
        val gy = clamp(y / pitch, 0f, high - 1.001f)
        val i = gx.toInt()
        val j = gy.toInt()
        val tx = gx - i
        val at = j * wide + i
        val a = of[at] + (of[at + 1] - of[at]) * tx
        val b = of[at + wide] + (of[at + wide + 1] - of[at + wide]) * tx
        return a + (b - a) * (gy - j)
    }

    private fun fade(water: Float): Float = fades[min((water * (FADES / MOST_WATER_DP)).toInt(), FADES)]

    /** Sends the light of the sky and the rays of the sun down into the water. */
    private fun shine(light: WaterLight) {
        val distance = skin
        val under = under
        val points = points
        val first = topPoint * wide
        for (i in 0 until points) under[first + i] = if (distance[first + i] < 0f) pitch else 0f
        for (j in topPoint + 1 until high) for (i in 0 until points) {
            val at = j * wide + i
            // It comes from all of the sky, so from the sides too
            val l = under[at - wide - min(i, 3)]
            val r = under[at - wide + min(points - 1 - i, 3)]
            val above = (l + under[at - wide] + r) * (1f / 3f)
            under[at] = if (distance[at] < 0f) above + pitch else above * 0.9f
        }
        beam.fill(0f, first)
        if (light.strength > 0f) {
            shed(light)
            soften()
        }
        for (j in topPoint until high) for (at in j * wide until j * wide + points) {
            lit[at] = 0.14f + 0.52f * fade(under[at]) + light.strength * 0.24f * min(beam[at], 1.9f)
        }
    }

    /** Bubbles throw the light back before the water can take from it. */
    private fun glow() {
        for (j in topPoint until high) {
            if (!froth.hasAirAt(j * pitch)) continue
            for (i in 0 until points) {
                val air = froth.airAt(min(i * pitch, width), j * pitch)
                if (air > 0f) {
                    val at = j * wide + i
                    lit[at] += (0.16f + 0.5f * lit[at]) * min(1f, air)
                }
            }
        }
    }

    private fun shed(light: WaterLight) {
        val distance = skin
        val points = points
        // The first water from above, without single drops, and smooth: only waves gather light
        for (i in 0 until points) {
            var j = topPoint
            while (j < high - 1 && distance[j * wide + i] > -1.5f) j++
            tops[i] = j * pitch
        }
        for (round in 0 until 6) {
            for (i in 0 until points) {
                var sum = 0f
                for (k in -2..2) sum += tops[clamp(i + k, 0, points - 1)]
                softTops[i] = sum / 5f
            }
            softTops.copyInto(tops, 0, 0, points)
        }
        val sideways = clamp((eyeX - sunAt) / width, -1f, 1f) * WaterLight.cosOf(light.height)
        val inAir = asin(clamp(sideways, -0.95f, 0.95f))
        val keeps = exp(-pitch / BEAM_DP)
        val spare = ((high - topPoint) * 0.7f).toInt()
        for (ray in -spare until points + spare) {
            val i = clamp(ray, 1, points - 2)
            val turned = atan((tops[i + 1] - tops[i - 1]) / (2f * pitch))
            // From the surface's own upright
            val inWater = turned + asin(clamp(sin(inAir - turned) / 1.333f, -0.75f, 0.75f))
            val shift = tan(clamp(inWater, -1.2f, 1.2f))
            var at = ray.toFloat()
            var power = 1f
            for (j in clamp((tops[i] / pitch).toInt(), 0, high - 1) until high) {
                if (at >= 0f && at < points - 1f) {
                    val column = at.toInt()
                    val t = at - column
                    beam[j * wide + column] += power * (1f - t)
                    beam[j * wide + column + 1] += power * t
                }
                power *= keeps
                at += shift
            }
        }
    }

    /** The deeper, the softer: water scatters the rays on their way. */
    private fun soften() {
        for (j in topPoint until high) {
            val radius = 1 + (((j - topPoint) * pitch) / SOFTER_DP).toInt()
            repeat(2) { soften(j * wide, radius) }
        }
    }

    private fun soften(row: Int, radius: Int) {
        val last = points - 1
        for (i in 0..last) softTops[i] = beam[row + i]
        var sum = softTops[0] * radius
        for (i in 0..radius) sum += softTops[min(i, last)]
        val per = 1f / (2 * radius + 1)
        for (i in 0..last) {
            beam[row + i] = sum * per
            sum += softTops[min(i + radius + 1, last)] - softTops[max(i - radius, 0)]
        }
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
                put(to, x.toInt(), y.toInt(), amount)
            } else {
                for (j in max(0, (y - r).toInt())..(y + r).toInt() + 1) for (i in max(0, (x - r).toInt())..(x + r).toInt() + 1) {
                    val dx = i + 0.5f - x
                    val dy = j + 0.5f - y
                    if (dx * dx + dy * dy < r * r) put(to, i, j, amount)
                }
            }
        }
    }

    private fun put(to: FloatArray, i: Int, j: Int, amount: Float) {
        if (i < 0 || i >= columns || j < 0 || j >= rows) return
        val at = j * mostColumns + i
        to[at] = min(1.6f, to[at] + amount)
        if (to === spray) hasSpray[j] = true else hasBubbles[j] = true
    }

    private companion object {
        /** Looks into the depth of the tank, its thickness and the distance of the eye, dp. */
        const val LOOKS = 8
        const val THICK = 80f
        const val EYE_AWAY = 300f

        /** So many points of the surface's grid between water and sand are no air. */
        const val GAP_POINTS = 4

        /** Water can be as thin as this, dp. */
        const val THIN_DP = 2.2f

        /** How high the eye is, from the top of the tank. */
        const val EYE_AT = 0.08f

        /** The waves come a little askew: at the back they are this much ahead, dp. */
        const val SKEW = 14f
        const val DIFFUSE_DP = 46f
        const val BEAM_DP = 60f
        const val MOST_WATER_DP = 256f
        const val FADES = 256

        /** Every so many dp further down the rays are spread by one more point to each side. */
        const val SOFTER_DP = 43f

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
        const val OPAQUE = 0xFF000000.toInt()
        const val QUIET_EDGE_DP = 18f

        /** Of what is thrown up so much is lost at the most to the gaps, and over how much of its way, dp. */
        const val TORN_DP = 15f
        const val TORN_OVER_DP = 34f

        /** A breaking crest stands so far above the sea around it and is whole, dp, and a jet is narrower than so many columns to each side. */
        const val KEEPS_DP = 9f
        const val JET_COLUMNS = 9

        /** Sand lies on the bottom everywhere, and waves have left marks in it so far apart. */
        const val LEAST_SAND_DP = 4f
        const val MARKS_DP = 19f

        /** Under this much water sand looks wet all over, and so far beside it still somewhat, dp. */
        const val WET_DP = 16f
        const val WETS_DP = 9f
        const val GRAIN_ROWS = 64
        const val GRAIN_COLUMNS = 256
        val BAYER = FloatArray(64) { bayer8(it % 8, it / 8) }
    }
}

/** A sheet of small waves that is the same again after every whole number, about -1 to 1. */
internal object WaterRipples {
    const val SIZE = 64
    const val LAST = SIZE - 1
    private const val KNOTS = 8
    private val sheet = FloatArray(SIZE * SIZE)

    /** How steep the sheet is, for a step of 1. */
    @JvmField val across: FloatArray
    @JvmField val along: FloatArray

    init {
        val random = SeaRandom(23)
        for ((knots, part) in listOf(KNOTS to 0.65f, KNOTS * 2 to 0.35f)) {
            val lots = FloatArray(knots * knots) { random.next() * 2f - 1f }
            for (y in 0 until SIZE) for (x in 0 until SIZE) {
                val u = x * knots / SIZE.toFloat()
                val v = y * knots / SIZE.toFloat()
                val i = u.toInt()
                val j = v.toInt()
                val tx = smoothstep(0f, 1f, u - i)
                val ty = smoothstep(0f, 1f, v - j)
                fun lot(a: Int, b: Int) = lots[(b % knots) * knots + a % knots]
                sheet[y * SIZE + x] += part * mix(mix(lot(i, j), lot(i + 1, j), tx), mix(lot(i, j + 1), lot(i + 1, j + 1), tx), ty)
            }
        }
        fun place(x: Int, y: Int) = sheet[(y and LAST) * SIZE + (x and LAST)]
        across = FloatArray(SIZE * SIZE) { (place(it % SIZE + 1, it / SIZE) - place(it % SIZE - 1, it / SIZE)) * SIZE / 2f }
        along = FloatArray(SIZE * SIZE) { (place(it % SIZE, it / SIZE + 1) - place(it % SIZE, it / SIZE - 1)) * SIZE / 2f }
    }

    fun at(x: Float, y: Float): Float = read(sheet, x, y)

    /** How steep it is there, across and along. */
    inline fun steepAt(x: Float, y: Float, use: (across: Float, along: Float) -> Unit) {
        val u = (x + FAR) * SIZE
        val v = (y + FAR) * SIZE
        val i = u.toInt()
        val j = v.toInt()
        val tx = u - i
        val ty = v - j
        val a = (j and LAST) * SIZE
        val b = (j + 1 and LAST) * SIZE
        val i0 = i and LAST
        val i1 = i + 1 and LAST
        val p = (1f - tx) * (1f - ty)
        val q = tx * (1f - ty)
        val r = (1f - tx) * ty
        val s = tx * ty
        use(
            across[a + i0] * p + across[a + i1] * q + across[b + i0] * r + across[b + i1] * s,
            along[a + i0] * p + along[a + i1] * q + along[b + i0] * r + along[b + i1] * s
        )
    }

    private fun read(of: FloatArray, x: Float, y: Float): Float {
        // Not floor(): it is far away from being one instruction on a phone
        val u = (x + FAR) * SIZE
        val v = (y + FAR) * SIZE
        val i = u.toInt()
        val j = v.toInt()
        val tx = u - i
        val ty = v - j
        val a = (j and LAST) * SIZE
        val b = (j + 1 and LAST) * SIZE
        val upper = of[a + (i and LAST)] * (1f - tx) + of[a + (i + 1 and LAST)] * tx
        val lower = of[b + (i and LAST)] * (1f - tx) + of[b + (i + 1 and LAST)] * tx
        return upper + (lower - upper) * ty
    }

    const val FAR = 64f
}
