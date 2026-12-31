package com.sleetweather.app.wind

import com.sleetweather.app.zoneOf
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.TreeWeather
import com.sleetweather.core.shaders.windtree.SnowFall
import com.sleetweather.core.shaders.windtree.SnowHour
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

/** The day in the city that this forecast is read for. */
internal fun WeatherSnapshot.localDate(): LocalDate =
    Instant.ofEpochSecond(astronomy.nowEpochSec).atZone(zoneOf(location.timezoneId)).toLocalDate()

/** What the tree of the wind card is told: the reading that the card shows, the season of the city and the snow of its last day. */
internal fun WeatherSnapshot.treeWeather() = TreeWeather(
    speedMs = current.windSpeedMs,
    gustMs = current.windGustMs,
    fromDeg = current.windDirDeg,
    latitude = location.latitude.toFloat(),
    dayOfYear = localDate().dayOfYear,
    snow = treeSnow()
)

/**
 * The snow that falls now, and what the hours before have left on a tree. Where the forecast has no such hours
 * nothing lies. In steps that nobody sees, or every reading would be another tree.
 */
internal fun WeatherSnapshot.treeSnow(): SnowFall {
    val airC = current.tempExactC ?: current.tempC?.toFloat() ?: return SnowFall.NONE
    val falls = if (current.condition.isSnow) current.precipMmHr else 0f
    val present = hourly.firstOrNull()
    val hours = pastHours.map { SnowHour(it.precipMm, it.isSnow, it.tempC, it.windMs, it.gustMs) } +
        listOfNotNull(present?.let { SnowHour(it.precipMm, it.isSnow, airC, it.windExactMs ?: it.windMs.toFloat(), it.gustExactMs) })
    if (falls <= 0f && hours.none { it.isSnow }) return SnowFall.NONE
    val share = present?.let { (astronomy.nowEpochSec - it.epochSec) / 3600f }?.takeIf { present.epochSec > 0L }?.coerceIn(0f, 1f) ?: 0f
    val all = SnowFall.after(hours, falls, airC, share)
    return SnowFall(
        mmPerHour = all.mmPerHour.inSteps(0.1f),
        airC = all.airC.inSteps(0.5f),
        onTree = all.onTree.inSteps(0.02f),
        onGround = all.onGround.inSteps(0.005f),
        stood = all.stood.inSteps(0.5f)
    )
}

private fun Float.inSteps(step: Float) = (this / step).roundToInt() * step
