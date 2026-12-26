package com.sparkweather.core.shaders

import com.sparkweather.core.shaders.SkyMath.mix
import com.sparkweather.core.shaders.SkyMath.smoothstep
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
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
 * First [prepare], and then [paint] for all rows, which several threads may do for some of them each.
 */
class WaterPainter(
    private val tank: WaterTank,
    private val surface: WaterSurface,
    private val froth: WaterFroth,
    val columns: Int,
    val rows: Int,
    /** Size of a cell, dp. */
    private val cell: Float
) {
    private val wide = surface.columns
    private val high = surface.rows
    private val pitch = surface.pitch

    /** How much water light from all of the sky has come through at each point of the surface's grid, dp. */
    private val under = FloatArray(wide * high)

    /** The rays of the sun there, 1 below a level surface. */
    private val beam = FloatArray(wide * high)

    /** How bright the water is there. */
    private val lit = FloatArray(wide * high)
    private val tops = FloatArray(wide)
    private val softTops = FloatArray(wide)

    private val bubbles = FloatArray(columns * rows)
    private val spray = FloatArray(columns * rows)

    private val eyeX = tank.width / 2f
    private val eyeY = tank.height * EYE_AT
    private val shrink = FloatArray(LOOKS + 1) { 1f / (1f + it / LOOKS.toFloat() * THICK / EYE_AWAY) }

    // Where the looks through each column go, one after the other into the tank: that never changes
    private val lookX = FloatArray(columns * (LOOKS + 1)) {
        eyeX + ((it / (LOOKS + 1) + 0.5f) * cell - eyeX) / shrink[it % (LOOKS + 1)] + it % (LOOKS + 1) / LOOKS.toFloat() * SKEW
    }
    private val lookAt = IntArray(lookX.size) { (mirrored(lookX[it]) / pitch).coerceIn(0f, wide - 1.001f).toInt() }
    private val lookPart = FloatArray(lookX.size) { (mirrored(lookX[it]) / pitch).coerceIn(0f, wide - 1.001f) - lookAt[it] }

    /** The small waves there, dp. */
    private val ripples = FloatArray(lookX.size)

    /** No surface can come nearer than this from one look to the next. */
    private val stride = (tank.width / 2f + tank.height) * THICK / EYE_AWAY / LOOKS + SKEW / LOOKS

    /** Where the sand begins in each column: over the bed of the tank, with the marks waves leave in it. */
    private val sandTop = FloatArray(columns) {
        val x = (it + 0.5f) * cell
        val marks = abs((x / MARKS_DP + 0.8f * WaterRipples.at(x * 0.004f, 0.3f)) % 1f - 0.4f) * 2.6f
        tank.groundAt(x) - LEAST_SAND_DP + marks + 1.6f * WaterRipples.at(x * 0.0031f, 0.7f)
    }
    private val grains = FloatArray(columns * SAND_ROWS) {
        WaterRipples.at(it % columns * cell * 0.013f, it / columns * cell * 0.031f) * 0.12f
    }

    /** What water leaves of the light, by how much of it there is. */
    private val fades = FloatArray(FADES + 1) { exp(-it / FADES.toFloat() * MOST_WATER_DP / DIFFUSE_DP) }

    /** The top of the sea itself, dp from the top of the tank: what is far above it has been thrown there. */
    private val sea = FloatArray(wide)

    /** Rows above this one are empty but for spray. */
    private var firstRow = 0
    private var seconds = 0f
    private var light: WaterLight? = null

    fun prepare(light: WaterLight, seconds: Float) {
        this.light = light
        this.seconds = seconds
        shine(light)
        froth.gather()
        scatter()
        findSea()
        for (at in ripples.indices) ripples[at] = ripple(lookX[at], at % (LOOKS + 1) / LOOKS.toFloat())
        var highest = 0
        val distance = surface.distance
        while (highest < distance.size && distance[highest] > RIPPLES_DP) highest++
        val top = highest / wide * pitch - pitch
        firstRow = floor((if (top > eyeY) eyeY + (top - eyeY) * shrink[LOOKS] else top) / cell).toInt()
    }

    fun paint(out: IntArray, fromRow: Int = 0, untilRow: Int = rows) {
        val light = light ?: return
        val farthest = (tank.height - eyeY) * (1f / shrink[LOOKS] - 1f) + RIPPLES_DP
        val distance = surface.distance
        for (y in fromRow until untilRow) {
            val ty = (y + 0.5f) * cell
            val gy = (ty / pitch).coerceIn(0f, high - 1.001f)
            val row = gy.toInt()
            val part = gy - row
            for (x in 0 until columns) {
                val at = y * columns + x
                val grain = bayer8(x, y)
                var color = 0
                val drop = spray[at]
                if (drop > 0.25f + 0.5f * grain) {
                    color = if (drop > 0.7f + 0.5f * grain) light.foam else light.foamShade
                } else if (y >= firstRow) {
                    val d = between(distance, row * wide + lookAt[x * (LOOKS + 1)], lookPart[x * (LOOKS + 1)], part)
                    if (ty > sandTop[x]) {
                        color = ground(x, y, ty, d, light, grain)
                    } else if (d < 0f) {
                        color = inside(x, ty, d, at, row, part, light, grain)
                    } else if (d < farthest && ty > eyeY) {
                        color = behind(x, ty, d, light, grain)
                    }
                    if (color == 0 && ty > eyeY) color = bareSand(x, ty, light, grain)
                }
                if (y < quietRows && x < quietColumns && isQuiet(x, y, grain)) color = quiet(color, light)
                out[at] = color
            }
        }
    }

    /** Below the edge of the water: what comes back from its depth. [d] is how far the edge is, less than 0. */
    private fun inside(column: Int, y: Float, d: Float, at: Int, row: Int, part: Float, light: WaterLight, grain: Float): Int {
        val x = lookX[column * (LOOKS + 1)]
        // Foam at the front glass, with its lower side in the water
        if (d > -FOAM_DEEP_DP) {
            val white = lace(foamAt(x, y, 0f, ripples[column * (LOOKS + 1)]) * (1f + d / FOAM_DEEP_DP * 0.8f), x, 0f)
            if (white > 0.15f + 0.6f * grain) return if (white > 0.65f + 0.4f * grain) light.foam else light.foamShade
        }
        var l = between(lit, row * wide + lookAt[column * (LOOKS + 1)], lookPart[column * (LOOKS + 1)], part)
        // Bubbles throw the light back before the water can take from it
        val air = froth.airAt(x, y)
        if (air > 0f) l += (0.16f + 0.5f * l) * min(1f, air)
        if (bubbles[at] > 0.5f) l += 0.16f
        if (l > 1f && l - 1f > 0.5f * grain) return light.foamDeep
        // Low down one sees the sand that lies further back, and the water in between
        val up = sandTop[column] - y
        val back = (sandTop[column] - eyeY) * (1f - shrink[LOOKS])
        if (up < back) {
            val near = 1f - up / back
            if (near * near * min(0.25f + 1.4f * l, 0.85f) > 1f - grain) {
                val sun = sample(beam, x, sandTop[column] - pitch)
                val tone = floor((l * 0.55f + 0.14f + light.strength * 0.16f * min(sun, 2.4f)).coerceIn(0f, 0.999f) * (WaterLight.SANDS - 1) + grain * near).toInt()
                return light.sand[tone.coerceIn(0, WaterLight.SANDS - 1)]
            }
        }
        val tone = floor(l.coerceIn(0f, 0.999f) * (WaterLight.DEPTHS - 1) + grain).toInt()
        return light.deep[tone.coerceIn(0, WaterLight.DEPTHS - 1)]
    }

    /** The sand at the front glass, lit through the water over it. */
    private fun ground(column: Int, row: Int, y: Float, d: Float, light: WaterLight, grain: Float): Int {
        val top = sandTop[column]
        val deep = y - top
        val x = lookX[column * (LOOKS + 1)]
        val dark = fade(sample(under, x, top - pitch))
        val sun = sample(beam, x, top - pitch)
        val rough = grains[row % SAND_ROWS * columns + column]
        // Its upper edge catches the light
        val edge = if (deep < 2.2f) 0.16f else 0f
        val l = (0.40f + 0.46f * dark + light.strength * 0.34f * min(sun, 2.2f)) * exp(-deep / 30f) + rough + edge
        val tone = floor(l.coerceIn(0f, 0.999f) * (WaterLight.SANDS - 1) + grain).toInt().coerceIn(0, WaterLight.SANDS - 1)
        return if (d < RIPPLES_DP) light.sand[tone] else light.drySand[tone]
    }

    /** The top of the sand behind its edge, where the water has gone away from it. */
    private fun bareSand(column: Int, y: Float, light: WaterLight, grain: Float): Int {
        val up = sandTop[column] - y
        val back = (sandTop[column] - eyeY) * (1f - shrink[LOOKS])
        if (up < 0f || up > back) return 0
        val l = 0.80f - 0.35f * up / back + grains[(y / cell).toInt() % SAND_ROWS * columns + column] * 2f
        return light.drySand[floor(l * (WaterLight.SANDS - 1) + grain).toInt().coerceIn(0, WaterLight.SANDS - 1)]
    }

    /** White foam behind white words would hide them, so there it has little of its light. */
    fun keepQuiet(rightDp: Float, bottomDp: Float) {
        quietColumns = min(ceil(rightDp / cell).toInt(), columns)
        quietRows = min(ceil(bottomDp / cell).toInt(), rows)
    }

    private var quietColumns = 0
    private var quietRows = 0

    private fun isQuiet(x: Int, y: Int, grain: Float): Boolean =
        min(quietColumns - x, quietRows - y) * cell > QUIET_EDGE_DP * grain

    private fun quiet(color: Int, light: WaterLight): Int {
        if ((color shr 8 and 0xFF) < BRIGHT) return color
        // A quarter of it, and the rest the water it floats on
        val water = light.deep[WaterLight.DEPTHS / 2]
        return OPAQUE or ((color shr 2 and 0x3F3F3F) + (water shr 1 and 0x7F7F7F) + (water shr 2 and 0x3F3F3F))
    }

    /** How much foam there is: its patches have uneven edges, which the small waves pull to and fro. */
    private fun foamAt(x: Float, y: Float, z: Float, ripple: Float): Float = froth.foamAt(x + ripple * 5f, y, z)

    /** Fresh foam is a closed cover. As it gets less it tears into a net, and then into flecks. */
    private fun lace(amount: Float, x: Float, deep: Float): Float {
        if (amount <= 0.02f) return 0f
        val u = froth.origin(x) / HOLE_DP
        val v = deep / HOLE_DP
        val fine = FoamNet.at(u * 2.7f + 0.37f, v * 2.7f)
        val holes = FoamNet.at(u, v) * 0.65f + fine * 0.35f
        val much = min(amount, 1.3f)
        return smoothstep(holes - 0.16f, holes + 0.16f, much * (1.42f - 0.40f * much) * 1.25f - 0.12f) * (0.70f + 0.30f * (1f - fine))
    }

    /** Above the edge: the surface behind it, if the look meets it before the back glass. */
    private fun behind(column: Int, y: Float, front: Float, light: WaterLight, grain: Float): Int {
        val distance = surface.distance
        val looks = column * (LOOKS + 1)
        var before = max(front, 0.01f)
        var k = 1
        while (true) {
            if (before > (LOOKS - k + 1) * stride + RIPPLES_DP) return 0
            val gy = min((eyeY + (y - eyeY) / shrink[k]) / pitch, high - 1.001f)
            val row = gy.toInt()
            var d = between(distance, row * wide + lookAt[looks + k], lookPart[looks + k], gy - row) + ripples[looks + k]
            if (d < 0f) d += tatters(k.toFloat(), gy * pitch, lookAt[looks + k])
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
        val inTank = mirrored(x)

        // How the surface lies there: the large waves and the small ones on them
        val steepX = surface.slopeX(inTank, hitY) * if (inTank == x) 1f else -1f
        val steepY = surface.slopeY(inTank, hitY)
        val away = -1f / min(steepY, -0.25f)
        val small = ripples[looks + k - 1] + (ripples[looks + k] - ripples[looks + k - 1]) * before
        val amount = foamAt(inTank, hitY, z, small)
        val rise = (steepX * away).coerceIn(-2f, 2f)
        // Where water falls the foam on it hangs down the fall, and elsewhere it lies on the surface
        val falls = smoothstep(0.9f, 1.8f, abs(steepX) * away) * (hitY - tank.height * 0.4f)
        val white = lace(amount, inTank, z * THICK + falls)
        val deep = z * THICK
        val sx = -rise + 2f * rippleX(x, deep)
        val sz = 2.5f * rippleZ(x, deep)
        val sunAt = light.sunX * tank.width
        if (white > 0.15f + 0.6f * grain) {
            // The side towards the light is white, the other one takes the color of the sky
            val sunny = 0.62f - 0.55f * sx * ((sunAt - x) / tank.width).coerceIn(-1f, 1f) + 0.5f * sz + 0.35f * (white - 0.7f)
            return if (sunny > 0.38f + 0.3f * grain) light.foam else light.foamShade
        }
        var vx = eyeX - x
        var vy = hitY - eyeY
        var vz = -(EYE_AWAY + deep)
        val long = 1f / sqrt(vx * vx + vy * vy + vz * vz)
        vx *= long
        vy *= long
        vz *= long
        val n = 1f / sqrt(1f + sx * sx + sz * sz)
        val facing = ((-sx * vx + vy - sz * vz) * n).coerceIn(0f, 1f)
        val f = 1f - facing
        val fresnel = 0.02f + 0.98f * f * f * f * f * f
        val upward = abs(2f * facing * n - vy)
        val sky = mix(light.skyLow, light.skyHigh, min(upward, 1f))
        val water = light.bodyLight * (1.25f - 0.5f * z)
        val brightness = mix(water, sky * MIRRORS, min(1f, fresnel * 1.7f))
        if (light.strength > 0f) {
            val glint = glitter((x - sunAt) / EYE_AWAY, light, vy, vz, sx, sz)
            if (glint > 0.2f + 0.8f * grain) return if (glint > 0.9f + grain) light.glow else light.glowSoft
        }
        val tones = light.mirrorLight
        var i = 0
        while (i < tones.size - 2 && brightness > tones[i + 1]) i++
        val t = (brightness - tones[i]) / max(tones[i + 1] - tones[i], 0.004f)
        return if (t > 0.1f + 0.8f * grain) light.mirror[i + 1] else light.mirror[i]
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
            val there = min(eyeY + (y - eyeY) * (1f + (look - 1 + t) / LOOKS * THICK / EYE_AWAY), tank.height)
            val x = mirrored(lookX[at - 1] + (lookX[at] - lookX[at - 1]) * t)
            var d = sample(surface.distance, x, there)
            d += ripples[at - 1] + (ripples[at] - ripples[at - 1]) * t
            if (d < 0f) d += tatters(look - 1 + t, there, min((x / pitch).toInt(), wide - 1))
            if (d < 0f) return t
        }
        return -1f
    }

    /** Water that is thrown up does not fly as one sheet from the front to the back: it is torn into pieces. */
    private fun tatters(look: Float, y: Float, column: Int): Float {
        val above = sea[column] - KEEPS_DP - y
        if (above <= 0f) return 0f
        val deep = look / LOOKS * THICK
        return min(above / TORN_OVER_DP, 1f) * TORN_DP *
            (0.55f + WaterRipples.at(deep * 0.0135f + seconds * 0.05f, y * 0.0105f - seconds * 0.35f))
    }

    /** From the bottom up to the first air, and what is as narrow as a jet does not count. */
    private fun findSea() {
        val distance = surface.distance
        for (i in 0 until wide) {
            var j = high - 1
            // Below the sand there is no water
            while (j > 0 && distance[j * wide + i] >= 0f && j * pitch > sandTop[(i * pitch / cell).toInt().coerceIn(0, columns - 1)]) j--
            while (j > 0 && distance[j * wide + i] < 0f) j--
            tops[i] = j * pitch
        }
        for (i in 0 until wide) {
            // At a wall it looks inward, or a jet that climbs it would count twice
            val middle = i.coerceIn(JET_COLUMNS, wide - 1 - JET_COLUMNS)
            var sum = 0f
            for (k in middle - JET_COLUMNS..middle + JET_COLUMNS) sum += tops[k]
            sea[i] = sum / (2 * JET_COLUMNS + 1)
        }
    }

    /** The side walls of a full tank are mirrors to whoever looks through its front. */
    private fun mirrored(x: Float): Float = if (x < 0f) -x else if (x > tank.width) 2f * tank.width - x else x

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
    private fun ripple(x: Float, z: Float): Float {
        val deep = z * THICK
        val a = WaterRipples.at(x * LONG_X - seconds * 0.055f, deep * LONG_Z + seconds * 0.012f)
        val b = WaterRipples.at(x * SHORT_X + seconds * 0.043f + 0.4f, deep * SHORT_Z - seconds * 0.031f)
        return a * LONG_DP + b * SHORT_DP
    }

    /** How steep they are across. */
    private fun rippleX(x: Float, deep: Float): Float =
        WaterRipples.acrossAt(x * LONG_X - seconds * 0.055f, deep * LONG_Z + seconds * 0.012f) * (LONG_DP * LONG_X) +
            WaterRipples.acrossAt(x * SHORT_X + seconds * 0.043f + 0.4f, deep * SHORT_Z - seconds * 0.031f) * (SHORT_DP * SHORT_X)

    /** And into the tank. */
    private fun rippleZ(x: Float, deep: Float): Float =
        WaterRipples.alongAt(x * LONG_X - seconds * 0.055f, deep * LONG_Z + seconds * 0.012f) * (LONG_DP * LONG_Z) +
            WaterRipples.alongAt(x * SHORT_X + seconds * 0.043f + 0.4f, deep * SHORT_Z - seconds * 0.031f) * (SHORT_DP * SHORT_Z)

    private fun between(of: FloatArray, at: Int, tx: Float, ty: Float): Float {
        val a = of[at] + (of[at + 1] - of[at]) * tx
        val b = of[at + wide] + (of[at + wide + 1] - of[at + wide]) * tx
        return a + (b - a) * ty
    }

    private fun sample(of: FloatArray, x: Float, y: Float): Float {
        val gx = (x / pitch).coerceIn(0f, wide - 1.001f)
        val gy = (y / pitch).coerceIn(0f, high - 1.001f)
        val i = gx.toInt()
        val j = gy.toInt()
        return between(of, j * wide + i, gx - i, gy - j)
    }

    private fun fade(water: Float): Float = fades[min((water * (FADES / MOST_WATER_DP)).toInt(), FADES)]

    /** Sends the light of the sky and the rays of the sun down into the water. */
    private fun shine(light: WaterLight) {
        val distance = surface.distance
        for (i in 0 until wide) under[i] = if (distance[i] < 0f) pitch else 0f
        for (j in 1 until high) for (i in 0 until wide) {
            val at = j * wide + i
            // It comes from all of the sky, so from the sides too
            val l = under[at - wide - min(i, 3)]
            val r = under[at - wide + min(wide - 1 - i, 3)]
            val above = (l + under[at - wide] + r) * (1f / 3f)
            under[at] = if (distance[at] < 0f) above + pitch else above * 0.9f
        }
        beam.fill(0f)
        if (light.strength > 0f) {
            shed(light)
            soften()
        }
        for (at in lit.indices) lit[at] = 0.14f + 0.52f * fade(under[at]) + light.strength * 0.24f * min(beam[at], 1.9f)
    }

    private fun shed(light: WaterLight) {
        val distance = surface.distance
        // The first water from above, without single drops, and smooth: only waves gather light
        for (i in 0 until wide) {
            var j = 0
            while (j < high - 1 && distance[j * wide + i] > -1.5f) j++
            tops[i] = j * pitch
        }
        for (round in 0 until 6) {
            for (i in 0 until wide) {
                var sum = 0f
                for (k in -2..2) sum += tops[(i + k).coerceIn(0, wide - 1)]
                softTops[i] = sum / 5f
            }
            softTops.copyInto(tops)
        }
        val sideways = ((eyeX - light.sunX * tank.width) / tank.width).coerceIn(-1f, 1f) * WaterLight.cosOf(light.height)
        val inAir = asin(sideways.coerceIn(-0.95f, 0.95f))
        val keeps = exp(-pitch / BEAM_DP)
        val spare = (high * 0.7f).toInt()
        for (ray in -spare until wide + spare) {
            val i = ray.coerceIn(1, wide - 2)
            val turned = atan((tops[i + 1] - tops[i - 1]) / (2f * pitch))
            // From the surface's own upright
            val inWater = turned + asin((sin(inAir - turned) / 1.333f).coerceIn(-0.75f, 0.75f))
            val shift = tan(inWater.coerceIn(-1.2f, 1.2f))
            var at = ray.toFloat()
            var power = 1f
            for (j in (tops[i] / pitch).toInt().coerceIn(0, high - 1) until high) {
                if (at >= 0f && at < wide - 1f) {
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
        for (j in 0 until high) {
            val radius = 1 + j * 4 / high
            repeat(2) { soften(j * wide, radius) }
        }
    }

    private fun soften(row: Int, radius: Int) {
        for (i in 0 until wide) softTops[i] = beam[row + i]
        var sum = softTops[0] * radius
        for (i in 0..radius) sum += softTops[i]
        val per = 1f / (2 * radius + 1)
        for (i in 0 until wide) {
            beam[row + i] = sum * per
            sum += softTops[min(i + radius + 1, wide - 1)] - softTops[max(i - radius, 0)]
        }
    }

    /** Lays single drops, and now and then a larger bubble, on the cells they are seen in. */
    private fun scatter() {
        bubbles.fill(0f)
        spray.fill(0f)
        for (n in 0 until froth.count) {
            val kind = froth.kind[n]
            if (kind == WaterFroth.FOAM || (kind == WaterFroth.BUBBLE && froth.whole[n] < LARGE_FROM)) continue
            val s = 1f / (1f + froth.z[n] * THICK / EYE_AWAY)
            val x = (eyeX + (froth.x[n] - eyeX) * s) / cell
            val y = (eyeY + (froth.y[n] - eyeY) * s) / cell
            val to = if (kind == WaterFroth.SPRAY) spray else bubbles
            val amount = if (kind == WaterFroth.SPRAY) 0.9f else 0.6f
            val r = FLECK_DP / cell
            if (r <= 0.75f) {
                put(to, x.toInt(), y.toInt(), amount)
            } else {
                for (j in floor(y - r).toInt()..ceil(y + r).toInt()) for (i in floor(x - r).toInt()..ceil(x + r).toInt()) {
                    val dx = i + 0.5f - x
                    val dy = j + 0.5f - y
                    if (dx * dx + dy * dy < r * r) put(to, i, j, amount)
                }
            }
        }
    }

    private fun put(to: FloatArray, i: Int, j: Int, amount: Float) {
        if (i < 0 || i >= columns || j < 0 || j >= rows) return
        to[j * columns + i] = min(1.6f, to[j * columns + i] + amount)
    }

    private companion object {
        /** Looks into the depth of the tank, its thickness and the distance of the eye, dp. */
        const val LOOKS = 8
        const val THICK = 80f
        const val EYE_AWAY = 300f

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
        const val SAND_ROWS = 64
    }
}

/** A sheet of small waves that is the same again after every whole number, about -1 to 1. */
internal object WaterRipples {
    private const val SIZE = 64
    private const val LAST = SIZE - 1
    private const val KNOTS = 8
    private val sheet = FloatArray(SIZE * SIZE)

    /** How steep the sheet is, for a step of 1. */
    private val across: FloatArray
    private val along: FloatArray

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
    fun acrossAt(x: Float, y: Float): Float = read(across, x, y)
    fun alongAt(x: Float, y: Float): Float = read(along, x, y)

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

    private const val FAR = 64f
}
