package com.sleetweather.app.widget

import android.content.SharedPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Widgets on people's home screens keep their city and their looks through every update. */
class WidgetStoreTest {
    /** All that version 1.2 has stored for three widgets: a city under each id. */
    private val from12 = mapOf<String, Any>("7" to "la", "8" to "tokyo", "9" to "rio")

    @Test
    fun aWidgetOfVersion12KeepsItsCityAndItsDrawing() {
        val store = WidgetStore(MemoryPreferences(from12))
        listOf(7 to "la", 8 to "tokyo", 9 to "rio").forEach { (id, city) ->
            assertEquals(city, store.locationId(id))
            assertEquals(WidgetSettings(), store.settings(id))
            assertNull("no look means the drawing of 1.2", store.settings(id).look(WidgetKind.FORECAST))
            assertNull(store.filmStamp(id))
        }
    }

    @Test
    fun anotherCityAloneDoesNotChangeTheLook() {
        val store = WidgetStore(MemoryPreferences(from12))
        store.setLocationId(7, "denver")
        store.setSettings(7, store.settings(7))
        assertEquals("denver", store.locationId(7))
        assertNull(store.settings(7).look(WidgetKind.FORECAST))
    }

    @Test
    fun aRestoredPhoneGivesCitiesAndLooksTheirNewIds() {
        val prefs = MemoryPreferences(from12)
        val store = WidgetStore(prefs)
        val glass = WidgetSettings(WidgetMaterial.GLASS, opacity = 0.45f)
        store.setSettings(8, glass)
        store.setFilmStamp(8, "1 2")
        // The new ids overlap with the old ones
        store.move(intArrayOf(7, 8, 9), intArrayOf(8, 9, 10))
        assertEquals(listOf(null, "la", "tokyo", "rio"), (7..10).map(store::locationId))
        assertEquals(listOf(WidgetSettings(), WidgetSettings(), glass, WidgetSettings()), (7..10).map(store::settings))
        assertNull("a restored widget has no film yet", store.filmStamp(9))
    }

    @Test
    fun aRemovedWidgetLeavesNothingBehind() {
        val prefs = MemoryPreferences(from12)
        val store = WidgetStore(prefs)
        store.setSettings(7, WidgetSettings(WidgetMaterial.TINTED))
        store.setFilmStamp(7, "1 2")
        store.remove(intArrayOf(7))
        assertEquals(setOf("8", "9"), prefs.all.keys)
    }

    @Test
    fun settingsComeBackAsTheyWereStored() {
        listOf(
            WidgetSettings(),
            WidgetSettings(WidgetMaterial.SKY),
            WidgetSettings(WidgetMaterial.GLASS, opacity = 0f, pixelSizePx = 8f),
            WidgetSettings(WidgetMaterial.TINTED, 0.65f, 2f, listOf(TileMetric.WAVES, TileMetric.UV), isStill = true),
            WidgetSettings(items = emptyList())
        ).forEach { assertEquals(it, WidgetSettings.decode(it.encode())) }
    }

    @Test
    fun whatIsNotUnderstoodCountsAsNeverChosen() {
        listOf("", " ", "=", "look=", "look=NEON", "nonsense", "opacity=NaN pixels=NaN", "opacity=7").forEach {
            assertEquals(it, WidgetSettings(), WidgetSettings.decode(it))
        }
        // From a later version: the unknown is left out, the rest stays
        assertEquals(
            WidgetSettings(WidgetMaterial.GLASS, items = listOf(TileMetric.UV)),
            WidgetSettings.decode("look=GLASS items=POLLEN,UV,UV glow=3")
        )
    }

