package com.sleetweather.app.widget

import android.content.Context
import android.os.SystemClock
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sleetweather.app.RequestHold
import com.sleetweather.app.wallpaper.Wallpapers
import com.sleetweather.core.data.DeviceLocationProvider
import com.sleetweather.core.data.LocatedPlace
import com.sleetweather.core.data.LocationSchedule
import com.sleetweather.core.data.PlaceChange
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.RefreshGate
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.data.isOtherPlaceFrom
import com.sleetweather.core.data.resolvePlaceChange
import com.sleetweather.core.data.reusableSavedForecast
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.shouldWatchBackgroundLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val PeriodicName = "widget-refresh"
private const val NowName = "widget-refresh-now"
private const val MoveName = "widget-location-move"
private const val FilmName = "widget-film"
private const val FilmAfterAllName = "widget-film-after-all"

/** Longer than the films take that somebody waits for, on most phones. */
private const val AfterAllSeconds = 30L
private const val IsAsked = "asked"
private const val MoveLat = "move_lat"
private const val MoveLon = "move_lon"
private const val MoveNanos = "move_nanos"

/** The app and the worker share the cache, so anything younger than this is not fetched again. */
internal const val FreshForMs = 25 * 60_000L

/** Outcome of one background widget refresh pass, kept plain for unit testing. */
internal data class WidgetRefreshOutcome(
    val failed: Boolean,
    val needsConnectedFollowUp: Boolean,
    val updatedMyLocation: Boolean,
    val forecastCitiesToRefreshWaves: List<SavedLocation>
)

/**
 * Coordinates one background widget refresh pass:
 * 1. If a "My Location" widget is placed and background location is allowed, checks where the phone
 *    is using the app's own [resolvePlaceChange] rules (3 km with another name, 5 km otherwise).
 * 2. On a move, fetches weather first and stores place + name + weather together; on failure or hold,
 *    reuses a nearby saved city's valid forecast or records an unfetched move (honest empty state).
 * 3. Refreshes all forecast widgets' cities whose cache is missing, for another place, or >= [FreshForMs].
 */
