package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.abs
import kotlin.math.pow

/**
 * Everything the sky is drawn from, as numbers: one moment of the weather. A scene at rest fills it
 * with [set]; on the way from one scene to another [SkyTransition] fills it with values in between.
 *
 * What is yes or no in a scene is 0 or 1 here, so that it can be part of the way. One of these is
 * filled again for every picture: nothing is allocated for a new moment.
 */
internal class SkyFrame {
    var solarElevationDeg = 0f
    var cloudCover = 0f

    /** Rain, or snow where [isSnowing]. */
    var precip = 0f
    var wind = 0f

    /**
     * Where the air goes, m/s to the east and to the north, and how much faster it gets in gusts. For
     * [FallAround] alone: the clouds go by [wind]. All 0 where nobody knows the wind.
     */
    var airE = 0f
    var airN = 0f
    var gustsAbove = 0f

    /** What kind of snow it is, see [FallPhysics.wetness] and [FallPhysics.clumping]. */
    var snowWetness = 0f
    var snowClumping = 1f

    /** How much the sky looks like snow, a storm and fog. */
    var snow = 0f
    var storm = 0f
    var fog = 0f
    var lightningFlash = 0f
    var moonPhase = 0f

    /** See [nightClarity]. */
    var clarity = 0f

    /**
     * Whose stars these are, and how much of their light is there: stars of another place or hour take over
     * while none are lit. [nextStars] are those on the other side of such a change, to be made ready.
     */
    var stars = SkyPlace.NOWHERE
        private set
    var starLight = 1f
        private set
    var nextStars: SkyPlace? = null
        private set

    /** The sun or moon as in [SkyDisc]. [discShown] is how much of it the clouds leave to see. */
    var discX = SkyDisc.MOON_X
    var discY = SkyDisc.MOON_Y
    var discLight = 0f
    var discIsSun = false
    var discShown = 0f

    /** Brightness of the empty sky at the top and at the bottom, and the curve between them. */
    var glowTop = 0f
    var glowBottom = 0f
    var glowCurve = 1f

    /** [SkyRamp]: the six tones, and the same before a clear night darkens them. */
    val ramp = FloatArray(SkyRamp.SIZE)
    val plainRamp = FloatArray(SkyRamp.SIZE)

    /** False on the way between two scenes: lightning does not strike during a change. */
    var hasLightning = false

    /** What falls is snow. It changes over only while nothing falls. */
    val isSnowing: Boolean get() = snow > 0.5f

    /** Exactly the sky of [scene] at rest. */
    fun set(scene: WeatherSceneState) {
        val condition = scene.condition
        solarElevationDeg = scene.solarElevationDeg
        cloudCover = scene.cloudCover
        precip = scene.precipIntensity
        wind = scene.windSpeed
        setFall(scene)
        snow = if (condition.isSnow) 1f else 0f
        storm = if (condition.isStorm) 1f else 0f
        fog = if (condition.isFog) 1f else 0f
        lightningFlash = scene.lightningFlash
        moonPhase = scene.moonPhase
        clarity = nightClarity(scene)
        setStars(scene.seenFrom ?: SkyPlace.NOWHERE)
        hasLightning = condition.isStorm

        val open = SkyDisc.openness(cloudCover)
        discIsSun = !SkyDisc.isMoon(scene)
        discShown = if (SkyDisc.isShown(scene)) 1f else 0f
        if (discIsSun) {
            val asDay = SkyDisc.asDay(solarElevationDeg, SkyDisc.storminess(storm, precip, cloudCover, snow), fog)
            discX = SkyDisc.sunX(solarElevationDeg, open, asDay, scene.dayProgress)
            discY = SkyDisc.sunY(solarElevationDeg, open, asDay, scene.dayProgress)
            discLight = SkyDisc.sunLight(solarElevationDeg, open)
        } else {
            discX = SkyDisc.MOON_X
            discY = SkyDisc.MOON_Y
            discLight = SkyDisc.moonLight(solarElevationDeg, open, SkyDisc.isCalledNight(scene))
        }

        val glow = SkyGlow.of(solarElevationDeg, cloudCover, precip, snow, storm, fog)
        glowTop = SkyGlow.TOP[glow]
        glowBottom = SkyGlow.BOTTOM[glow]
        glowCurve = SkyGlow.CURVE[glow]

        val kind = SkyRamp.kindOf(condition)
        for (i in 0 until SkyRamp.SIZE) {
            ramp[i] = SkyRamp.tone(kind, i, clarity)
            plainRamp[i] = SkyRamp.tone(kind, i, 0f)
        }
    }

