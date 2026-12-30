package com.sleetweather.core.data

import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Time allowed on a first recheck of a known place; the old weather stays on screen meanwhile. */
internal const val RELOCATE_TIMEOUT_MS = 9_000L

/**
 * Time allowed on retries and when no place is found yet: matches AOSP's 30 s getCurrentLocation
 * cap so cold GPS on phones without Google services gets one continuous acquisition window.
 */
internal const val LONG_LOCATE_TIMEOUT_MS = 30_000L

/** Head start for low-power providers before waking GNSS, unless both have already failed. */
internal const val GPS_FALLBACK_DELAY_MS = 2_500L

/** Short pause after a successful fresh fix so quick returns do not hammer LocationManager. */
const val LOCATE_PAUSE_MS = 2 * 60_000L

/**
 * Oldest cached fix still accepted; older ones count as "not found". Android gives an app with only
 * the approximate location one new fix in ten minutes (AOSP's MIN_COARSE_INTERVAL_MS): while the
 * last one is younger it does not even ask the provider, whatever quality is requested. So a lower
 * limit here leaves minutes in which nothing can be found.
 */
internal const val MAX_CACHED_AGE_MS = 10 * 60_000L

/** Even a provider returning from getCurrentLocation must not pass off an ancient fix as current. */
private const val MAX_LIVE_AGE_MS = MAX_CACHED_AGE_MS

/** Tolerance for monotonic-clock jitter when checking a fix's age; rejects bogus future stamps. */
private const val CLOCK_SKEW_NS = 5_000_000_000L

private const val NS_PER_MS = 1_000_000L

/** Limited foreground retries after a failed look: 30 s, 45 s, 60 s, then stop until arrival or network change. */
internal val LOCATE_RETRY_DELAYS_MS = longArrayOf(30_000L, 45_000L, 60_000L)

/** Whether this look uses the 30 s window and runs detached from other cities' refreshes. */
fun isLongLocate(isLocated: Boolean, isRetry: Boolean): Boolean = !isLocated || isRetry

/** Live provider timeout: 9 s on a first recheck of a known place, 30 s on retries and unlocated looks. */
fun locateTimeoutMs(isLocated: Boolean, isRetry: Boolean): Long =
    if (isLongLocate(isLocated, isRetry)) LONG_LOCATE_TIMEOUT_MS else RELOCATE_TIMEOUT_MS

/** One fix from a location provider, stamped on the device's monotonic clock. */
internal data class LocationFix(
    val latitude: Double,
    val longitude: Double,
    val elapsedRealtimeNanos: Long
) {
    val isValidCoordinates: Boolean
        get() = latitude in -90.0..90.0 && longitude in -180.0..180.0
}

/** Whether a received background fix has valid coordinates, is not stale, and is newer than [newerThanNanos]. */
fun isUsableBackgroundFix(
    latitude: Double,
    longitude: Double,
    elapsedRealtimeNanos: Long,
    nowNanos: Long,
    newerThanNanos: Long = 0L
): Boolean = isUsableFix(
    LocationFix(latitude, longitude, elapsedRealtimeNanos),
    nowNanos = nowNanos,
    maxAgeMs = MAX_CACHED_AGE_MS,
    newerThanNanos = newerThanNanos
)

/**
 * Fallback providers for a background location check: no GPS unless Android has no enabled
 * low-power provider (FUSED or NETWORK). Foreground checks keep GPS as a fallback.
 */
fun fallbackProvidersFor(
    allowGpsFallback: Boolean,
    hasEnabledPrimaryProvider: Boolean,
    gpsProviderName: String
): List<String> = if (allowGpsFallback || !hasEnabledPrimaryProvider) listOf(gpsProviderName) else emptyList()

/** A fix ready for reverse geocoding, with whether it counts as fresh for the 2-minute pause. */
internal data class ResolvedFix(
    val fix: LocationFix,
    val isFresh: Boolean
)

/** What [DeviceLocationProvider] asks of Android, kept separate so the rules have plain unit tests. */
internal interface LocationSource {
    /** Low-power providers raced first in parallel. */
    val primaryProviders: List<String>

    /** Higher-power fallback providers, joined only if primary ones stall or fail. */
    val fallbackProviders: List<String>

    /** All providers inspected for a recent cached fix. */
    val cachedProviders: List<String>

    suspend fun requestCurrent(provider: String, timeoutMs: Long): LocationFix?
    fun lastKnown(provider: String): LocationFix?
    fun elapsedRealtimeNanos(): Long
}