    @Test
    fun onlyForecastWidgetsHaveTheDrawingOf12() {
        WidgetKind.entries.forEach { kind ->
            val usual = WidgetSettings().look(kind)
            if (kind == WidgetKind.FORECAST) assertNull(usual) else assertEquals(WidgetMaterial.SKY, usual!!.material)
            WidgetMaterial.entries.forEach { assertNotNull(WidgetSettings(it).look(kind)) }
        }
        assertEquals(listOf(null) + WidgetMaterial.entries, WidgetDraft.looks(WidgetKind.FORECAST))
        assertEquals(WidgetMaterial.entries.toList(), WidgetDraft.looks(WidgetKind.WAVES))
    }

    @Test
    fun aWidgetFollowsThePixelSizeOfTheAppUntilItHasItsOwn() {
        assertEquals(listOf(2, 5, 8), listOf(2f, 5f, 8f).map { WidgetLook().cell(it) })
        assertEquals(8, WidgetLook(pixelSizePx = 8f).cell(2f))
    }

    @Test
    fun whateverCanMoveMovesUntilItsOwnerSwitchesItOff() {
        WidgetKind.entries.forEach { kind ->
            assertEquals("$kind", kind.canMove, WidgetSettings().isAnimated(kind))
            assertFalse("$kind", WidgetSettings(isStill = true).isAnimated(kind))
        }
        // Widgets that already hang on somebody's home screen: no other one begins to move, and this one goes on
        assertEquals(listOf(WidgetKind.WAVES), WidgetKind.entries.filter { it.canMove })
    }

    /** What the switch was called before does not matter: these texts are on people's phones. */
    @Test
    fun aWidgetThatWasSwitchedOffStaysOff() {
        assertTrue(WidgetSettings.decode("still=1").isStill)
        assertTrue(WidgetSettings.decode("look=GLASS opacity=0.45 still=1").isStill)
        assertEquals("still=1", WidgetSettings(isStill = true).encode())
        // The film of a widget goes by this text, so one that moves must have the same as ever
        assertEquals("look=GLASS opacity=0.45", WidgetSettings(WidgetMaterial.GLASS, 0.45f).encode())
        assertEquals("", WidgetSettings.decode("still=1").copy(isStill = false).encode())
    }

    /** This decides for whom [WidgetFilmWorker] and [FilmReceiver] work, and who gets a stored film back after a start of the phone. */
    @Test
    fun ofTwoWidgetsOnlyTheOneThatMovesGetsAFilm() {
        val store = WidgetStore(MemoryPreferences(mapOf("20" to "la", "21" to "la", "21.look" to "still=1", "22" to "la")))
        val placed = listOf(20 to WidgetKind.WAVES, 21 to WidgetKind.WAVES, 22 to WidgetKind.MOON)
        fun moving() = placed.filter { (id, kind) -> store.isAnimated(id, kind) }.map { it.first }
        assertEquals(listOf(20), moving())
        store.setSettings(20, store.settings(20).copy(isStill = true))
        assertEquals("nobody is left to work for", emptyList<Int>(), moving())
        store.setSettings(21, store.settings(21).copy(isStill = false))
        assertEquals(listOf(21), moving())
    }

    @Test
    fun aWidgetThatStandsStillNeverMakesItsOwnerWait() {
        val draft = WidgetDraft(WidgetKind.WAVES, InventedWeather.losAngeles, WidgetSettings())
        draft.tellMoves(draft.location, draft.settings, isMoving = true)
        // Switched off and kept at once, before the preview knows of it
        draft.settings = draft.settings.copy(isStill = true)
        draft.isKept = true
        assertFalse(draft.isProcessing)
        draft.tellMoves(draft.location, draft.settings, isMoving = false)
        assertFalse(draft.isProcessing)
    }

