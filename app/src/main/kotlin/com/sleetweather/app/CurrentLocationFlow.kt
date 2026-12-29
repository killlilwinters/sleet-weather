package com.sleetweather.app

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sleetweather.core.data.LocateAction
import com.sleetweather.core.data.LocateTrigger
import com.sleetweather.core.data.LocatedPlace
import com.sleetweather.core.data.LocationSchedule
import com.sleetweather.core.data.PlaceChange
import com.sleetweather.core.data.REFRESH_AGE_MS
import com.sleetweather.core.data.StoredCurrentPlace
import com.sleetweather.core.data.isLongLocate
import com.sleetweather.core.data.isOtherPlaceFrom
import com.sleetweather.core.data.locateTimeoutMs
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Owns foreground location runs for "My Location":
 * - Cancels active lookups immediately on ON_STOP or Location-off.
 * - Runs long looks (30 s retries and unlocated fixes) detached in [scope] so neither other cities'
 *   requests nor KeepForecastsFresh wait on cold GPS acquisition.
 * - Lets dock taps, new arrivals and Location-on end an earlier look and start their own at once.
 */
internal class ForegroundLocationRunner(
    private val scope: CoroutineScope,
    private val isInForeground: () -> Boolean,
    val schedule: LocationSchedule = LocationSchedule.ofThisRun,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime
) {
    private var activeRun: Job? = null
    private var generation: Long = 0L

    val isRunning: Boolean get() = activeRun?.isActive == true

    fun cancelActive() {
        generation++
        activeRun?.cancel()
        activeRun = null
    }

    fun reset() {
        cancelActive()
        schedule.reset()
    }

    /** Milliseconds until the next foreground retry, or null while a look is already running or none is due. */
    fun millisUntilRetry(): Long? =
        if (isRunning) null else schedule.millisUntilRetry(nowMs())?.plus(50L)

    /** Ensures a location lookup never starts after leaving the foreground. */
    fun checkForeground() {
        if (!isInForeground()) throw CancellationException("Background")
    }

    /**
     * Runs [block] with the timeout for [trigger] and [known]. [block] returns true only when this
     * run itself failed a location look and scheduled a retry. Long looks run detached so callers do
     * not block; [LocateTrigger.USER_ASKED], [LocateTrigger.ARRIVAL] and [LocateTrigger.LOCATION_TURNED_ON]
     * end any earlier running look and start immediately.
     *
     * [onRetryScheduled] is called at most once, only when this run itself looked for the position,
     * scheduled a retry, and its caller will not learn the new wait directly (detached long looks,
     * or looks started outside the refresh loop such as dock taps and Location-on).
     */
    suspend fun run(
        known: SavedLocation,
        trigger: LocateTrigger,
        canLocate: () -> Boolean,
        isForecastDue: (SavedLocation) -> Boolean,
        hasGeocoder: () -> Boolean,
        fromLoop: Boolean = false,
        onRetryScheduled: () -> Unit = {},
        block: suspend (timeoutMs: Long) -> Boolean
    ) {
        val preempts = trigger == LocateTrigger.USER_ASKED ||
            trigger == LocateTrigger.ARRIVAL ||
            trigger == LocateTrigger.LOCATION_TURNED_ON
        if (isRunning && !preempts) return

        val now = nowMs()
        val isRetry = trigger == LocateTrigger.SCHEDULED && schedule.isRetryDue(now)
        val forecastDue = known.isLocated && isForecastDue(known)
        val action = if (canLocate()) {
            schedule.decideAction(
                trigger = trigger,
                isLocated = known.isLocated,
                isUnnamed = known.name == DefaultLocations.UNNAMED,
                hasGeocoder = hasGeocoder(),
                isForecastDue = forecastDue,
                nowMs = now
            )
        } else {
            LocateAction.SKIP
        }
        val shouldPreempt = preempts && (action != LocateAction.SKIP || trigger == LocateTrigger.USER_ASKED)
        if (isRunning && !shouldPreempt) return

        val isLong = action == LocateAction.LOCATE && isLongLocate(isLocated = known.isLocated, isRetry = isRetry)
        val timeoutMs = locateTimeoutMs(isLocated = known.isLocated, isRetry = isRetry)
        val needsWakeIfRetryScheduled = action == LocateAction.LOCATE && (isLong || !fromLoop)

        if (shouldPreempt) activeRun?.cancel()
        val myGen = ++generation
        val job = scope.launch {
            var retryScheduledByThisRun = false
            try {
                retryScheduledByThisRun = block(timeoutMs)
            } finally {
                val isLatest = generation == myGen
                if (isLatest) activeRun = null
                // Wake KeepForecastsFresh only after activeRun is cleared so millisUntilRetry() sees the new wait
                if (isLatest && retryScheduledByThisRun && needsWakeIfRetryScheduled) onRetryScheduled()
            }
        }
        activeRun = job.takeIf { it.isActive }
        if (!isLong) job.join()
    }
}

