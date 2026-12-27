package com.sleetweather.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationListTest {
    private fun place(id: String, current: Boolean = false) =
        SavedLocation(id = id, name = id, latitude = 0.0, longitude = 0.0, isCurrentLocation = current)

    private val list = listOf(place("me", current = true), place("a"), place("b"), place("c"))
    private fun List<SavedLocation>.ids() = map { it.id }

    @Test
    fun movingRenumbersTheSortOrder() {
        val moved = LocationList.move(list, from = 3, to = 1)
        assertEquals(listOf("me", "c", "a", "b"), moved.ids())
        assertEquals(listOf(0, 1, 2, 3), moved.map { it.sortOrder })
    }

    @Test
    fun theCurrentLocationStaysFirst() {
        assertEquals(listOf("me", "b", "a", "c"), LocationList.move(list, from = 2, to = 0).ids())
        assertEquals(list, LocationList.move(list, from = 0, to = 2))
        assertEquals(list, LocationList.remove(list, "me"))
    }

    @Test
    fun movingPastTheEndStopsAtTheEnd() {
        assertEquals(listOf("me", "b", "c", "a"), LocationList.move(list, from = 1, to = 9).ids())
        assertEquals(list, LocationList.move(list, from = 7, to = 1))
    }

    @Test
    fun removingRenumbers() {
        val removed = LocationList.remove(list, "a")
        assertEquals(listOf("me", "b", "c"), removed.ids())
        assertEquals(listOf(0, 1, 2), removed.map { it.sortOrder })
    }

    @Test
    fun aSinglePlaceCanNeitherMoveNorGo() {
        val single = DefaultLocations.initialList()
        assertEquals(single, LocationList.move(single, from = 0, to = 1))
        assertEquals(single, LocationList.remove(single, DefaultLocations.MY_LOCATION_ID))
        assertEquals(single, LocationList.afterEdit(single, single))
    }

    @Test
    fun removingTheOnlyOtherCityLeadsBackToOnesOwnPlace() {
        val two = list.take(2)
        val left = LocationList.afterEdit(two, LocationList.remove(two, "a"))
        assertEquals(listOf("me"), left.ids())
        assertEquals(0, LocationList.pageAfterChange(two, left, page = 1))
        assertEquals(listOf("me", "b"), LocationList.add(left, place("b")).ids())
    }

    @Test
    fun thePagerFollowsItsCity() {
        assertEquals(1, LocationList.pageAfterChange(list, LocationList.move(list, 3, 1), page = 3))
    }

    @Test
    fun aRemovedPageShowsItsNeighbour() {
        assertEquals(2, LocationList.pageAfterChange(list, LocationList.remove(list, "b"), page = 2))
        assertEquals(2, LocationList.pageAfterChange(list, LocationList.remove(list, "c"), page = 3))
        assertEquals(1, LocationList.pageAfterChange(list, LocationList.remove(list, "a"), page = 2))
    }

    // With the location on and off

    private val zone = "Asia/Tokyo"
    private val london = place("geo_2643743").copy(name = "London", latitude = 51.51, longitude = -0.13)
    private val here = place("my_location", current = true).copy(name = "Paris", latitude = 48.86, longitude = 2.35)
    private val city = DefaultLocations.defaultCity
    private val kyiv = place("kyiv_ua").copy(name = "Kyiv", latitude = 50.45, longitude = 30.52)
    private val tokyo = place("tokyo_jp").copy(name = "Tokyo", latitude = 35.68, longitude = 139.65)

    @Test
    fun aNewPhoneHasNoPlaceUntilItIsFound() {
        val waiting = LocationList.withHere(listOf(DefaultLocations.losAngeles), zone).single()
        assertTrue(waiting.isCurrentLocation)
        assertFalse(waiting.isLocated)
        assertEquals(zone, waiting.timezoneId)
        // Asked at every start: the second time nothing changes
        assertEquals(listOf(waiting), LocationList.withHere(listOf(waiting), zone))
    }

    @Test
    fun refusedOnANewPhoneLosAngelesIsACityLikeAnyOther() {
        val waiting = LocationList.withHere(listOf(DefaultLocations.losAngeles), zone)
        val only = LocationList.withoutHere(waiting).single()
        assertEquals("Los Angeles", only.name)
        assertEquals("America/Los_Angeles", only.timezoneId)
        assertFalse(only.isCurrentLocation)
        assertTrue(only.isLocated)
        // The search finds it as the one that is there
        assertEquals(only, LocationList.find(listOf(only), city.copy(name = "ロサンゼルス")))
    }

    @Test
    fun theLastCityStaysAndLosAngelesGoesWithAnotherOneThere() {
        val only = LocationList.withoutHere(listOf(DefaultLocations.losAngeles))
        assertEquals(only, LocationList.remove(only, city.id))
        val two = LocationList.add(only, london)
        assertEquals(listOf(london.id), LocationList.remove(two, city.id).ids())
    }

    @Test
    fun onceRemovedLosAngelesStaysAway() {
        val list = listOf(london)
        // Turned on, never found, turned off
        val waiting = LocationList.withHere(list, zone)
        assertEquals(listOf(DefaultLocations.MY_LOCATION_ID, london.id), waiting.ids())
        assertEquals(listOf(london.id), LocationList.withoutHere(waiting).ids())
        // The same at every start
        assertEquals(list, LocationList.withoutHere(list))
    }

    @Test
    fun aNewUserWithACityOfTheirOwnNeverMeetsLosAngeles() {
        val searching = LocationList.withHere(DefaultLocations.initialList(), zone)
        assertEquals(listOf(london.id), LocationList.withoutHere(LocationList.add(searching, london)).ids())
        assertEquals(listOf(city.id), LocationList.withoutHere(searching).ids())
    }

    @Test
    fun turnedOffTheFoundPlaceIsForgotten() {
        assertEquals(listOf(city.id), LocationList.withoutHere(listOf(here)).ids())
        assertEquals(listOf(london.id), LocationList.withoutHere(listOf(here, london)).ids())
        // A city that "My Location" stood for has its own card again
        val paris = here.copy(id = "geo_2988507", isCurrentLocation = false)
        assertEquals(listOf(paris.id), LocationList.shown(LocationList.withoutHere(listOf(here, paris))).ids())
    }

    @Test
    fun aPhoneThatWasLocatedByAnOlderVersionStaysLocated() {
        val stored = listOf(here, kyiv, tokyo)
        assertEquals(stored, LocationList.withHere(stored, zone))
    }

    @Test
    fun theCitiesOfAnOlderVersionAllStay() {
        val stored = listOf(DefaultLocations.losAngeles, kyiv, tokyo)
        val off = LocationList.withoutHere(LocationList.withHere(stored, zone))
        assertEquals(listOf(city.id, kyiv.id, tokyo.id), off.ids())
        // Los Angeles was in the list as well: once is enough
        assertEquals(1, LocationList.withoutHere(stored + city).count { it.name == city.name })
    }
}
