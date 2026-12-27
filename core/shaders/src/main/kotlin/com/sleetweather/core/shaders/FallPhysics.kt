package com.sleetweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * What rain and snow do, as numbers from cloud physics: how large drops are and how many, how fast
 * they fall, what of the wind they follow, what reaches a pane of glass and how hard.
 *
 * SI units, except that sizes of drops and flakes are in mm and rates in mm of water an hour.
 * Everything here is what is measured outdoors. Where a small window needs something else, that is a
 * scale with a name and a reason, and stands in [FallScales].
 *
 * The world is fixed: x to the east, y to the north, z up. A wind is named by where it comes FROM,
 * so the air moves to the other side.
 */
internal object FallPhysics {
    const val G = 9.81f

    // ------------------------------------------------------------------------------------- Rain

    /**
     * Raindrops of a size are `N0 e^(-Λ D)` per m³ and m of diameter, with Λ = [slope] falling as it
     * rains harder: heavier rain has larger drops. This is N0, in 1/(m³ mm). Drizzle has many more
     * small ones and a thunderstorm fewer and larger ones than steady rain (Marshall and Palmer;
     * Joss and others for the two ends), and there is no line between the three.
     */
    fun rainN0(mmPerHour: Float): Float = exp(ofKind(mmPerHour, ln(3.0e4f), ln(8.0e3f), ln(1.4e3f)))

    /** Λ in 1/mm. */
    fun rainSlope(mmPerHour: Float): Float =
        ofKind(mmPerHour, 5.7f, 4.1f, 3.0f) * max(mmPerHour, 0.02f).pow(-0.21f)

    private fun ofKind(mmPerHour: Float, drizzle: Float, steady: Float, storm: Float): Float {
        val rate = ln(max(mmPerHour, 0.02f))
        val fromDrizzle = SkyMath.smoothstep(ln(0.2f), ln(1f), rate)
        val toStorm = SkyMath.smoothstep(ln(20f), ln(75f), rate)
        return SkyMath.mix(SkyMath.mix(drizzle, steady, fromDrizzle), storm, toStorm)
    }

    /** Terminal speed of a raindrop, m/s: Atlas and others 1973, with its straight part for small drops. */
    fun rainFallSpeed(mm: Float): Float = when {
        mm <= 0.03f -> 0f
        mm < 0.6f -> 4.323f * (mm - 0.03f)
        else -> 9.65f - 10.3f * exp(-0.6f * mm)
    }

    /** A larger drop than this breaks up on its way down. */
    const val LARGEST_DROP_MM = 5.5f

    // ------------------------------------------------------------------------------------- Snow

    /**
     * The temperature of a wet thermometer (Stull 2011), °C. It decides whether falling snow melts:
     * dry air cools a flake, so at 50% humidity snow stays dry up to 4 °C. Without a humidity the
     * air counts as full, as it nearly is when it snows.
     */
    fun wetBulbC(airC: Float, humidityPct: Float?): Float {
        val rh = (humidityPct ?: return airC).coerceIn(5f, 99f)
        return airC * atan(0.151977f * sqrt(rh + 8.313659f)) + atan(airC + rh) - atan(rh - 1.676331f) +
            0.00391838f * rh.pow(1.5f) * atan(0.023101f * rh) - 4.686035f
    }

    /** 0 for dry snow, 1 for wet and sticky. In between it is getting damp, and nothing switches. */
    fun wetness(airC: Float, humidityPct: Float?): Float = SkyMath.smoothstep(-0.6f, 1.2f, wetBulbC(airC, humidityPct))

    /**
     * How large flakes are, as a share of those at -5 °C. Just below freezing they stick together in
     * the air; in hard frost single crystals come down.
     */
    fun clumping(airC: Float): Float =
        SkyMath.mix(0.6f, 1f, SkyMath.smoothstep(-14f, -7f, airC)) + 0.35f * SkyMath.smoothstep(-4f, 0f, airC)

    /**
     * Terminal speed of a flake, m/s. A dry aggregate of any size falls at about 1 m/s and a wet one
     * half as fast again to twice that.
     */
    fun snowFallSpeed(mm: Float, wetness: Float): Float =
        SkyMath.mix(0.80f * max(mm, 0.3f).pow(0.16f), 1.1f * max(mm, 0.3f).pow(0.2f), wetness)

    /** Diameter in mm of the drop a flake melts to: it is mostly air, the larger the more (Brandes 2007). */
    fun meltedMm(mm: Float): Float = 0.5625f * max(mm, 0.1f).pow(0.693f)

    /** Flakes by melted diameter (Sekhon and Srivastava 1970), as for rain: N0 in 1/(m³ mm) and Λ in 1/mm. */
    fun snowN0(mmPerHour: Float): Float = 2.5e3f * max(mmPerHour, 0.02f).pow(-0.94f)
    fun snowSlope(mmPerHour: Float): Float = 2.29f * max(mmPerHour, 0.02f).pow(-0.45f)

    // ------------------------------------------------------------------------------------- Wind

    /**
     * How long anything falling takes to follow a gust, s: as long as it would take to fall its own
     * terminal speed. A flake follows at once, a large drop nearly a second later.
     */
    fun followsAfter(fallSpeed: Float): Float = fallSpeed / G

