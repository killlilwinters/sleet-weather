package com.sleetweather.app.widget

import com.sleetweather.app.AppStrings
import com.sleetweather.app.R
import com.sleetweather.app.displayCondition
import com.sleetweather.app.displayDayShort
import com.sleetweather.app.displayHourLabel
import com.sleetweather.app.formatShortWeekday
import com.sleetweather.core.data.OUT_OF_DATE
import com.sleetweather.core.data.SUNRISE_ELEVATION_DEG
import com.sleetweather.core.data.forDaylight
import com.sleetweather.core.data.label
import com.sleetweather.core.data.readAt
import com.sleetweather.core.model.HourlyIconKind
import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal data class HourSlot(val label: String, val tempC: Int, val icon: HourlyIconKind)

internal data class DaySlot(val label: String, val lowC: Int, val highC: Int, val icon: HourlyIconKind)

/** What a widget shows at one instant. Null values are unknown and draw as "--". */
internal data class WidgetForecast(
    val tempC: Int?,
    val conditionLabel: String,
    val icon: HourlyIconKind?,
    val highC: Int?,
    val lowC: Int?,
    val sky: WeatherCondition,
    val isDaylight: Boolean,
    val hours: List<HourSlot>,
    val days: List<DaySlot>,
    /** Set once the data is old enough that its age matters. */
    val updatedLabel: String?,
    val waveHeightM: Float?,
    /** For the stars of the night. Null is nowhere. */
    val seenFrom: SkyPlace? = null
)

internal const val StaleAfterMs = 90 * 60_000L
private val ClockFormat24 = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
private val ClockFormat12 = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/** A cached snapshot read for [nowMs] as the app reads it, see [readAt]. */
internal fun widgetForecast(
    snapshot: WeatherSnapshot,
    nowMs: Long,
    solarElevationDeg: Float,
    deviceZone: ZoneId,
    strings: AppStrings,
    solarAzimuthDeg: Float = snapshot.astronomy.solarAzimuthDeg,
    is24Hour: Boolean = true
): WidgetForecast {
    val sun = snapshot.astronomy.copy(solarElevationDeg = solarElevationDeg, solarAzimuthDeg = solarAzimuthDeg)
    val shown = snapshot.readAt(nowMs, astronomy = sun)
    val ageMs = nowMs - snapshot.fetchedAtEpochMs
    val isDaylight = solarElevationDeg > SUNRISE_ELEVATION_DEG

    val today = shown.daily.firstOrNull()
    val hour = shown.hourly.firstOrNull()
    val current = shown.current.takeUnless { shown.isOutdated }

    val rawIcon = hour?.icon ?: current?.condition?.iconKind() ?: today?.icon
    val icon = rawIcon?.forDaylight(isDaylight)
    val tempC = shown.current.tempC

    val hours = shown.hourly.mapIndexed { offset, item ->
        val label = strings.displayHourLabel(item.time)
        if (offset == 0) {
            HourSlot(label, tempC ?: item.tempC, icon ?: item.icon)
        } else {
            HourSlot(label, item.tempC, item.icon)
        }
    }
    val days = shown.daily.map { DaySlot(strings.displayDayShort(it.day), it.lowC, it.highC, it.icon) }

    val canonicalCondition = shown.current.conditionLabel.takeIf { current != null || hour != null }
        ?: icon?.label ?: OUT_OF_DATE

    return WidgetForecast(
        tempC = tempC,
        // Past the stored hours the day still has its forecast, which its icon names
        conditionLabel = strings.displayCondition(canonicalCondition),
        icon = icon,
        highC = today?.highC,
        lowC = today?.lowC,
        sky = skyFor(icon, solarElevationDeg),
        isDaylight = isDaylight,
        hours = hours,
        days = days,
        waveHeightM = shown.waves?.heightAt(nowMs / 1000),
        seenFrom = SkyPlace.of(snapshot.location, nowMs / 1000),
        updatedLabel = if (ageMs >= StaleAfterMs) {
            updatedLabel(snapshot.fetchedAtEpochMs, nowMs, deviceZone, strings, is24Hour)
        } else {
            null
        }
    )
}

internal fun updatedLabel(fetchedMs: Long, nowMs: Long, zone: ZoneId, strings: AppStrings, is24Hour: Boolean): String {
    val fetched = Instant.ofEpochMilli(fetchedMs).atZone(zone)
    val clock = fetched.format(if (is24Hour) ClockFormat24 else ClockFormat12)
    return if (fetched.toLocalDate() == Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()) {
        strings.get(R.string.widget_updated_today, clock)
    } else {
        strings.get(R.string.widget_updated_day, formatShortWeekday(fetched.dayOfWeek, strings.locale), clock)
    }
}

internal fun WeatherCondition.iconKind(): HourlyIconKind = when (this) {
    WeatherCondition.CLEAR_DAY, WeatherCondition.SUNSET -> HourlyIconKind.SUN
    WeatherCondition.CLEAR_NIGHT -> HourlyIconKind.CLEAR_NIGHT
    WeatherCondition.PARTLY_CLOUDY_NIGHT -> HourlyIconKind.PARTLY_CLOUDY_NIGHT
    WeatherCondition.HEAVY_RAIN -> HourlyIconKind.HEAVY_RAIN
    WeatherCondition.THUNDERSTORM -> HourlyIconKind.THUNDERSTORM
    WeatherCondition.SNOW -> HourlyIconKind.SNOW
    WeatherCondition.FOG -> HourlyIconKind.FOG
}

private fun skyFor(icon: HourlyIconKind?, solarElevationDeg: Float): WeatherCondition {
    val lowSun = solarElevationDeg > -4f && solarElevationDeg < 7f
    return when (icon) {
        HourlyIconKind.SUN, HourlyIconKind.CLEAR_NIGHT -> when {
            lowSun -> WeatherCondition.SUNSET
            solarElevationDeg > SUNRISE_ELEVATION_DEG -> WeatherCondition.CLEAR_DAY
            else -> WeatherCondition.CLEAR_NIGHT
        }
        HourlyIconKind.LIGHT_RAIN, HourlyIconKind.MOD_RAIN, HourlyIconKind.HEAVY_RAIN -> WeatherCondition.HEAVY_RAIN
        HourlyIconKind.THUNDERSTORM -> WeatherCondition.THUNDERSTORM
        HourlyIconKind.SNOW -> WeatherCondition.SNOW
        HourlyIconKind.FOG -> WeatherCondition.FOG
        HourlyIconKind.CLOUDY, HourlyIconKind.PARTLY_CLOUDY_NIGHT, null -> WeatherCondition.PARTLY_CLOUDY_NIGHT
    }
}
