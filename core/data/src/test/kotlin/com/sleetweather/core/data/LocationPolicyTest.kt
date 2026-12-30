package com.sleetweather.core.data

import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.MarineSite
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.distanceMeters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SECOND_MS = 1_000L
private const val MINUTE_MS = 60_000L
private const val MINUTE_NS = 60_000_000_000L

class LocationPolicyTest {
    private val nowNanos = 1_000 * MINUTE_NS
    private val paris = LocationFix(48.8566, 2.3522, nowNanos)
    private val london = LocationFix(51.5072, -0.1276, nowNanos - 4 * MINUTE_NS)
    private val berlin = LocationFix(52.5200, 13.4050, nowNanos - MINUTE_NS)
    private val tokyoFix = LocationFix(35.6762, 139.6503, nowNanos)

    private fun fakeSource(
        live: Map<String, suspend () -> LocationFix?> = emptyMap(),
        cached: Map<String, LocationFix?> = emptyMap(),
        now: Long = nowNanos
    ) = object : LocationSource {
        override val primaryProviders = listOf("fused", "network")
        override val fallbackProviders = listOf("gps")
        override val cachedProviders = listOf("fused", "network", "gps", "passive")
        override suspend fun requestCurrent(provider: String, timeoutMs: Long): LocationFix? =
            live[provider]?.invoke()
        override fun lastKnown(provider: String): LocationFix? = cached[provider]
        override fun elapsedRealtimeNanos(): Long = now
    }

    @Test
    fun aProviderThatNeverAnswersDoesNotBlockOtherProviders() = runBlocking {
        var fusedCancelled = false
        val source = fakeSource(
            live = mapOf(
                "fused" to {
                    try {
                        awaitCancellation()
                    } catch (e: CancellationException) {
                        fusedCancelled = true
                        throw e
                    }
                },
                "network" to {
                    delay(20L)
                    paris
                }
            )
        )
        val result = resolveFix(source, nothingYet = false, timeoutMs = 400L, fallbackDelayMs = 150L)
        assertNotNull(result)
        assertEquals(paris, result?.fix)
        assertTrue(result?.isFresh == true)
        assertTrue(fusedCancelled)
    }

    @Test
    fun gpsFallbackJoinsWhenPrimaryProvidersHang() = runBlocking {
        val source = fakeSource(
            live = mapOf(
                "fused" to { awaitCancellation() },
                "network" to { awaitCancellation() },
                "gps" to {
                    delay(10L)
                    tokyoFix
                }
            )
        )
        val result = resolveFix(source, nothingYet = false, timeoutMs = 500L, fallbackDelayMs = 30L)
        assertEquals(tokyoFix, result?.fix)
        assertTrue(result?.isFresh == true)
    }

