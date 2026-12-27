package com.sparkweather.core.shaders

import com.sparkweather.core.shaders.WaterOptics.BEAM_DP
import com.sparkweather.core.shaders.WaterOptics.DIFFUSE_DP
import com.sparkweather.core.shaders.WaterOptics.EYE_AT
import com.sparkweather.core.shaders.WaterOptics.FADES
import com.sparkweather.core.shaders.WaterOptics.FOAM_DEEP_DP
import com.sparkweather.core.shaders.WaterOptics.GAP_POINTS
import com.sparkweather.core.shaders.WaterOptics.JET_COLUMNS
import com.sparkweather.core.shaders.WaterOptics.LEAST_SAND_DP
import com.sparkweather.core.shaders.WaterOptics.LONG_DP
import com.sparkweather.core.shaders.WaterOptics.LONG_X
import com.sparkweather.core.shaders.WaterOptics.LONG_Z
import com.sparkweather.core.shaders.WaterOptics.MARKS_DP
import com.sparkweather.core.shaders.WaterOptics.MOST_FROM_SAND
import com.sparkweather.core.shaders.WaterOptics.MOST_WATER_DP
import com.sparkweather.core.shaders.WaterOptics.RIPPLES_DP
import com.sparkweather.core.shaders.WaterOptics.SAND_REACHES
import com.sparkweather.core.shaders.WaterOptics.SAND_SENDS
import com.sparkweather.core.shaders.WaterOptics.SHORT_DP
import com.sparkweather.core.shaders.WaterOptics.SHORT_X
import com.sparkweather.core.shaders.WaterOptics.SHORT_Z
import com.sparkweather.core.shaders.WaterOptics.SOFTER_DP
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * The water of a [WaterTank] at one moment, as it is seen and how light goes through it, at the points
 * of its surface's grid: all that does not depend on how fine the picture of it is.
 *
 * Into the water light goes as it really does: each ray of the sun is bent where it meets the surface
 * (Snell), so under a crest they come together and under a trough apart, and on its way down the water
 * takes from it (Beer and Lambert). A shader cannot do that, since a ray does not know where it will end.
 */
class WaterField(private val tank: WaterTank, private val surface: WaterSurface, internal val froth: WaterFroth) {
    // The points of the grid: so many in a row, of which only some are in the tank now
    internal val wide = surface.columns
    internal val high = surface.rows
    internal val pitch = surface.pitch
    internal var points = wide
        private set
    internal var topPoint = 0
        private set

    /** Distance to the surface, less than 0 in the water. The water itself may move on while it is painted. */
    internal val skin = FloatArray(wide * high)
    internal var width = tank.width
        private set
    internal var middle = 0f
        private set
    internal var travelled = 0f
        private set

    /** How much water light from all of the sky has come through at each point, dp. */
    internal val under = FloatArray(wide * high)

    /** The rays of the sun there, 1 below a level surface. */
    internal val beam = FloatArray(wide * high)

    /** How bright the water is there. */
    internal val lit = FloatArray(wide * high)
    private val tops = FloatArray(wide)
    private val softTops = FloatArray(wide)

    /** What water leaves of the light, by how much of it there is. */
    private val fades = FloatArray(FADES + 1) { exp(-it / FADES.toFloat() * MOST_WATER_DP / DIFFUSE_DP) }

    /** The top of the sea itself, dp: what is far above it has been thrown there. */
    internal val sea = FloatArray(wide)

    /** The highest water at each point, thrown or not. */
    internal val crowns = FloatArray(wide)
    internal var eyeX = 0f
        private set
    internal var eyeY = 0f
        private set

    /** Where the sun or moon stands, dp in the tank. */
    internal var sunAt = 0f
        private set
    internal var seconds = 0f
        private set

    /** Takes over the present size of the tank. */
    fun frame() {
        points = surface.points
        topPoint = surface.top
        width = tank.width
        middle = tank.top + tank.height * 0.4f
        eyeX = tank.width / 2f
        eyeY = tank.top + tank.height * EYE_AT
        travelled = tank.travelled
    }

    /** After [frame]. The sun or moon stands at [sunX], as a share of the tank's width; it can be outside. */
    fun prepare(light: WaterLight, sunX: Float, seconds: Float) {
        sunAt = sunX * width
        this.seconds = seconds
        surface.distance.copyInto(skin, topPoint * wide, topPoint * wide)
        closeGaps()
        findSea()
        shine(light)
        froth.gather()
        glow()
    }

    /** Where the sand begins: over the bed of the tank, with the marks waves leave in it. */
    internal fun sandAt(x: Float): Float {
        val inTank = mirrored(x)
        val place = inTank + travelled
        val marks = abs(((place / MARKS_DP + 0.8f * WaterRipples.at(place * 0.004f, 0.3f)) % 1f + 1f) % 1f - 0.4f) * 2.6f
        return tank.groundAt(inTank) - LEAST_SAND_DP + marks + 1.6f * WaterRipples.at(place * 0.0031f, 0.7f)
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

    /** The side walls of a full tank are mirrors to whoever looks through its front. */
    internal fun mirrored(x: Float): Float = if (x < 0f) min(-x, width) else if (x > width) max(2f * width - x, 0f) else x

    /** Small waves on the large ones, dp. */
    internal fun ripple(x: Float, deep: Float): Float {
        val a = WaterRipples.at(x * LONG_X - seconds * 0.055f, deep * LONG_Z + seconds * 0.012f)
        val b = WaterRipples.at(x * SHORT_X + seconds * 0.043f + 0.4f, deep * SHORT_Z - seconds * 0.031f)
        return a * LONG_DP + b * SHORT_DP
    }

    internal fun sample(of: FloatArray, x: Float, y: Float): Float {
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

    internal fun fade(water: Float): Float = fades[min((water * (FADES / MOST_WATER_DP)).toInt(), FADES)]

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
        for (i in 0 until points) {
            val sand = tank.groundAt(i * pitch) - LEAST_SAND_DP
            tops[i] = sand
            softTops[i] = SAND_SENDS * fade(under[min((sand / pitch).toInt(), high - 1) * wide + i])
        }
        for (j in topPoint until high) for (i in 0 until points) {
            val at = j * wide + i
            val own = 0.14f + 0.52f * fade(under[at]) + light.strength * 0.24f * min(beam[at], 1.9f)
            // And what comes back up from the sand
            val fromSand = softTops[i] * fade(max(tops[i] - j * pitch, 0f) * SAND_REACHES)
            lit[at] = min(own + fromSand, max(own, MOST_FROM_SAND))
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
}
