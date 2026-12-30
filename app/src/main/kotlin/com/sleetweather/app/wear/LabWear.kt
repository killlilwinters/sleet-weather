package com.sleetweather.app.wear

import android.content.Context
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos

/**
 * What the study of what to wear shows, chosen in the Display Lab: the city's own forecast, or a day made up
 * for the clothes it needs, under a sky that suits it. No other card hears of such a day.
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
    MILD("Mild", WeatherCondition.PARTLY_CLOUDY_NIGHT, 16.4f, 1.8f, from = 19),
    WINDY("Cool, windy", WeatherCondition.CLEAR_DAY, 9.6f, 2f, from = 11, windMs = 9.5f),
    RAIN("Rain", WeatherCondition.HEAVY_RAIN, 16.2f, 1.6f, from = 14, mm = listOf(3.1f, 4.4f, 8.2f, 3f, 0.6f), windMs = 5f),
    SNOW("Snow", WeatherCondition.SNOW, -4.5f, 2.2f, from = 9, mm = listOf(1.1f, 1.4f, 1.6f, 0.9f, 0.4f)),
    FROST("Hard frost", WeatherCondition.CLEAR_NIGHT, -14f, 4f, from = 21, windMs = 6f),
    CHANGE("Cold to warm", WeatherCondition.CLEAR_DAY, 14.6f, 9f, from = 8, uvPeak = 6.4f),
    LATER("Rain later", WeatherCondition.PARTLY_CLOUDY_NIGHT, 16.4f, 1.9f, mm = listOf(0f, 0f, 0f, 0f, 1.2f, 1.8f, 0.7f));

    fun plan(snapshot: WeatherSnapshot, demoHours: List<HourlyForecastItem>?, is24Hour: Boolean, degrees: (Float?) -> String): WearPlan {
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
            ZoneId.of("UTC"), is24Hour, degrees
        )
        if (demoHours == null) return WearPlan.of(snapshot, is24Hour, degrees)
        // The samples of a demo sky know no felt temperature and no hours
        val first = snapshot.hourly.firstOrNull()?.epochSec ?: 0L
        return WearPlan(
            demoHours.take(WearPlan.HOURS).mapIndexed { i, h -> WearHour(first + i * 3600L, h.feelsLikeC ?: h.tempC.toFloat(), h.precipMm, h.isSnow, h.windExactMs ?: h.windMs.toFloat(), h.uvIndex, h.precipMm == 0f) },
            ZoneId.of(snapshot.location.timezoneId), is24Hour, degrees
        )
    }

    /** Kept over a restart, so that the card can be lived with for a day. Null is no card. */
    companion object {
        private const val FILE = "display_lab"
        private const val KEY = "wear"

        fun stored(context: Context): LabWear? =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)?.let { name -> entries.firstOrNull { it.name == name } }

        fun store(context: Context, wear: LabWear?) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, wear?.name).apply()

        /** With the card right below the hours, where nobody has to look for it. */
        fun placed(layout: CardLayout): CardLayout {
            val wear = layout.cards.first { it.card == PageCard.WEAR }
            val others: List<SizedCard> = layout.cards - wear
            val at = others.indexOfFirst { it.card == PageCard.HOURS } + 1
            return layout.copy(cards = others.take(at) + wear + others.drop(at))
        }
    }
}