    @Test
    fun gpsFallbackStartsImmediatelyWhenPrimaryProvidersFail() = runBlocking {
        val startedAt = System.nanoTime()
        val source = fakeSource(
            live = mapOf(
                "fused" to { null },
                "network" to { null },
                "gps" to { tokyoFix }
            )
        )
        // Large fallbackDelayMs proves GPS was not made to wait when both primary providers already returned null
        val result = resolveFix(source, nothingYet = false, timeoutMs = 1_000L, fallbackDelayMs = 5_000L)
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        assertEquals(tokyoFix, result?.fix)
        assertTrue("Expected immediate GPS fallback, took ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun aProviderExceptionOrStaleLiveFixDoesNotStopOtherProviders() = runBlocking {
        val ancient = LocationFix(34.0522, -118.2437, nowNanos - 120 * MINUTE_NS)
        val source = fakeSource(
            live = mapOf(
                "fused" to { throw SecurityException("denied") },
                "network" to { ancient },
                "gps" to { paris }
            )
        )
        val result = resolveFix(source, nothingYet = false, timeoutMs = 500L, fallbackDelayMs = 20L)
        assertEquals(paris, result?.fix)
    }

    @Test
    fun theNewestCachedPositionAcrossAllProvidersWins() {
        val source = fakeSource(
            cached = mapOf(
                "fused" to london, // 4 min old
                "network" to LocationFix(40.4168, -3.7038, nowNanos - 3 * MINUTE_NS), // 3 min old
                "gps" to berlin, // 1 min old (newest)
                "passive" to LocationFix(35.6762, 139.6503, nowNanos - 2 * MINUTE_NS) // 2 min old
            )
        )
        assertEquals(berlin, newestCachedFix(source))
    }

    @Test
    fun anOldCachedPositionIsRefused() = runBlocking {
        val twoHoursAgo = LocationFix(34.0522, -118.2437, nowNanos - 120 * MINUTE_NS)
        val elevenMinutesAgo = LocationFix(51.5072, -0.1276, nowNanos - 11 * MINUTE_NS)
        val source = fakeSource(
            live = mapOf(
                "fused" to { null },
                "network" to { null },
                "gps" to { null }
            ),
            cached = mapOf(
                "fused" to twoHoursAgo,
                "network" to elevenMinutesAgo,
                "passive" to twoHoursAgo
            )
        )
        assertNull(resolveFix(source, nothingYet = false, timeoutMs = 100L, fallbackDelayMs = 20L))
        assertNull(resolveFix(source, nothingYet = true, timeoutMs = 100L, fallbackDelayMs = 20L))
    }

    /** Android asks no provider for an approximate app while a fix is under ten minutes old. */
    @Test
    fun whileAndroidHoldsBackANewPositionTheLastOneIsTaken() = runBlocking {
        for (minutes in 0L..10L) {
            var liveAsked = false
            val last = LocationFix(48.8566, 2.3522, nowNanos - minutes * MINUTE_NS)
            val holdsBack: suspend () -> LocationFix? = {
                liveAsked = true
                awaitCancellation()
            }
            val source = fakeSource(
                live = mapOf("fused" to holdsBack, "network" to holdsBack, "gps" to holdsBack),
                cached = mapOf("fused" to last)
            )
            // A place that is not found yet does not wait for an answer that cannot come
            val first = resolveFix(source, nothingYet = true, timeoutMs = 60L, fallbackDelayMs = 10L)
            assertEquals("$minutes min", last, first?.fix)
            assertEquals("$minutes min", minutes <= 2L, first?.isFresh)
            assertFalse("$minutes min", liveAsked)
            // A known one is still checked against the providers first
            val recheck = resolveFix(source, nothingYet = false, timeoutMs = 60L, fallbackDelayMs = 10L)
            assertEquals("$minutes min", last, recheck?.fix)
            assertTrue("$minutes min", liveAsked)
        }
    }

    @Test
    fun anAlreadySeenCachedPositionIsRefused() = runBlocking {
        val source = fakeSource(
            live = mapOf("fused" to { null }, "network" to { null }, "gps" to { null }),
            cached = mapOf("fused" to berlin)
        )
        // Same timestamp as the fix already processed: must not be passed off as a fresh confirmation
        assertNull(resolveFix(source, nothingYet = false, lastFixNanos = berlin.elapsedRealtimeNanos, timeoutMs = 100L, fallbackDelayMs = 20L))
        // Strictly newer cached fix (4 min old) is accepted, but marked non-fresh so next arrival rechecks
        val fallback = resolveFix(source, nothingYet = false, lastFixNanos = london.elapsedRealtimeNanos - MINUTE_NS, timeoutMs = 100L, fallbackDelayMs = 20L)
        assertEquals(berlin, fallback?.fix)
        assertTrue(fallback?.isFresh == true)

        val fourMinOldOnly = fakeSource(
            live = mapOf("fused" to { null }, "network" to { null }, "gps" to { null }),
            cached = mapOf("network" to london)
        )
        val agedFallback = resolveFix(fourMinOldOnly, nothingYet = false, lastFixNanos = 0L, timeoutMs = 100L, fallbackDelayMs = 20L)
        assertEquals(london, agedFallback?.fix)
        assertFalse(agedFallback?.isFresh == true)
    }

    @Test
    fun unlocatedFastPathUsesVeryRecentCacheUnlessDisallowed() = runBlocking {
        var liveAsked = false
        val source = fakeSource(
            live = mapOf(
                "fused" to {
                    liveAsked = true
                    paris
                }
            ),
            cached = mapOf("gps" to berlin) // 1 min old
        )
        val fast = resolveFix(source, nothingYet = true, allowRecentCache = true, timeoutMs = 200L, fallbackDelayMs = 50L)
        assertEquals(berlin, fast?.fix)
        assertFalse(liveAsked)

        val forced = resolveFix(source, nothingYet = true, allowRecentCache = false, timeoutMs = 200L, fallbackDelayMs = 50L)
        assertEquals(paris, forced?.fix)
        assertTrue(liveAsked)
    }

    @Test
    fun retriesFollowLimitedScheduleAndThenEnd() {
        val schedule = LocationSchedule()
        var now = 10_000L

        assertTrue(schedule.shouldLocate(LocateTrigger.ARRIVAL, isLocated = true, isForecastDue = false, nowMs = now))
        schedule.onAttemptStarted(LocateTrigger.ARRIVAL)
        schedule.recordFailure(now)
        assertEquals(30 * SECOND_MS, schedule.millisUntilRetry(now))

        // Before 30 s: not due yet
        assertFalse(schedule.shouldLocate(LocateTrigger.SCHEDULED, isLocated = true, isForecastDue = false, nowMs = now + 29 * SECOND_MS))

        // Retry #1 at +30 s -> fails -> next retry in 45 s
        now += 30 * SECOND_MS
        assertTrue(schedule.shouldLocate(LocateTrigger.SCHEDULED, isLocated = true, isForecastDue = false, nowMs = now))
        schedule.onAttemptStarted(LocateTrigger.SCHEDULED)
        schedule.recordFailure(now)
        assertEquals(45 * SECOND_MS, schedule.millisUntilRetry(now))

        // Retry #2 at +45 s -> fails -> next retry in 60 s
        now += 45 * SECOND_MS
        assertTrue(schedule.shouldLocate(LocateTrigger.SCHEDULED, isLocated = true, isForecastDue = false, nowMs = now))
        schedule.onAttemptStarted(LocateTrigger.SCHEDULED)
        schedule.recordFailure(now)
        assertEquals(60 * SECOND_MS, schedule.millisUntilRetry(now))

        // Retry #3 at +60 s -> fails -> retries end (no endless loop)
        now += 60 * SECOND_MS
        assertTrue(schedule.shouldLocate(LocateTrigger.SCHEDULED, isLocated = true, isForecastDue = false, nowMs = now))
        schedule.onAttemptStarted(LocateTrigger.SCHEDULED)
        schedule.recordFailure(now)
        assertNull(schedule.millisUntilRetry(now))
        assertFalse(schedule.shouldLocate(LocateTrigger.SCHEDULED, isLocated = true, isForecastDue = false, nowMs = now + 5 * MINUTE_MS))

        // Changing network gets one look, and if it fails too it still does not restart a loop
        now += 2 * MINUTE_MS
        assertTrue(schedule.shouldLocate(LocateTrigger.NETWORK_CHANGED, isLocated = true, isForecastDue = false, nowMs = now))
        schedule.onAttemptStarted(LocateTrigger.NETWORK_CHANGED)
        schedule.recordFailure(now)
        assertNull(schedule.millisUntilRetry(now))
        assertFalse(schedule.shouldLocate(LocateTrigger.SCHEDULED, isLocated = true, isForecastDue = false, nowMs = now + MINUTE_MS))
    }

    @Test
    fun freshFixPausesArrivalForTwoMinutesWithExceptions() {
        val schedule = LocationSchedule()
        val t0 = 50_000L

        // Cold start always locates
        assertTrue(schedule.shouldLocate(LocateTrigger.ARRIVAL, isLocated = true, isForecastDue = false, nowMs = t0))
        schedule.onAttemptStarted(LocateTrigger.ARRIVAL)
        schedule.recordSuccess(isFresh = true, fixElapsedNanos = nowNanos, nowMs = t0)

        // Inside 2 minutes: ordinary arrival and network flap skip
        val t1 = t0 + MINUTE_MS
        assertFalse(schedule.shouldLocate(LocateTrigger.ARRIVAL, isLocated = true, isForecastDue = false, nowMs = t1))
        assertFalse(schedule.shouldLocate(LocateTrigger.ARRIVAL, isLocated = true, isForecastDue = false, nowMs = t0 + LOCATE_PAUSE_MS - 1L))
        assertFalse(schedule.shouldLocate(LocateTrigger.NETWORK_CHANGED, isLocated = true, isForecastDue = false, nowMs = t1))

        // Exceptions never skip even inside the 2-minute pause
        assertTrue(schedule.shouldLocate(LocateTrigger.USER_ASKED, isLocated = true, isForecastDue = false, nowMs = t1))
        assertTrue(schedule.shouldLocate(LocateTrigger.LOCATION_TURNED_ON, isLocated = true, isForecastDue = false, nowMs = t1))
        assertTrue(schedule.shouldLocate(LocateTrigger.ARRIVAL, isLocated = false, isForecastDue = false, nowMs = t1))

        // At exactly 2 minutes: arrival looks again
        assertTrue(schedule.shouldLocate(LocateTrigger.ARRIVAL, isLocated = true, isForecastDue = false, nowMs = t0 + LOCATE_PAUSE_MS))

        // A non-fresh cached fallback does not start the 2-minute pause
        val cacheOnly = LocationSchedule()
        cacheOnly.onAttemptStarted(LocateTrigger.ARRIVAL)
        cacheOnly.recordSuccess(isFresh = false, fixElapsedNanos = london.elapsedRealtimeNanos, nowMs = t0)
        assertTrue(cacheOnly.shouldLocate(LocateTrigger.ARRIVAL, isLocated = true, isForecastDue = false, nowMs = t0 + 10 * SECOND_MS))
    }

    @Test
    fun distanceInMetersHoldsAtEquatorMidAndHighLatitudes() {
        fun at(lat: Double, lon: Double) = SavedLocation("p", "City", latitude = lat, longitude = lon)

        // 0°N (Quito / equator): 0.04° east is ~4,448 m, 0.05° east is ~5,560 m
        assertEquals(4_448.0, distanceMeters(0.0, 0.0, 0.0, 0.04), 25.0)
        assertEquals(5_560.0, distanceMeters(0.0, 0.0, 0.0, 0.05), 25.0)
        assertFalse(at(0.0, 0.04).isAwayFrom(at(0.0, 0.0)))
        assertTrue(at(0.0, 0.05).isAwayFrom(at(0.0, 0.0)))

        // 50°N (Frankfurt / Kyiv): 0.05° east is ~3,574 m (same place), 0.08° east is ~5,718 m (away)
        assertEquals(3_574.0, distanceMeters(50.0, 0.0, 50.0, 0.05), 25.0)
        assertEquals(5_718.0, distanceMeters(50.0, 0.0, 50.0, 0.08), 25.0)
        assertFalse(at(50.0, 0.05).isAwayFrom(at(50.0, 0.0)))
        assertTrue(at(50.0, 0.08).isAwayFrom(at(50.0, 0.0)))

        // 65°N (near Reykjavik): 0.05° east is ~2,350 m and 0.10° is ~4,699 m (same place); 0.12° is ~5,639 m (away)
        assertEquals(2_350.0, distanceMeters(65.0, 0.0, 65.0, 0.05), 25.0)
        assertEquals(4_699.0, distanceMeters(65.0, 0.0, 65.0, 0.10), 25.0)
        assertEquals(5_639.0, distanceMeters(65.0, 0.0, 65.0, 0.12), 25.0)
        assertFalse(at(65.0, 0.05).isAwayFrom(at(65.0, 0.0)))
        assertFalse(at(65.0, 0.10).isAwayFrom(at(65.0, 0.0)))
        assertTrue(at(65.0, 0.12).isAwayFrom(at(65.0, 0.0)))

        // North-south stays ~111.2 km/deg everywhere
        assertFalse(at(65.04, 0.0).isAwayFrom(at(65.0, 0.0)))
        assertTrue(at(65.05, 0.0).isAwayFrom(at(65.0, 0.0)))
    }

    @Test
    fun smallCoarseBlurCorrectionsDoNotFlipCityName() {
        val knownLondon = SavedLocation(
            DefaultLocations.MY_LOCATION_ID, "London", latitude = 51.5072, longitude = -0.1276, isCurrentLocation = true
        )
        // ~2 km blurred fix landing across a borough/suburb name boundary
        val blurred = knownLondon.copy(name = "Westminster", latitude = 51.522, longitude = -0.140)
        assertEquals(PlaceChange.Unchanged(knownLondon), resolvePlaceChange(knownLondon, blurred, listOf(knownLondon)))

        // Previously unnamed offline fix gets its name once geocoder succeeds nearby
        val unnamed = knownLondon.copy(name = DefaultLocations.UNNAMED)
        val named = resolvePlaceChange(unnamed, knownLondon.copy(latitude = 51.515), listOf(unnamed))
        assertEquals(PlaceChange.Named(knownLondon), named)

        // Real move (> 5 km) to Paris
        val movedParis = knownLondon.copy(name = "Paris", latitude = 48.8566, longitude = 2.3522)
        assertEquals(PlaceChange.Moved(movedParis, wasLocated = true), resolvePlaceChange(knownLondon, movedParis, listOf(knownLondon)))

        // First fix from unlocated state
        assertEquals(
            PlaceChange.Moved(movedParis, wasLocated = false),
            resolvePlaceChange(DefaultLocations.losAngeles, movedParis, listOf(DefaultLocations.losAngeles))
        )
    }

    @Test
    fun neighboringTownBeyondThreeKmIsAMoveWhileBlurWithinThreeKmIsNot() {
        val knownLondon = SavedLocation(
            DefaultLocations.MY_LOCATION_ID, "London", latitude = 51.5072, longitude = -0.1276, isCurrentLocation = true
        )
        // ~4 km north with another real city name (beyond LocationFudger's 2,828 m diagonal cell)
        val neighbor = knownLondon.copy(name = "Westminster", latitude = 51.5432, longitude = -0.1276)
        assertEquals(
            PlaceChange.Moved(neighbor, wasLocated = true),
            resolvePlaceChange(knownLondon, neighbor, listOf(knownLondon))
        )
        // Same city name 4 km away stays unchanged (within 5 km forecast radius)
        val sameCity = knownLondon.copy(latitude = 51.5432, longitude = -0.1276)
        assertEquals(PlaceChange.Unchanged(knownLondon), resolvePlaceChange(knownLondon, sameCity, listOf(knownLondon)))

        // ~2.5 km away with another name stays within LocationFudger's coarse blur band
        val blur = knownLondon.copy(name = "Westminster", latitude = 51.529, longitude = -0.1276)
        assertEquals(PlaceChange.Unchanged(knownLondon), resolvePlaceChange(knownLondon, blur, listOf(knownLondon)))
    }

    @Test
    fun unnamedFreshPlaceReGeocodesOnNetworkReturnUnlessPhoneHasNoGeocoder() {
        val schedule = LocationSchedule()
        val t0 = 50_000L
        schedule.onAttemptStarted(LocateTrigger.ARRIVAL)
        schedule.recordSuccess(isFresh = true, fixElapsedNanos = nowNanos, nowMs = t0)

        val withinPause = t0 + 30 * SECOND_MS
        // Unnamed fresh place asks the geocoder alone on NETWORK_CHANGED without re-locating
        assertEquals(
            LocateAction.NAME_ONLY,
            schedule.decideAction(LocateTrigger.NETWORK_CHANGED, isLocated = true, isUnnamed = true, hasGeocoder = true, isForecastDue = true, nowMs = withinPause)
        )
        // Phone without a geocoder is never asked again and again
        assertEquals(
            LocateAction.SKIP,
            schedule.decideAction(LocateTrigger.NETWORK_CHANGED, isLocated = true, isUnnamed = true, hasGeocoder = false, isForecastDue = true, nowMs = withinPause)
        )
        // Named fresh place still skips on NETWORK_CHANGED inside 2 minutes
        assertEquals(
            LocateAction.SKIP,
            schedule.decideAction(LocateTrigger.NETWORK_CHANGED, isLocated = true, isUnnamed = false, hasGeocoder = true, isForecastDue = false, nowMs = withinPause)
        )
    }

    @Test
    fun retryAndUnlocatedLooksGetThirtySecondsForColdGps() {
        assertEquals(9_000L, locateTimeoutMs(isLocated = true, isRetry = false))
        assertFalse(isLongLocate(isLocated = true, isRetry = false))

        assertEquals(30_000L, locateTimeoutMs(isLocated = true, isRetry = true))
        assertTrue(isLongLocate(isLocated = true, isRetry = true))

        assertEquals(30_000L, locateTimeoutMs(isLocated = false, isRetry = false))
        assertTrue(isLongLocate(isLocated = false, isRetry = false))
    }

    @Test
    fun reusableSavedForecastChecksStandForDistanceAndValidity() {
        val nowMs = 1_800_000_000_000L
        val savedLA = SavedLocation(
            id = "geo_5368361", name = "Los Angeles", latitude = 34.0522, longitude = -118.2437,
            timezoneId = "America/Los_Angeles", population = 3_820_914
        )
        val hereLA = SavedLocation(
            id = DefaultLocations.MY_LOCATION_ID, name = "Los Angeles", latitude = 34.06, longitude = -118.25,
            timezoneId = "UTC", isCurrentLocation = true
        )
        val fiveMinAgo = nowMs - 5 * MINUTE_MS
        val laWaves = WaveForecast(fiveMinAgo, fiveMinAgo / 1000, List(96) { 0.9f }, MarineSite(34.0522, -118.2437, 34.05, -118.25))
        val validSnap = DefaultLocations.fallbackSnapshot(savedLA, WeatherCondition.CLEAR_DAY).let {
            it.copy(fetchedAtEpochMs = fiveMinAgo, isLive = true, current = it.current.copy(tempC = 21), waves = laWaves)
        }

        // Near enough (< 5 km) and valid: reused with MY_LOCATION_ID and its real fetch timestamp
        val reused = reusableSavedForecast(hereLA, listOf(hereLA, savedLA), { validSnap }, nowMs)
        assertNotNull(reused)
        assertEquals(DefaultLocations.MY_LOCATION_ID, reused?.location?.id)
        assertEquals("America/Los_Angeles", reused?.location?.timezoneId)
        assertEquals(fiveMinAgo, reused?.fetchedAtEpochMs)
        assertEquals(21, reused?.current?.tempC)
        assertEquals(laWaves, reused?.waves)

        // Too far from the saved city's forecast (> 5 km across Los Angeles): refused
        val farLA = hereLA.copy(latitude = 34.25, longitude = -118.55)
        assertNull(reusableSavedForecast(farLA, listOf(farLA, savedLA), { validSnap }, nowMs))

        // Expired stored forecast (all stored days over -> readAt marks isLive = false): refused
        val expired = validSnap.copy(fetchedAtEpochMs = nowMs - 20L * 24 * 60 * MINUTE_MS)
        assertNull(reusableSavedForecast(hereLA, listOf(hereLA, savedLA), { expired }, nowMs))

        // Unfetched stand-in (clearSky): refused
        assertNull(reusableSavedForecast(hereLA, listOf(hereLA, savedLA), { DefaultLocations.fallbackSnapshot(savedLA) }, nowMs))

        // Different city (not standing for savedLA): refused
        val hereLondon = hereLA.copy(name = "London", latitude = 51.5072, longitude = -0.1276)
        assertNull(reusableSavedForecast(hereLondon, listOf(hereLondon, savedLA), { validSnap }, nowMs))
    }

    @Test
    fun declaresBackgroundLocationDetectsBothBuilds() {
        assertTrue(
            declaresBackgroundLocation(
                arrayOf(
                    "android.permission.ACCESS_COARSE_LOCATION",
                    "android.permission.ACCESS_BACKGROUND_LOCATION"
                )
            )
        )
        assertFalse(declaresBackgroundLocation(arrayOf("android.permission.ACCESS_COARSE_LOCATION")))
        assertFalse(declaresBackgroundLocation(null))
    }

    @Test
    fun backgroundDoesNotUseGpsWhenLowPowerProviderExists() {
        assertEquals(
            emptyList<String>(),
            fallbackProvidersFor(allowGpsFallback = false, hasEnabledPrimaryProvider = true, gpsProviderName = "gps")
        )
        assertEquals(
            listOf("gps"),
            fallbackProvidersFor(allowGpsFallback = false, hasEnabledPrimaryProvider = false, gpsProviderName = "gps")
        )
        assertEquals(
            listOf("gps"),
            fallbackProvidersFor(allowGpsFallback = true, hasEnabledPrimaryProvider = true, gpsProviderName = "gps")
        )
    }

    @Test
    fun backgroundResolveFixReusesFreshCacheWithoutWakingLiveProviders() = runBlocking {
        val nowNs = 1_000L * MINUTE_NS
        val recentFix = LocationFix(48.8566, 2.3522, nowNs - 30_000L * 1_000_000L)
        val liveCalls = mutableListOf<String>()
        val source = object : LocationSource {
            override val primaryProviders = listOf("fused", "network")
            override val fallbackProviders = emptyList<String>()
            override val cachedProviders = listOf("fused", "network")
            override suspend fun requestCurrent(provider: String, timeoutMs: Long): LocationFix? {
                liveCalls += provider
                return LocationFix(35.6762, 139.6503, nowNs)
            }
            override fun lastKnown(provider: String) = if (provider == "fused") recentFix else null
            override fun elapsedRealtimeNanos() = nowNs
        }

        // Background accepts a < 2 min cached fix newer than lastFixNanos without calling live providers
        val reused = resolveFix(
            source = source,
            nothingYet = false,
            allowRecentCache = true,
            lastFixNanos = recentFix.elapsedRealtimeNanos - 1L,
            acceptRecentCacheWhenLocated = true
        )
        assertEquals(recentFix, reused?.fix)
        assertTrue(liveCalls.isEmpty())

        // If that fix was already seen (lastFixNanos == recentFix.elapsedRealtimeNanos), calls live provider
        val fresh = resolveFix(
            source = source,
            nothingYet = false,
            allowRecentCache = true,
            lastFixNanos = recentFix.elapsedRealtimeNanos,
            acceptRecentCacheWhenLocated = true
        )
        assertEquals(35.6762, fresh?.fix?.latitude ?: 0.0, 1e-4)
        assertTrue(liveCalls.isNotEmpty())
    }

    @Test
    fun isUsableBackgroundFixRejectsStaleOldAndInvalidFixes() {
        val nowNs = 600L * MINUTE_NS
        assertTrue(isUsableBackgroundFix(50.45, 30.52, nowNs - 10_000L * 1_000_000L, nowNs, newerThanNanos = 0L))
        // Stale (> 10 min)
        assertFalse(isUsableBackgroundFix(50.45, 30.52, nowNs - 11L * MINUTE_NS, nowNs, newerThanNanos = 0L))
        // Not newer than last seen fix
        assertFalse(isUsableBackgroundFix(50.45, 30.52, nowNs - 10_000L * 1_000_000L, nowNs, newerThanNanos = nowNs - 5_000L * 1_000_000L))
        // Invalid coordinates
        assertFalse(isUsableBackgroundFix(95.0, 30.52, nowNs - 10_000L * 1_000_000L, nowNs, newerThanNanos = 0L))
        assertFalse(isUsableBackgroundFix(Double.NaN, 30.52, nowNs - 10_000L * 1_000_000L, nowNs, newerThanNanos = 0L))
    }

    @Test
    fun currentPlaceStoreRulesKeepNewerFixAndPreventStaleOverwrites() {
        val nowMs = 1_800_000_000_000L
        val hereLA = SavedLocation(
            id = DefaultLocations.MY_LOCATION_ID, name = "Los Angeles", latitude = 34.06, longitude = -118.25,
            timezoneId = "America/Los_Angeles", isCurrentLocation = true
        )
        val hereTokyo = hereLA.copy(name = "Tokyo", latitude = 35.6762, longitude = 139.6503, timezoneId = "Asia/Tokyo")
        val laSnap = DefaultLocations.fallbackSnapshot(hereLA, WeatherCondition.CLEAR_DAY)
            .copy(fetchedAtEpochMs = nowMs, isLive = true)
        val tokyoSnap = DefaultLocations.fallbackSnapshot(hereTokyo, WeatherCondition.CLEAR_DAY)
            .copy(fetchedAtEpochMs = nowMs + 1_000L, isLive = true)

        // Older fix loses to newer fix
        assertFalse(
            CurrentPlaceStoreRules.shouldSaveSnapshot(
                storedLocation = hereTokyo, storedSnapshot = tokyoSnap, incoming = laSnap,
                incomingFixNanos = 100L, latestFixNanos = 200L, isMove = true
            )
        )
        // Stale non-move weather refresh of old city loses once DB moved to Tokyo
        assertFalse(
            CurrentPlaceStoreRules.shouldSaveSnapshot(
                storedLocation = hereTokyo, storedSnapshot = tokyoSnap, incoming = laSnap.copy(fetchedAtEpochMs = nowMs + 5_000L),
                incomingFixNanos = 0L, latestFixNanos = 200L, isMove = false
            )
        )
        // Offline move reusing a valid saved forecast with older fetchedAtEpochMs still wins when fixNanos is newer
        val reusedOlderSnap = tokyoSnap.copy(fetchedAtEpochMs = nowMs - 300_000L)
        assertTrue(
            CurrentPlaceStoreRules.shouldSaveSnapshot(
                storedLocation = hereLA, storedSnapshot = laSnap, incoming = reusedOlderSnap,
                incomingFixNanos = 300L, latestFixNanos = 200L, isMove = true
            )
        )
        // Same place: older forecast loses, newer forecast wins
        assertFalse(
            CurrentPlaceStoreRules.shouldSaveSnapshot(
                storedLocation = hereLA, storedSnapshot = laSnap, incoming = laSnap.copy(fetchedAtEpochMs = nowMs - 1_000L),
                incomingFixNanos = 200L, latestFixNanos = 200L, isMove = false
            )
        )
        assertTrue(
            CurrentPlaceStoreRules.shouldSaveSnapshot(
                storedLocation = hereLA, storedSnapshot = laSnap, incoming = laSnap.copy(fetchedAtEpochMs = nowMs + 1_000L),
                incomingFixNanos = 200L, latestFixNanos = 200L, isMove = false
            )
        )
        // Location turned off (storedLocation == null): every write is rejected
        assertFalse(CurrentPlaceStoreRules.shouldSaveSnapshot(null, null, tokyoSnap, 300L, 0L, isMove = true))
        assertFalse(CurrentPlaceStoreRules.shouldSaveUnfetchedMove(null, null, hereTokyo, 300L, 0L))
        assertFalse(CurrentPlaceStoreRules.shouldRename(null, hereTokyo, 300L, 0L))
        // Unfetched move does not wipe live weather already saved for that exact city
        assertFalse(CurrentPlaceStoreRules.shouldSaveUnfetchedMove(hereTokyo, tokyoSnap, hereTokyo, 300L, 200L))
        // Rename does not overwrite a city that already moved somewhere else
        assertFalse(CurrentPlaceStoreRules.shouldRename(hereTokyo, hereLA, 300L, 200L))
        assertTrue(CurrentPlaceStoreRules.shouldRename(hereLA.copy(name = DefaultLocations.UNNAMED), hereLA, 300L, 200L))
    }

    private companion object {
        const val MINUTE_NS = 60_000L * 1_000_000L
    }
}