private sealed interface ProbeEvent {
    data class Answer(val isPrimary: Boolean, val fix: LocationFix?) : ProbeEvent
    data object FallbackDue : ProbeEvent
}

private fun isUsableFix(fix: LocationFix, nowNanos: Long, maxAgeMs: Long, newerThanNanos: Long): Boolean {
    if (!fix.isValidCoordinates || fix.elapsedRealtimeNanos <= newerThanNanos) return false
    val ageNs = nowNanos - fix.elapsedRealtimeNanos
    return ageNs in -CLOCK_SKEW_NS..(maxAgeMs * NS_PER_MS)
}

/** Newest usable cached fix across every provider, or null when all are missing, old or already seen. */
internal fun newestCachedFix(
    source: LocationSource,
    maxAgeMs: Long = MAX_CACHED_AGE_MS,
    newerThanNanos: Long = 0L
): LocationFix? {
    val nowNanos = source.elapsedRealtimeNanos()
    return source.cachedProviders
        .mapNotNull { provider -> runCatching { source.lastKnown(provider) }.getOrNull() }
        .filter { isUsableFix(it, nowNanos, maxAgeMs, newerThanNanos) }
        .maxByOrNull { it.elapsedRealtimeNanos }
}

/**
 * Races [LocationSource.primaryProviders] concurrently so a provider that never answers never eats
 * another's time. Joins [LocationSource.fallbackProviders] right away if all primary providers
 * return null, or after [fallbackDelayMs] while they are still pending.
 */
