package com.sleetweather.app

import com.sleetweather.core.data.LocateTrigger
import com.sleetweather.core.data.LocatedPlace
import com.sleetweather.core.data.LocationSchedule
import com.sleetweather.core.data.resolvePlaceChange
import com.sleetweather.core.data.withWavesOf
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.MarineSite
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class CurrentLocationFlowTest {
    private val nowMs = 1_800_000_000_000L
    // Distinct from DefaultLocations.losAngeles placeholder coordinates so isLocated == true
    private val hereLosAngeles = SavedLocation(
        id = DefaultLocations.MY_LOCATION_ID,
        name = "Los Angeles",
        admin1 = "California",
        country = "United States",
        latitude = 34.06,
        longitude = -118.25,
        timezoneId = "America/Los_Angeles",
        isCurrentLocation = true
    )
    private val hereTokyo = hereLosAngeles.copy(
        name = "Tokyo",
        admin1 = "Tokyo",
        country = "Japan",
        latitude = 35.6762,
        longitude = 139.6503,
        timezoneId = "UTC" // Before Open-Meteo supplies Asia/Tokyo
    )
    private val hereParis = hereLosAngeles.copy(
        name = "Paris",
        admin1 = "Ile-de-France",
        country = "France",
        latitude = 48.8566,
        longitude = 2.3522,
        timezoneId = "Europe/Paris"
    )

    private fun liveSnapshot(place: SavedLocation, tempC: Int, waves: WaveForecast? = null): WeatherSnapshot =
        DefaultLocations.fallbackSnapshot(place, WeatherCondition.CLEAR_DAY).let {
            it.copy(
                fetchedAtEpochMs = nowMs,
                isLive = true,
                current = it.current.copy(tempC = tempC),
                waves = waves
            )
        }

    private fun clearSky(place: SavedLocation): WeatherSnapshot =
        DefaultLocations.fallbackSnapshot(place, WeatherCondition.CLEAR_DAY)

    private fun wavesAt(place: SavedLocation) = WaveForecast(
        checkedAtMs = nowMs,
        startEpochSec = nowMs / 1000,
        metres = List(96) { 1.2f },
        site = MarineSite(place.latitude, place.longitude, place.latitude, place.longitude)
    )

    @Test
    fun placeFoundThenWeatherThenShownTogetherAfterRest() = runBlocking {
        val events = mutableListOf<String>()
        var allLocations = listOf(hereLosAngeles, kyiv)
        val forecasts = PresentSnapshots(mapOf(hereLosAngeles.id to liveSnapshot(hereLosAngeles, 22, wavesAt(hereLosAngeles)))) { nowMs }
        val schedule = LocationSchedule()
        val releaseFetch = CompletableDeferred<Unit>()
        val releaseRest = CompletableDeferred<Unit>()
        val fetchStarted = CompletableDeferred<Unit>()
        val restReached = CompletableDeferred<Unit>()
        var forecastRequests = 0

        val job = launch {
            refreshCurrentLocation(
                known = hereLosAngeles,
                trigger = LocateTrigger.ARRIVAL,
                schedule = schedule,
                canLocate = { true },
                canCommit = { allLocations.any { it.id == hereLosAngeles.id } },
                isForecastDue = { true },
                nowMs = { 10_000L },
                locate = { _, _, _ ->
                    events += "locate"
                    LocatedPlace(hereTokyo, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L)
                },
                resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
                onMoved = { events += "onMoved" },
                fetchWeather = { place, _ ->
                    events += "fetchWeather"
                    forecastRequests++
                    fetchStarted.complete(Unit)
                    releaseFetch.await()
                    Result.success(liveSnapshot(place.copy(timezoneId = "Asia/Tokyo"), 14))
                },
                clearSky = ::clearSky,
                awaitRest = {
                    events += "awaitRest"
                    restReached.complete(Unit)
                    releaseRest.await()
                },
                onCommitLive = { resolved, snap, _ ->
                    events += "commitLive"
                    allLocations = allLocations.map { if (it.id == resolved.id) resolved else it }
                    forecasts[resolved.id] = snap.withWavesOf(resolved)
                },
                onCommitMovedEmpty = { _, _ -> events += "commitEmpty" },
                onCommitRenamed = { events += "commitRenamed" },
                onRefreshUnchanged = { _, _ -> events += "refreshUnchanged" }
            )
        }

        // While Tokyo's forecast is in flight: Los Angeles stays intact (name, temperature, waves, skyline)
        fetchStarted.await()
        assertEquals("Los Angeles", allLocations.first().name)
        assertEquals(22, forecasts.shown.getValue(hereLosAngeles.id).current.tempC)
        assertEquals(1.2f, forecasts.shown.getValue(hereLosAngeles.id).waves?.metres?.first())
        assertEquals(Landmark.GRIFFITH_OBSERVATORY, allLocations.first().skyline()?.landmark)

        // Forecast arrived, pager still swiping: still Los Angeles until awaitRest completes
        releaseFetch.complete(Unit)
        restReached.await()
        assertEquals("Los Angeles", allLocations.first().name)
        assertEquals(22, forecasts.shown.getValue(hereLosAngeles.id).current.tempC)
        assertEquals(1.2f, forecasts.shown.getValue(hereLosAngeles.id).waves?.metres?.first())

        // Rest reached: name, weather, timezone, skyline and cleared old waves commit together
        releaseRest.complete(Unit)
        job.join()

        assertEquals(listOf("locate", "onMoved", "fetchWeather", "awaitRest", "commitLive"), events)
        assertEquals(1, forecastRequests)
        assertEquals("Tokyo", allLocations.first().name)
        assertEquals("Asia/Tokyo", allLocations.first().timezoneId)
        assertEquals(Landmark.TOKYO_TOWER, allLocations.first().skyline()?.landmark)
        val shown = forecasts.shown.getValue(hereLosAngeles.id)
        assertEquals("Tokyo", shown.location.name)
        assertEquals(14, shown.current.tempC)
        assertNull(shown.waves)
    }

    @Test
    fun failedWeatherAfterMoveShowsHonestEmptyStateNotOldCity() = runBlocking {
        var allLocations = listOf(hereLosAngeles)
        val forecasts = PresentSnapshots(mapOf(hereLosAngeles.id to liveSnapshot(hereLosAngeles, 22, wavesAt(hereLosAngeles)))) { nowMs }
        val schedule = LocationSchedule()

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = schedule,
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { true },
            nowMs = { 10_000L },
            locate = { _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = {},
            fetchWeather = { _, _ -> Result.failure(IOException("offline")) },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> error("should not commit live on failure") },
            onCommitMovedEmpty = { place, empty ->
                allLocations = allLocations.map { if (it.id == place.id) place else it }
                forecasts[place.id] = empty
            },
            onCommitRenamed = {},
            onRefreshUnchanged = { _, _ -> }
        )

        assertEquals("Paris", allLocations.first().name)
        val shown = forecasts.shown.getValue(hereLosAngeles.id)
        assertEquals("Paris", shown.location.name)
        assertFalse(shown.isLive)
        assertNull(shown.waves)
    }

    @Test
    fun heldWeatherAfterMoveMakesZeroRequestsAndShowsEmptyState() = runBlocking {
        var allLocations = listOf(hereLosAngeles)
        val forecasts = PresentSnapshots(mapOf(hereLosAngeles.id to liveSnapshot(hereLosAngeles, 22))) { nowMs }
        var requests = 0

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { false }, // Global RefreshGate hold
            nowMs = { 10_000L },
            locate = { _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = {},
            fetchWeather = { _, _ ->
                requests++
                Result.success(liveSnapshot(hereParis, 10))
            },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> error("should not commit live while held") },
            onCommitMovedEmpty = { place, empty ->
                allLocations = allLocations.map { if (it.id == place.id) place else it }
                forecasts[place.id] = empty
            },
            onCommitRenamed = {},
            onRefreshUnchanged = { _, _ -> requests++ }
        )

        assertEquals(0, requests)
        assertEquals("Paris", allLocations.first().name)
        assertFalse(forecasts.shown.getValue(hereLosAngeles.id).isLive)
    }

    @Test
    fun smallBlurCorrectionMakesZeroWeatherRequestsAndKeepsCity() = runBlocking {
        val allLocations = listOf(hereLosAngeles)
        var requests = 0
        // 2 km coarse-blur drift with a nearby suburb name
        val blurred = hereLosAngeles.copy(name = "Glendale", latitude = 34.065, longitude = -118.250)

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { false },
            nowMs = { 10_000L },
            locate = { _, _, _ -> LocatedPlace(blurred, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = { error("2 km blur is not a move") },
            fetchWeather = { _, _ ->
                requests++
                Result.success(liveSnapshot(blurred, 20))
            },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> error("should not commit move") },
            onCommitMovedEmpty = { _, _ -> error("should not commit empty") },
            onCommitRenamed = { error("should not rename") },
            onRefreshUnchanged = { _, _ -> requests++ }
        )

        assertEquals(0, requests)
        assertEquals("Los Angeles", allLocations.first().name)
    }

    @Test
    fun locationSwitchedOffDuringLocateOrFetchDiscardsResult() = runBlocking {
        var locationOn = true
        var committed = false

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { locationOn },
            canCommit = { locationOn },
            isForecastDue = { true },
            nowMs = { 10_000L },
            locate = { _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, listOf(hereLosAngeles)) },
            onMoved = {},
            fetchWeather = { place, _ ->
                locationOn = false // Switched off while weather request was in flight
                Result.success(liveSnapshot(place, 12))
            },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> committed = true },
            onCommitMovedEmpty = { _, _ -> committed = true },
            onCommitRenamed = { committed = true },
            onRefreshUnchanged = { _, _ -> committed = true }
        )

        assertFalse(committed)
    }

    @Test
    fun myLocationStartsConcurrentlyBesideAnotherVisibleCityAndRefreshesRevealedHiddenCity() = runBlocking {
        val savedLosAngeles = hereLosAngeles.copy(id = "la_saved", isCurrentLocation = false)
        val savedParis = hereParis.copy(id = "paris_saved", isCurrentLocation = false)
        var allLocations = listOf(hereLosAngeles, savedLosAngeles, tokyo, savedParis)
        val hereStarted = CompletableDeferred<Unit>()
        val tokyoDone = CompletableDeferred<Unit>()
        val startedOrder = mutableListOf<String>()

        val run = async {
            refreshCitiesConcurrently(
                savedLocations = { LocationList.shown(allLocations) },
                allLocations = { allLocations },
                // Page 1 is Tokyo (savedLosAngeles is hidden behind My Location)
                currentPage = { 1 },
                refreshHere = {
                    hereStarted.complete(Unit)
                    // Move away from Los Angeles to Paris, revealing savedLosAngeles and hiding savedParis
                    allLocations = allLocations.map { if (it.isCurrentLocation) hereParis else it }
                },
                refreshOther = { city ->
                    startedOrder += city.id
                    if (city.id == tokyo.id) {
                        // Would deadlock if My Location waited for Tokyo to finish first
                        hereStarted.await()
                        tokyoDone.complete(Unit)
                    } else if (city.id == savedParis.id) {
                        assertTrue(tokyoDone.isCompleted)
                    }
                }
            )
        }
        run.await()

        // Tokyo started before other saved cities, and savedLosAngeles was refreshed once revealed
        assertEquals(tokyo.id, startedOrder.first())
        assertTrue(savedLosAngeles.id in startedOrder)
    }

    @Test
    fun unnamedOfflinePlaceGetsNamedWithoutDroppingWeather() = runBlocking {
        val unnamed = hereLosAngeles.copy(name = DefaultLocations.UNNAMED)
        var allLocations = listOf(unnamed)
        val forecasts = PresentSnapshots(mapOf(unnamed.id to liveSnapshot(unnamed, 22))) { nowMs }
        var requests = 0

        refreshCurrentLocation(
            known = unnamed,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { false },
            nowMs = { 10_000L },
            locate = { _, _, _ -> LocatedPlace(hereLosAngeles.copy(latitude = 34.07), isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = { error("same place should not trigger move") },
            fetchWeather = { _, _ ->
                requests++
                Result.success(liveSnapshot(hereLosAngeles, 20))
            },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> error("should not commit live move") },
            onCommitMovedEmpty = { _, _ -> error("should not commit empty move") },
            onCommitRenamed = { place ->
                allLocations = allLocations.map { if (it.id == place.id) place else it }
                forecasts.rename(place)
            },
            onRefreshUnchanged = { _, _ -> requests++ }
        )

        assertEquals(0, requests)
        assertEquals("Los Angeles", allLocations.first().name)
        assertEquals("Los Angeles", forecasts.shown.getValue(unnamed.id).location.name)
        assertEquals(22, forecasts.shown.getValue(unnamed.id).current.tempC)
    }
}
