package com.sleetweather.core.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.ZoneId
import kotlin.coroutines.resume

/** Without a network Android cannot name a place. As long as it is the same one as [known], its name still holds. */
internal fun SavedLocation.orNamedAs(known: SavedLocation): SavedLocation =
    if (name == DefaultLocations.UNNAMED && known.isLocated && !isAwayFrom(known)) {
        copy(name = known.name, admin1 = known.admin1, country = known.country)
    } else {
        this
    }

/** A resolved phone position, with whether it counts as fresh and when Android measured it. */
data class LocatedPlace(
    val location: SavedLocation,
    val isFresh: Boolean,
    val elapsedRealtimeNanos: Long
)

/** Whether the APK's merged manifest declares background location access. */
fun declaresBackgroundLocation(requestedPermissions: Array<String>?): Boolean =
    requestedPermissions?.contains(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == true

class DeviceLocationProvider(context: Context) {
    private val appContext = context.applicationContext

    /** Notice from the APK's own merged manifest whether this build includes background location. */
    fun isBackgroundLocationDeclared(): Boolean {
        cachedBackgroundDeclared?.let { return it }
        val declared = runCatching {
            val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, flags)
            declaresBackgroundLocation(info.requestedPermissions)
        }.getOrDefault(false)
        cachedBackgroundDeclared = declared
        return declared
    }

    fun hasLocationPermission(): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    /** True only when the build declares background location and both foreground and background access are granted. */
    fun hasBackgroundLocationPermission(): Boolean =
        isBackgroundLocationDeclared() &&
            hasLocationPermission() &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

    /** Android's own localized name for the "Allow all the time" setting choice. */
    fun backgroundPermissionOptionLabel(): String =
        appContext.packageManager.backgroundPermissionOptionLabel.toString()

    /** False while the location is off for the whole phone. */
    fun isPhoneLocating(): Boolean =
        appContext.getSystemService(LocationManager::class.java)?.isLocationEnabled == true

    /** False on devices without a platform geocoder backend. */
    fun hasGeocoder(): Boolean = Geocoder.isPresent()

    /**
     * Asks Android's providers concurrently (see [resolveFix]): FUSED and NETWORK first, with GPS
     * joining if neither answers soon. On Android 13+ all providers accept ACCESS_COARSE_LOCATION
     * and Android coarsens the fix. Refuses stale cached positions rather than passing an old city
     * off as the present one.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(
        nothingYet: Boolean,
        allowRecentCache: Boolean = true,
        lastFixNanos: Long = 0L,
        timeoutMs: Long = if (nothingYet) LONG_LOCATE_TIMEOUT_MS else RELOCATE_TIMEOUT_MS
    ): LocatedPlace? {
        if (!hasLocationPermission()) return null
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        if (!manager.isLocationEnabled) return null

        val resolved = resolveFix(
            source = AndroidLocationSource(appContext, manager, allowGpsFallback = true),
            nothingYet = nothingYet,
            allowRecentCache = allowRecentCache,
            lastFixNanos = lastFixNanos,
            timeoutMs = timeoutMs
        ) ?: return null

        return placeFromFix(resolved.fix, resolved.isFresh)
    }

    /**
     * Low-power background lookup for placed "My Location" widgets. Never wakes GPS on its own
     * unless Android has neither FUSED nor NETWORK enabled, and reuses a < 2 min cached fix when
     * newer than [lastFixNanos] to avoid extra radio work.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchBackgroundLocation(
        nothingYet: Boolean,
        lastFixNanos: Long = 0L,
        timeoutMs: Long = RELOCATE_TIMEOUT_MS
    ): LocatedPlace? {
        if (!hasBackgroundLocationPermission()) return null
        val manager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        if (!manager.isLocationEnabled) return null

        val resolved = resolveFix(
            source = AndroidLocationSource(appContext, manager, allowGpsFallback = false),
            nothingYet = nothingYet,
            allowRecentCache = true,
            lastFixNanos = lastFixNanos,
            timeoutMs = timeoutMs,
            acceptRecentCacheWhenLocated = true
        ) ?: return null

        return placeFromFix(resolved.fix, resolved.isFresh)
    }

    /** Turns a background fix already delivered by LocationManager into a geocoded [LocatedPlace]. */
    suspend fun placeForBackgroundFix(
        latitude: Double,
        longitude: Double,
        elapsedRealtimeNanos: Long,
        lastFixNanos: Long = 0L
    ): LocatedPlace? {
        if (!hasBackgroundLocationPermission() || !isPhoneLocating()) return null
        if (!isUsableBackgroundFix(latitude, longitude, elapsedRealtimeNanos, SystemClock.elapsedRealtimeNanos(), lastFixNanos)) {
            return null
        }
        return placeFromFix(LocationFix(latitude, longitude, elapsedRealtimeNanos), isFresh = true)
    }

    private suspend fun placeFromFix(loc: LocationFix, isFresh: Boolean): LocatedPlace {
        val address = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) { reverseGeocode(loc.latitude, loc.longitude) }
        val city = address?.locality
            ?: address?.subAdminArea
            ?: address?.adminArea
            ?: DefaultLocations.UNNAMED

        return LocatedPlace(
            location = SavedLocation(
                id = DefaultLocations.MY_LOCATION_ID,
                name = city,
                admin1 = address?.adminArea.orEmpty(),
                country = address?.countryName.orEmpty(),
                latitude = loc.latitude,
                longitude = loc.longitude,
                timezoneId = ZoneId.systemDefault().id,
                isCurrentLocation = true,
                sortOrder = 0
            ),
            isFresh = isFresh,
            elapsedRealtimeNanos = loc.elapsedRealtimeNanos
        )
    }

    /** Asks Android's geocoder for [place]'s city name without requesting a new GPS/network fix. */
    suspend fun reverseGeocodePlace(place: SavedLocation): SavedLocation? {
        if (!place.isLocated || !hasGeocoder()) return null
        val address = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) { reverseGeocode(place.latitude, place.longitude) }
            ?: return null
        val city = address.locality
            ?: address.subAdminArea
            ?: address.adminArea
            ?: return null
        return place.copy(
            name = city,
            admin1 = address.adminArea.orEmpty(),
            country = address.countryName.orEmpty()
        )
    }

    private suspend fun reverseGeocode(lat: Double, lon: Double): Address? =
        withContext(Dispatchers.IO) {
            if (!Geocoder.isPresent()) return@withContext null
            suspendCancellableCoroutine { cont ->
                runCatching {
                    val geocoder = Geocoder(appContext, ShownLanguage.locale)
                    geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (cont.isActive) cont.resume(addresses.firstOrNull())
                        }

                        override fun onError(errorMessage: String?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    })
                }.onFailure {
                    if (cont.isActive) cont.resume(null)
                }
            }
        }

    private companion object {
        const val GEOCODE_TIMEOUT_MS = 2_500L

        @Volatile
        var cachedBackgroundDeclared: Boolean? = null
    }
}