internal suspend fun requestLiveFix(
    source: LocationSource,
    timeoutMs: Long,
    fallbackDelayMs: Long = GPS_FALLBACK_DELAY_MS
): LocationFix? = withTimeoutOrNull(timeoutMs) {
    coroutineScope {
        val events = Channel<ProbeEvent>(Channel.UNLIMITED)
        val jobs = ArrayList<Job>()
        val primary = source.primaryProviders
        val fallback = source.fallbackProviders
        var pendingPrimary = primary.size
        var pendingFallback = 0
        var fallbackStarted = false

        fun launchProvider(provider: String, isPrimary: Boolean) {
            jobs += launch {
                val fix = try {
                    source.requestCurrent(provider, timeoutMs)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                events.trySend(ProbeEvent.Answer(isPrimary, fix))
            }
        }

        fun launchFallbacks() {
            if (fallbackStarted) return
            fallbackStarted = true
            pendingFallback = fallback.size
            fallback.forEach { launchProvider(it, isPrimary = false) }
        }

        primary.forEach { launchProvider(it, isPrimary = true) }
        val fallbackTimer = when {
            fallback.isEmpty() -> {
                fallbackStarted = true
                null
            }
            primary.isEmpty() -> {
                launchFallbacks()
                null
            }
            else -> launch {
                delay(fallbackDelayMs)
                events.trySend(ProbeEvent.FallbackDue)
            }
        }

        var winner: LocationFix? = null
        try {
            while (pendingPrimary > 0 || pendingFallback > 0 || !fallbackStarted) {
                if (pendingPrimary == 0 && !fallbackStarted) {
                    fallbackTimer?.cancel()
                    launchFallbacks()
                    if (pendingFallback == 0) break
                }
                when (val event = events.receive()) {
                    ProbeEvent.FallbackDue -> launchFallbacks()
                    is ProbeEvent.Answer -> {
                        if (event.isPrimary) pendingPrimary-- else pendingFallback--
                        val fix = event.fix
                        if (fix != null && isUsableFix(fix, source.elapsedRealtimeNanos(), MAX_LIVE_AGE_MS, 0L)) {
                            winner = fix
                            break
                        }
                    }
                }
            }
        } finally {
            fallbackTimer?.cancel()
            jobs.forEach { it.cancel() }
        }
        winner
    }
}

/**
 * Finds the phone's present position: live providers first, falling back to the newest cached fix no
 * older than [MAX_CACHED_AGE_MS] and strictly newer than [lastFixNanos]. With [allowRecentCache] and
 * [nothingYet] that cached fix is taken at once, since Android would only hold back a newer one.
 */
internal suspend fun resolveFix(
    source: LocationSource,
    nothingYet: Boolean,
    allowRecentCache: Boolean = true,
    lastFixNanos: Long = 0L,
    timeoutMs: Long = if (nothingYet) LONG_LOCATE_TIMEOUT_MS else RELOCATE_TIMEOUT_MS,
    fallbackDelayMs: Long = GPS_FALLBACK_DELAY_MS,
    acceptRecentCacheWhenLocated: Boolean = false
): ResolvedFix? {
    if ((nothingYet || acceptRecentCacheWhenLocated) && allowRecentCache) {
        val maxAgeMs = if (nothingYet) MAX_CACHED_AGE_MS else LOCATE_PAUSE_MS
        newestCachedFix(source, maxAgeMs, lastFixNanos)?.let { return it.resolvedAt(source) }
    }
    requestLiveFix(source, timeoutMs, fallbackDelayMs)?.let {
        return ResolvedFix(it, isFresh = true)
    }
    return newestCachedFix(source, MAX_CACHED_AGE_MS, lastFixNanos)?.resolvedAt(source)
}

/** A cached fix is fresh for the length of the pause; an older one is looked up again on the next arrival. */
private fun LocationFix.resolvedAt(source: LocationSource): ResolvedFix {
    val ageNs = (source.elapsedRealtimeNanos() - elapsedRealtimeNanos).coerceAtLeast(0L)
    return ResolvedFix(this, isFresh = ageNs <= LOCATE_PAUSE_MS * NS_PER_MS)
}

/** Why the app is considering a location check. */
enum class LocateTrigger {
    /** Cold start or returning to the app (ON_START). */
    ARRIVAL,
    /** Foreground timer woke up (a pending retry or 15-minute forecast age). */
    SCHEDULED,
    /** The phone switched to another network while the app is in front. */
    NETWORK_CHANGED,
    /** The user explicitly asked (dock button or Display Lab). */
    USER_ASKED,
    /** Location permission or the phone's Location setting was just turned on. */
    LOCATION_TURNED_ON
}

/** What to do for "My Location" on a refresh pass. */
enum class LocateAction {
    /** Skip asking Android; coordinates and name are fresh enough. */
    SKIP,
    /** Coordinates are fresh, only the city name is missing (located offline): ask the geocoder alone. */
    NAME_ONLY,
    /** Ask Android for a fresh position (and geocode it). */
    LOCATE
}

/**
 * Decides when to ask Android for the phone's location, enforces the 2-minute pause after a fresh fix,
 * and caps foreground retries after a failed look. Takes [nowMs] on a monotonic clock so unit tests
 * need no Android.
 */
class LocationSchedule {
    private var lastFreshAtMs: Long = NONE
    var lastFixNanos: Long = 0L
        private set
    private var failedAttempts: Int = 0
    private var nextRetryAtMs: Long = NONE

    fun shouldLocate(
        trigger: LocateTrigger,
        isLocated: Boolean,
        isForecastDue: Boolean,
        nowMs: Long
    ): Boolean = when (trigger) {
        LocateTrigger.USER_ASKED, LocateTrigger.LOCATION_TURNED_ON -> true
        LocateTrigger.ARRIVAL -> !isLocated || !isFreshAt(nowMs)
        LocateTrigger.NETWORK_CHANGED -> !isLocated || failedAttempts > 0 || !isFreshAt(nowMs)
        LocateTrigger.SCHEDULED -> isRetryDue(nowMs) || (isForecastDue && (!isLocated || !isFreshAt(nowMs)))
    }

    /**
     * Decides whether to re-locate, re-geocode an unnamed fresh place when the network returns,
     * or skip. Never asks the geocoder on a phone where [hasGeocoder] is false.
     */
    fun decideAction(
        trigger: LocateTrigger,
        isLocated: Boolean,
        isUnnamed: Boolean,
        hasGeocoder: Boolean,
        isForecastDue: Boolean,
        nowMs: Long
    ): LocateAction {
        if (shouldLocate(trigger, isLocated, isForecastDue, nowMs)) return LocateAction.LOCATE
        if (isLocated && isUnnamed && hasGeocoder &&
            (trigger == LocateTrigger.NETWORK_CHANGED || trigger == LocateTrigger.ARRIVAL)
        ) {
            return LocateAction.NAME_ONLY
        }
        return LocateAction.SKIP
    }

    /** True when a retry scheduled after a prior failure is now due. */
    fun isRetryDue(nowMs: Long): Boolean =
        nextRetryAtMs != NONE && nowMs >= nextRetryAtMs

    /** Call right before starting a locate attempt. A fresh arrival or explicit ask starts a new retry budget. */
    fun onAttemptStarted(trigger: LocateTrigger) {
        when (trigger) {
            LocateTrigger.ARRIVAL, LocateTrigger.USER_ASKED, LocateTrigger.LOCATION_TURNED_ON -> {
                failedAttempts = 0
                nextRetryAtMs = NONE
            }
            LocateTrigger.SCHEDULED, LocateTrigger.NETWORK_CHANGED -> {
                nextRetryAtMs = NONE
            }
        }
    }

    fun recordSuccess(isFresh: Boolean, fixElapsedNanos: Long, nowMs: Long) {
        if (fixElapsedNanos > lastFixNanos) lastFixNanos = fixElapsedNanos
        failedAttempts = 0
        nextRetryAtMs = NONE
        if (isFresh) lastFreshAtMs = nowMs
    }

    /** Records a fresh fix found by the background widget worker so the open app knows too. */
    fun recordExternalFix(fixElapsedNanos: Long, nowMs: Long) {
        if (fixElapsedNanos > lastFixNanos) {
            lastFixNanos = fixElapsedNanos
            failedAttempts = 0
            nextRetryAtMs = NONE
            lastFreshAtMs = nowMs
        }
    }

    /** True while a fresh fix is still within the 2-minute pause window. */
    fun isFresh(nowMs: Long): Boolean = isFreshAt(nowMs)

    fun recordFailure(nowMs: Long) {
        lastFreshAtMs = NONE
        val delay = LOCATE_RETRY_DELAYS_MS.getOrNull(failedAttempts)
        failedAttempts++
        nextRetryAtMs = if (delay != null) nowMs + delay else NONE
    }

    /** Clears all remembered state when location is turned off. */
    fun reset() {
        lastFreshAtMs = NONE
        lastFixNanos = 0L
        failedAttempts = 0
        nextRetryAtMs = NONE
    }

    /** Milliseconds until the next scheduled retry, or null when no retry is pending. */
    fun millisUntilRetry(nowMs: Long): Long? =
        nextRetryAtMs.takeIf { it != NONE }?.let { (it - nowMs).coerceAtLeast(0L) }

    private fun isFreshAt(nowMs: Long): Boolean =
        lastFreshAtMs != NONE && (nowMs - lastFreshAtMs) in 0L until LOCATE_PAUSE_MS

    companion object {
        private const val NONE = Long.MIN_VALUE

        /** Outlives screen recreation, so rotating or unfolding does not repeat a fresh look. */
        val ofThisRun = LocationSchedule()
    }
}

/** How a newly found position compares with the place currently known for "My Location". */
sealed interface PlaceChange {
    /** Same place (within 5 km with same name, or within 3 km coarse-blur band): keep [place] as is. */
    data class Unchanged(val place: SavedLocation) : PlaceChange

    /** Same place, previously unnamed offline, now named online. */
    data class Named(val place: SavedLocation) : PlaceChange

    /** First fix, moved more than 5 km, or moved more than 3 km into another named town. */
    data class Moved(val place: SavedLocation, val wasLocated: Boolean) : PlaceChange
}

fun resolvePlaceChange(
    known: SavedLocation,
    found: SavedLocation,
    cities: List<SavedLocation>
): PlaceChange {
    val resolved = LocationList.named(found.orNamedAs(known), cities)
    if (!known.isLocated) return PlaceChange.Moved(resolved, wasLocated = false)
    if (resolved.isOtherPlaceFrom(known)) return PlaceChange.Moved(resolved, wasLocated = true)
    if (known.name == DefaultLocations.UNNAMED && resolved.name != DefaultLocations.UNNAMED) {
        return PlaceChange.Named(
            known.copy(name = resolved.name, admin1 = resolved.admin1, country = resolved.country)
        )
    }
    return PlaceChange.Unchanged(known)
}

/**
 * When a moved "My Location" cannot fetch its own weather (offline or held by RefreshGate), reuse
 * the stored forecast of the saved city it stands for — only if that forecast is within 5 km
 * ([isAwayFrom] false) and still valid at [nowMs] by [readAt]. Keeps its real [WeatherSnapshot.fetchedAtEpochMs].
 */
fun reusableSavedForecast(
    place: SavedLocation,
    allLocations: List<SavedLocation>,
    storedForecast: (id: String) -> WeatherSnapshot?,
    nowMs: Long
): WeatherSnapshot? {
    val saved = LocationList.standsFor(place, allLocations) ?: return null
    val candidate = storedForecast(saved.id) ?: return null
    if (!candidate.isLive || candidate.fetchedAtEpochMs <= 0L) return null
    if (candidate.fetchedAtEpochMs > nowMs) return null
    if (candidate.location.isAwayFrom(place)) return null
    val reading = candidate.readAt(nowMs)
    if (!reading.isLive || reading.current.tempC == null) return null
    val resolvedPlace = place.copy(timezoneId = candidate.location.timezoneId)
    return candidate.copy(
        location = resolvedPlace,
        waves = candidate.waves?.takeIf { it.isFor(resolvedPlace) }
    )
}
