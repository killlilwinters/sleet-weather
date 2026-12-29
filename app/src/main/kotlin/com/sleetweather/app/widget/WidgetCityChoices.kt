package com.sleetweather.app.widget

import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationAccess
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SamePlace
import com.sleetweather.core.model.SavedLocation
import kotlin.math.roundToInt

/** Role of a row in the widget setup screen's city list. */
internal enum class WidgetCityChoiceKind {
    /** "My Location": follows the phone. */
    MY_LOCATION,
    /** Fixed city taken from the phone's present place; stays there when the user travels. */
    CURRENT_FIXED,
    /** Another saved city (or a city previously pinned on this widget). */
    SAVED
}

internal data class WidgetCityChoice(
    val location: SavedLocation,
    val kind: WidgetCityChoiceKind
)

/** What the note under the "My Location" row in widget setup should say. */
internal enum class WidgetMyLocationStatus {
    NO_BACKGROUND_IN_BUILD,
    LOCATION_OFF,
    PHONE_LOCATION_OFF,
    FOLLOWS_IN_BACKGROUND,
    FOLLOWS_ON_OPEN
}

internal fun widgetMyLocationStatus(
    isBackgroundDeclared: Boolean,
    locationAccess: LocationAccess,
    hasBackgroundPermission: Boolean,
    isPhoneOff: Boolean = false
): WidgetMyLocationStatus = when {
    locationAccess != LocationAccess.ON -> WidgetMyLocationStatus.LOCATION_OFF
    isPhoneOff -> WidgetMyLocationStatus.PHONE_LOCATION_OFF
    !isBackgroundDeclared -> WidgetMyLocationStatus.NO_BACKGROUND_IN_BUILD
    hasBackgroundPermission -> WidgetMyLocationStatus.FOLLOWS_IN_BACKGROUND
    else -> WidgetMyLocationStatus.FOLLOWS_ON_OPEN
}

/**
 * Builds a fixed [SavedLocation] from the phone's current place for a widget to keep on its own
 * without adding it to the app's city list. Reuses the id of any matching entry in [existingPinned]
 * so multiple widgets pinned to the same unsaved city share one cached forecast.
 */
internal fun pinnedPlaceFrom(here: SavedLocation, existingPinned: List<SavedLocation>): SavedLocation {
    val candidate = SavedLocation(
        id = "",
        name = here.name,
        admin1 = here.admin1,
        country = here.country,
        latitude = here.latitude,
        longitude = here.longitude,
        timezoneId = here.timezoneId,
        isCurrentLocation = false,
        sortOrder = 0
    )
    val matching = existingPinned.firstOrNull { SamePlace.isSameCity(it, candidate) }
    val id = matching?.id ?: widgetPlaceId(here)
    return candidate.copy(id = id)
}

/** Deterministic FNV-1a id for a widget-pinned place, independent of process or locale. */
internal fun widgetPlaceId(place: SavedLocation): String {
    val namePart = SamePlace.nameKey(place).orEmpty()
    val latBucket = (place.latitude * 100.0).roundToInt()
    val lonBucket = (place.longitude * 100.0).roundToInt()
    val input = "$namePart|$latBucket|$lonBucket"
    var hash = -0x340d631b7bdddcdbL // 14695981039346656037UL
    for (ch in input) {
        hash = hash xor ch.code.toLong()
        hash *= 0x100000001b3L
    }
    return DefaultLocations.WIDGET_PLACE_ID_PREFIX + java.lang.Long.toUnsignedString(hash, 16)
}

/**
 * Builds the ordered list of city choices shown in [WidgetSetupScreen]:
 * 1. "My Location" (first, if present in [saved] or if this widget is already set to My Location).
 * 2. Directly below it, the fixed city the user is currently in (if My Location is located and named):
 *    reuses the existing saved city via [LocationList.standsFor] without duplicating it, or creates
 *    a widget-pinned fixed place when that city is not saved in the app.
 * 3. Any previously pinned city on this widget (if different from the above), followed by the rest
 *    of the saved cities.
 */
internal fun widgetCityChoices(
    saved: List<SavedLocation>,
    currentWidgetLocationId: String?,
    currentWidgetPinned: SavedLocation?,
    otherPinned: List<SavedLocation> = emptyList()
): List<WidgetCityChoice> {
    val storedHere = saved.firstOrNull { it.isCurrentLocation }
    val here = storedHere ?: if (currentWidgetLocationId == DefaultLocations.MY_LOCATION_ID) {
        DefaultLocations.initialList().first()
    } else {
        null
    }
    val others = saved.filterNot { it.isCurrentLocation }
    val result = ArrayList<WidgetCityChoice>(saved.size + 2)
    var promotedSavedId: String? = null

    if (here != null) {
        result += WidgetCityChoice(here, WidgetCityChoiceKind.MY_LOCATION)
        if (here.isLocated && here.name != DefaultLocations.UNNAMED) {
            val standing = LocationList.standsFor(here, saved)
            if (standing != null) {
                promotedSavedId = standing.id
                result += WidgetCityChoice(standing, WidgetCityChoiceKind.CURRENT_FIXED)
            } else {
                val pinned = pinnedPlaceFrom(here, listOfNotNull(currentWidgetPinned) + otherPinned)
                result += WidgetCityChoice(pinned, WidgetCityChoiceKind.CURRENT_FIXED)
            }
        }
    }

    if (currentWidgetPinned != null &&
        result.none { it.location.id == currentWidgetPinned.id } &&
        others.none { it.id == currentWidgetPinned.id }
    ) {
        result += WidgetCityChoice(currentWidgetPinned, WidgetCityChoiceKind.SAVED)
    }

    others.forEach { city ->
        if (city.id != promotedSavedId) {
            result += WidgetCityChoice(city, WidgetCityChoiceKind.SAVED)
        }
    }
    return result
}
