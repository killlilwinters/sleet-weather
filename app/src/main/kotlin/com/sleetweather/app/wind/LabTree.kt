package com.sleetweather.app.wind

import android.content.Context
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.TreeWeather
import com.sleetweather.core.shaders.windtree.SnowFall
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * A wind, a season and snow for the wind card with its tree, set in the Display Lab in place of the forecast's.
 * No other card hears of them.
 */
internal data class LabTree(
    val windMs: Float = 8f,
    val gustMs: Float = 13f,
    val fromDeg: Float = 270f,
    val dayOfYear: Int = 197,
    /** 0..1 of what a tree can hold, and mm of water an hour. */
    val lies: Float = 0f,
    val fallsMm: Float = 0f,
    /** How many gusts have been sent. Not stored. */
    val sent: Int = 0
) {
    /** The card's own forecast: this wind now, a little less towards the evening, and then again as much. */
    fun on(snapshot: WeatherSnapshot): WeatherSnapshot = snapshot.copy(
        current = snapshot.current.copy(windSpeedMs = windMs, windGustMs = gustMs, windDirDeg = fromDeg),
        hourly = snapshot.hourly.mapIndexed { i, hour ->
            val share = 0.75f + 0.25f * cos(i * PI.toFloat() / 11f)
            hour.copy(
                windMs = (windMs * share).roundToInt(), windExactMs = windMs * share,
                gustMs = (gustMs * share).roundToInt(), gustExactMs = gustMs * share, windDirDeg = fromDeg
            )
        }
    )

    fun weather(snapshot: WeatherSnapshot) = TreeWeather(
        windMs, gustMs, fromDeg, snapshot.location.latitude.toFloat(), dayOfYear,
        if (lies <= 0f && fallsMm <= 0f) SnowFall.NONE else SnowFall(fallsMm, SNOW_C, lies, lies * DEEP_M)
    )

    fun text(): String = listOf(windMs, gustMs, fromDeg, dayOfYear, lies, fallsMm).joinToString(";")

    /** Kept over a restart, so that a wind can be lived with. */
    companion object {
        private const val FILE = "display_lab"
        private const val KEY = "tree"
        private const val SNOW_C = -5f
        private const val DEEP_M = 0.16f

        /** What to begin with, null for the forecast. An app without the lab does not even look for what one with it has [stored]. */
        fun first(hasLab: Boolean, stored: () -> String?): LabTree? = if (hasLab) of(stored()) else null

        fun of(text: String?): LabTree? {
            val parts = text?.split(";")?.mapNotNull(String::toFloatOrNull)?.takeIf { it.size == 6 && it.all(Float::isFinite) } ?: return null
            return LabTree(parts[0], parts[1], parts[2], parts[3].roundToInt().coerceIn(1, 365), parts[4], parts[5])
        }

        fun stored(context: Context): String? = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)

        fun store(context: Context, tree: LabTree?) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, tree?.text()).apply()
    }
}
