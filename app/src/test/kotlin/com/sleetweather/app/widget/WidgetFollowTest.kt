package com.sleetweather.app.widget

import com.sleetweather.core.data.LocatedPlace
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** What one run in the background does for a widget of "My Location", and what it leaves alone. */
class WidgetFollowTest {
    private val nowMs = 1_800_000_000_000L

    private val hereLA = SavedLocation(
        id = DefaultLocations.MY_LOCATION_ID, name = "Los Angeles", latitude = 34.06, longitude = -118.25,
        timezoneId = "America/Los_Angeles", isCurrentLocation = true
    )
    private val savedSanDiego = SavedLocation(
        id = "geo_5391811", name = "San Diego", latitude = 32.7157, longitude = -117.1611,
        timezoneId = "America/Los_Angeles", population = 1_386_932, sortOrder = 1
    )
    private val inSanDiego = hereLA.copy(name = "San Diego", latitude = 32.72, longitude = -117.16)
    private val inFresno = hereLA.copy(name = "Fresno", latitude = 36.7378, longitude = -119.7871)

    /** The phone and the servers as a run meets them, and all that the run did to them. */
    private inner class World(
        var here: SavedLocation? = hereLA,
        val saved: List<SavedLocation> = emptyList(),
        val found: LocatedPlace? = null,
        val isOnline: Boolean = true,
        val held: Set<String> = emptySet(),
        val asking: Set<String> = emptySet(),
        var mayCommit: Boolean = true
    ) {
        val stored = HashMap<String, WeatherSnapshot>()
        val requests = ArrayList<SavedLocation>()
        var looks = 0
        var forgottenWaves = 0

        fun store(place: SavedLocation, ageMs: Long) {
            stored[place.id] = live(place, nowMs - ageMs)
        }

        fun run(
            hasWidget: Boolean = true,
            hasForecastWidget: Boolean = true,
            canLocate: Boolean = true,
            isForegroundUsable: Boolean = true,
            isAsked: Boolean = false,
            cities: List<SavedLocation> = listOfNotNull(here)
        ): WidgetRefreshOutcome = runBlocking {
            runBackgroundWidgetRefresh(
                hasMyLocationWidget = hasWidget,
                hasMyLocationForecastWidget = hasForecastWidget,
                forecastCities = cities,
                allSavedLocations = listOfNotNull(here) + saved,
                isForegroundLocationUsable = isForegroundUsable,
                canLocateInBackground = canLocate,
                canCommitCurrentPlace = { mayCommit },
                isAsked = isAsked,
                nowMs = nowMs,
                locate = {
                    looks++
                    found
                },
                storedSnapshot = { stored[it] },
                isHeld = { it in held },
                isAsking = { it in asking },
                onMoved = { forgottenWaves++ },
                fetchWeather = { place, isStored ->
                    requests += place
                    if (!isOnline) {
                        Result.failure(IOException("offline"))
                    } else {
                        val snapshot = live(place, nowMs)
                        if (isStored) stored[place.id] = snapshot
                        Result.success(snapshot)
                    }
                },
                saveCurrentSnapshot = { snapshot, _, isMove ->
                    assertTrue("only a move is stored this way", isMove)
                    here = snapshot.location
                    stored[snapshot.location.id] = snapshot
                },
                saveUnfetchedMove = { place, _ ->
                    here = place
                    stored.remove(place.id)
                },
                renamePlace = { place, _ ->
                    here = place
                    stored[place.id]?.let { stored[place.id] = it.copy(location = place) }
                }
            )
        }
    }

    private fun live(place: SavedLocation, fetchedAtMs: Long): WeatherSnapshot =
        DefaultLocations.fallbackSnapshot(place, WeatherCondition.CLEAR_DAY).let {
            it.copy(fetchedAtEpochMs = fetchedAtMs, isLive = true, current = it.current.copy(tempC = 21))
        }

