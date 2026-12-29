package com.sleetweather.app

import com.sleetweather.core.data.LocateTrigger
import com.sleetweather.core.data.LocatedPlace
import com.sleetweather.core.data.LocationSchedule
import com.sleetweather.core.data.RefreshGate
import com.sleetweather.core.data.resolvePlaceChange
import com.sleetweather.core.data.reusableSavedForecast
import com.sleetweather.core.data.withWavesOf
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.MarineSite
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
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
                locate = { _, _, _, _ ->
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
    fun neighboringTownFourKmAwayFetchesNewWeatherViaRefreshGate() = runBlocking {
        val gate = RefreshGate()
        // ~4 km north of hereLosAngeles with another city name
        val burbank = hereLosAngeles.copy(name = "Burbank", latitude = 34.096, longitude = -118.25)
        var allLocations = listOf(hereLosAngeles)
        val youngLA = liveSnapshot(hereLosAngeles, 22).copy(fetchedAtEpochMs = nowMs - 60_000L)
        val forecasts = PresentSnapshots(mapOf(hereLosAngeles.id to youngLA)) { nowMs }
        var requests = 0

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { gate.millisUntilRefresh(it, forecasts.fetched(it.id), nowMs) <= 0L },
            nowMs = { 10_000L },
            locate = { _, _, _, _ -> LocatedPlace(burbank, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = { gate.moved(it.id) },
            fetchWeather = { place, _ ->
                requests++
                Result.success(liveSnapshot(place, 25))
            },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { resolved, snap, _ ->
                allLocations = allLocations.map { if (it.id == resolved.id) resolved else it }
                forecasts[resolved.id] = snap
            },
            onCommitMovedEmpty = { _, _ -> error("expected live Burbank weather") },
            onCommitRenamed = { error("expected full move") },
            onRefreshUnchanged = { _, _ -> error("expected full move") }
        )

        assertEquals(1, requests)
        assertEquals("Burbank", allLocations.first().name)
        assertEquals("Burbank", forecasts.shown.getValue(hereLosAngeles.id).location.name)
        assertEquals(25, forecasts.shown.getValue(hereLosAngeles.id).current.tempC)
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
            locate = { _, _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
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
    fun offlineMoveToSavedCityReusesValidStoredForecastWithRealAge() = runBlocking {
        val savedParis = hereParis.copy(id = "paris_saved", isCurrentLocation = false)
        val fiveMinAgo = nowMs - 5 * 60_000L
        val savedParisForecast = liveSnapshot(savedParis, 17).copy(fetchedAtEpochMs = fiveMinAgo)
        var allLocations = listOf(hereLosAngeles, savedParis)
        val forecasts = PresentSnapshots(
            mapOf(
                hereLosAngeles.id to liveSnapshot(hereLosAngeles, 22),
                savedParis.id to savedParisForecast
            )
        ) { nowMs }

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { true },
            nowMs = { 10_000L },
            locate = { _, _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = {},
            fetchWeather = { _, _ -> Result.failure(IOException("offline")) },
            reusableSaved = { place -> reusableSavedForecast(place, allLocations, forecasts::fetched, nowMs) },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> error("offline fetch failed") },
            onCommitReused = { resolved, reused ->
                allLocations = allLocations.map { if (it.id == resolved.id) resolved else it }
                forecasts[resolved.id] = reused
            },
            onCommitMovedEmpty = { _, _ -> error("should reuse valid saved forecast instead of empty sky") },
            onCommitRenamed = {},
            onRefreshUnchanged = { _, _ -> }
        )

        assertEquals("Paris", allLocations.first().name)
        val shown = forecasts.shown.getValue(hereLosAngeles.id)
        assertTrue(shown.isLive)
        assertEquals("Paris", shown.location.name)
        assertEquals(17, shown.current.tempC)
        assertEquals(fiveMinAgo, shown.fetchedAtEpochMs)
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
            locate = { _, _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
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
        // ~1.5 km coarse-blur drift with a nearby suburb name (well under 3 km)
        val blurred = hereLosAngeles.copy(name = "Glendale", latitude = 34.072, longitude = -118.255)

        refreshCurrentLocation(
            known = hereLosAngeles,
            trigger = LocateTrigger.ARRIVAL,
            schedule = LocationSchedule(),
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { false },
            nowMs = { 10_000L },
            locate = { _, _, _, _ -> LocatedPlace(blurred, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = { error("1.5 km blur is not a move") },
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
            locate = { _, _, _, _ -> LocatedPlace(hereParis, isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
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
    fun unnamedFreshPlaceGetsNamedOnNetworkReturnWithoutReLocating() = runBlocking {
        val unnamedParis = hereParis.copy(name = DefaultLocations.UNNAMED)
        var allLocations = listOf(unnamedParis)
        val forecasts = PresentSnapshots(mapOf(unnamedParis.id to clearSky(unnamedParis))) { nowMs }
        val schedule = LocationSchedule()
        schedule.onAttemptStarted(LocateTrigger.ARRIVAL)
        schedule.recordSuccess(isFresh = true, fixElapsedNanos = 100_000_000_000L, nowMs = 10_000L)

        var locateCalls = 0
        var geocodeCalls = 0
        var weatherFetchedFor: SavedLocation? = null

        // Network returns 30 s later (inside 2-minute pause): re-geocodes known coordinates alone, then fetches weather
        refreshCurrentLocation(
            known = unnamedParis,
            trigger = LocateTrigger.NETWORK_CHANGED,
            schedule = schedule,
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { true },
            nowMs = { 40_000L },
            hasGeocoder = { true },
            locate = { _, _, _, _ ->
                locateCalls++
                null
            },
            geocode = { place ->
                geocodeCalls++
                place.copy(name = "Paris", admin1 = "Ile-de-France", country = "France")
            },
            resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
            onMoved = {},
            fetchWeather = { _, _ -> error("not a move") },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> },
            onCommitMovedEmpty = { _, _ -> },
            onCommitRenamed = { place ->
                allLocations = allLocations.map { if (it.id == place.id) place else it }
                forecasts.rename(place)
            },
            onRefreshUnchanged = { place, _ -> weatherFetchedFor = place }
        )

        assertEquals(0, locateCalls)
        assertEquals(1, geocodeCalls)
        assertEquals("Paris", allLocations.first().name)
        assertEquals("Paris", weatherFetchedFor?.name)

        // On a phone with no geocoder, geocode is never called
        var noGeocoderCalls = 0
        refreshCurrentLocation(
            known = unnamedParis,
            trigger = LocateTrigger.NETWORK_CHANGED,
            schedule = schedule,
            canLocate = { true },
            canCommit = { true },
            isForecastDue = { false },
            nowMs = { 45_000L },
            hasGeocoder = { false },
            locate = { _, _, _, _ -> locateCalls++; null },
            geocode = { noGeocoderCalls++; null },
            resolve = { known, found -> resolvePlaceChange(known, found, listOf(unnamedParis)) },
            onMoved = {},
            fetchWeather = { _, _ -> error("not a move") },
            clearSky = ::clearSky,
            awaitRest = {},
            onCommitLive = { _, _, _ -> },
            onCommitMovedEmpty = { _, _ -> },
            onCommitRenamed = {},
            onRefreshUnchanged = { _, _ -> }
        )
        assertEquals(0, noGeocoderCalls)
        assertEquals(0, locateCalls)
    }

    @Test
    fun longRetryRunsDetachedWithThirtySecondTimeoutAndIsPreemptedByDockTapAndArrival() = runBlocking {
        var now = 10_000L
        val schedule = LocationSchedule()
        schedule.onAttemptStarted(LocateTrigger.ARRIVAL)
        schedule.recordFailure(now) // Retry #1 due at 40_000 ms
        now += 30_000L

        val runner = ForegroundLocationRunner(scope = this, isInForeground = { true }, schedule = schedule, nowMs = { now })
        val retryStarted = CompletableDeferred<Long>()
        val retryCancelled = CompletableDeferred<Boolean>()
        var dockTimeout = 0L

        // Retry #1 is a long 30 s look: runner.run returns immediately without waiting for GPS
        runner.run(
            known = hereLosAngeles,
            trigger = LocateTrigger.SCHEDULED,
            canLocate = { true },
            isForecastDue = { false },
            hasGeocoder = { true }
        ) { timeoutMs ->
            retryStarted.complete(timeoutMs)
            try {
                awaitCancellation()
            } catch (e: CancellationException) {
                retryCancelled.complete(true)
                throw e
            }
        }

        assertEquals(30_000L, retryStarted.await())
        assertTrue(runner.isRunning)
        assertNull(runner.millisUntilRetry())

        // Dock button tap ends the long look at once and runs its own 9 s look
        runner.run(
            known = hereLosAngeles,
            trigger = LocateTrigger.USER_ASKED,
            canLocate = { true },
            isForecastDue = { false },
            hasGeocoder = { true }
        ) { timeoutMs ->
            dockTimeout = timeoutMs
        }

        assertTrue(retryCancelled.await())
        assertEquals(9_000L, dockTimeout)
        assertFalse(runner.isRunning)

        // Same for an unlocated 30 s look preempted by a new ARRIVAL
        val unlocatedStarted = CompletableDeferred<Long>()
        val unlocatedCancelled = CompletableDeferred<Boolean>()
        runner.run(
            known = DefaultLocations.losAngeles,
            trigger = LocateTrigger.ARRIVAL,
            canLocate = { true },
            isForecastDue = { false },
            hasGeocoder = { true }
        ) { timeoutMs ->
            unlocatedStarted.complete(timeoutMs)
            try {
                awaitCancellation()
            } catch (e: CancellationException) {
                unlocatedCancelled.complete(true)
                throw e
            }
        }
        assertEquals(30_000L, unlocatedStarted.await())

        val arrivalRan = CompletableDeferred<Unit>()
        runner.run(
            known = DefaultLocations.losAngeles,
            trigger = LocateTrigger.ARRIVAL,
            canLocate = { true },
            isForecastDue = { false },
            hasGeocoder = { true }
        ) {
            arrivalRan.complete(Unit)
        }
        assertTrue(unlocatedCancelled.await())
        arrivalRan.await()
        runner.cancelActive()
    }

    @Test
    fun turningLocationOnStartsImmediatelyWhileSlowOtherCitiesAreBlocked() = runBlocking {
        val schedule = LocationSchedule()
        val runner = ForegroundLocationRunner(scope = this, isInForeground = { true }, schedule = schedule, nowMs = { 10_000L })
        val slowTokyoStarted = CompletableDeferred<Unit>()
        val releaseSlowTokyo = CompletableDeferred<Unit>()
        val locationTurnedOnRan = CompletableDeferred<Unit>()

        // Simulates KeepForecastsFresh awaiting a slow saved-city HTTP call (12 s timeout on bad network)
        val slowRefresh = launch {
            refreshCitiesConcurrently(
                savedLocations = { listOf(tokyo) },
                allLocations = { listOf(tokyo) },
                currentPage = { 0 },
                refreshHere = {},
                refreshOther = {
                    slowTokyoStarted.complete(Unit)
                    releaseSlowTokyo.await()
                }
            )
        }
        slowTokyoStarted.await()

        // Turning location on starts directly without waiting for slowRefresh or wake channel
        var wakeSent = false
        handleLocationToggle(
            isUsable = true,
            scope = this,
            onReset = { error("should not reset when turning on") },
            onWakeLoop = { wakeSent = true },
            startImmediateLocate = {
                runner.run(
                    known = hereLosAngeles,
                    trigger = LocateTrigger.LOCATION_TURNED_ON,
                    canLocate = { true },
                    isForecastDue = { false },
                    hasGeocoder = { true }
                ) {
                    locationTurnedOnRan.complete(Unit)
                }
            }
        )

        // Proves LOCATION_TURNED_ON finished while Tokyo's request is still blocked
        locationTurnedOnRan.await()
        assertFalse(slowRefresh.isCompleted)
        assertFalse(wakeSent)

        // Turning location off resets and wakes the loop
        var resetCalled = false
        handleLocationToggle(
            isUsable = false,
            scope = this,
            onReset = { resetCalled = true },
            onWakeLoop = { wakeSent = true },
            startImmediateLocate = { error("should not locate when turning off") }
        )
        assertTrue(resetCalled)
        assertTrue(wakeSent)

        releaseSlowTokyo.complete(Unit)
        slowRefresh.join()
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
            locate = { _, _, _, _ -> LocatedPlace(hereLosAngeles.copy(latitude = 34.07), isFresh = true, elapsedRealtimeNanos = 100_000_000_000L) },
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
