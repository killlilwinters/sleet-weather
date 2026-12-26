package com.sparkweather.app.cards

import androidx.compose.ui.unit.dp
import com.sparkweather.app.AppStrings
import com.sparkweather.app.ForecastChartStyle
import com.sparkweather.app.R
import com.sparkweather.app.detail.Axis
import com.sparkweather.app.detail.ChartBand
import com.sparkweather.app.detail.ChartBars
import com.sparkweather.app.detail.ChartFill
import com.sparkweather.app.detail.ChartLine
import com.sparkweather.app.detail.ChartMarker
import com.sparkweather.app.detail.ChartSpec
import com.sparkweather.app.detail.ChartTick
import com.sparkweather.app.detail.ChartTop
import com.sparkweather.app.detail.HumidityFill
import com.sparkweather.app.detail.PressureFill
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.detail.VisibilityFill
import com.sparkweather.app.detail.finiteRange
import com.sparkweather.app.detail.hourTick
import com.sparkweather.app.detail.humidityColor
import com.sparkweather.app.detail.intensityHeight
import com.sparkweather.app.detail.niceAxis
import com.sparkweather.app.detail.solid
import com.sparkweather.app.detail.temperatureColor
import com.sparkweather.app.detail.uvColor
import com.sparkweather.app.detail.withAlpha
import com.sparkweather.app.percent
import com.sparkweather.app.zoneOf
import com.sparkweather.core.model.ClimateNormals
import com.sparkweather.core.model.HourlyForecastItem
import com.sparkweather.core.model.WeatherSnapshot
import java.time.Instant
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Lowest, highest and mean of a figure over the next hours. */
internal class HourSpan(val low: Float, val high: Float, val mean: Float)

/**
 * The next 24 hours of a forecast as charts for the larger cards, beginning with the reading the card
 * shows now. What the forecast does not have is a gap, and a chart without any figure is null.
 */