internal suspend fun runBackgroundWidgetRefresh(
    hasMyLocationWidget: Boolean,
    hasMyLocationForecastWidget: Boolean,
    forecastCities: List<SavedLocation>,
    allSavedLocations: List<SavedLocation>,
    isForegroundLocationUsable: Boolean,
    canLocateInBackground: Boolean,
    canCommitCurrentPlace: suspend () -> Boolean,
    isAsked: Boolean,
    nowMs: Long,
    locate: suspend (nothingYet: Boolean) -> LocatedPlace?,
    storedSnapshot: suspend (id: String) -> WeatherSnapshot?,
    isHeld: suspend (id: String) -> Boolean,
    isAsking: suspend (id: String) -> Boolean,
    onMoved: suspend (id: String) -> Unit,
    fetchWeather: suspend (place: SavedLocation, isStored: Boolean) -> Result<WeatherSnapshot>,
    saveCurrentSnapshot: suspend (snapshot: WeatherSnapshot, fixNanos: Long, isMove: Boolean) -> Unit,
    saveUnfetchedMove: suspend (place: SavedLocation, fixNanos: Long) -> Unit,
    renamePlace: suspend (place: SavedLocation, fixNanos: Long) -> Unit
): WidgetRefreshOutcome {
    var failed = false
    var needsConnectedFollowUp = false
    var updatedMyLocation = false
    var myLocationHandled = false
    var effectiveHere = allSavedLocations.firstOrNull { it.isCurrentLocation }
    val waveCities = LinkedHashMap<String, SavedLocation>()

    if (hasMyLocationWidget && isForegroundLocationUsable && canLocateInBackground && effectiveHere != null) {
        val located = locate(!effectiveHere.isLocated)
        if (located != null && canCommitCurrentPlace()) {
            when (val change = resolvePlaceChange(effectiveHere, located.location, allSavedLocations)) {
                is PlaceChange.Unchanged -> Unit
                is PlaceChange.Named -> {
                    renamePlace(change.place, located.elapsedRealtimeNanos)
                    effectiveHere = change.place
                    updatedMyLocation = true
                }
                is PlaceChange.Moved -> {
                    myLocationHandled = true
                    onMoved(change.place.id)
                    if (!hasMyLocationForecastWidget) {
                        // Moon-only widget on My Location: update the place without calling Open-Meteo
                        if (canCommitCurrentPlace()) {
                            saveUnfetchedMove(change.place, located.elapsedRealtimeNanos)
                            effectiveHere = change.place
                            updatedMyLocation = true
                        }
                    } else {
                        val held = !isAsked && isHeld(change.place.id)
                        val alreadyAsking = isAsking(change.place.id)
                        val fetched = if (!held && !alreadyAsking) {
                            fetchWeather(change.place, false)
                        } else {
                            null
                        }
                        val live = fetched?.getOrNull()
                        if (canCommitCurrentPlace()) {
                            if (live != null) {
                                val resolved = change.place.copy(timezoneId = live.location.timezoneId)
                                saveCurrentSnapshot(live.copy(location = resolved), located.elapsedRealtimeNanos, true)
                                effectiveHere = resolved
                                waveCities[resolved.id] = resolved
                                updatedMyLocation = true
                            } else if (!alreadyAsking) {
                                if (fetched?.isFailure == true) {
                                    failed = true
                                    needsConnectedFollowUp = true
                                }
                                val storedById = HashMap<String, WeatherSnapshot>()
                                for (city in allSavedLocations) {
                                    if (!city.isCurrentLocation) storedSnapshot(city.id)?.let { storedById[city.id] = it }
                                }
                                val reused = reusableSavedForecast(change.place, allSavedLocations, storedById::get, nowMs)
                                if (reused != null) {
                                    saveCurrentSnapshot(reused, located.elapsedRealtimeNanos, true)
                                    effectiveHere = reused.location
                                    waveCities[reused.location.id] = reused.location
                                } else {
                                    saveUnfetchedMove(change.place, located.elapsedRealtimeNanos)
                                    effectiveHere = change.place
                                }
                                updatedMyLocation = true
                            }
                        }
                    }
                }
            }
        }
    }

    // Refresh remaining forecast widget cities (including unchanged My Location when foreground is on)
    val citiesToCheck = LinkedHashMap<String, SavedLocation>()
    for (city in forecastCities) {
        if (city.isCurrentLocation) {
            if (!isForegroundLocationUsable || myLocationHandled) continue
            val here = effectiveHere ?: continue
            if (here.isLocated) citiesToCheck[here.id] = here
        } else if (city.isLocated) {
            citiesToCheck[city.id] = city
        }
    }

    for (location in citiesToCheck.values) {
        val snapshot = storedSnapshot(location.id)
        val fresh = snapshot != null &&
            !snapshot.location.isOtherPlaceFrom(location) &&
            nowMs - snapshot.fetchedAtEpochMs in 0 until FreshForMs
        if (!fresh) {
            if (isAsking(location.id)) {
                waveCities[location.id] = location
                continue
            }
            if (!isAsked && isHeld(location.id)) {
                failed = true
                continue
            }
            val result = fetchWeather(location, true)
            if (result.isSuccess) {
                waveCities[location.id] = result.getOrNull()?.location ?: location
            } else {
                failed = true
            }
        } else {
            waveCities[location.id] = location
        }
    }

    return WidgetRefreshOutcome(
        failed = failed,
        needsConnectedFollowUp = needsConnectedFollowUp,
        updatedMyLocation = updatedMyLocation,
        forecastCitiesToRefreshWaves = waveCities.values.toList()
    )
}