    /** The color of the empty sky as a whole, red, green and blue, into [out]. */
    fun meanTone(out: FloatArray) {
        out.fill(0f)
        for (look in 0 until TONE_LOOKS) {
            val height = look / (TONE_LOOKS - 1f)
            val light = mix(glowTop, glowBottom, height.pow(glowCurve)).coerceIn(0f, 1f) * (SkyRamp.TONES - 1)
            val i = light.toInt().coerceAtMost(SkyRamp.TONES - 2)
            for (k in 0..2) out[k] += mix(ramp[i * 3 + k], ramp[i * 3 + 3 + k], light - i) / TONE_LOOKS
        }
    }

    private fun setStars(place: SkyPlace) {
        stars = place
        starLight = 1f
        nextStars = null
    }

    /** The stars between two scenes, [k] of the way. A day has none, so there it is the other one's all the way. */
    fun setStarsBetween(a: WeatherSceneState, b: WeatherSceneState, k: Float) {
        val from = a.seenFrom ?: SkyPlace.NOWHERE
        val to = b.seenFrom ?: SkyPlace.NOWHERE
        when {
            from == to -> setStars(from)
            SkyDisc.isMoon(a) != SkyDisc.isMoon(b) -> setStars(if (SkyDisc.isMoon(a)) from else to)
            else -> {
                stars = if (k < 0.5f) from else to
                nextStars = if (k < 0.5f) to else from
                starLight = abs(1f - 2f * k)
            }
        }
    }

    /** The wind and the kind of snow of [scene]. */
    private fun setFall(scene: WeatherSceneState) {
        airE = airEastOf(scene)
        airN = airNorthOf(scene)
        gustsAbove = gustsAboveOf(scene)
        snowWetness = wetnessOf(scene)
        snowClumping = clumpingOf(scene)
    }

    /** The same between two scenes, [k] of the way. */
    fun setFallBetween(a: WeatherSceneState, b: WeatherSceneState, k: Float) {
        airE = mix(airEastOf(a), airEastOf(b), k)
        airN = mix(airNorthOf(a), airNorthOf(b), k)
        gustsAbove = mix(gustsAboveOf(a), gustsAboveOf(b), k)
        snowWetness = mix(wetnessOf(a), wetnessOf(b), k)
        snowClumping = mix(clumpingOf(a), clumpingOf(b), k)
    }

    fun copyFrom(other: SkyFrame) {
        solarElevationDeg = other.solarElevationDeg
        cloudCover = other.cloudCover
        precip = other.precip
        wind = other.wind
        airE = other.airE
        airN = other.airN
        gustsAbove = other.gustsAbove
        snowWetness = other.snowWetness
        snowClumping = other.snowClumping
        snow = other.snow
        storm = other.storm
        fog = other.fog
        lightningFlash = other.lightningFlash
        moonPhase = other.moonPhase
        clarity = other.clarity
        stars = other.stars
        starLight = other.starLight
        nextStars = other.nextStars
        discX = other.discX
        discY = other.discY
        discLight = other.discLight
        discIsSun = other.discIsSun
        discShown = other.discShown
        glowTop = other.glowTop
        glowBottom = other.glowBottom
        glowCurve = other.glowCurve
        other.ramp.copyInto(ramp)
        other.plainRamp.copyInto(plainRamp)
        hasLightning = other.hasLightning
    }