@Composable
internal fun rememberForegroundLocationRunner(): ForegroundLocationRunner {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val runner = remember(lifecycle, scope) {
        ForegroundLocationRunner(
            scope = scope,
            isInForeground = { lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) }
        )
    }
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
 * name, weather, sky, skyline and waves replace the old city together after [awaitRest]. If the
 * moved place's weather fails or is held, reuses a valid nearby saved city's forecast when available,
 * otherwise shows an honest empty sky rather than the old city's figures.
 *
 * Returns true only when this call itself asked for a position, failed, and scheduled a retry.
 */
internal suspend fun refreshCurrentLocation(
    known: SavedLocation,
    trigger: LocateTrigger,
    schedule: LocationSchedule,
    canLocate: () -> Boolean,
    canCommit: () -> Boolean,
    isForecastDue: (SavedLocation) -> Boolean,
    nowMs: () -> Long,
    timeoutMs: Long = locateTimeoutMs(isLocated = known.isLocated, isRetry = false),
    hasGeocoder: () -> Boolean = { true },
    locate: suspend (nothingYet: Boolean, allowRecentCache: Boolean, lastFixNanos: Long, timeoutMs: Long) -> LocatedPlace?,
    geocode: suspend (SavedLocation) -> SavedLocation? = { null },
    resolve: (known: SavedLocation, found: SavedLocation) -> PlaceChange,
    onMoved: suspend (SavedLocation) -> Unit,
    fetchWeather: suspend (SavedLocation, isAsked: Boolean) -> Result<WeatherSnapshot>,
    reusableSaved: (SavedLocation) -> WeatherSnapshot? = { null },
    clearSky: (SavedLocation) -> WeatherSnapshot,
    awaitRest: suspend () -> Unit,
    onCommitLive: (place: SavedLocation, snapshot: WeatherSnapshot, isAsked: Boolean) -> Unit,
    onCommitReused: (place: SavedLocation, snapshot: WeatherSnapshot) -> Unit = { _, _ -> },
    onCommitMovedEmpty: (place: SavedLocation, emptySky: WeatherSnapshot) -> Unit,
    onCommitRenamed: (place: SavedLocation) -> Unit,
    onRefreshUnchanged: suspend (place: SavedLocation, isAsked: Boolean) -> Unit,
    runUninterrupted: suspend (suspend () -> Unit) -> Unit = { it() }
): Boolean {
    val isAsked = trigger == LocateTrigger.USER_ASKED
    if (!canLocate()) {
        if (known.isLocated && (isAsked || isForecastDue(known))) onRefreshUnchanged(known, isAsked)
        return false
    }
    val forecastDue = known.isLocated && isForecastDue(known)
    when (
        schedule.decideAction(
            trigger = trigger,
            isLocated = known.isLocated,
            isUnnamed = known.name == DefaultLocations.UNNAMED,
            hasGeocoder = hasGeocoder(),
            isForecastDue = forecastDue,
            nowMs = nowMs()
        )
    ) {
        LocateAction.SKIP -> {
            if (known.isLocated && (isAsked || isForecastDue(known))) onRefreshUnchanged(known, isAsked)
            return false
        }
        LocateAction.NAME_ONLY -> {
            val named = geocode(known)?.takeIf { it.name != DefaultLocations.UNNAMED }
            if (!canCommit()) return false
            val place = if (named != null) {
                runUninterrupted {
                    awaitRest()
                    if (!canCommit()) return@runUninterrupted
                    onCommitRenamed(named)
                }
                named
            } else {
                known
            }
            if (isAsked || isForecastDue(place)) onRefreshUnchanged(place, isAsked)
            return false
        }
        LocateAction.LOCATE -> Unit
    }

    schedule.onAttemptStarted(trigger)
    val located = locate(!known.isLocated, !isAsked, schedule.lastFixNanos, timeoutMs)
    if (!canCommit()) return false

    if (located == null) {
        val failedAt = nowMs()
        schedule.recordFailure(failedAt)
        val retryScheduled = schedule.millisUntilRetry(failedAt) != null
        if (known.isLocated && (isAsked || isForecastDue(known))) onRefreshUnchanged(known, isAsked)
        return retryScheduled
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
                    val reused = reusableSaved(change.place)
                    if (reused != null) {
                        onCommitReused(reused.location, reused)
                    } else {
                        onCommitMovedEmpty(change.place, clearSky(change.place))
                    }
                }
            }
        }
    }
    return false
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