private class AndroidLocationSource(
    private val appContext: Context,
    private val manager: LocationManager,
    allowGpsFallback: Boolean
) : LocationSource {
    override val primaryProviders = listOf(
        LocationManager.FUSED_PROVIDER,
        LocationManager.NETWORK_PROVIDER
    )

    // Android 13–17 allows ACCESS_COARSE_LOCATION on GPS_PROVIDER and coarsens the fix in system_server.
    // In the background, only touch GPS if Android has no enabled FUSED or NETWORK provider.
    override val fallbackProviders = fallbackProvidersFor(
        allowGpsFallback = allowGpsFallback,
        hasEnabledPrimaryProvider = primaryProviders.any { runCatching { manager.isProviderEnabled(it) }.getOrDefault(false) },
        gpsProviderName = LocationManager.GPS_PROVIDER
    )

    override val cachedProviders = listOf(
        LocationManager.FUSED_PROVIDER,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.GPS_PROVIDER,
        LocationManager.PASSIVE_PROVIDER
    )

    @SuppressLint("MissingPermission")
    override suspend fun requestCurrent(provider: String, timeoutMs: Long): LocationFix? =
        suspendCancellableCoroutine { cont ->
            val enabled = runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
            if (!enabled) {
                if (cont.isActive) cont.resume(null)
                return@suspendCancellableCoroutine
            }
            val signal = CancellationSignal()
            cont.invokeOnCancellation { signal.cancel() }
            val request = LocationRequest.Builder(0L)
                .setQuality(LocationRequest.QUALITY_LOW_POWER)
                .setDurationMillis(timeoutMs)
                .build()
            runCatching {
                manager.getCurrentLocation(
                    provider,
                    request,
                    signal,
                    appContext.mainExecutor
                ) { location ->
                    if (cont.isActive) cont.resume(location?.toFix())
                }
            }.onFailure {
                if (cont.isActive) cont.resume(null)
            }
        }

    @SuppressLint("MissingPermission")
    override fun lastKnown(provider: String): LocationFix? =
        runCatching { manager.getLastKnownLocation(provider)?.toFix() }.getOrNull()

    override fun elapsedRealtimeNanos(): Long = SystemClock.elapsedRealtimeNanos()

    private fun Location.toFix(): LocationFix = LocationFix(latitude, longitude, elapsedRealtimeNanos)
}
