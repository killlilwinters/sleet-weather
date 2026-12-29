package com.sleetweather.core.data

import com.sleetweather.core.model.SamePlace
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.distanceMeters
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.max

/** Open-Meteo's current values change every 15 minutes: asking sooner brings nothing new. */
const val REFRESH_AGE_MS = 15 * 60_000L

/** The wait after a first failure. It doubles with each further one, up to [REFRESH_AGE_MS]. */
private const val FIRST_RETRY_MS = 60_000L

private const val HOUR_MS = 3_600_000L

/** No server is believed for longer. */
private const val DAY_MS = 24 * HOUR_MS

/** Open-Meteo starts counting anew up to a minute after the full hour or day, each client at its own second. */
private const val RESET_MARGIN_MS = 61_000L

/** 5 km: nearer than that it is the same forecast, and well above Android's ~2 km approximate blur. */
internal const val SAME_PLACE_METERS = 5_000.0

/**
 * 3 km: above one diagonal step of AOSP's LocationFudger (DEFAULT_COARSE_LOCATION_ACCURACY_M =
 * 2,000 m snap-to-grid -> 2,828 m diagonal, with Gaussian sigma = 500 m drifting 3% per hour).
 * A different real city name beyond this is a neighboring town, not approximate-location blur.
 */
internal const val NEIGHBOR_PLACE_METERS = 3_000.0

/** Whether these two are far enough apart for the weather of one not to be the other's. */
fun SavedLocation.isAwayFrom(other: SavedLocation): Boolean =
    distanceMeters(latitude, longitude, other.latitude, other.longitude) > SAME_PLACE_METERS

/**
 * Whether [other] is a different place from this one: either more than 5 km away, or more than
 * [NEIGHBOR_PLACE_METERS] away with a different real city name.
 */
fun SavedLocation.isOtherPlaceFrom(other: SavedLocation): Boolean {
    val meters = distanceMeters(latitude, longitude, other.latitude, other.longitude)
    if (meters > SAME_PLACE_METERS) return true
    if (meters <= NEIGHBOR_PLACE_METERS) return false
    val myName = SamePlace.nameKey(this) ?: return false
    val otherName = SamePlace.nameKey(other) ?: return false
    return myName != otherName
}

/** Whether a cached snapshot still belongs to [place] (not another city > 3 km away or > 5 km away). */
internal fun WeatherSnapshot.isForPlace(place: SavedLocation): Boolean = !location.isOtherPlaceFrom(place)

/**
 * How long until [place]'s forecast should be asked for although nobody asked; 0 is now.
 * [stored] is the one the phone has, as fetched, and nothing is asked before [heldUntilMs].
 */
internal fun millisUntilRefresh(place: SavedLocation, stored: WeatherSnapshot?, heldUntilMs: Long, nowMs: Long): Long {
    val dueIn = when {
        stored == null || stored.fetchedAtEpochMs <= 0L -> 0L
        stored.location.isOtherPlaceFrom(place) -> 0L
        // Saved by a version that kept a single day of hours, without the figures of each
        stored.hourly.firstOrNull()?.wmoCode == null -> 0L
        // Saved before the hours had a felt temperature. Only if the server gives one at all, or this would never end
        stored.current.feelsLikeC != null && stored.hourly.none { it.feelsLikeC != null } -> 0L
        else -> {
            val age = nowMs - stored.fetchedAtEpochMs
            // A negative age means the clock was set back, and then nobody knows how old it is
            if (age in 0 until REFRESH_AGE_MS) REFRESH_AGE_MS - age else 0L
        }
    }
    return max(dueIn, heldUntilMs - nowMs)
}

/**
 * Which forecasts may be asked for without the user: it remembers what is being asked for and what
 * failed. A refresh the user asks for does not consult it. Call from the main thread.
 *
 * [isConnectionForAll] says whether a request without any answer holds back the other cities too.
 * A used up limit or a missing connection holds only on the [network] it was met on, see [PhoneNetwork].
 */
