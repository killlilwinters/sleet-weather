package com.sleetweather.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.util.Log
import androidx.core.content.IntentCompat
import com.sleetweather.core.data.DeviceLocationProvider
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.distanceMeters
import com.sleetweather.core.model.shouldWatchBackgroundLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Passive low-power location watch for placed "My Location" widgets.
 *
 * Uses [LocationRequest.PASSIVE_INTERVAL] on [LocationManager.FUSED_PROVIDER] so Sleet never wakes
 * location radios on its own beyond the half-hourly [WidgetRefreshWorker], while still noticing a
 * >= 3 km move between two runs whenever another app or system service computes a fix.
 */
internal object BackgroundLocationWatch {
    private const val TAG = "SleetBgLocation"
    private const val ACTION_LOCATION_MOVED = "com.sleetweather.app.action.WIDGET_LOCATION_MOVED"

    /** Matches AOSP's 10-minute coarse minimum interval (MIN_COARSE_INTERVAL_MS). */
    const val MIN_UPDATE_INTERVAL_MS = 10 * 60_000L

    /** Matches NEIGHBOR_PLACE_METERS: suppresses coarse blur inside system_server while catching neighboring towns. */
    const val MIN_UPDATE_DISTANCE_M = 3_000f

    /** Prefers FUSED_PROVIDER (which disables GPS on AOSP when NLP exists), falling back only to NETWORK_PROVIDER. */
    fun providerFor(allProviders: List<String>): String? = when {
        LocationManager.FUSED_PROVIDER in allProviders -> LocationManager.FUSED_PROVIDER
        LocationManager.NETWORK_PROVIDER in allProviders -> LocationManager.NETWORK_PROVIDER
        else -> null
    }

    /**
     * Ignores passive deliveries within the 3 km coarse-blur band of an already-located "My Location"
     * (such as the very first delivery after registration) without waking WorkManager or the geocoder.
     */
    fun shouldSkipPassiveMove(storedHere: SavedLocation?, latitude: Double, longitude: Double): Boolean {
        if (storedHere == null || !storedHere.isLocated) return false
        return distanceMeters(storedHere.latitude, storedHere.longitude, latitude, longitude) <= MIN_UPDATE_DISTANCE_M
    }

    @SuppressLint("MissingPermission")
    suspend fun sync(context: Context) {
        val app = context.applicationContext
        val locationProvider = DeviceLocationProvider(app)
        if (!locationProvider.isBackgroundLocationDeclared()) return
        val manager = app.getSystemService(LocationManager::class.java) ?: return
        val placedIds = Widgets.placedIds(app)
        val hasMyLocationWidget = WidgetStore(app).hasMyLocationWidget(placedIds)
        val isLocationOnInSleet = PreferencesRepository(app).locationAnswers()?.isTurnedOff != true
        val shouldWatch = shouldWatchBackgroundLocation(
            isDeclaredInBuild = true,
            hasMyLocationWidget = hasMyLocationWidget,
            isLocationOnInSleet = isLocationOnInSleet,
            hasForegroundPermission = locationProvider.hasLocationPermission(),
            hasBackgroundPermission = locationProvider.hasBackgroundLocationPermission(),
            isPhoneLocating = locationProvider.isPhoneLocating()
        )
        if (!shouldWatch) {
            unregister(app, manager)
            return
        }
        val provider = providerFor(manager.allProviders) ?: return
        val request = LocationRequest.Builder(LocationRequest.PASSIVE_INTERVAL)
            .setMinUpdateIntervalMillis(MIN_UPDATE_INTERVAL_MS)
            .setMinUpdateDistanceMeters(MIN_UPDATE_DISTANCE_M)
            .setQuality(LocationRequest.QUALITY_LOW_POWER)
            .build()
        val pi = pendingIntent(app, create = true) ?: return
        runCatching {
            manager.requestLocationUpdates(provider, request, pi)
        }.onFailure {
            Log.w(TAG, "Could not register background widget location watch", it)
        }
    }

    private fun unregister(context: Context, manager: LocationManager) {
        val existing = pendingIntent(context, create = false) ?: return
        runCatching { manager.removeUpdates(existing) }
        existing.cancel()
    }

    private fun pendingIntent(context: Context, create: Boolean): PendingIntent? {
        // Explicit Intent is mandatory with FLAG_MUTABLE on API 34+; LocationManager requires FLAG_MUTABLE.
        val intent = Intent(context, LocationMoveReceiver::class.java).setAction(ACTION_LOCATION_MOVED)
        val flags = (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE) or
            PendingIntent.FLAG_MUTABLE
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }
}

/** Receives passive background moves from Android's LocationManager and hands real moves to WorkManager. */
class LocationMoveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val loc = IntentCompat.getParcelableExtra(
            intent,
            LocationManager.KEY_LOCATION_CHANGED,
            Location::class.java
        ) ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val provider = DeviceLocationProvider(app)
                val placedIds = Widgets.placedIds(app)
                val hasMyLocationWidget = WidgetStore(app).hasMyLocationWidget(placedIds)
                val isLocationOnInSleet = PreferencesRepository(app).locationAnswers()?.isTurnedOff != true
                val allowed = shouldWatchBackgroundLocation(
                    isDeclaredInBuild = provider.isBackgroundLocationDeclared(),
                    hasMyLocationWidget = hasMyLocationWidget,
                    isLocationOnInSleet = isLocationOnInSleet,
                    hasForegroundPermission = provider.hasLocationPermission(),
                    hasBackgroundPermission = provider.hasBackgroundLocationPermission(),
                    isPhoneLocating = provider.isPhoneLocating()
                )
                if (!allowed) {
                    BackgroundLocationWatch.sync(app)
                    return@launch
                }
                val storedHere = WeatherCacheDatabase.get(app)
                    .getSavedLocations()
                    .firstOrNull { it.isCurrentLocation }
                if (BackgroundLocationWatch.shouldSkipPassiveMove(storedHere, loc.latitude, loc.longitude)) {
                    return@launch
                }
                WidgetWork.onLocationMoved(app, loc.latitude, loc.longitude, loc.elapsedRealtimeNanos)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Re-registers the passive watch and widget schedule after a phone reboot, app update, or Android 15 relaunch. */
class BackgroundLocationRestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                BackgroundLocationWatch.sync(app)
                WidgetWork.syncSchedule(app)
            } finally {
                pending.finish()
            }
        }
    }
}