/** Fetches the cities that placed widgets show, checking background location when permitted, then redraws them. */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val allIds = Widgets.placedIds(context)
        val forecastIds = Widgets.idsWithForecast(context)
        // The live wallpaper asks for its city as a widget does, but draws itself
        val cityIds = Widgets.cityIds(context)
        val forecastCityIds = Widgets.forecastCityIds(context)
        val store = WidgetStore(context)
        val provider = DeviceLocationProvider(context)
        val prefsRepo = PreferencesRepository(context)
        val isLocationOnInSleet = prefsRepo.locationAnswers()?.isTurnedOff != true
        val hasMyLocationWidget = store.hasMyLocationWidget(cityIds)
        val hasMyLocationForecastWidget = store.hasMyLocationWidget(forecastCityIds)
        val canLocateInBackground = shouldWatchBackgroundLocation(
            isDeclaredInBuild = provider.isBackgroundLocationDeclared(),
            hasMyLocationWidget = hasMyLocationWidget,
            isLocationOnInSleet = isLocationOnInSleet,
            hasForegroundPermission = provider.hasLocationPermission(),
            hasBackgroundPermission = provider.hasBackgroundLocationPermission(),
            isPhoneLocating = provider.isPhoneLocating()
        )
        BackgroundLocationWatch.sync(context)
        if (forecastCityIds.isEmpty() && !canLocateInBackground) {
            WidgetWork.cancel(context)
            return Result.success()
        }

        val cache = WeatherCacheDatabase.get(context)
        val repository = WeatherRepository(context)
        val allSaved = cache.getSavedLocations()
        // A run that a move set off may be offline, and is about where the phone is: other cities wait their turn
        val isMoveRun = MoveName in tags
        val forecastCities = forecastCityIds.asList()
            .mapNotNull { id -> store.resolveLocation(id, allSaved) }
            .distinctBy { it.id }
            .filter { !isMoveRun || it.isCurrentLocation }
        val isForegroundLocationUsable = provider.hasLocationPermission() && isLocationOnInSleet
        val isAsked = inputData.getBoolean(IsAsked, false) && runAttemptCount == 0
        val hasMoveHint = inputData.keyValueMap.containsKey(MoveLat) &&
            inputData.keyValueMap.containsKey(MoveLon) &&
            inputData.keyValueMap.containsKey(MoveNanos)
        val hintLat = inputData.getDouble(MoveLat, Double.NaN)
        val hintLon = inputData.getDouble(MoveLon, Double.NaN)
        val hintNanos = inputData.getLong(MoveNanos, 0L)

        withContext(Dispatchers.Main) { RequestHold.restore(context) }

        val outcome = runBackgroundWidgetRefresh(
            hasMyLocationWidget = hasMyLocationWidget,
            hasMyLocationForecastWidget = hasMyLocationForecastWidget,
            forecastCities = forecastCities,
            allSavedLocations = allSaved,
            isForegroundLocationUsable = isForegroundLocationUsable,
            canLocateInBackground = canLocateInBackground,
            canCommitCurrentPlace = {
                provider.hasBackgroundLocationPermission() &&
                    provider.isPhoneLocating() &&
                    prefsRepo.locationAnswers()?.isTurnedOff != true
            },
            isAsked = isAsked,
            nowMs = System.currentTimeMillis(),
            locate = { nothingYet ->
                val schedule = LocationSchedule.ofThisRun
                val lastNanos = schedule.lastFixNanos
                val found = if (hasMoveHint && hintNanos > 0L) {
                    repository.placeForBackgroundFix(hintLat, hintLon, hintNanos, lastNanos)
                        ?: repository.locateBackgroundPlace(nothingYet, lastNanos)
                } else if (!nothingYet && !isAsked && schedule.isFresh(SystemClock.elapsedRealtime())) {
                    // The open app (or a recent move) located less than 2 minutes ago
                    null
                } else {
                    repository.locateBackgroundPlace(nothingYet, lastNanos)
                }
                found?.also { schedule.recordExternalFix(it.elapsedRealtimeNanos, SystemClock.elapsedRealtime()) }
            },
            storedSnapshot = { id -> cache.getSnapshot(id) },
            isHeld = { id -> withContext(Dispatchers.Main) { RefreshGate.ofThisRun.isHeld(id, System.currentTimeMillis()) } },
            isAsking = { id -> withContext(Dispatchers.Main) { RefreshGate.ofThisRun.isAsking(id) } },
            onMoved = { id ->
                withContext(Dispatchers.Main) { RefreshGate.ofThisRun.moved(id) }
                repository.wavesMoved(id)
            },
            fetchWeather = { place, isStored -> fetch(repository, place, isStored) },
            saveCurrentSnapshot = { snapshot, fixNanos, isMove ->
                repository.keep(snapshot, fixNanos = fixNanos, isMove = isMove)
            },
            saveUnfetchedMove = { place, fixNanos -> repository.saveUnfetchedMove(place, fixNanos = fixNanos) },
            renamePlace = { place, fixNanos -> repository.renamePlace(place, fixNanos = fixNanos) }
        )

        val idsToRedraw = if (outcome.updatedMyLocation || !isForegroundLocationUsable) allIds else forecastIds
        Widgets.update(context, idsToRedraw)
        Wallpapers.tell()

        // Only now, as the weather never waits for the server of the waves
        val gotWaves = outcome.forecastCitiesToRefreshWaves.map { location ->
            val stored = cache.getSnapshot(location.id) ?: return@map false
            repository.refreshWaves(location).let { it != null && it != stored.waves }
        }
        if (true in gotWaves) {
            Widgets.update(context, forecastIds)
            Wallpapers.tell()
        }

        repository.pruneWidgetSnapshots(store.activePinnedIds(Widgets.pinningIds(context)))

        if (outcome.needsConnectedFollowUp && isMoveRun) {
            WidgetWork.refreshNow(context)
            return Result.success()
        }
        // A periodic run just waits for its next turn; a one-off has no other.
        return if (outcome.failed && NowName in tags && runAttemptCount < 3) Result.retry() else Result.success()
    }

    /**
     * As in the app, nothing is asked while the server or a failure says to wait, unless somebody has just
     * set up the widget. The gate is that of the app, so each knows what the other has been told.
     */
    private suspend fun fetch(
        repository: WeatherRepository,
        location: SavedLocation,
        isStored: Boolean
    ): kotlin.Result<WeatherSnapshot> = withContext(Dispatchers.Main) {
        RequestHold.restore(applicationContext)
        val gate = RefreshGate.ofThisRun
        gate.started(location.id)
        try {
            repository.refresh(location, isStored = isStored)
                .onSuccess { gate.succeeded(location.id) }
                .onFailure { gate.failed(location.id, it, System.currentTimeMillis()) }
        } finally {
            gate.ended(location.id)
        }
    }
}