class RefreshGate(
    private val isConnectionForAll: Boolean = true,
    private val network: () -> Long = PhoneNetwork::current
) {
    private class Hold(val strikes: Int, val untilMs: Long, val network: Long)

    private val asking = HashMap<String, Int>()
    private val ofCity = HashMap<String, Hold>()

    /** After a refusal or without a connection no city can be answered, so all of them wait. */
    private var ofAll: Hold? = null

    private var onHold: ((untilMs: Long, network: Long) -> Unit)? = null

    /**
     * Takes up the wait that an earlier run was told, so that starting the app over and over does not
     * ask over and over, and reports every later one to [save]. Only what a server said: a
     * missing connection may well be back at the next start. Does nothing the second time.
     */
    fun resume(
        savedUntilMs: Long,
        savedNetwork: Long,
        nowMs: Long,
        save: (untilMs: Long, network: Long) -> Unit
    ) {
        if (onHold != null) return
        // Further away than any wait: the clock was set back
        if (ofAll == null && savedUntilMs - nowMs in 1..DAY_MS + RESET_MARGIN_MS) {
            ofAll = Hold(1, savedUntilMs, savedNetwork)
        }
        onHold = save
    }

    fun started(id: String) {
        asking.merge(id, 1, Int::plus)
    }

    fun ended(id: String) {
        asking.computeIfPresent(id) { _, count -> (count - 1).takeIf { it > 0 } }
    }

    fun isAsking(id: String): Boolean = id in asking

    fun succeeded(id: String) {
        ofCity.remove(id)
        if (ofAll != null) onHold?.invoke(0L, PhoneNetwork.ANY)
        ofAll = null
    }

    fun failed(id: String, error: Throwable, nowMs: Long) {
        ofCity[id] = next(ofCity[id], error, nowMs)
        val isForAll = when (error) {
            is OpenMeteoHttpException -> error.code == 429 || error.code >= 500
            else -> isConnectionForAll && error is IOException
        }
        // Requests that were out side by side and fail together count once
        val running = ofAll?.takeIf { nowMs < it.untilHere() }
        if (isForAll && running == null) {
            val hold = next(ofAll, error, nowMs)
            ofAll = hold
            if (error is OpenMeteoHttpException) onHold?.invoke(hold.untilMs, hold.network)
        }
    }

    /** The city is somewhere else now: what failed for the old place says nothing about this one. */
    fun moved(id: String) {
        ofCity.remove(id)
    }

    /** 0 on another network than the one it was met on. */
    private fun Hold.untilHere(): Long =
        if (network == PhoneNetwork.ANY || network == this@RefreshGate.network()) untilMs else 0L

    private fun heldUntilMs(id: String): Long = max(ofCity[id]?.untilHere() ?: 0L, ofAll?.untilHere() ?: 0L)

    fun isHeld(id: String, nowMs: Long): Boolean = heldUntilMs(id) > nowMs

    /** As the plain [millisUntilRefresh]; a request already out counts as just made. */
    fun millisUntilRefresh(place: SavedLocation, stored: WeatherSnapshot?, nowMs: Long): Long {
        if (isAsking(place.id)) return REFRESH_AGE_MS
        return millisUntilRefresh(place, stored, heldUntilMs(place.id), nowMs)
    }

    private fun next(old: Hold?, error: Throwable, nowMs: Long): Hold {
        val strikes = (old?.strikes ?: 0) + 1
        // Any other answer is about the server or the place, and the same from everywhere
        val isOfNetwork = if (error is OpenMeteoHttpException) error.code == 429 else error is IOException
        return Hold(strikes, nowMs + retryDelayMs(strikes, error, nowMs), if (isOfNetwork) network() else PhoneNetwork.ANY)
    }

    companion object {
        /** Outlives the screen, so a recreated one does not ask again straight away. */
        val ofThisRun = RefreshGate()
    }
}

/** The wait the server names, else growing from a minute. */
internal fun retryDelayMs(strikes: Int, error: Throwable, nowMs: Long): Long =
    namedWaitMs(error, nowMs)
        ?: (FIRST_RETRY_MS shl (strikes - 1).coerceIn(0, 4)).coerceAtMost(REFRESH_AGE_MS)

/**
 * How long a refusal says it lasts: its Retry-After, else until the hourly or daily limit it names
 * starts anew, which is on the full hour and at midnight in UTC. Null if it says neither.
 */
internal fun namedWaitMs(error: Throwable, nowMs: Long): Long? {
    val http = error as? OpenMeteoHttpException ?: return null
    http.retryAfterMs?.let { return it.coerceIn(FIRST_RETRY_MS, DAY_MS) }
    val reason = http.message.orEmpty().takeIf { http.code == 429 } ?: return null
    val window = when {
        reason.contains("daily", ignoreCase = true) -> DAY_MS
        reason.contains("hourly", ignoreCase = true) -> HOUR_MS
        else -> return null
    }
    return window - Math.floorMod(nowMs, window) + RESET_MARGIN_MS
}

/** A Retry-After header, in seconds or as a date, as a wait from [nowMs]. */
internal fun retryAfterMs(header: String?, nowMs: Long): Long? {
    val text = header?.trim()?.ifEmpty { null } ?: return null
    text.toLongOrNull()?.let { return it.coerceIn(0L, DAY_MS / 1000) * 1000 }
    return runCatching {
        ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - nowMs
    }.getOrNull()?.coerceAtLeast(0L)
}