    private fun at(place: SavedLocation) = LocatedPlace(place, isFresh = true, elapsedRealtimeNanos = 9_000L)

    @Test
    fun aMoveStoresPlaceNameAndWeatherTogetherWithOneRequest() {
        val world = World(found = at(inFresno)).apply { store(hereLA, ageMs = 60_000L) }
        val outcome = world.run()

        assertEquals("one request, for the new place", listOf("Fresno"), world.requests.map { it.name })
        assertEquals("Fresno", world.here?.name)
        assertEquals("Fresno", world.stored[DefaultLocations.MY_LOCATION_ID]?.location?.name)
        assertEquals(nowMs, world.stored[DefaultLocations.MY_LOCATION_ID]?.fetchedAtEpochMs)
        assertEquals("the old coast is forgotten", 1, world.forgottenWaves)
        assertTrue(outcome.updatedMyLocation)
        assertFalse(outcome.failed)
        assertEquals(listOf("Fresno"), outcome.forecastCitiesToRefreshWaves.map { it.name })
    }

    @Test
    fun aSmallStepOrTheBlurOfACoarseFixChangesNothingAndAsksNothing() {
        val nextDoor = hereLA.copy(latitude = 34.075, longitude = -118.26)
        val world = World(found = at(nextDoor)).apply { store(hereLA, ageMs = 60_000L) }
        val outcome = world.run()

        assertEquals(1, world.looks)
        assertTrue("a phone that lies still costs no request", world.requests.isEmpty())
        assertEquals(hereLA, world.here)
        assertFalse(outcome.updatedMyLocation)
        assertFalse(outcome.failed)
    }

    @Test
    fun withoutAPositionTheKnownPlaceStaysAndIsRefreshedOnlyWhenItsWeatherIsOld() {
        val young = World(found = null).apply { store(hereLA, ageMs = FreshForMs - 1) }
        young.run()
        assertTrue(young.requests.isEmpty())
        assertEquals(hereLA, young.here)

        val old = World(found = null).apply { store(hereLA, ageMs = FreshForMs) }
        val outcome = old.run()
        assertEquals(listOf(hereLA), old.requests)
        assertEquals(hereLA, old.here)
        assertFalse(outcome.updatedMyLocation)
    }

    @Test
    fun offlineInASavedCityItsOwnValidForecastIsShownUnderItsName() {
        val world = World(found = at(inSanDiego), saved = listOf(savedSanDiego), isOnline = false).apply {
            store(hereLA, ageMs = 60_000L)
            store(savedSanDiego, ageMs = 5 * 60_000L)
        }
        val outcome = world.run()

        val shown = world.stored.getValue(DefaultLocations.MY_LOCATION_ID)
        assertEquals("San Diego", world.here?.name)
        assertEquals("San Diego", shown.location.name)
        assertEquals("with its real age", nowMs - 5 * 60_000L, shown.fetchedAtEpochMs)
        assertTrue(outcome.updatedMyLocation)
        assertTrue("asks again once there is a connection", outcome.needsConnectedFollowUp)
    }

    @Test
    fun offlineElsewhereTheOldCitysWeatherIsGoneAndNothingIsInvented() {
        val world = World(found = at(inFresno), isOnline = false).apply { store(hereLA, ageMs = 60_000L) }
        val outcome = world.run()

        assertEquals("Fresno", world.here?.name)
        assertNull("never Los Angeles' figures under Fresno's name", world.stored[DefaultLocations.MY_LOCATION_ID])
        assertEquals("the one request that failed, and no second one", 1, world.requests.size)
        assertTrue(outcome.failed)
        assertTrue(outcome.needsConnectedFollowUp)
    }

