package com.sleetweather.app.wallpaper

import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.widget.MemoryPreferences
import com.sleetweather.app.widget.WidgetStore
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The wallpaper keeps its city and its scene through every update, and through what happens to the app's cities. */
class WallpaperStoreTest {
    private fun city(id: String, name: String, order: Int = 0) = SavedLocation(
        id = id, name = name, admin1 = "Tokyo", country = "Japan", latitude = 35.68, longitude = 139.69,
        timezoneId = "Asia/Tokyo", isCurrentLocation = false, sortOrder = order
    )

    private val tokyo = city("geo_1", "Tokyo", 1)
    private val here = city(DefaultLocations.MY_LOCATION_ID, "Tokyo").copy(isCurrentLocation = true)
    private val widgets = WidgetStore(MemoryPreferences(emptyMap()))
    private val store = WallpaperStore(widgets, MemoryPreferences(emptyMap()))

    @Test
    fun `nothing chosen is the sky, and the skyline as in the app`() {
        assertFalse(store.hasChoice)
        val choice = store.choice(listOf(tokyo))
        assertNull(choice.city)
        assertEquals(WallpaperScenery.SKY, choice.scenery)
        assertNull(choice.hasSkyline)
    }

    @Test
    fun `keeps what was chosen`() {
        store.set(WallpaperChoice(tokyo, WallpaperScenery.SEA, hasSkyline = true))
        assertTrue(store.hasChoice)
        assertEquals(WallpaperChoice(tokyo, WallpaperScenery.SEA, true), store.choice(listOf(tokyo)))
    }

    @Test
    fun `a city taken off the list stays, as a place of its own`() {
        store.set(WallpaperChoice(tokyo))
        assertFalse("still there", store.settle(listOf(here, tokyo)))
        assertTrue(store.settle(listOf(here)))
        val kept = store.choice(listOf(here)).city!!
        assertEquals("Tokyo", kept.name)
        assertTrue("its forecast is spared like that of a widget", kept.isWidgetPlace)
        assertEquals(setOf(kept.id), widgets.activePinnedIds(intArrayOf(WallpaperStore.ID)))
        assertFalse("once is enough", store.settle(listOf(here)))
    }

    @Test
    fun `cities that are not read yet are no reason`() {
        store.set(WallpaperChoice(tokyo))
        assertFalse(store.settle(emptyList()))
    }

    @Test
    fun `my location is never pinned to a place`() {
        store.set(WallpaperChoice(here))
        val moved = here.copy(name = "Osaka", latitude = 34.69, longitude = 135.50)
        assertEquals("Osaka", store.choice(listOf(moved)).city!!.name)
        assertNull("the location is off", store.choice(listOf(tokyo)).city)
        assertFalse(store.settle(listOf(tokyo)))
    }

    @Test
    fun `without a choice it is where the user is, or the first city`() {
        assertEquals(here, WallpaperStore.defaultCity(listOf(tokyo, here)))
        assertEquals(tokyo, WallpaperStore.defaultCity(listOf(city("geo_2", "Kyoto", 2), tokyo)))
        assertNull(WallpaperStore.defaultCity(emptyList()))
    }

    /** Android stores the service's name with the wallpaper, and opens the setup by the name in the file. */
    @Test
    fun `the names that Android keeps are still there`() {
        val manifest = File(TestAppStrings.resDir(), "../AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android:name=\".wallpaper.SleetWallpaperService\""))
        assertTrue(manifest.contains("android:permission=\"android.permission.BIND_WALLPAPER\""))
        assertTrue(manifest.contains("android:name=\".wallpaper.WallpaperSetupActivity\""))
        val info = File(TestAppStrings.resDir(), "xml/wallpaper_info.xml").readText()
        assertTrue(info.contains("android:settingsActivity=\"${WallpaperSetupActivity::class.java.name}\""))
        assertEquals("com.sleetweather.app.wallpaper.SleetWallpaperService", SleetWallpaperService::class.java.name)
    }
}
