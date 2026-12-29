package com.sleetweather.app

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sleetweather.core.data.LocateTrigger
import com.sleetweather.core.data.LocatedPlace
import com.sleetweather.core.data.LocationSchedule
import com.sleetweather.core.data.PlaceChange
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.data.resolvePlaceChange
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds foreground location cancellation, serialization and retry timing for "My Location" so the
 * main screen does not manage lifecycle observers or retry math itself.
 */
internal class ForegroundLocationRunner(
    private val lifecycle: Lifecycle,
    private val repository: WeatherRepository,
    val schedule: LocationSchedule = LocationSchedule.ofThisRun
) {
    private val lock = Mutex()
    private var activeLocate: Job? = null

    fun cancelActive() {
        activeLocate?.cancel()
    }

    fun reset() {
        cancelActive()
        schedule.reset()
    }

    /** Milliseconds until the next foreground retry, plus a small margin so timers wake past it. */
    fun millisUntilRetry(): Long? =
        schedule.millisUntilRetry(SystemClock.elapsedRealtime())?.plus(50L)

    suspend fun locateWhileInFront(
        nothingYet: Boolean,
        allowRecentCache: Boolean,
        lastFixNanos: Long
    ): LocatedPlace? {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) throw CancellationException("Background")
        return coroutineScope {
            val job = async { repository.locateCurrentPlace(nothingYet, allowRecentCache, lastFixNanos) }
            activeLocate = job
            try {
                job.await()
            } finally {
                if (activeLocate === job) activeLocate = null
            }
        }
    }

    suspend fun refresh(
        cityId: String,
        trigger: LocateTrigger,
        allLocations: () -> List<SavedLocation>,
        canLocate: () -> Boolean,
        canCommit: () -> Boolean,
        isForecastDue: (SavedLocation) -> Boolean,
        loadNewer: suspend (SavedLocation) -> Unit,
        onMoved: suspend (SavedLocation) -> Unit,
        fetchWeather: suspend (SavedLocation, isAsked: Boolean) -> Result<WeatherSnapshot>,
        awaitRest: suspend () -> Unit,
        onCommitLive: (place: SavedLocation, snapshot: WeatherSnapshot, isAsked: Boolean) -> Unit,
        onCommitMovedEmpty: (place: SavedLocation, emptySky: WeatherSnapshot) -> Unit,
        onCommitRenamed: (place: SavedLocation) -> Unit,
        onRefreshUnchanged: suspend (place: SavedLocation, isAsked: Boolean) -> Unit,
        onHeldWithoutData: (SavedLocation) -> Unit,
        runUninterrupted: suspend (suspend () -> Unit) -> Unit
    ) {
        lock.withLock {
            val current = allLocations().firstOrNull { it.id == cityId } ?: return
            if (current.isLocated) loadNewer(current)
            val latest = allLocations().firstOrNull { it.id == cityId } ?: return
            refreshCurrentLocation(
                known = latest,
                trigger = trigger,
                schedule = schedule,
                canLocate = canLocate,
                canCommit = { canCommit() && allLocations().any { it.id == latest.id } },
                isForecastDue = isForecastDue,
                nowMs = SystemClock::elapsedRealtime,
                locate = ::locateWhileInFront,
                resolve = { known, found -> resolvePlaceChange(known, found, allLocations()) },
                onMoved = onMoved,
                fetchWeather = fetchWeather,
                clearSky = repository::clearSky,
                awaitRest = awaitRest,
                onCommitLive = onCommitLive,
                onCommitMovedEmpty = onCommitMovedEmpty,
                onCommitRenamed = onCommitRenamed,
                onRefreshUnchanged = onRefreshUnchanged,
                runUninterrupted = runUninterrupted
            )
            allLocations().firstOrNull { it.id == cityId }?.let(onHeldWithoutData)
        }
    }
}

@Composable
internal fun rememberForegroundLocationRunner(repository: WeatherRepository): ForegroundLocationRunner {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val runner = remember(lifecycle, repository) { ForegroundLocationRunner(lifecycle, repository) }
    DisposableEffect(lifecycle, runner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) runner.cancelActive()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runner.cancelActive()
        }
    }
    return runner
}

/**
 * Coordinates locating "My Location" and updating its weather so that on a move the new city's
 * name, weather, sky, skyline and waves replace the old city together after [awaitRest], and a
 * failed or held weather request shows an honest empty state rather than the old city's figures.
 */
