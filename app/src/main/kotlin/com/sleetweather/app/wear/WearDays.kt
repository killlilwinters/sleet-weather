package com.sleetweather.app.wear

import com.sleetweather.app.R
import com.sleetweather.core.model.DetailDay
import com.sleetweather.core.model.WeatherSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One day of the sheet behind the card, and what to wear on it. */
internal class DressedDay(val day: DetailDay, val plan: WearPlan)

/**
 * Today is what the card says at this moment, [now]. A day to come is what the card would say on its morning,
 * by the same rules and for as many hours. [stored] is the forecast as it was fetched, with all of its hours,
 * so nothing is asked for. A day without all of these hours is left out.
 */
internal fun wearDays(now: WearPlan, stored: WeatherSnapshot, today: LocalDate, words: WearWords): List<DressedDay> {
    val zone = ZoneId.of(stored.location.timezoneId)
    // Forecasts of older versions carry no times
    val hours = stored.hourly.filter { it.epochSec > 0L }
    val coming = hours.indices.mapNotNull { i ->
        val at = Instant.ofEpochSecond(hours[i].epochSec).atZone(zone)
        if (at.hour != MORNING || !at.toLocalDate().isAfter(today)) return@mapNotNull null
        val day = hours.drop(i).take(WearPlan.HOURS).map { WearPlan.hourOf(it) }
        if (day.size < WearPlan.HOURS || day.any { it.feltC == null }) return@mapNotNull null
        at.toLocalDate() to WearPlan(day, zone, words, isAhead = true)
    }
    return (listOf(today to now) + coming).map { (date, plan) ->
        DressedDay(DetailDay(date.toString(), (date.toEpochDay() - today.toEpochDay()).toInt(), emptyList()), plan)
    }
}

/** When people leave the house. */
private const val MORNING = 8

/** Something to wear, with its hours if it is not for all of them. */
internal class WearPiece(val grid: List<String>, val label: String, val time: String?)

/** All that is worn or taken along, in the order of the card: from the top outwards, and what it is changed for right after it. */
internal fun WearPlan.pieces(): List<WearPiece> {
    val worn = topGrid ?: return emptyList()
    val times = lines.associateBy { it.grid }
    fun timeOf(grid: List<String>) = times[grid]?.time?.takeIf { it != name(R.string.wear_all_the_time) }
    return buildList {
        // What is below stays on when the outermost comes off, so it is that one which has an end
        val comesOff = change?.takeIf { it.second == under }
        add(WearPiece(worn, headline, comesOff?.let { name(R.string.wear_until, clock(it.first)) }))
        change?.second?.takeIf { it != under }?.let { add(WearPiece(it.grid, name(it.label), timeOf(it.grid))) }
        under?.let { add(WearPiece(it.grid, name(it.label), null)) }
        for (extra in extras.sortedBy { if (it.isForLegs) 0 else 1 }) add(WearPiece(extra.grid, name(extra.label), timeOf(extra.grid)))
    }
}

/** The same thing for a while: from one hour to another, counted from the first one. */
internal class WearStretch(val from: Int, val until: Int, val grid: List<String>)

/** The tops one after another, each up to the hour in which another one is worn. */
internal fun WearPlan.topStretches(): List<WearStretch> = stretches(::topGridAt)

/** What is needed besides, while it rains, snows or the sun is strong, or in the cold. */
internal fun WearPlan.besidesStretches(): List<WearStretch> = stretches { besidesAt(it)?.grid }

private fun WearPlan.stretches(at: (Int) -> List<String>?): List<WearStretch> = buildList {
    // The last hour is only the end of the one before it
    val end = hours.lastIndex
    var from = 0
    while (from < end) {
        val grid = at(from)
        var until = from + 1
        while (until < end && at(until) == grid) until++
        if (grid != null) add(WearStretch(from, until, grid))
        from = until
    }
}

/** What the advice comes from. */
internal enum class WearCause { FELT, RAIN, SNOW, WIND, UV }

/** One [cause] with what is worn for it. The wind has a say, but nothing of its own. */
internal class WearReason(val cause: WearCause, val worn: List<String>)

/** Only what really counts in these hours, and every piece once. */
internal fun WearPlan.reasons(): List<WearReason> {
    val top = top ?: return emptyList()
    fun named(vararg which: Extra) = which.filter { it in extras }.map { name(it.label) }
    val forRain = listOfNotNull(name(R.string.wear_rain_jacket).takeIf { wearsRainJacket }) + named(Extra.UMBRELLA, Extra.RAIN_JACKET, Extra.RAIN_BOOTS)
    return buildList {
        val tops = listOfNotNull(top.takeIf { !wearsRainJacket }, change?.second, under).distinct().map { name(it.label) }
        add(WearReason(WearCause.FELT, tops + named(Extra.PANTS, Extra.WARM_PANTS, Extra.SHORTS, Extra.SANDALS, Extra.HAT, Extra.GLOVES, Extra.SCARF)))
        if (snowyHours.isNotEmpty()) add(WearReason(WearCause.SNOW, forRain + named(Extra.SNOW_BOOTS)))
        else if (wet.isNotEmpty()) add(WearReason(WearCause.RAIN, forRain))
        if (isWindFelt) add(WearReason(WearCause.WIND, emptyList()))
        named(Extra.SUN_HAT, Extra.SUNGLASSES).let { if (it.isNotEmpty()) add(WearReason(WearCause.UV, it)) }
    }
}
