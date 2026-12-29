package com.sleetweather.app

import android.content.Context
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.LocationAccess
import com.sleetweather.core.model.LocationAnswers
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.LocationPermission
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.locationAccess
import com.sleetweather.core.shaders.StarCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * What the phone has stored: the first frame already shows it. Without this the app would open on
 * a stand-in sky and turn into the real one while the user is looking.
 */
internal class StartState(
    /** As stored: not every one has a page, see [LocationList.shown]. */
    val locations: List<SavedLocation>,
    val snapshots: Map<String, WeatherSnapshot>,
    val prefs: AppPreferences,
    val locationAnswers: LocationAnswers = LocationAnswers()
) {
    /** The page a widget asked for, else the first. */
    fun pageOf(cityId: String?): Int = LocationList.pageOf(locations, cityId).coerceAtLeast(0)

    companion object {
        /** [permission] decides whether there is a "My Location" at all, see [LocationAccess]. */
        suspend fun load(context: Context, permission: LocationPermission): StartState = withContext(Dispatchers.Default) {
            // A night sky in the first frame has its stars, and they are not read there
            val stars = async { StarCatalog.load() }
            val prefsRepository = PreferencesRepository(context)
            val prefs = async { prefsRepository.preferences.first() }
            val repository = WeatherRepository(context)
            val stored = repository.getSavedLocations()
            val here = stored.firstOrNull { it.isCurrentLocation }
            val remembered = prefsRepository.locationAnswers()
            val answers = (remembered ?: LocationAnswers.ofOlderVersion(wasLocated = here?.isLocated == true)).upToDate(permission)
            // The next start may no longer have what this follows from
            if (answers != remembered) prefsRepository.setLocationAnswers(answers)
            val locations = if (locationAccess(permission, answers).hasPlace) {
                LocationList.withHere(stored, ZoneId.systemDefault().id)
            } else {
                LocationList.withoutHere(stored)
            }
            if (here != null && locations.none { it.isCurrentLocation }) {
                repository.leaveHere(here, locations)
            } else if (locations != stored) {
                repository.saveLocationList(locations)
            }
            // Side by side: each city's sun and moon take a while to work out
            val snapshots = locations.map { async { it.id to repository.loadCachedOrClearSky(it) } }
            stars.await()
            StartState(locations, snapshots.awaitAll().toMap(), prefs.await(), answers)
        }
    }
}
