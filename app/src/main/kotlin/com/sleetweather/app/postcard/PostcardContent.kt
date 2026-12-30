package com.sleetweather.app.postcard

import com.sleetweather.app.AppStrings
import com.sleetweather.app.CitySkyline
import com.sleetweather.app.clockLabel
import com.sleetweather.app.cards.hourLabel
import com.sleetweather.app.displayCondition
import com.sleetweather.app.displayLocationName
import com.sleetweather.app.percent
import com.sleetweather.app.skyline
import com.sleetweather.app.zoneOf
import com.sleetweather.core.data.MoonAstronomy
import com.sleetweather.core.data.SUNRISE_ELEVATION_DEG
import com.sleetweather.core.data.SunCalcService
import com.sleetweather.core.data.WmoCodeMapper
import com.sleetweather.core.data.forDaylight
import com.sleetweather.core.data.readAt
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.HourlyIconKind
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.formatTemp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

/** One of the coming hours, [ahead] of the present one. Hours of which the forecast lacks something are not there at all. */
internal class PostcardHour(val ahead: Int, val label: String, val temp: String, val icon: HourlyIconKind, val chance: String?)

/**
 * All that a postcard says, and nothing it does not know: a stored forecast, read for the present, in the
 * words and units of the sender.
 *
 * With [isPlaceHidden] nothing on the card may tell where it is from. So there is no name, no landmark but
 * houses that are the same for everybody, no stars of that place and no clock, and hours count from now.
 * Sunset would give away a line across the map, so the sun does not move, and a low one stands high: only
 * whether it is day or night is left.
 *
 * @param snapshot as the app shows it, see [readAt].
 */
