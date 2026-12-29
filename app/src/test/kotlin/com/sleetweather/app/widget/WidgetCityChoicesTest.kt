package com.sleetweather.app.widget

import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationAccess
import com.sleetweather.core.model.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The cities a widget can be set to: the place that follows, the city one is in, and the saved ones. */
class WidgetCityChoicesTest {
    private val hereLA = SavedLocation(
        id = DefaultLocations.MY_LOCATION_ID, name = "Los Angeles", admin1 = "California", country = "United States",
        latitude = 34.06, longitude = -118.25, timezoneId = "America/Los_Angeles", isCurrentLocation = true
    )
    private val savedLA = SavedLocation(
        id = "geo_5368361", name = "Los Angeles", latitude = 34.0522, longitude = -118.2437,
        timezoneId = "America/Los_Angeles", population = 3_820_914, sortOrder = 1
    )
    private val tokyo = SavedLocation(
        "tokyo_jp", "Tokyo", latitude = 35.6762, longitude = 139.6503, timezoneId = "Asia/Tokyo", sortOrder = 2
    )

    private fun kinds(choices: List<WidgetCityChoice>) = choices.map { it.kind }

    @Test
    fun theFollowingPlaceComesFirstAndTheCityOneIsInDirectlyBelow() {
        val choices = widgetCityChoices(listOf(hereLA, tokyo), currentWidgetLocationId = null, currentWidgetPinned = null)

        assertEquals(
            listOf(WidgetCityChoiceKind.MY_LOCATION, WidgetCityChoiceKind.CURRENT_FIXED, WidgetCityChoiceKind.SAVED),
            kinds(choices)
        )
        val fixed = choices[1].location
        assertTrue(fixed.isWidgetPlace)
        assertFalse("it never follows", fixed.isCurrentLocation)
        assertEquals("Los Angeles", fixed.name)
        assertEquals("California", fixed.admin1)
        assertEquals("United States", fixed.country)
        assertEquals(hereLA.latitude, fixed.latitude, 0.0)
        assertEquals(hereLA.longitude, fixed.longitude, 0.0)
        assertEquals("America/Los_Angeles", fixed.timezoneId)
        assertEquals(tokyo, choices[2].location)
    }

    @Test
    fun aSavedCityOneIsInIsThatEntryAndIsShownOnce() {
        val choices = widgetCityChoices(listOf(hereLA, savedLA, tokyo), currentWidgetLocationId = null, currentWidgetPinned = null)

        assertEquals(listOf(DefaultLocations.MY_LOCATION_ID, savedLA.id, tokyo.id), choices.map { it.location.id })
        assertEquals(WidgetCityChoiceKind.CURRENT_FIXED, choices[1].kind)
        assertFalse(choices[1].location.isWidgetPlace)
    }

    @Test
    fun aPlaceThatIsNotFoundOrHasNoNameHasOnlyTheFollowingEntry() {
        val unknown = DefaultLocations.initialList().first()
        assertEquals(
            listOf(WidgetCityChoiceKind.MY_LOCATION, WidgetCityChoiceKind.SAVED),
            kinds(widgetCityChoices(listOf(unknown, tokyo), null, null))
        )
        val unnamed = hereLA.copy(name = DefaultLocations.UNNAMED)
        assertEquals(
            listOf(WidgetCityChoiceKind.MY_LOCATION, WidgetCityChoiceKind.SAVED),
            kinds(widgetCityChoices(listOf(unnamed, tokyo), null, null))
        )
    }

    @Test
    fun withTheLocationOffOnlyAWidgetOfMyLocationKeepsItsEntry() {
        assertEquals(listOf(WidgetCityChoiceKind.SAVED), kinds(widgetCityChoices(listOf(tokyo), "tokyo_jp", null)))

        val placed = widgetCityChoices(listOf(tokyo), DefaultLocations.MY_LOCATION_ID, null)
        assertEquals(listOf(WidgetCityChoiceKind.MY_LOCATION, WidgetCityChoiceKind.SAVED), kinds(placed))
    }

    @Test
    fun aWidgetKeepsItsOwnCityAfterThePhoneHasLeftIt() {
        val pinnedLA = pinnedPlaceFrom(hereLA, emptyList())
        val inTokyo = hereLA.copy(name = "Tokyo", latitude = 35.68, longitude = 139.65, timezoneId = "Asia/Tokyo")
        val choices = widgetCityChoices(listOf(inTokyo), pinnedLA.id, pinnedLA)

        assertEquals(
            listOf(WidgetCityChoiceKind.MY_LOCATION, WidgetCityChoiceKind.CURRENT_FIXED, WidgetCityChoiceKind.SAVED),
            kinds(choices)
        )
        assertEquals("Tokyo", choices[1].location.name)
        assertEquals(pinnedLA, choices[2].location)

        // And with the location off
        assertEquals(listOf(pinnedLA, tokyo), widgetCityChoices(listOf(tokyo), pinnedLA.id, pinnedLA).map { it.location })
    }

    @Test
    fun theSameCityIsTheSameEntryForEveryWidgetAndEveryFix() {
        val first = pinnedPlaceFrom(hereLA, emptyList())
        assertEquals("the same in every process", first.id, pinnedPlaceFrom(hereLA, emptyList()).id)

        // A coarse fix a few kilometers on gives another place, but the city is the one a widget has already
        val later = hereLA.copy(latitude = 34.09, longitude = -118.29)
        assertNotEquals(first.id, widgetPlaceId(later))
        assertEquals(first.id, pinnedPlaceFrom(later, listOf(first)).id)
        val again = widgetCityChoices(listOf(later), first.id, first)
        assertEquals("shown once", 2, again.size)
        assertEquals(first.id, again[1].location.id)

        val elsewhere = hereLA.copy(name = "Fresno", latitude = 36.7378, longitude = -119.7871)
        assertNotEquals(first.id, pinnedPlaceFrom(elsewhere, listOf(first)).id)
    }

    @Test
    fun theNoteSaysHowThingsStandAndPromisesNothingTheBuildCannotDo() {
        fun status(declared: Boolean, access: LocationAccess, background: Boolean, phoneOff: Boolean = false) =
            widgetMyLocationStatus(declared, access, background, phoneOff)

        assertEquals(WidgetMyLocationStatus.FOLLOWS_IN_BACKGROUND, status(true, LocationAccess.ON, true))
        assertEquals(WidgetMyLocationStatus.FOLLOWS_ON_OPEN, status(true, LocationAccess.ON, false))
        assertEquals(WidgetMyLocationStatus.NO_BACKGROUND_IN_BUILD, status(false, LocationAccess.ON, false))
        assertEquals(WidgetMyLocationStatus.PHONE_LOCATION_OFF, status(true, LocationAccess.ON, true, phoneOff = true))
        listOf(LocationAccess.OFF, LocationAccess.BLOCKED, LocationAccess.UNASKED).forEach {
            assertEquals(WidgetMyLocationStatus.LOCATION_OFF, status(true, it, false))
            assertEquals(WidgetMyLocationStatus.LOCATION_OFF, status(false, it, false))
        }
    }
}