/**
 * Responds to a change in location access or phone Location toggle: resets and wakes the loop when
 * off, or starts locating "My Location" at once when on so it never waits behind slow forecasts.
 */
internal fun handleLocationToggle(
    isUsable: Boolean,
    scope: CoroutineScope,
    onReset: () -> Unit,
    onWakeLoop: () -> Unit,
    startImmediateLocate: suspend () -> Unit
) {
    if (!isUsable) {
        onReset()
        onWakeLoop()
    } else {
        scope.launch { startImmediateLocate() }
    }
}

/**
 * Milliseconds until [KeepForecastsFresh] should next wake for either a located city's forecast
 * or a pending foreground location retry. An unlocated "My Location" has no forecast to age and
 * must not force 30-second wakeups after retries end.
 */
internal fun nextRefreshWaitMs(
    savedLocations: List<SavedLocation>,
    canLocate: Boolean,
    millisUntilForecast: (SavedLocation) -> Long,
    millisUntilLocateRetry: () -> Long?
): Long {
    val forecastWait = savedLocations.filter { it.isLocated }.minOfOrNull(millisUntilForecast) ?: REFRESH_AGE_MS
    val locateWait = if (canLocate) millisUntilLocateRetry() else null
    return minOf(forecastWait, locateWait ?: REFRESH_AGE_MS)
}

/**
 * Adopts a newer "My Location" state written to SQLite by the background widget worker into the
 * open app without a jump, waiting for [awaitRest] before mutating on-screen state.
 */
internal suspend fun adoptExternalCurrentPlace(
    stored: StoredCurrentPlace,
    currentLocation: () -> SavedLocation?,
    currentSnapshot: () -> WeatherSnapshot?,
    canCommit: () -> Boolean,
    clearSky: (SavedLocation) -> WeatherSnapshot,
    awaitRest: suspend () -> Unit,
    onAdoptedLive: (place: SavedLocation, snapshot: WeatherSnapshot) -> Unit,
    onAdoptedEmpty: (place: SavedLocation, emptySky: WeatherSnapshot) -> Unit,
    onAdoptedRenamed: (place: SavedLocation) -> Unit
): Boolean {
    fun needsAdoption(memLocation: SavedLocation, memSnapshot: WeatherSnapshot?): Boolean {
        val moved = stored.location.isLocated != memLocation.isLocated ||
            (stored.location.isLocated && stored.location.isOtherPlaceFrom(memLocation))
        if (moved) return true
        val renamed = stored.location.name != DefaultLocations.UNNAMED && stored.location.name != memLocation.name
        if (renamed) return true
        val dbSnap = stored.snapshot
        return dbSnap != null && dbSnap.isLive &&
            (memSnapshot == null || !memSnapshot.isLive || dbSnap.fetchedAtEpochMs > memSnapshot.fetchedAtEpochMs)
    }

    val beforeLocation = currentLocation() ?: return false
    if (!needsAdoption(beforeLocation, currentSnapshot())) return false

    awaitRest()
    if (!canCommit()) return false
    val latestLocation = currentLocation() ?: return false
    val latestSnapshot = currentSnapshot()
    if (!needsAdoption(latestLocation, latestSnapshot)) return false

    val moved = stored.location.isLocated != latestLocation.isLocated ||
        (stored.location.isLocated && stored.location.isOtherPlaceFrom(latestLocation))
    val dbSnap = stored.snapshot?.takeIf { it.isLive && !it.location.isOtherPlaceFrom(stored.location) }

    when {
        moved && dbSnap != null -> onAdoptedLive(stored.location, dbSnap)
        moved -> onAdoptedEmpty(stored.location, clearSky(stored.location))
        dbSnap != null && (latestSnapshot == null || !latestSnapshot.isLive || dbSnap.fetchedAtEpochMs > latestSnapshot.fetchedAtEpochMs) -> {
            onAdoptedLive(stored.location, dbSnap)
        }
        stored.location.name != DefaultLocations.UNNAMED && stored.location.name != latestLocation.name -> {
            onAdoptedRenamed(stored.location)
        }
        else -> return false
    }
    return true
}