    /**
     * A plain way from [from] to [to], [k] of it done, for the rare change that cannot be staged: one
     * that starts in the middle of another, and every change under Reduce Motion. Everything moves
     * together, except that the sun or moon fades out where it is and in where it will be, and that
     * rain and snow change over while nothing falls.
     */
    fun setBetween(from: SkyFrame, to: SkyFrame, k: Float) {
        if (k <= 0f) return copyFrom(from)
        if (k >= 1f) return copyFrom(to)
        solarElevationDeg = mix(from.solarElevationDeg, to.solarElevationDeg, k)
        cloudCover = mix(from.cloudCover, to.cloudCover, k)
        wind = mix(from.wind, to.wind, k)
        airE = mix(from.airE, to.airE, k)
        airN = mix(from.airN, to.airN, k)
        gustsAbove = mix(from.gustsAbove, to.gustsAbove, k)
        snowWetness = mix(from.snowWetness, to.snowWetness, k)
        snowClumping = mix(from.snowClumping, to.snowClumping, k)
        storm = mix(from.storm, to.storm, k)
        fog = mix(from.fog, to.fog, k)
        moonPhase = mix(from.moonPhase, to.moonPhase, k)
        clarity = mix(from.clarity, to.clarity, k)
        if (from.stars == to.stars) {
            stars = to.stars
            starLight = mix(from.starLight, to.starLight, k)
            nextStars = to.nextStars
        } else {
            stars = if (k < 0.5f) from.stars else to.stars
            starLight = if (k < 0.5f) from.starLight * (1f - 2f * k) else to.starLight * (2f * k - 1f)
            nextStars = if (k < 0.5f) to.stars else to.nextStars
        }
        // Interrupted swipes and Reduce Motion also switch bodies at zero light.
        discShown = when {
            from.discIsSun == to.discIsSun -> mix(from.discShown, to.discShown, k)
            k < 0.5f -> from.discShown
            else -> to.discShown
        }
        glowTop = mix(from.glowTop, to.glowTop, k)
        glowBottom = mix(from.glowBottom, to.glowBottom, k)
        glowCurve = mix(from.glowCurve, to.glowCurve, k)
        for (i in 0 until SkyRamp.SIZE) {
            ramp[i] = mix(from.ramp[i], to.ramp[i], k)
            plainRamp[i] = mix(from.plainRamp[i], to.plainRamp[i], k)
        }
        lightningFlash = 0f
        hasLightning = false

        if (from.isSnowing == to.isSnowing) {
            snow = mix(from.snow, to.snow, k)
            precip = mix(from.precip, to.precip, k)
        } else {
            snow = if (k < 0.5f) from.snow else to.snow
            precip = if (k < 0.5f) from.precip * (1f - smoothstep(0f, 0.4f, k)) else to.precip * smoothstep(0.6f, 1f, k)
        }

        val staysPut = from.discIsSun == to.discIsSun &&
            abs(from.discX - to.discX) < SAME_PLACE && abs(from.discY - to.discY) < SAME_PLACE
        if (staysPut) {
            discIsSun = to.discIsSun
            discX = mix(from.discX, to.discX, k)
            discY = mix(from.discY, to.discY, k)
            discLight = mix(from.discLight, to.discLight, k)
        } else {
            val disc = if (k < 0.5f) from else to
            discIsSun = disc.discIsSun
            discX = disc.discX
            discY = disc.discY
            discLight = if (k < 0.5f) from.discLight * (1f - smoothstep(0f, 0.5f, k)) else to.discLight * smoothstep(0.5f, 1f, k)
        }
    }

    private companion object {
        /** From the top of the sky down to its foot. */
        const val TONE_LOOKS = 5

        /** Closer than this, a disc is moved; further, it fades out and in. Fractions of the window. */
        const val SAME_PLACE = 0.03f

        // Without a direction there is no wind to turn into, and without a temperature snow is dry
        fun speedOf(scene: WeatherSceneState): Float =
            if (scene.windFromDeg == null) 0f else (scene.windMs ?: 0f).coerceIn(0f, FallScales.MOST_WIND)

        fun airEastOf(scene: WeatherSceneState): Float = FallPhysics.airEast(speedOf(scene), scene.windFromDeg ?: 0f)
        fun airNorthOf(scene: WeatherSceneState): Float = FallPhysics.airNorth(speedOf(scene), scene.windFromDeg ?: 0f)
        fun gustsAboveOf(scene: WeatherSceneState): Float {
            val speed = speedOf(scene)
            return scene.gustMs?.let { (it - speed).coerceAtLeast(0f) } ?: (speed * FallScales.GUSTS_ABOVE)
        }

        fun wetnessOf(scene: WeatherSceneState): Float =
            scene.tempC?.let { FallPhysics.wetness(it, scene.humidityPct?.toFloat()) } ?: 0f

        fun clumpingOf(scene: WeatherSceneState): Float = scene.tempC?.let(FallPhysics::clumping) ?: 1f
    }
}

/**
 * How bright the empty sky is from top to bottom: one of three gradients, chosen as the shader used
 * to choose it for each pixel. A sky between two scenes mixes their numbers.
 */
internal object SkyGlow {
    const val DIM = 0
    const val DAY = 1
    const val LOW_LIGHT = 2

    val TOP = floatArrayOf(0.18f, 0.20f, 0.26f)
    val BOTTOM = floatArrayOf(0.46f, 0.62f, 0.72f)
    val CURVE = floatArrayOf(0.82f, 0.85f, 0.78f)

    fun of(elevation: Float, cover: Float, precip: Float, snow: Float, storm: Float, fog: Float): Int {
        val isDay = smoothstep(-6f, 16f, elevation)
        val isSunset = (1f - smoothstep(10f, 26f, abs(elevation - 4f))) * (1f - smoothstep(0.55f, 0.85f, cover))
        val storminess = SkyDisc.storminess(storm, precip, cover, snow)
        return when {
            isSunset > 0.25f || fog > 0.25f -> LOW_LIGHT
            isDay > 0.5f && storminess < 0.4f && snow < 0.4f && fog < 0.4f -> DAY
            else -> DIM
        }
    }
}