internal class PostcardContent(
    private val snapshot: WeatherSnapshot,
    allLocations: List<SavedLocation>,
    val strings: AppStrings,
    private val is24Hour: Boolean,
    private val useFahrenheit: Boolean,
    val isPlaceHidden: Boolean
) {
    private val place = snapshot.location
    private val zone = zoneOf(place.timezoneId)
    private val sun = SunCalcService()
    private val moon = MoonAstronomy(place.latitude, place.longitude, zone)

    /** The moment that the weather is of. */
    private val nowSec = snapshot.astronomy.nowEpochSec
    private val isDay = snapshot.astronomy.solarElevationDeg > SUNRISE_ELEVATION_DEG

    /** Clouds for this city, and for a hidden one the same as for all others. */
    val seed: Int = if (isPlaceHidden) HIDDEN_TOWN else place.id.hashCode()

    val temp: String = snapshot.current.tempC?.let { formatTemp(it, useFahrenheit) }.orEmpty()

    val condition: String = strings.displayCondition(
        snapshot.current.wmoCode?.takeIf { isPlaceHidden }
            ?.let { WmoCodeMapper.map(it, isDay, solarElevationDeg = if (isDay) DAY_DEG else NIGHT_DEG, precipMmHr = snapshot.current.precipMmHr).label }
            ?: snapshot.current.conditionLabel
    )

    /** Null where it is hidden, or where Android had no name for where the phone is. */
    val name: String? = strings.displayLocationName(place)
        .takeUnless { isPlaceHidden || !place.isLocated || place.isCurrentLocation && place.name == DefaultLocations.UNNAMED }

    val title: String get() = name ?: condition

    /** The condition where it is not the title already. */
    val subtitle: String? get() = condition.takeIf { name != null }

    /** That of the app, whether or not its pages show one. An airport has none there, and gets a town of its own. */
    val skyline: CitySkyline = when {
        isPlaceHidden -> CitySkyline(null, HIDDEN_TOWN)
        else -> (LocationList.standsFor(place, allLocations) ?: place).skyline() ?: CitySkyline(null, place.id.hashCode())
    }

    val date: LocalDate = Instant.ofEpochSecond(nowSec).atZone(zone).toLocalDate()

    /** "16:10" or "4:10PM". */
    val clock: String? = if (isPlaceHidden) null else clockLabel(nowSec, zone, is24Hour)

    val state: WeatherSceneState get() = stateAt(0f)

    /** What is on the card for the hours after this one, at most [count]. */
    fun hours(count: Int): List<PostcardHour> = (1..count).mapNotNull(::hourAt)

    /** This hour, with what the header says, and those that follow it. */
    fun hoursFromNow(count: Int): List<PostcardHour> {
        val hour = snapshot.hourly.firstOrNull()
        val now = PostcardHour(0, label(0, hour?.epochSec?.takeIf { it > 0 } ?: nowSec), temp, hour?.icon ?: HourlyIconKind.CLOUDY, hour?.takeIf { it.isKnown }?.let(::chance))
        return listOf(now) + hours(count - 1)
    }

    private val HourlyForecastItem.isKnown get() = epochSec > 0L && wmoCode != null && tempExactC != null

    private fun hourAt(ahead: Int): PostcardHour? {
        val item = snapshot.hourly.getOrNull(ahead)?.takeIf { it.isKnown } ?: return null
        val icon = if (isPlaceHidden) item.icon.forDaylight(isDay) else item.icon
        return PostcardHour(ahead, label(ahead, item.epochSec), formatTemp(item.tempC, useFahrenheit), icon, chance(item))
    }

    private fun chance(item: HourlyForecastItem): String? = item.precipChancePct.takeIf { it >= LEAST_CHANCE }?.let(strings::percent)

    private fun label(ahead: Int, epochSec: Long): String = when {
        !isPlaceHidden -> hourLabel(epochSec, zone, is24Hour)
        ahead == 0 -> "0"
        else -> "+$ahead"
    }

    /** The start of that hour, or the present for this one, in hours from now. */
    fun momentOf(ahead: Float): Float {
        val first = snapshot.hourly.firstOrNull()?.epochSec?.takeIf { it > 0L } ?: return ahead
        return maxOf(0f, ahead - (nowSec - first) / 3600f)
    }

    /** The same for everybody on that day: by the moment it would tell the time zone to whoever measures it. */
    private val moonOfTheDay: Float = sun.compute(0.0, 0.0, "UTC", date.atTime(12, 0).toInstant(ZoneOffset.UTC)).moonPhase.toFloat()

    private val states = ConcurrentHashMap<Float, WeatherSceneState>()

    /**
     * The scene that the forecast has [ahead] hours from now, as the app would show it then: the sun at its
     * height over the city at that moment, and the weather of that hour.
     */
    fun stateAt(ahead: Float): WeatherSceneState = states.getOrPut(ahead) {
        val at = nowSec + (ahead * 3600).toLong()
        val astronomy = if (ahead == 0f) snapshot.astronomy else sun.compute(place.latitude, place.longitude, place.timezoneId, Instant.ofEpochSecond(at))
        val then = if (ahead == 0f) snapshot else snapshot.readAt(at * 1000, astronomy)
        val scene = then.toSceneState()
        if (!isPlaceHidden) return@getOrPut scene
        val elevation = if (isDay) DAY_DEG else NIGHT_DEG
        scene.copy(
            condition = then.current.wmoCode?.let { WmoCodeMapper.map(it, isDay, elevation, then.current.precipMmHr).condition } ?: scene.condition,
            solarElevationDeg = elevation, dayProgress = 0.5f, moonPhase = moonOfTheDay, seenFrom = null
        )
    }

    /** The scene in the middle of the hour [ahead] of this one, and of now for this one. */
    fun stateOfHour(ahead: Int): WeatherSceneState = stateAt(if (ahead == 0) 0f else momentOf(ahead + 0.5f))

    /** The height of the moon [ahead] hours from now in degrees, null for a hidden place. */
    fun moonAltitude(ahead: Float): Float? = if (isPlaceHidden) null else moon.altitudeDeg(nowSec + (ahead * 3600).toLong()).toFloat()

    /** Which hour, counted from this one, it is [ahead] hours from now. */
    fun hourOf(ahead: Float): Int {
        val first = snapshot.hourly.firstOrNull()?.epochSec?.takeIf { it > 0L } ?: return floor(ahead).toInt()
        return floor((nowSec - first) / 3600f + ahead + 0.01f).toInt()
    }

    private companion object {
        /** Seed of the town that everybody has who hides theirs. */
        const val HIDDEN_TOWN = 43
        const val DAY_DEG = 35f
        const val NIGHT_DEG = -25f

        /** Less than that is no news. */
        const val LEAST_CHANCE = 10
    }
}