    @Test
    fun aHeldRequestIsNotSentButSomebodyWhoHasJustAskedIsServed() {
        val held = World(found = at(inFresno), held = setOf(DefaultLocations.MY_LOCATION_ID)).apply {
            store(hereLA, ageMs = 60_000L)
        }
        val outcome = held.run()
        assertTrue(held.requests.isEmpty())
        assertEquals("Fresno", held.here?.name)
        assertNull(held.stored[DefaultLocations.MY_LOCATION_ID])
        assertFalse("nothing failed that a connection would mend", outcome.needsConnectedFollowUp)

        val asked = World(found = at(inFresno), held = setOf(DefaultLocations.MY_LOCATION_ID))
        asked.run(isAsked = true)
        assertEquals(1, asked.requests.size)
        assertEquals("Fresno", asked.stored[DefaultLocations.MY_LOCATION_ID]?.location?.name)
    }

    @Test
    fun aHeldCityThatDidNotMoveIsLeftAlone() {
        val world = World(found = null, held = setOf(DefaultLocations.MY_LOCATION_ID)).apply {
            store(hereLA, ageMs = FreshForMs * 2)
        }
        val outcome = world.run()
        assertTrue(world.requests.isEmpty())
        assertTrue(outcome.failed)
        assertEquals("the old forecast stays", hereLA, world.stored[DefaultLocations.MY_LOCATION_ID]?.location)
    }

    @Test
    fun whileTheOpenAppAsksForTheSamePlaceTheRunStandsBack() {
        val world = World(found = at(inFresno), asking = setOf(DefaultLocations.MY_LOCATION_ID)).apply {
            store(hereLA, ageMs = 60_000L)
        }
        val outcome = world.run()
        assertTrue(world.requests.isEmpty())
        assertEquals("the app commits by its own rules", hereLA, world.here)
        assertFalse(outcome.updatedMyLocation)
    }

    @Test
    fun aPermissionTakenBackWhileTheRunLooksStoresNothing() {
        val world = World(found = at(inFresno), mayCommit = false).apply { store(hereLA, ageMs = 60_000L) }
        val outcome = world.run()
        assertTrue(world.requests.isEmpty())
        assertEquals(hereLA, world.here)
        assertEquals("Los Angeles", world.stored[DefaultLocations.MY_LOCATION_ID]?.location?.name)
        assertFalse(outcome.updatedMyLocation)
    }

    @Test
    fun aPermissionTakenBackDuringTheRequestStoresNothingEither() {
        val world = World(found = at(inFresno)).apply { store(hereLA, ageMs = 60_000L) }
        val outcome = runBlocking {
            var asked = 0
            runBackgroundWidgetRefresh(
                hasMyLocationWidget = true,
                hasMyLocationForecastWidget = true,
                forecastCities = listOf(hereLA),
                allSavedLocations = listOf(hereLA),
                isForegroundLocationUsable = true,
                canLocateInBackground = true,
                // Still there after the look, gone once the weather has come
                canCommitCurrentPlace = { asked == 0 },
                isAsked = false,
                nowMs = nowMs,
                locate = { world.found },
                storedSnapshot = { world.stored[it] },
                isHeld = { false },
                isAsking = { false },
                onMoved = { },
                fetchWeather = { place, _ ->
                    asked++
                    Result.success(live(place, nowMs))
                },
                saveCurrentSnapshot = { _, _, _ -> error("stored after the permission was taken back") },
                saveUnfetchedMove = { _, _ -> error("stored after the permission was taken back") },
                renamePlace = { _, _ -> error("stored after the permission was taken back") }
            )
        }
        assertFalse(outcome.updatedMyLocation)
        assertEquals("Los Angeles", world.stored[DefaultLocations.MY_LOCATION_ID]?.location?.name)
    }

    @Test
    fun withoutBackgroundAccessOrInABuildWithoutItTheWidgetBehavesAsBefore() {
        val world = World(found = at(inFresno)).apply { store(hereLA, ageMs = FreshForMs) }
        val outcome = world.run(canLocate = false)

        assertEquals("the phone is never looked for", 0, world.looks)
        assertEquals("the place the app saved last is refreshed", listOf(hereLA), world.requests)
        assertEquals(hereLA, world.here)
        assertFalse(outcome.updatedMyLocation)
    }

