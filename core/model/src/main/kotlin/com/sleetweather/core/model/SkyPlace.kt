package com.sleetweather.core.model

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

/**
 * Where on Earth a sky is seen from and when, which decides its stars. Both go in steps, so that two
 * pictures of one city made shortly after each other have the same ones: see [STEP_SEC] and [PLACE_STEPS].
 */
@Serializable
data class SkyPlace(val latitude: Float, val longitude: Float, val epochSec: Long) {
    /** The same place at another moment. */
    fun at(epochSec: Long): SkyPlace = copy(epochSec = epochSec.floorDiv(STEP_SEC) * STEP_SEC)

    companion object {
        /** The sky turns by less than four degrees in this time. */
        const val STEP_SEC = 15 * 60L

        /** Tenths of a degree, some 10 km: a position that is found anew is seldom exactly the old one. */
        private const val PLACE_STEPS = 10

        /** Where nobody knows the place: the middle of the northern half, on which most people live. */
        private const val UNKNOWN_LATITUDE = 40f

        /** A sky that belongs to no city, such as that of a widget with only a message: a winter's evening with Orion. */
        val NOWHERE = SkyPlace(UNKNOWN_LATITUDE, 0f, 1_768_510_800L)

        fun of(latitude: Double, longitude: Double, epochSec: Long): SkyPlace = SkyPlace(
            (latitude * PLACE_STEPS).roundToInt() / PLACE_STEPS.toFloat(),
            (longitude * PLACE_STEPS).roundToInt() / PLACE_STEPS.toFloat(),
            0L
        ).at(epochSec)

        /** A phone that is nowhere yet has its time zone, and with it about the right hour of the night. */
        fun inZone(timezoneId: String, epochSec: Long): SkyPlace {
            val rules = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneOffset.UTC).rules
            return SkyPlace(UNKNOWN_LATITUDE, rules.getOffset(Instant.ofEpochSecond(epochSec)).totalSeconds / 240f, 0L).at(epochSec)
        }

        fun of(location: SavedLocation, epochSec: Long): SkyPlace =
            if (location.isLocated) of(location.latitude, location.longitude, epochSec) else inZone(location.timezoneId, epochSec)
    }
}