    @Test
    fun picking() {
        val tile = WidgetDraft(WidgetKind.TILE, InventedWeather.losAngeles, WidgetSettings())
        assertEquals(listOf(TileMetric.UV), tile.settings.items(WidgetKind.TILE))
        tile.pick(TileMetric.WIND)
        assertEquals(listOf(TileMetric.WIND), tile.settings.items(WidgetKind.TILE))

        val details = WidgetDraft(WidgetKind.DETAILS, InventedWeather.losAngeles, WidgetSettings(items = listOf(TileMetric.UV, TileMetric.WIND)))
        details.pick(TileMetric.WAVES)
        details.pick(TileMetric.UV)
        assertEquals("in the order they were picked", listOf(TileMetric.WIND, TileMetric.WAVES), details.settings.items(WidgetKind.DETAILS))
    }

    @Test
    fun pinnedWidgetPlacePersistsMovesAndCleansUpWithoutTouchingSavedCities() {
        val prefs = MemoryPreferences(emptyMap())
        val store = WidgetStore(prefs)
        val pinned = SavedLocation(
            id = "${DefaultLocations.WIDGET_PLACE_ID_PREFIX}1a2b3c",
            name = "Denver",
            admin1 = "Colorado",
            country = "United States",
            latitude = 39.7392,
            longitude = -104.9903,
            timezoneId = "America/Denver",
            isCurrentLocation = false
        )
        store.setLocationId(11, pinned.id)
        store.setPinnedPlace(11, pinned)
        store.setLocationId(12, DefaultLocations.MY_LOCATION_ID)

        // Resolved even when saved list has neither Denver nor My Location
        assertEquals(pinned, store.resolveLocation(11, emptyList()))
        assertEquals(setOf(pinned.id), store.activePinnedIds(intArrayOf(11, 12)))
        assertTrue(store.hasMyLocationWidget(intArrayOf(11, 12)))
        assertFalse(store.hasMyLocationWidget(intArrayOf(11)))

        // Restoring widget ids carries the pinned place along
        store.move(intArrayOf(11, 12), intArrayOf(21, 22))
        assertNull(store.pinnedPlace(11))
        assertEquals(pinned, store.pinnedPlace(21))
        assertEquals(pinned, store.resolveLocation(21, emptyList()))

        // Removing the pinned widget clears its stored place and leaves no active pinned ids
        store.remove(intArrayOf(21))
        assertNull(store.pinnedPlace(21))
        assertEquals(emptySet<String>(), store.activePinnedIds(intArrayOf(22)))
    }

    private class MemoryPreferences(stored: Map<String, Any>) : SharedPreferences {
        private val values = HashMap(stored)
        override fun getAll(): Map<String, *> = values
        override fun getString(key: String, default: String?): String? = values[key] as String? ?: default
        override fun getInt(key: String, default: Int): Int = values[key] as Int? ?: default
        override fun contains(key: String) = key in values
        override fun getStringSet(key: String, default: Set<String>?) = throw UnsupportedOperationException()
        override fun getLong(key: String, default: Long) = throw UnsupportedOperationException()
        override fun getFloat(key: String, default: Float) = throw UnsupportedOperationException()
        override fun getBoolean(key: String, default: Boolean) = throw UnsupportedOperationException()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

        override fun edit() = object : SharedPreferences.Editor {
            // As on Android: what is removed goes first, whatever the order of the calls
            private val removed = HashSet<String>()
            private val put = HashMap<String, Any>()

            private fun set(key: String, value: Any?) = apply {
                if (value == null) remove(key) else {
                    removed -= key
                    put[key] = value
                }
            }

            override fun putString(key: String, value: String?) = set(key, value)
            override fun putInt(key: String, value: Int) = set(key, value)
            override fun putStringSet(key: String, value: Set<String>?) = set(key, value)
            override fun putLong(key: String, value: Long) = set(key, value)
            override fun putFloat(key: String, value: Float) = set(key, value)
            override fun putBoolean(key: String, value: Boolean) = set(key, value)
            override fun clear() = apply { removed += values.keys }

            override fun remove(key: String) = apply {
                put -= key
                removed += key
            }

            override fun commit(): Boolean {
                values -= removed
                values += put
                return true
            }

            override fun apply() {
                commit()
            }
        }
    }
}
