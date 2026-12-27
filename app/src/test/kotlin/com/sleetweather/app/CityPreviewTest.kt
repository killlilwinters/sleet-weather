package com.sleetweather.app

import androidx.compose.runtime.saveable.SaverScope
import com.sleetweather.core.data.REFRESH_AGE_MS
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.GeocodingResult
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CityPreviewTest {
    private fun found(id: Long, name: String, lat: Double, lon: Double, iata: String = "") =
        GeocodingResult(id, name, "", "", lat, lon, "UTC", iata = iata).toLocation()

    private val lisbon = found(1, "Lisbon", 38.72, -9.13)
    private val tokyo = found(2, "Tokyo", 35.69, 139.69)
    private val haneda = found(0, "Haneda", 35.55, 139.78, iata = "HND")
    private val here = SavedLocation(
        id = DefaultLocations.MY_LOCATION_ID, name = "Los Angeles", latitude = 34.05, longitude = -118.24,
        isCurrentLocation = true
    )
    private val list = LocationList.add(listOf(here), lisbon)
    private val preview = CityPreview()

    private fun lookAt(place: SavedLocation, open: String? = lisbon.id) = preview.lookAt(list, place, open)
    private fun pages(all: List<SavedLocation> = list) = preview.pages(LocationList.shown(all))

    @Test
    fun aTapShowsTheCityBehindTheOthersAndAddsNothing() {
        assertNull(lookAt(tokyo))
        assertEquals(tokyo.id, preview.city?.id)
        assertEquals(list, pages().dropLast(1))
        assertEquals(tokyo.id, pages().last().id)
        assertEquals(listOf(here.id, lisbon.id), LocationList.shown(list).map { it.id })
    }

    @Test
    fun closingLeavesThePagesAndGoesBack() {
        lookAt(tokyo)
        assertEquals(lisbon.id, preview.close())
        assertNull(preview.city)
        assertEquals(list, pages())
        // Nothing is left to go back to a second time
        assertNull(preview.close())
    }

    @Test
    fun plusAddsOnceAndThePageStaysAsItIs() {
        lookAt(tokyo)
        val before = pages()
        val added = preview.add(list, preview.city!!)!!
        assertEquals(before, pages(added))
        assertEquals(1, added.count { it.id == tokyo.id })
        assertNull(preview.city)
        assertNull(preview.close())
        assertNull(preview.add(added, tokyo))
    }

    @Test
    fun plusInARowAddsWithoutOpening() {
        val added = preview.add(list, tokyo)!!
        assertEquals(tokyo.id, added.last().id)
        assertNull(preview.city)
        assertNull(preview.add(added, tokyo))
    }

    @Test
    fun plusOnAnotherRowLeavesThePreviewAlone() {
        lookAt(tokyo)
        assertNotNull(preview.add(list, haneda))
        assertEquals(tokyo.id, preview.city?.id)
    }

    @Test
    fun aCityOfTheListOpensItsCard() {
        assertEquals(lisbon.id, lookAt(lisbon)?.id)
        assertNull(preview.city)
        assertEquals(here.id, lookAt(found(3, "Los Angeles", 34.05, -118.24))?.id)
        assertNull(preview.city)
        assertEquals(list, pages())
    }

    @Test
    fun anAirportIsNeverItsCity() {
        val withTokyo = LocationList.add(list, tokyo)
        assertNull(preview.lookAt(withTokyo, haneda, open = null))
        assertEquals(haneda.id, preview.city?.id)
        val added = preview.add(withTokyo, preview.city!!)!!
        assertEquals("HND", added.last().airportCode)
        assertEquals(haneda.id, preview.lookAt(added, haneda, open = null)?.id)
    }

    @Test
    fun oneAfterTheOtherGoesBackToTheListsPage() {
        lookAt(tokyo)
        // The first is still on its way out, and its page the current one
        lookAt(haneda, open = tokyo.id)
        assertEquals(1, pages().size - list.size)
        assertEquals(lisbon.id, preview.close())
    }

    @Test
    fun aCityThePhoneCameToMeanwhileIsNotAdded() {
        lookAt(tokyo)
        val moved = list.map { if (it.isCurrentLocation) it.copy(name = "Tokyo", latitude = 35.69, longitude = 139.69) else it }
        assertNull(preview.add(moved, preview.city!!))
        assertEquals(lisbon.id, preview.close())
    }

    @Test
    fun aCityWithItsOwnCardAgainHasOnePage() {
        lookAt(tokyo)
        val back = LocationList.add(list, tokyo)
        assertEquals(LocationList.shown(back), pages(back))
    }

    @Test
    fun aScreenMadeAnewForgetsTheCityButGoesBackAndGoesOnCounting() {
        lookAt(tokyo)
        val saved = with(CityPreview.Saver) { SaverScope { true }.save(preview) }!!
        val restored = CityPreview.Saver.restore(saved)!!
        assertNull(restored.city)
        assertEquals(lisbon.id, restored.returnTo)
        restored.lookAt(list, haneda, open = lisbon.id)
        assertEquals(preview.visit + 1, restored.visit)
    }

    @Test
    fun aYoungForecastIsShownAgainWithoutAsking() {
        val now = 1_800_000_000_000L
        val live = DefaultLocations.fallbackSnapshot(tokyo, WeatherCondition.CLEAR_DAY)
            .copy(isLive = true, fetchedAtEpochMs = now)
        assertTrue(live.isRecent(now + REFRESH_AGE_MS - 1))
        assertFalse(live.isRecent(now + REFRESH_AGE_MS))
        assertFalse(live.isRecent(now - 1))
        assertFalse(live.copy(isLive = false).isRecent(now))
        assertFalse((null as WeatherSnapshot?).isRecent(now))
    }
}
