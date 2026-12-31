package com.sleetweather.app.wear

import android.content.Context
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos

/**
 * Which day the card of what to wear is for: the city's own forecast, or in the Display Lab a day made up for
 * the clothes it needs, under a sky that suits it. No other card hears of such a day.
 */
internal enum class LabWear(
    val label: String,
    val sky: WeatherCondition? = null,
    /** Felt temperature: its mean, how far it goes from that, and the hour it is highest at. */
    private val mean: Float = 0f,
    private val swing: Float = 0f,
    private val from: Int = 12,
    private val mm: List<Float> = emptyList(),
    private val windMs: Float = 3f,
    private val uvPeak: Float = 2f
) {
    FORECAST("Forecast"),
    HOT("Hot", WeatherCondition.CLEAR_DAY, 29f, 5.5f, uvPeak = 10f),
    HEAT("Great heat", WeatherCondition.CLEAR_DAY, 36f, 3f, uvPeak = 9f),
    MILD("Mild", WeatherCondition.PARTLY_CLOUDY_NIGHT, 16.4f, 1.8f, from = 19),
    CHILLY("Chilly", WeatherCondition.PARTLY_CLOUDY_NIGHT, 9.6f, 1f, from = 19),
    WINDY("Cool, windy", WeatherCondition.CLEAR_DAY, 9.6f, 2f, from = 11, windMs = 9.5f),
    RAIN("Rain", WeatherCondition.HEAVY_RAIN, 16.2f, 1.6f, from = 14, mm = listOf(3.1f, 4.4f, 8.2f, 3f, 0.6f), windMs = 5f),
    SNOW("Snow", WeatherCondition.SNOW, -4.5f, 2.2f, from = 9, mm = listOf(1.1f, 1.4f, 1.6f, 0.9f, 0.4f)),
    FROST("Hard frost", WeatherCondition.CLEAR_NIGHT, -14f, 4f, from = 21, windMs = 6f),
    CHANGE("Cold to warm", WeatherCondition.CLEAR_DAY, 14.6f, 9f, from = 8, uvPeak = 6.4f),
    LATER("Rain later", WeatherCondition.PARTLY_CLOUDY_NIGHT, 16.4f, 1.9f, mm = listOf(0f, 0f, 0f, 0f, 1.2f, 1.8f, 0.7f));

    fun plan(snapshot: WeatherSnapshot, demoHours: List<HourlyForecastItem>?, words: WearWords): WearPlan {
        if (this != FORECAST) return WearPlan(
            List(WearPlan.HOURS) { i ->
                val hour = (from + i) % 24
                val rain = mm.getOrElse(i) { 0f }
                val sun = cos((hour - 13f) * PI.toFloat() / 14f).coerceAtLeast(0f)
                WearHour(
                    (from + i) * 3600L, mean + swing * cos((hour - 15f) * PI.toFloat() / 12f), rain, this == SNOW && rain > 0f, windMs,
                    uvPeak * sun * sun, isOpenSky = rain == 0f
                )
            },
            ZoneId.of("UTC"), words
        )
        if (demoHours == null) return WearMemory.ofTheCard.plan(snapshot, words)
        // The samples of a demo sky know no felt temperature and no hours
        val first = snapshot.hourly.firstOrNull()?.epochSec ?: 0L
        return WearPlan(
            demoHours.take(WearPlan.HOURS).mapIndexed { i, h -> WearHour(first + i * 3600L, h.feelsLikeC ?: h.tempC.toFloat(), h.precipMm, h.isSnow, h.windExactMs ?: h.windMs.toFloat(), h.uvIndex, h.precipMm == 0f) }
                .ifEmpty { listOf(WearPlan.nothingBut(null)) },
            ZoneId.of(snapshot.location.timezoneId), words
        )
    }

    /** Kept over a restart, so that a day can be lived with. */
    companion object {
        private const val FILE = "display_lab"
        private const val KEY = "wear"

        /** What to begin with. An app without the lab does not even look for what one with it has [stored]. */
        fun first(hasLab: Boolean, stored: () -> String?): LabWear =
            if (hasLab) stored().let { name -> entries.firstOrNull { it.name == name } } ?: FORECAST else FORECAST

        fun stored(context: Context): String? = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)

        fun store(context: Context, wear: LabWear) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, wear.name).apply()
    }
}
