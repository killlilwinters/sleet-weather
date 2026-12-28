package com.sleetweather.app

import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot

class LandmarkArtTest {
    @Test
    fun handDrawnBuildingsFitTheOriginalCanvasAndKeepTheirPeak() {
        val pictures = mutableSetOf<List<String>>()
        for (place in Landmark.entries) {
            val rows = place.rows
            assertTrue(place.name, pictures.add(rows))
            assertTrue(place.name, rows.size in 1 until SkylinePainter.HEIGHT)
            assertTrue(place.name, rows.all { row ->
                row.length in 1..49 && row.all { it in ".gbsdwtro*" }
            })
            assertTrue(place.name, rows.first().let { it[it.length / 2] != '.' })
        }
    }

    @Test
    fun everyCityHasItsOwnLandmarkWhetherSavedOrByGps() {
        for (place in Landmark.entries) {
            for (gps in listOf(false, true)) {
                assertEquals(place, Landmark.near(place.latitude, place.longitude, gps))
                // The search and Android put a city's middle a little elsewhere
                for ((north, east) in listOf(2.0 to 0.0, -2.0 to 0.0, 0.0 to 2.0, 0.0 to -2.0)) {
                    val lat = place.latitude + north / 111.2
                    val lon = place.longitude + east / 111.2 / cos(Math.toRadians(place.latitude))
                    assertEquals("$place $north $east", place, Landmark.near(lat, lon, gps))
                }
            }
        }
        for (gps in listOf(false, true)) {
            assertNull(Landmark.near(37.503, 126.766, gps)) // Bucheon
            assertNull(Landmark.near(37.394, 126.957, gps)) // Anyang
            assertNull(Landmark.near(37.804, -122.271, gps)) // Oakland
            assertNull(Landmark.near(0.0, 0.0, gps))
        }
    }

    @Test
    fun neighbouringCitiesShareNoCentre() {
        for (place in Landmark.entries) for (other in Landmark.entries.take(place.ordinal)) {
            val scale = cos(Math.toRadians((place.latitude + other.latitude) / 2))
            val km = hypot(place.latitude - other.latitude, (place.longitude - other.longitude) * scale) * 111.2
            // Detroit and Windsor face each other across the river. Each centre is inside
            // the other's GPS area, but their 2 km neighbourhoods must still be distinct.
            if (place == Landmark.WINDSOR && other == Landmark.DETROIT) {
                assertTrue(km > 4.0 && km < minOf(place.radiusKm, other.radiusKm))
            } else {
                assertTrue("$place and $other", km > maxOf(place.radiusKm, other.radiusKm))
            }
        }
        // Between two areas that overlap the nearer city wins
        assertEquals(Landmark.KAWASAKI, Landmark.near(35.55, 139.70, true))
        assertEquals(Landmark.TOKYO_TOWER, Landmark.near(35.62, 139.72, true))
        assertEquals(Landmark.OSAKA_CASTLE, Landmark.near(34.65, 135.50, true))
    }

    @Test
    fun ontarioCitiesKeepTheirOwnSkylines() {
        for (gps in listOf(false, true)) {
            assertEquals(Landmark.TORONTO, Landmark.near(43.653, -79.383, gps))
            assertEquals(Landmark.HAMILTON, Landmark.near(43.256, -79.871, gps))
            assertEquals(Landmark.OSHAWA, Landmark.near(43.897, -78.865, gps))
            assertEquals(Landmark.KITCHENER, Landmark.near(43.451, -80.493, gps))
            assertEquals(Landmark.ST_CATHARINES, Landmark.near(43.159, -79.247, gps))
            assertNull(Landmark.near(43.450, -79.683, gps)) // Oakville
            assertEquals(Landmark.LONDON_ONTARIO, Landmark.near(42.984, -81.249, gps))
            assertEquals(Landmark.ELIZABETH_TOWER, Landmark.near(51.507, -0.128, gps))
            // Both points are in range of both cities, even for a saved place.
            assertEquals(Landmark.WINDSOR, Landmark.near(42.310, -83.025, gps))
            assertEquals(Landmark.DETROIT, Landmark.near(42.325, -83.040, gps))
        }
    }

