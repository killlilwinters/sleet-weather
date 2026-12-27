package com.sleetweather.core.model

import kotlin.math.exp
import kotlin.math.ln

/**
 * How hard it rains or snows: between mm of water an hour, which the forecast gives, and the share
 * from 0 to 1 that the sky works with ([WeatherSceneState.precipIntensity]).
 *
 * Rain covers four powers of ten, and an eye or a hand tells the double from the single, not 41 mm
 * from 40. So the share grows with the logarithm of the rate: every step from drizzle to cloudburst
 * is seen, and none is a state of its own. It is one curve both ways, so whoever has the share also
 * knows the millimeters.
 *
 * Half is weather of medium strength, [HALF_RAIN] or [HALF_SNOW], which is what the look of rain and
 * snow is tuned at. Snow is counted as water too: 1 mm of it is about 7 mm of snow on the ground.
 */
object FallRate {
    /** Where light rain ends, mm/h. */
    const val HALF_RAIN = 2.5f
    const val HALF_SNOW = 1f

    /** A cloudburst and the heaviest snowfall. A window holds no more than that, so more counts as this. */
    const val MOST_RAIN = 50f
    const val MOST_SNOW = 10f

    /** Less than this is not falling: models leave such crumbs in dry weather. */
    const val NOTHING = 0.02f

    fun share(mmPerHour: Float, isSnow: Boolean): Float {
        if (!(mmPerHour > NOTHING)) return 0f
        val unit = unit(isSnow)
        return (ln(1f + mmPerHour / unit) / ln(1f + most(isSnow) / unit)).coerceAtMost(1f)
    }

    fun mmPerHour(share: Float, isSnow: Boolean): Float {
        if (!(share > 0f)) return 0f
        val unit = unit(isSnow)
        return unit * (exp(share.coerceAtMost(1f) * ln(1f + most(isSnow) / unit)) - 1f)
    }

    private fun most(isSnow: Boolean) = if (isSnow) MOST_SNOW else MOST_RAIN

    /** Puts the half where it belongs: (1 + half / unit)² = 1 + most / unit. */
    private fun unit(isSnow: Boolean): Float {
        val half = if (isSnow) HALF_SNOW else HALF_RAIN
        return half * half / (most(isSnow) - 2f * half)
    }
}