    /** To the east and to the north, for a wind from [fromDeg], clockwise from north. */
    fun airEast(speed: Float, fromDeg: Float): Float = -speed * kotlin.math.sin(fromDeg * RAD)
    fun airNorth(speed: Float, fromDeg: Float): Float = -speed * kotlin.math.cos(fromDeg * RAD)

    // ------------------------------------------------------------------------------------- A pane

    /**
     * How much of the air's fall goes into a pane: rain through a level m² is 1. The pane's outside
     * looks to [azimuthDeg] and leans [tiltDeg] from facing the sky (0) by upright (90) to the ground.
     * Never negative: what comes from behind hits the other side.
     */
    fun catchRatio(fallSpeed: Float, wind: Float, windFromDeg: Float, tiltDeg: Float, azimuthDeg: Float): Float {
        val a = tiltDeg * RAD
        val across = wind / fallSpeed * kotlin.math.sin(a) * kotlin.math.cos((azimuthDeg - windFromDeg) * RAD)
        return max(0f, kotlin.math.cos(a) + across)
    }

    /**
     * The share of what flies at a pane [halfWidth] m across that is not carried around it by the
     * air. Nearly all rain and snow on something as small as a phone, and hardly any fog.
     */
    fun collected(fallSpeed: Float, speed: Float, halfWidth: Float): Float {
        val stokes = followsAfter(fallSpeed) * speed / halfWidth
        val share = stokes / (stokes + 0.5f)
        return share * share
    }

    // ------------------------------------------------------------------------- Behind somebody's back

    /** Shoulders, and how far the still air behind them reaches: one and a half times as far. */
    const val BODY_WIDTH = 0.45f
    const val WAKE_LENGTH = 0.68f

    /** The phone is held this far in front of the body, whose head ends this far above the eyes. */
    const val HELD_AT = 0.35f
    const val ABOVE_EYES = 0.13f

    /**
     * How straight something flies past a body in the [wind]: near 1 it keeps its line and the shelter
     * has a sharp edge, near 0 it is drawn into the swirl behind it. By the Stokes number of the wake,
     * whose eddies come 0.2 wind / width times a second. A drop of 2 mm is crisp, a flake is not.
     */
    fun crispness(fallSpeed: Float, wind: Float): Float {
        val response = fallSpeed * fallSpeed / (G * max(max(fallSpeed, wind), 0.1f))
        val stokes = response * 0.2f * max(wind, 0f) / BODY_WIDTH
        // No wind, no wake: then everything falls straight
        val still = 1f - SkyMath.smoothstep(0.3f, 1.5f, wind)
        return max(stokes / (stokes + 0.25f), still)
    }

    /**
     * The share of what passes a body that is drawn in, carried round and brought back against the
     * wind. All three take something light: most dry flakes do, a few of the wet ones and
     * the finest drizzle, but no drop that would be seen on the glass.
     */
    fun swirls(fallSpeed: Float, wind: Float): Float = 1f - SkyMath.smoothstep(0.1f, 0.4f, crispness(fallSpeed, wind))

    /**
     * Whether the body stands in the way of what is now at ([right], [up], [ahead]) of the eyes and
     * flies ([vRight], [vUp], [vAhead]), all level with the ground and in m and m/s: 1 in its lee, 0
     * outside, with an edge as soft as a sleeve. Only what comes from behind the viewer can be.
     */
    fun inLee(right: Float, up: Float, ahead: Float, vRight: Float, vUp: Float, vAhead: Float): Float {
        if (vAhead <= 0.05f) return 0f
        val since = (ahead + HELD_AT) / vAhead
        val side = abs(right - vRight * since)
        val height = up - vUp * since
        return (1f - SkyMath.smoothstep(BODY_WIDTH * 0.5f - EDGE, BODY_WIDTH * 0.5f + EDGE, side)) *
            (1f - SkyMath.smoothstep(ABOVE_EYES - EDGE, ABOVE_EYES + EDGE, height))
    }

    private const val EDGE = 0.05f

    // ----------------------------------------------------------------------------------- A hit

    /** A drop hitting dry glass splashes from this speed straight on, m/s: 7.9 for 1 mm, 4.6 for 3 mm. */
    fun splashesFrom(mm: Float): Float = 7.9f / sqrt(max(mm, 0.1f))

    /** The push of a drop, mg m/s: its mass times the speed at which it meets the glass. */
    fun push(mm: Float, speed: Float): Float = (PI / 6).toFloat() * mm * mm * mm * speed

    /**
     * The share of flakes that stay where they land. Wet snow does, less so the harder it is blown;
     * dry snow bounces off, and hardly any of it stays above 2 m/s.
     */
    fun sticks(speed: Float, wetness: Float): Float {
        val dry = 0.4f * (1f - SkyMath.smoothstep(0.6f, 2.4f, speed)) + 0.02f
        val wet = min(1f, 1f / max(speed, 0.1f))
        return SkyMath.mix(dry, max(wet, dry), wetness)
    }

    private const val RAD = (PI / 180.0).toFloat()
}
