package com.sleetweather.app

import android.hardware.GeomagneticField
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation

/**
 * How far east of true north a compass points where the phone is, in degrees; winds are named by the
 * true one. Only the phone's own place counts, not the city on screen. 0 where nobody knows it: that
 * is wrong by a few degrees in most places, which no eye tells in the rain.
 */
internal fun declinationDeg(locations: List<SavedLocation>, nowMs: Long): Float {
    val here = placeOfPhone(locations) ?: return 0f
    return GeomagneticField(here.latitude.toFloat(), here.longitude.toFloat(), 0f, nowMs).declination
}

/** "My Location" once the phone was located, and not the city that stands in for it until then. */
internal fun placeOfPhone(locations: List<SavedLocation>): SavedLocation? =
    locations.firstOrNull { it.isCurrentLocation }?.takeUnless {
        val standIn = DefaultLocations.losAngeles
        it.latitude == standIn.latitude && it.longitude == standIn.longitude
    }
