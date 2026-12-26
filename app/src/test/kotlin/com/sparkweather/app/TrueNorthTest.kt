package com.sparkweather.app

import com.sparkweather.core.model.DefaultLocations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrueNorthTest {
    private val here = DefaultLocations.losAngeles.copy(latitude = 40.71, longitude = -74.01, name = "New York")

    @Test
    fun onlyThePlaceThePhoneWasFoundAtCounts() {
        assertEquals(here, placeOfPhone(listOf(DefaultLocations.tokyo, here)))
        // The stand-in is not where the phone is, and a city of the list never is
        assertNull(placeOfPhone(listOf(DefaultLocations.losAngeles, DefaultLocations.tokyo)))
        assertNull(placeOfPhone(listOf(DefaultLocations.tokyo)))
        assertEquals(0f, declinationDeg(listOf(DefaultLocations.tokyo), 0L), 0f)
    }
}