/**
 * Makes the films of widgets that move, from what is stored. Nothing plans it: it follows an update that
 * found a widget whose film is no longer right, while the phone is awake for that anyway.
 */
class WidgetFilmWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Widgets.update(applicationContext, Widgets.idsThatMove(applicationContext), Widgets.UNTIL_READY)
        return Result.success()
    }
}

/** Scheduled only while a widget is placed or the live wallpaper is in use. WorkManager restores it after a reboot. */
internal object WidgetWork {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(online)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PeriodicName, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Keeps periodic work scheduled only while a forecast widget, a following My Location widget or the live wallpaper is there. */
    suspend fun syncSchedule(context: Context) {
        val app = context.applicationContext
        val hasForecast = Widgets.forecastCityIds(app).isNotEmpty()
        val hasFollowingMyLocation = WidgetStore(app).hasMyLocationWidget(Widgets.cityIds(app)) &&
            DeviceLocationProvider(app).hasBackgroundLocationPermission() &&
            PreferencesRepository(app).locationAnswers()?.isTurnedOff != true
        if (hasForecast || hasFollowingMyLocation) ensurePeriodic(app) else cancel(app)
    }

    /** [isAsked]: somebody has just set up a widget, which waits for no earlier refusal. */
    fun refreshNow(context: Context, isAsked: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setConstraints(online)
            .setInputData(workDataOf(IsAsked to isAsked))
            .addTag(NowName)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NowName, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * Runs promptly after [LocationMoveReceiver] reports a >= 3 km move, even offline so the widget
     * can switch to a nearby saved city's forecast or an honest empty state at once.
     */
    fun onLocationMoved(context: Context, latitude: Double, longitude: Double, elapsedRealtimeNanos: Long) {
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setInputData(workDataOf(MoveLat to latitude, MoveLon to longitude, MoveNanos to elapsedRealtimeNanos))
            .addTag(MoveName)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(MoveName, ExistingWorkPolicy.REPLACE, request)
    }

    /** @param isUrgent somebody has just placed or changed the widget and looks at it. */
    fun film(context: Context, isUrgent: Boolean) {
        // Whatever is under way is gone on with, see [WidgetStudio.Making]
        if (isUrgent) {
            FilmReceiver.send(context)
            // A message is gone with the app, should Android end it, as it does on a full phone that has just started
            val afterAll = OneTimeWorkRequestBuilder<WidgetFilmWorker>().setInitialDelay(AfterAllSeconds, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(FilmAfterAllName, ExistingWorkPolicy.KEEP, afterAll)
            return
        }
        val request = OneTimeWorkRequestBuilder<WidgetFilmWorker>()
            // The setup screen that asks for it is gone by then, and need not be spared
            .setInitialDelay(1, TimeUnit.SECONDS)
            .build()
        // One that is under way may have begun with older weather, so this one comes after it
        WorkManager.getInstance(context).enqueueUniqueWork(FilmName, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** No widget moves any more. */
    fun cancelFilms(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(FilmName)
        filmsDone(context)
    }

    /** All that somebody waited for is there. */
    fun filmsDone(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(FilmAfterAllName)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PeriodicName)
        WorkManager.getInstance(context).cancelUniqueWork(NowName)
        WorkManager.getInstance(context).cancelUniqueWork(MoveName)
    }
}