    @Test
    fun offByDefaultWithCustomArtNearKnownCityCentres() {
        assertFalse(AppPreferences().cityLandmarks)
        assertEquals(Landmark.TOKYO_TOWER, Landmark.near(35.6762, 139.6503, false))
        assertEquals(Landmark.SAINT_SOPHIA, Landmark.near(50.4501, 30.5234, false))
        assertEquals(Landmark.HALLGRIMSKIRKJA, Landmark.near(64.1466, -21.9426, false))
        assertEquals(Landmark.EIFFEL_TOWER, Landmark.near(48.85, 2.34, false))
        assertEquals(Landmark.ELIZABETH_TOWER, Landmark.near(51.50, -0.12, false))
        assertEquals(Landmark.EMPIRE_STATE, Landmark.near(40.73, -73.99, false))
        assertEquals(Landmark.VARNA_CATHEDRAL, Landmark.near(43.20, 27.91, false))
        assertNull(Landmark.near(48.80, 2.13, false)) // Versailles, not Paris
    }

    @Test
    fun aPlaceThatIsNotLocatedYetHasNoSkyline() {
        assertNull(DefaultLocations.losAngeles.skyline())
        assertEquals(Landmark.GRIFFITH_OBSERVATORY, DefaultLocations.losAngeles.copy(latitude = 34.06).skyline()?.landmark)
        val saved = DefaultLocations.losAngeles.copy(id = "geo_5368361", isCurrentLocation = false)
        assertEquals(Landmark.GRIFFITH_OBSERVATORY, saved.skyline()?.landmark)
    }

    @Test
    fun savedNeighbouringTownsDoNotBorrowBigCityLandmarks() {
        val newark = SavedLocation("newark", "Newark", latitude = 40.736, longitude = -74.172)
        val burbank = SavedLocation("burbank", "Burbank", latitude = 34.18, longitude = -118.31)
        for (city in listOf(newark, burbank)) assertNull(checkNotNull(city.skyline()).landmark)
        // A GPS fix need not coincide with the city's geocoding point.
        assertEquals(Landmark.TOKYO_TOWER, Landmark.near(35.68, 139.76, true))
    }

    @Test
    fun smallCorrectionsKeepTheFirstFixUntilThePhoneMovesAway() {
        val first = SavedLocation("current", "Berlin", latitude = 52.40, longitude = 13.40, isCurrentLocation = true)
        assertEquals(first, first.copy(latitude = 52.401).skylineAnchor(first))
        val moved = first.copy(latitude = 52.47)
        assertEquals(moved, moved.skylineAnchor(first))
        val named = first.copy(name = "Potsdam")
        assertEquals(named, named.skylineAnchor(first))
        val invalid = first.copy(latitude = Double.NaN)
        assertNull(invalid.skylineAnchor(first).skyline())
        assertEquals(first, first.skylineAnchor(invalid))
    }

    @Test
    fun oneCityHasOneSkylineSavedOrAsMyLocation() {
        val saved = SavedLocation("geo_3117735", "Madrid", latitude = 40.42, longitude = -3.70, population = 3_200_000)
        // Across town, as Android names it
        val here = SavedLocation("my_location", "MADRID", latitude = 40.49, longitude = -3.61, isCurrentLocation = true)
        assertEquals(checkNotNull(saved.skyline()), here.skyline())
        assertEquals(saved.skyline(), (LocationList.standsFor(here, listOf(here, saved)) ?: here).skyline())
        // In another script the saved city lends "My Location" its own
        val ukrainian = here.copy(name = "Мадрид", latitude = 40.43, longitude = -3.71)
        assertEquals(saved, LocationList.standsFor(ukrainian, listOf(ukrainian, saved)))
        assertNull(LocationList.standsFor(saved, listOf(here, saved)))
        assertFalse(saved.skyline() == SavedLocation("geo_3143244", "Oslo", latitude = 59.91, longitude = 10.75).skyline())
        // Without a name only the place is left, coarse enough for a fix that wanders
        val unnamed = here.copy(name = DefaultLocations.UNNAMED)
        assertEquals(checkNotNull(unnamed.skyline()), unnamed.copy(latitude = 40.491, longitude = -3.609).skyline())
        assertNull(saved.copy(airportCode = "MAD").skyline())
        assertNull(saved.copy(latitude = Double.NaN).skyline())
    }

    @Test
    fun skylineFadesWithTheCardAndNeverCoversTheHeader() {
        assertEquals(1f, landmarkAlpha(40f, 0f, 1f), 0f)
        assertEquals(0.5f, landmarkAlpha(40f, 0f, 0.5f), 0f)
        assertEquals(0f, landmarkAlpha(40f, 0f, 0f), 0f)
        assertEquals(0.25f, landmarkAlpha(40f, 20f, 0.5f), 0f)
        assertEquals(0f, landmarkAlpha(40f, 40f, 1f), 0f)
    }
}