    @Test
    fun withTheLocationOffNothingIsLookedForOrAskedForMyLocation() {
        val world = World(found = at(inFresno), saved = listOf(savedSanDiego)).apply {
            store(hereLA, ageMs = FreshForMs)
        }
        world.run(canLocate = false, isForegroundUsable = false, cities = listOf(hereLA, savedSanDiego))

        assertEquals(0, world.looks)
        assertEquals("fixed cities go on as ever", listOf(savedSanDiego), world.requests)
        assertEquals(hereLA, world.here)
    }

    @Test
    fun aWidgetOfAFixedCityNeverLooksForThePhone() {
        val world = World(found = at(inFresno), saved = listOf(savedSanDiego))
        world.run(hasWidget = false, hasForecastWidget = false, cities = listOf(savedSanDiego))
        assertEquals(0, world.looks)
        assertEquals(listOf(savedSanDiego), world.requests)
    }

    @Test
    fun aMoonOfMyLocationMovesWithoutAnyWeatherRequest() {
        val world = World(found = at(inFresno))
        val outcome = world.run(hasForecastWidget = false, cities = emptyList())
        assertTrue(world.requests.isEmpty())
        assertEquals("Fresno", world.here?.name)
        assertTrue(outcome.updatedMyLocation)
    }

    @Test
    fun aPlaceThatIsFoundForTheFirstTimeGetsItsWeather() {
        val unknown = DefaultLocations.losAngeles.copy(
            id = DefaultLocations.MY_LOCATION_ID, name = DefaultLocations.UNNAMED, isCurrentLocation = true
        )
        val world = World(here = unknown, found = at(inFresno))
        world.run(cities = listOf(unknown))
        assertEquals("Fresno", world.here?.name)
        assertEquals("Fresno", world.stored[DefaultLocations.MY_LOCATION_ID]?.location?.name)
        assertEquals(1, world.requests.size)
    }

    @Test
    fun aNameThatAndroidFindsLaterIsTakenWithoutLosingTheForecast() {
        val unnamed = hereLA.copy(name = DefaultLocations.UNNAMED)
        val world = World(here = unnamed, found = at(hereLA)).apply { store(unnamed, ageMs = 60_000L) }
        val outcome = world.run(cities = listOf(unnamed))
        assertEquals("Los Angeles", world.here?.name)
        assertTrue(world.requests.isEmpty())
        assertEquals(nowMs - 60_000L, world.stored[DefaultLocations.MY_LOCATION_ID]?.fetchedAtEpochMs)
        assertTrue(outcome.updatedMyLocation)
    }

    @Test
    fun thePassiveWatchWakesNobodyForAFixInsideTheBlurOfTheKnownPlace() {
        assertTrue(BackgroundLocationWatch.shouldSkipPassiveMove(hereLA, 34.075, -118.26))
        assertFalse(BackgroundLocationWatch.shouldSkipPassiveMove(hereLA, inFresno.latitude, inFresno.longitude))
        val unknown = DefaultLocations.losAngeles.copy(id = DefaultLocations.MY_LOCATION_ID, isCurrentLocation = true)
        assertFalse("a place that is not known yet takes any fix", BackgroundLocationWatch.shouldSkipPassiveMove(unknown, 34.06, -118.25))
        assertFalse(BackgroundLocationWatch.shouldSkipPassiveMove(null, 34.06, -118.25))
    }

    @Test
    fun theWatchNeverListensToGps() {
        assertEquals("fused", BackgroundLocationWatch.providerFor(listOf("passive", "gps", "network", "fused")))
        assertEquals("network", BackgroundLocationWatch.providerFor(listOf("passive", "gps", "network")))
        assertNull(BackgroundLocationWatch.providerFor(listOf("passive", "gps")))
    }
}
