package com.sleetweather.core.data

import com.sleetweather.core.model.MarineSite
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.distanceKm
import kotlinx.serialization.Serializable

/**
 * The model asked where the default one has no sea: its search for a sea cell stops short of cities some
 * 25 km inland, such as Los Angeles, and this coarser one reaches them.
 */
internal const val INLAND_COAST_MODEL = "ecmwf_wam025"

@Serializable
internal data class MarineForecast(
    val latitude: Double,
    val longitude: Double,
    val hourly: Hours
) {
    @Serializable
    data class Hours(val time: List<Long>, val wave_height: List<Float?>)

    fun near(lat: Double, lon: Double, nowMs: Long, model: String? = null): WaveForecast {
        val site = MarineSite(lat, lon, latitude, longitude)
        val times = hourly.time
        require(times.isNotEmpty() && times.size == hourly.wave_height.size)
        require(times.indices.all { times[it] == times.first() + it * 3600L })
        val heights = hourly.wave_height.map { it?.takeIf { m -> m.isFinite() && m >= 0f } }
        if (!site.inRange(lat, lon) || heights.all { it == null }) return WaveForecast(nowMs, 0, emptyList(), site, model)
        return WaveForecast(nowMs, times.first(), heights, site, model)
    }
}

/**
 * The waves at [place]: one request, and a second to the other model only if the first has no sea. A sea
 * that was [stored] from [INLAND_COAST_MODEL] is asked of it first, so such a city needs one request too.
 * A request that fails fails all of it: half a lookup cannot say that there is no sea.
 */
internal suspend fun lookUpWaves(
    place: SavedLocation,
    stored: WaveForecast?,
    clock: () -> Long = System::currentTimeMillis,
    ask: suspend (model: String?) -> MarineForecast
): WaveForecast {
    suspend fun of(model: String?) = ask(model).near(place.latitude, place.longitude, clock(), model)
    val known = stored?.takeIf { it.isCoastal && it.isFor(place) }?.model
    val first = of(known)
    if (first.isCoastal) return first
    val second = of(if (known == null) INLAND_COAST_MODEL else null)
    // Without a sea it says that both were asked, see [reusableAt]
    return if (second.isCoastal) second else second.copy(model = INLAND_COAST_MODEL)
}

private fun MarineSite.inRange(lat: Double, lon: Double) = distanceKm(lat, lon, seaLatitude, seaLongitude) <= 30.0

/**
 * Whether these are the waves of [place]: roughly the same 5 km as the weather cache, but never across
 * the marine cut-off in either direction.
 */
fun WaveForecast.isFor(place: SavedLocation): Boolean {
    val origin = site ?: return false // Older caches lack the coordinates needed to verify the sea cell.
    if (distanceKm(place.latitude, place.longitude, origin.latitude, origin.longitude) > 5.0) return false
    return origin.inRange(place.latitude, place.longitude) == origin.inRange(origin.latitude, origin.longitude)
}

/**
 * Whether asking again would bring nothing new. "No sea" from before the second model was asked, up to
 * version 1.9.1, is no answer any more.
 */
internal fun WaveForecast.reusableAt(place: SavedLocation, nowMs: Long): Boolean =
    isRecentAt(nowMs) && (isCoastal || model == INLAND_COAST_MODEL) && metres.size !in 1..72 && isFor(place)

/** Without the waves of another coast, for a city that is at [place] now. */
fun WeatherSnapshot.withWavesOf(place: SavedLocation): WeatherSnapshot =
    if (waves?.isFor(place) == false) copy(waves = null) else this

/**
 * With the newer waves of the two. Weather and waves come from two servers and are stored one after the
 * other, by the app and by the widgets: whoever writes one of them must not lose the other.
 */
fun WeatherSnapshot.withNewestWaves(other: WaveForecast?): WeatherSnapshot {
    val newest = listOfNotNull(waves, other).filter { it.isFor(location) }.maxByOrNull { it.checkedAtMs }
    return if (newest == waves) this else copy(waves = newest)
}