internal suspend fun refreshCurrentLocation(
    known: SavedLocation,
    trigger: LocateTrigger,
    schedule: LocationSchedule,
    canLocate: () -> Boolean,
    canCommit: () -> Boolean,
    isForecastDue: (SavedLocation) -> Boolean,
    nowMs: () -> Long,
    locate: suspend (nothingYet: Boolean, allowRecentCache: Boolean, lastFixNanos: Long) -> LocatedPlace?,
    resolve: (known: SavedLocation, found: SavedLocation) -> PlaceChange,
    onMoved: suspend (SavedLocation) -> Unit,
    fetchWeather: suspend (SavedLocation, isAsked: Boolean) -> Result<WeatherSnapshot>,
    clearSky: (SavedLocation) -> WeatherSnapshot,
    awaitRest: suspend () -> Unit,
    onCommitLive: (place: SavedLocation, snapshot: WeatherSnapshot, isAsked: Boolean) -> Unit,
    onCommitMovedEmpty: (place: SavedLocation, emptySky: WeatherSnapshot) -> Unit,
    onCommitRenamed: (place: SavedLocation) -> Unit,
    onRefreshUnchanged: suspend (place: SavedLocation, isAsked: Boolean) -> Unit,
    runUninterrupted: suspend (suspend () -> Unit) -> Unit = { it() }
) {
    val isAsked = trigger == LocateTrigger.USER_ASKED
    if (!canLocate()) {
        if (known.isLocated && (isAsked || isForecastDue(known))) onRefreshUnchanged(known, isAsked)
        return
    }
    val forecastDue = known.isLocated && isForecastDue(known)
    if (!schedule.shouldLocate(trigger, isLocated = known.isLocated, isForecastDue = forecastDue, nowMs = nowMs())) {
        if (known.isLocated && (isAsked || isForecastDue(known))) onRefreshUnchanged(known, isAsked)
        return
    }

    schedule.onAttemptStarted(trigger)
    val located = locate(!known.isLocated, !isAsked, schedule.lastFixNanos)
    if (!canCommit()) return

    if (located == null) {
        schedule.recordFailure(nowMs())
        if (known.isLocated && (isAsked || isForecastDue(known))) onRefreshUnchanged(known, isAsked)
        return
    }

    schedule.recordSuccess(located.isFresh, located.elapsedRealtimeNanos, nowMs())
    when (val change = resolve(known, located.location)) {
        is PlaceChange.Unchanged -> {
            if (isAsked || isForecastDue(change.place)) onRefreshUnchanged(change.place, isAsked)
        }
        is PlaceChange.Named -> {
            runUninterrupted {
                awaitRest()
                if (!canCommit()) return@runUninterrupted
                onCommitRenamed(change.place)
            }
            if (isAsked || isForecastDue(change.place)) onRefreshUnchanged(change.place, isAsked)
        }
        is PlaceChange.Moved -> {
            runUninterrupted {
                onMoved(change.place)
                val canFetch = isAsked || isForecastDue(change.place)
                val result = if (canFetch) fetchWeather(change.place, isAsked) else null
                awaitRest()
                if (!canCommit()) return@runUninterrupted
                val live = result?.getOrNull()
                if (live != null) {
                    val resolved = change.place.copy(timezoneId = live.location.timezoneId)
                    onCommitLive(resolved, live, isAsked)
                } else {
                    onCommitMovedEmpty(change.place, clearSky(change.place))
                }
            }
        }
    }
}

/**
 * Starts refreshing "My Location" at once beside the other cities, while still giving the visible
 * saved city priority over the remaining saved cities. Any previously hidden saved city that
 * reappears once the phone moves away is refreshed right after.
 */
internal suspend fun refreshCitiesConcurrently(
    savedLocations: () -> List<SavedLocation>,
    allLocations: () -> List<SavedLocation>,
    currentPage: () -> Int,
    refreshHere: suspend (SavedLocation) -> Unit,
    refreshOther: suspend (SavedLocation) -> Unit
) {
    val cities = savedLocations()
    val hiddenBefore = allLocations() - cities.toSet()
    val here = cities.firstOrNull { it.isCurrentLocation }
    val rest = cities.filterNot { it.isCurrentLocation }
    val visible = cities.getOrNull(currentPage().coerceIn(0, cities.lastIndex.coerceAtLeast(0)))
    val firstOther = visible?.takeIf { !it.isCurrentLocation && it.isLocated }
    coroutineScope {
        if (here != null) launch { refreshHere(here) }
        launch {
            if (firstOther != null) refreshOther(firstOther)
            coroutineScope {
                rest.filter { it.id != firstOther?.id }.forEach { launch { refreshOther(it) } }
            }
        }
    }
    // The phone has left them meanwhile, so they have their own cards again
    val shownNow = savedLocations().toSet()
    hiddenBefore.filter { it in shownNow }.forEach { refreshOther(it) }
}
