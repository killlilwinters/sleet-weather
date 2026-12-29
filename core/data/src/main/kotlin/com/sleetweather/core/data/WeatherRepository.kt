package com.sleetweather.core.data

import android.content.Context
import android.util.Log
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.GeocodingResult
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant

class WeatherRepository(
    context: Context,
    private val cache: WeatherCacheDatabase = WeatherCacheDatabase.get(context),
    private val client: OpenMeteoClient = OpenMeteoClient(),
    private val sunCalc: SunCalcService = SunCalcService(),
    val locationProvider: DeviceLocationProvider = DeviceLocationProvider(context)
) {
    private val app = context.applicationContext
    private val assets = app.assets
    private val listWrites = Mutex()
    private val citySearch = OkHttpText().let { http ->
        CitySearch(http, extra = BackoffHttpText(http, clock = System::currentTimeMillis))
    }
    private val airportIndex by lazy {
        assets.open("airports.tsv").bufferedReader().useLines { AirportIndex(it) }
    }

    suspend fun getSavedLocations(): List<SavedLocation> = cache.getSavedLocations()

    suspend fun upsertLocation(location: SavedLocation) = cache.upsertLocation(location)

    /** Makes the stored list exactly [locations], in this order. */
    suspend fun saveLocationList(locations: List<SavedLocation>) =
        listWrites.withLock { cache.replaceLocations(locations) }

    /**
     * Stores [locations] without the place [here] that the phone was in, and forgets what was kept for it.
     * What another of the cities has in common with it stays.
     */
    suspend fun leaveHere(here: SavedLocation, locations: List<SavedLocation>) {
        saveLocationList(locations)
        if (here.isLocated) {
            cache.deleteDetails(DetailRepository.keysOf(here) - locations.flatMapTo(HashSet()) { DetailRepository.keysOf(it) })
        }
    }

    /** As fetched, apart from the sun and moon: read it for the present with [readAt] before showing it. */
    suspend fun loadCachedOrClearSky(location: SavedLocation): WeatherSnapshot =
        location.takeIf { it.isLocated }?.let { cache.getSnapshot(it.id) }
            ?.takeIf { it.isForPlace(location) }
            ?.let(::withSkyOfNow)?.withWavesOf(location)
            ?: clearSky(location)

    /** The stored forecast if it is newer than one fetched at [thanMs]: the widgets fetch too. */
    suspend fun loadNewer(location: SavedLocation, thanMs: Long): WeatherSnapshot? {
        if ((cache.getFetchedAt(location.id) ?: return null) <= thanMs) return null
        return cache.getSnapshot(location.id)
            ?.takeIf { it.isForPlace(location) }
            ?.let(::withSkyOfNow)?.withWavesOf(location)
    }

    /** [snapshot] with the sun and moon of this moment, worked out on the phone. */
    fun withSkyOfNow(snapshot: WeatherSnapshot): WeatherSnapshot {
        // A city without a forecast is nothing but its sky
        if (snapshot.fetchedAtEpochMs <= 0L) return clearSky(snapshot.location)
        val place = snapshot.location
        return snapshot.copy(
            astronomy = sunCalc.compute(place.latitude, place.longitude, place.timezoneId),
            sunEvents = sunCalc.sunEvents(place.latitude, place.longitude, place.timezoneId)
        )
    }

    fun clearSky(location: SavedLocation): WeatherSnapshot = clearSky(location, sunCalc)

    /**
     * The waves at [location], asked for if the stored ones are no longer recent, and stored with its
     * weather. Call it after [refresh], once the weather is on screen, which never waits for this. Null
     * if there are none to show; no failure takes stored ones away. [isAsked] is for the user's own wish.
     * A city that is not in the list has none stored, only those [known] to the screen.
     */
    suspend fun refreshWaves(
        location: SavedLocation,
        isAsked: Boolean = false,
        known: WaveForecast? = null
    ): WaveForecast? =
        withContext(Dispatchers.IO) {
            val stored = cache.getSnapshot(location.id)?.waves ?: known
            val waves = MarineRequests.get(app).wavesFor(
                location, stored, isAsked,
                onFailure = { Log.w(TAG, "Marine forecast unavailable", it) }
            ) {
                client.fetchMarine(location.latitude, location.longitude)
                    .near(location.latitude, location.longitude, System.currentTimeMillis())
            }
            if (waves != null && waves != stored) cache.saveWaves(location.id, waves)
            waves
        }

    /** The city [id] is somewhere else now, see [RefreshGate.moved]. */
    suspend fun wavesMoved(id: String) = withContext(Dispatchers.IO) { MarineRequests.get(app).moved(id) }

    /**
     * The weather of [location]. The result has the stored waves with it, for new ones see [refreshWaves].
     * Without [isStored] nothing of it is written down, see [keep].
     */
    suspend fun refresh(location: SavedLocation, isStored: Boolean = true): Result<WeatherSnapshot> = runCatching {
        coroutineScope {
            val forecastDeferred = async {
                client.fetchForecast(location.latitude, location.longitude)
            }
            val aqiDeferred = async {
                client.fetchAirQuality(location.latitude, location.longitude)
            }
            val forecast = forecastDeferred.await()
            val aqi = aqiDeferred.await()
            val tz = forecast.timezone?.ifBlank { location.timezoneId } ?: location.timezoneId
            val astronomy = sunCalc.compute(location.latitude, location.longitude, tz)
            val snapshot = client.toSnapshot(
                location = location,
                forecast = forecast,
                astronomy = astronomy,
                airQuality = aqi,
                fetchedAtEpochMs = System.currentTimeMillis()
            ).copy(sunEvents = sunCalc.sunEvents(location.latitude, location.longitude, tz))
            val result = if (isStored) keep(snapshot) else snapshot
            Log.i(
                TAG,
                "Live update ${snapshot.location.name}: ${snapshot.current.tempC}°C " +
                    "${snapshot.current.conditionLabel}, AQI=${snapshot.airQuality?.europeanAqi}, " +
                    "hourly=${snapshot.hourly.size}, daily=${snapshot.daily.size}"
            )
            result
        }
    }.onFailure { err ->
        // A screen that closed has not been refused anything
        if (err is CancellationException) throw err
        Log.w(TAG, "Refresh failed for ${location.name}: ${err.message}", err)
    }

    /** Emits whenever "My Location" or its stored forecast changes in SQLite (including from widgets). */
    val currentPlaceVersion: StateFlow<Long> get() = cache.currentPlaceVersion

    /** Reads the stored "My Location" and its forecast (with astronomy of now) together. */
    suspend fun readCurrentPlace(): StoredCurrentPlace? = cache.readCurrentPlace()?.let { stored ->
        val snap = stored.snapshot
            ?.takeIf { it.isForPlace(stored.location) }
            ?.let(::withSkyOfNow)?.withWavesOf(stored.location)
        stored.copy(snapshot = snap)
    }

    /** Stores [snapshot] as the weather of its city together with its updated place and newest waves. */
    suspend fun keep(
        snapshot: WeatherSnapshot,
        fixNanos: Long = 0L,
        isMove: Boolean = false
    ): WeatherSnapshot = cache.saveSnapshot(snapshot, fixNanos = fixNanos, isMove = isMove)

    /** Asks Android where the phone is now without touching the stored list or cached weather yet. */
    suspend fun locateCurrentPlace(
        nothingYet: Boolean,
        allowRecentCache: Boolean = true,
        lastFixNanos: Long = 0L,
        timeoutMs: Long = locateTimeoutMs(isLocated = !nothingYet, isRetry = false)
    ): LocatedPlace? = locationProvider.fetchCurrentLocation(
        nothingYet = nothingYet,
        allowRecentCache = allowRecentCache,
        lastFixNanos = lastFixNanos,
        timeoutMs = timeoutMs
    )

    /** Low-power background position lookup for placed "My Location" widgets. */
    suspend fun locateBackgroundPlace(
        nothingYet: Boolean,
        lastFixNanos: Long = 0L,
        timeoutMs: Long = RELOCATE_TIMEOUT_MS
    ): LocatedPlace? = locationProvider.fetchBackgroundLocation(
        nothingYet = nothingYet,
        lastFixNanos = lastFixNanos,
        timeoutMs = timeoutMs
    )

    /** Turns a background fix already delivered by LocationManager into a geocoded place. */
    suspend fun placeForBackgroundFix(
        latitude: Double,
        longitude: Double,
        elapsedRealtimeNanos: Long,
        lastFixNanos: Long = 0L
    ): LocatedPlace? = locationProvider.placeForBackgroundFix(
        latitude = latitude,
        longitude = longitude,
        elapsedRealtimeNanos = elapsedRealtimeNanos,
        lastFixNanos = lastFixNanos
    )

    fun hasGeocoder(): Boolean = locationProvider.hasGeocoder()

    /** Re-geocodes [place]'s known coordinates without requesting a fresh position. */
    suspend fun reverseGeocodePlace(place: SavedLocation): SavedLocation? =
        locationProvider.reverseGeocodePlace(place)

    /** Stores a moved place whose weather failed to load, dropping the old city's cached forecast. */
    suspend fun saveUnfetchedMove(place: SavedLocation, fixNanos: Long = 0L) =
        cache.saveUnfetchedMove(place, fixNanos = fixNanos)

    /** Stores a newly resolved name for the same place without dropping its cached forecast. */
    suspend fun renamePlace(place: SavedLocation, fixNanos: Long = 0L) =
        cache.renamePlace(place, fixNanos = fixNanos)

    /** Copies a live forecast into a newly pinned widget city so it renders at once without a fetch. */
    suspend fun seedWidgetPlaceSnapshot(fromLocationId: String, targetPlace: SavedLocation) =
        cache.seedWidgetPlaceSnapshot(fromLocationId, targetPlace)

    /** Removes cached forecasts of pinned widget places that no widget uses anymore. */
    suspend fun pruneWidgetSnapshots(activeWidgetPlaceIds: Set<String>) =
        cache.pruneWidgetSnapshots(activeWidgetPlaceIds)

    /**
     * Airports straight from the bundled list, then the same merged with Open-Meteo's cities. Where
     * those hold no city of note, a third answer follows with what other languages find (see
     * [CitySearch]). Without a network the airports remain and the result says cities are unavailable.
     */
    fun search(query: String): Flow<SearchResults> = flow {
        val airports = airportIndex.search(query)
        emit(SearchResults(AirportIndex.merge(query, emptyList(), airports), isLoading = true))
        delay(SEARCH_DEBOUNCE_MS)
        val language = ShownLanguage.ofPlaceNames
        val first = try {
            citySearch.first(query, language)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "City search failed: ${e.message}")
            null
        }
        fun answer(cities: List<GeocodingResult>, isLoading: Boolean) = SearchResults(
            items = AirportIndex.merge(query, cities, airports),
            isLoading = isLoading,
            citiesUnavailable = first == null
        )
        var cities = first.orEmpty().map { it.result }
        if (first != null && citySearch.isWorthWidening(query, language, first)) {
            emit(answer(cities, isLoading = true))
            // Whoever is still typing does not get as far as the extra requests
            delay(WIDEN_PAUSE_MS)
            cities = citySearch.widen(query, language, first)
        }
        emit(answer(cities, isLoading = false))
    }.flowOn(Dispatchers.Default)

    companion object {
        private const val TAG = "SleetData"
        private const val SEARCH_DEBOUNCE_MS = 200L
        private const val WIDEN_PAUSE_MS = 300L
    }
}

/**
 * For a city whose weather is not known yet: an empty sky, with the sun or moon where they really
 * are. Its figures are stand-ins that must not be shown, which `isLive = false` tells.
 */
internal fun clearSky(location: SavedLocation, sunCalc: SunCalcService, at: Instant = Instant.now()): WeatherSnapshot {
    // A phone that is nowhere yet has its time zone, and with it about the right hour of the day
    val longitude = if (location.isLocated) location.longitude else longitudeOf(location.timezoneId, at)
    val astronomy = sunCalc.compute(location.latitude, longitude, location.timezoneId, at)
    val condition = if (astronomy.solarElevationDeg > SUNRISE_ELEVATION_DEG) {
        WeatherCondition.CLEAR_DAY
    } else {
        WeatherCondition.CLEAR_NIGHT
    }
    return DefaultLocations.fallbackSnapshot(location, condition).copy(astronomy = astronomy)
}

/** The middle of a time zone, by its hours from Greenwich. */
private fun longitudeOf(timezoneId: String, at: Instant): Double =
    zoneOrUtc(timezoneId).rules.getOffset(at).totalSeconds / 240.0
