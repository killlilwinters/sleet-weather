package com.sleetweather.core.data

import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstListTest {
    private val written = ArrayList<SavedLocation>()

    @Test
    fun aNewUserStartsWithOnlyTheirOwnPlace() {
        val first = storedOrFirst(emptyList()) { written += it }
        assertEquals(listOf(DefaultLocations.MY_LOCATION_ID), first.map { it.id })
        assertTrue(first.single().isCurrentLocation)
        assertEquals(first, written)
        assertEquals(first, LocationList.shown(first))
    }

    @Test
    fun anUpdateKeepsEveryStoredCity() {
        // As version 1.3 started with, for everybody
        val stored = listOf(
            """{"id":"my_location","name":"Los Angeles","admin1":"California","country":"United States","latitude":34.0522,"longitude":-118.2437,"timezoneId":"America/Los_Angeles","isCurrentLocation":true}""",
            """{"id":"kyiv_ua","name":"Kyiv","admin1":"Kyiv","country":"Ukraine","latitude":50.4501,"longitude":30.5234,"timezoneId":"Europe/Kyiv","sortOrder":1}""",
            """{"id":"tokyo_jp","name":"Tokyo","admin1":"Tokyo","country":"Japan","latitude":35.6762,"longitude":139.6503,"timezoneId":"Asia/Tokyo","sortOrder":2}""",
            """{"id":"reykjavik_is","name":"Reykjavik","admin1":"Capital Region","country":"Iceland","latitude":64.1466,"longitude":-21.9426,"timezoneId":"Atlantic/Reykjavik","sortOrder":3}"""
        ).map { testJson.decodeFromString(SavedLocation.serializer(), it) }

        val read = storedOrFirst(stored) { written += it }
        assertEquals(stored, read)
        assertTrue(written.isEmpty())
        assertEquals(stored, LocationList.shown(read))
        assertEquals(listOf("geo_703448", "geo_1850147", "geo_3413829"), read.drop(1).map { DefaultLocations.searchId(it.id) })
    }
}
