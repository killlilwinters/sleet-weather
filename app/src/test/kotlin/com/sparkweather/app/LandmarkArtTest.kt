package com.sparkweather.app

import com.sparkweather.core.model.AppPreferences
import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun offByDefaultWithCustomArtNearKnownCityCentres() {
        assertFalse(AppPreferences().cityLandmarks)
        assertEquals(Landmark.TOKYO_TOWER, DefaultLocations.tokyo.skyline()?.landmark)
        assertEquals(Landmark.SAINT_SOPHIA, DefaultLocations.kyiv.skyline()?.landmark)
        assertEquals(Landmark.HALLGRIMSKIRKJA, DefaultLocations.reykjavik.skyline()?.landmark)
        assertEquals(Landmark.EIFFEL_TOWER, Landmark.near(48.85, 2.34, false))
        assertEquals(Landmark.ELIZABETH_TOWER, Landmark.near(51.50, -0.12, false))
        assertEquals(Landmark.EMPIRE_STATE, Landmark.near(40.73, -73.99, false))
        assertEquals(Landmark.VARNA_CATHEDRAL, Landmark.near(43.20, 27.91, false))
        assertNull(Landmark.near(48.80, 2.13, false)) // Versailles, not Paris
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
    fun skylineFadesWithTheCardAndNeverCoversTheHeader() {
        assertEquals(1f, landmarkAlpha(40f, 0f, 1f), 0f)
        assertEquals(0.5f, landmarkAlpha(40f, 0f, 0.5f), 0f)
        assertEquals(0f, landmarkAlpha(40f, 0f, 0f), 0f)
        assertEquals(0.25f, landmarkAlpha(40f, 20f, 0.5f), 0f)
        assertEquals(0f, landmarkAlpha(40f, 40f, 1f), 0f)
    }
}