internal class NextHours(
    private val snapshot: WeatherSnapshot,
    private val units: UnitFormat,
    private val is24Hour: Boolean
) {
    private val strings: AppStrings get() = units.strings
    private val hours = snapshot.hourly
    private val zone = zoneOf(snapshot.location.timezoneId)
    private val now = snapshot.current
    private val slots = (hours.size - 1).coerceAtLeast(1)

    /** The hour of the day in the city, or null for hours without a time, as in samples. */
    private fun localHour(item: HourlyForecastItem): Int? =
        item.epochSec.takeIf { it > 0L }?.let { Instant.ofEpochSecond(it).atZone(zone).hour }

    private val ticks: List<ChartTick> = hours.mapIndexedNotNull { index, item ->
        localHour(item)?.takeIf { index > 0 && it % 6 == 0 }?.let { ChartTick(index.toFloat(), hourTick(it, is24Hour)) }
    }

    /** [now] is the reading on the card, which stands for the hour in progress. */
    private fun line(now: Float?, select: (HourlyForecastItem) -> Float?): FloatArray =
        FloatArray(hours.size.coerceAtLeast(2)) { i -> (if (i == 0) now else null) ?: hours.getOrNull(i)?.let(select) ?: Float.NaN }

    private fun span(now: Float?, select: (HourlyForecastItem) -> Float?): HourSpan? {
        val values = line(now, select).filterNot { it.isNaN() }
        return if (values.size < 2) null else HourSpan(values.min(), values.max(), values.average().toFloat())
    }

    /** Where the line begins, which is now. */
    private fun here(values: FloatArray, color: Int) =
        listOfNotNull(values.firstOrNull()?.takeUnless { it.isNaN() }?.let { ChartMarker(0f, it, color = color) })

    private fun chart(
        min: Float,
        max: Float,
        lines: List<ChartLine>,
        yTicks: List<ChartTick>,
        axisWidth: Int,
        markers: List<ChartMarker>,
        band: ChartBand? = null,
        top: ChartTop? = null
    ) = ChartSpec(
        slots = slots, min = min, max = max, lines = lines, yTicks = yTicks, axisWidth = axisWidth.dp,
        xTicks = ticks, markers = markers, band = band, top = top
    )

    val felt: HourSpan? = span(now.feelsLikeC?.toFloat()) { it.feelsLikeC }
    val humidity: HourSpan? = span(now.humidityPct?.toFloat()) { it.humidityPct?.toFloat() }
    val pressure: HourSpan? = span(now.pressureHpa?.toFloat()) { it.pressureHpa }
    val visibility: HourSpan? = span(now.visibilityKm) { it.visibilityKm }
    val wind: HourSpan? = span(now.windSpeedMs) { it.windExactMs ?: it.windMs.toFloat() }
    val gusts: HourSpan? = span(now.windGustMs) { it.gustExactMs ?: it.gustMs.toFloat() }

    /** Rain and snow of the hours to come, or null without any hour. */
    val precipMm: Float? = if (hours.isEmpty()) null else hours.sumOf { it.precipMm.toDouble() }.toFloat()

    fun feltChart(): ChartSpec? {
        val feels = line(now.feelsLikeC?.toFloat()) { it.feelsLikeC }.shown(units::tempValue)
        val actual = line(now.tempC?.toFloat()) { it.tempExactC ?: it.tempC.toFloat() }.shown(units::tempValue)
        if (felt == null) return null
        val (low, high) = finiteRange(feels, actual) ?: return null
        val axis = temperatures(low, high)
        val color = ::colorOfShown
        return chart(
            axis.min, axis.max,
            listOf(
                ChartLine(actual, solid(ACTUAL), width = 3f, dashed = true, tracked = false),
                ChartLine(feels, color, width = LINE, fill = fillOf(axis.min, axis.max, 0x59))
            ),
            axis.ticks { "${it.roundToInt()}°" }, 30, here(feels, colorOfShown(feels[0]))
        )
    }

    /** The temperature to come over the range that is normal for the time of the day. */
    fun normalChart(normals: ClimateNormals): ChartSpec? {
        val temps = line(now.tempC?.toFloat()) { it.tempExactC ?: it.tempC.toFloat() }.shown(units::tempValue)
        val isHourly = normals.hourlyP10C.size == 24 && normals.hourlyP90C.size == 24 && hours.all { localHour(it) != null }
        fun normal(values: List<Float>, flat: Float) = FloatArray(temps.size) { i ->
            units.tempValue(if (isHourly) values[localHour(hours[i.coerceAtMost(hours.lastIndex)]) ?: 0] else flat)
        }
        val low = normal(normals.hourlyP10C, normals.normalLowC)
        val high = normal(normals.hourlyP90C, normals.normalHighC)
        val range = finiteRange(temps, low, high) ?: return null
        val axis = temperatures(range.first, range.second)
        return chart(
            axis.min, axis.max,
            listOf(ChartLine(temps, solid(0xFFF6FAFF), width = LINE)),
            axis.ticks { "${it.roundToInt()}°" }, 30, here(temps, 0xFFFFFFFF.toInt()),
            band = ChartBand(low, high, fillOf(axis.min, axis.max, 0x8C))
        )
    }

    private fun temperatures(low: Float, high: Float): Axis = niceAxis(low, high, count = 3, minStep = if (units.useFahrenheit) 5f else 3f)

    /** The colour of a temperature in the unit on screen. */
    private fun colorOfShown(value: Float): Int = temperatureColor(if (units.useFahrenheit) (value - 32f) * 5f / 9f else value)

    private fun fillOf(min: Float, max: Float, alpha: Int) =
        ChartFill(IntArray(9) { withAlpha(colorOfShown(max + (min - max) * it / 8f), alpha) }, absolute = true)

    fun uvChart(): ChartSpec? {
        val values = line(now.uvIndex) { it.uvIndex }.shown { it.roundToInt().toFloat() }
        val high = finiteRange(values)?.second ?: return null
        // The scale never ends below "very high", so a winter's day looks as harmless as it is
        val top = maxOf(8f, ceil(high))
        return chart(
            0f, top,
            listOf(
                ChartLine(
                    values, ::uvColor, width = LINE,
                    fill = ChartFill(intArrayOf(withAlpha(uvColor(high), 0x73), withAlpha(uvColor(0f), 0x73)))
                )
            ),
            listOf(0, 3, 6, 8, 11).filter { it <= top }.map { ChartTick(it.toFloat(), "$it") }, 22,
            here(values, uvColor(values[0]))
        )
    }

    /** The first and the last hour in which skin wants protection, in seconds, or null if there is none. */
    val sunProtection: Pair<Long, Long>? = run {
        val strong = hours.filter { (it.uvIndex ?: 0f).roundToInt() >= UV_PROTECTION && it.epochSec > 0L }
        // Only the first stretch: the hours of tomorrow are another day's
        val first = strong.firstOrNull() ?: return@run null
        var last = first
        for (hour in strong.drop(1)) if (hour.epochSec - last.epochSec <= 3600L) last = hour else break
        first.epochSec to last.epochSec + 3600L
    }

    fun humidityChart(): ChartSpec? {
        if (humidity == null) return null
        val values = line(now.humidityPct?.toFloat()) { it.humidityPct?.toFloat() }
        return chart(
            0f, 100f,
            listOf(ChartLine(values, ::humidityColor, width = LINE, fill = ChartFill(HumidityFill.translucent(), absolute = true))),
            listOf(0, 50, 100).map { ChartTick(it.toFloat(), strings.percent(it)) }, 38,
            here(values, humidityColor(values[0]))
        )
    }

    fun pressureChart(): ChartSpec? {
        val range = pressure ?: return null
        val values = line(now.pressureHpa?.toFloat()) { it.pressureHpa }.shown(units::pressureValue)
        val axis = niceAxis(units.pressureValue(range.low), units.pressureValue(range.high), count = 3, minStep = units.pressureValue(2f))
        return chart(
            axis.min - axis.step * 0.3f, axis.max + axis.step * 0.3f,
            listOf(ChartLine(values, solid(0xFFC813E8), width = LINE, fill = ChartFill(PressureFill.translucent()))),
            axis.ticks { if (axis.step < 1f) units.decimals(it, 1) else it.roundToInt().toString() }, 38,
            here(values, 0xFFFFFFFF.toInt())
        )
    }

    fun visibilityChart(): ChartSpec? {
        val range = visibility ?: return null
        val values = line(now.visibilityKm) { it.visibilityKm }.shown(units::distanceValue)
        val axis = niceAxis(0f, units.distanceValue(range.high) * 1.1f, count = 3, minStep = 1f)
        return chart(
            0f, axis.max,
            listOf(ChartLine(values, solid(0xFFF6FAFF), width = LINE, fill = ChartFill(VisibilityFill.translucent()))),
            axis.ticks { it.roundToInt().toString() }, 28, here(values, 0xFFFFFFFF.toInt())
        )
    }

    fun windChart(): ChartSpec? {
        val strongest = maxOf(gusts?.high ?: return null, wind?.high ?: 0f)
        val speed = line(now.windSpeedMs) { it.windExactMs ?: it.windMs.toFloat() }.shown(units::speedValue)
        val gust = line(now.windGustMs) { it.gustExactMs ?: it.gustMs.toFloat() }.shown(units::speedValue)
        // A calm day must not look stormy: the scale reaches a fresh breeze at least
        val axis = niceAxis(0f, units.speedValue(maxOf(strongest * 1.1f, 8f)), count = 3)
        return chart(
            0f, axis.max,
            listOf(
                ChartLine(gust, solid(0xFF2C8A5C), width = 3f, tracked = false),
                ChartLine(speed, solid(0xFF14CC9C), width = LINE, fill = ChartFill(intArrayOf(0xB318695A.toInt(), 0xB31A6962.toInt(), 0xB323646A.toInt())))
            ),
            axis.ticks { it.roundToInt().toString() }, 28, here(speed, 0xFFFFFFFF.toInt()),
            top = ChartTop.Arrows(hours.map { it.windDirDeg })
        )
    }

    /** A bar for every hour, on the three equal steps of light, moderate and heavy. */
    fun precipChart(): ChartSpec? {
        if (hours.isEmpty()) return null
        return ChartSpec(
            slots = hours.size,
            min = 0f,
            max = 3f,
            bars = ChartBars(FloatArray(hours.size) { intensityHeight(hours[it].precipMm) }) { i ->
                if (hours[i].isSnow) ForecastChartStyle.SNOW else RAIN
            },
            levels = listOf(
                ChartTick(3f, strings.get(R.string.precip_level_heavy)),
                ChartTick(2f, strings.get(R.string.precip_level_moderate)),
                ChartTick(1f, strings.get(R.string.precip_level_light))
            ),
            xTicks = ticks,
            axisWidth = 0.dp
        )
    }

    private inline fun FloatArray.shown(unit: (Float) -> Float): FloatArray =
        FloatArray(size) { if (this[it].isNaN()) Float.NaN else unit(this[it]) }

    /** The sheets' fills are opaque. On a card the glass shows through them. */
    private fun IntArray.translucent() = IntArray(size) { withAlpha(this[it], 0xB3) }

    private companion object {
        /** Dp. A little finer than on the sheets, whose charts are twice as wide. */
        const val LINE = 4f
        const val ACTUAL = 0xFFAEB9C6
        const val RAIN = 0xFF41D7FA.toInt()

        /** From this index on the World Health Organization advises protection. */
        const val UV_PROTECTION = 3
    }
}
