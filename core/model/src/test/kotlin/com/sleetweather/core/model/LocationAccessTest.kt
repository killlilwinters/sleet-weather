package com.sleetweather.core.model

import com.sleetweather.core.model.LocationAccess.BLOCKED
import com.sleetweather.core.model.LocationAccess.OFF
import com.sleetweather.core.model.LocationAccess.ON
import com.sleetweather.core.model.LocationAccess.UNASKED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocationAccessTest {
    private val granted = LocationPermission(isGranted = true, showsRationale = false)
    private val refusedOnce = LocationPermission(isGranted = false, showsRationale = true)

    /** Never asked, refused for good, dismissed or over: Android says the same of all four. */
    private val nothing = LocationPermission(isGranted = false, showsRationale = false)

    private val none = LocationAnswers()
    private val asked = LocationAnswers(wasAsked = true)
    private val turnedOff = LocationAnswers(wasAsked = true, isTurnedOff = true)
    private val blocked = LocationAnswers(wasAsked = true, isBlocked = true)

    /** As at a start or a return: what is remembered meets what Android says. */
    private fun access(permission: LocationPermission, answers: LocationAnswers) =
        locationAccess(permission, answers.upToDate(permission))

    @Test
    fun everyPermissionWithEverythingRemembered() {
        val table = listOf(
            Triple(granted, none, ON),
            Triple(granted, asked, ON),
            Triple(granted, turnedOff, OFF),
            // Given in Android's settings after all
            Triple(granted, blocked, ON),
            Triple(refusedOnce, none, OFF),
            Triple(refusedOnce, asked, OFF),
            Triple(refusedOnce, turnedOff, OFF),
            Triple(refusedOnce, blocked, OFF),
            Triple(nothing, none, UNASKED),
            // Dismissed, or "only this time" is over
            Triple(nothing, asked, OFF),
            Triple(nothing, turnedOff, OFF),
            Triple(nothing, blocked, BLOCKED)
        )
        table.forEach { (permission, answers, expected) ->
            assertEquals("$permission $answers", expected, access(permission, answers))
        }
    }

    @Test
    fun everyAnswerToAQuestion() {
        val quick = LocationAnswers.SEEN_MS - 1
        val slow = LocationAnswers.SEEN_MS
        val table = listOf(
            listOf(nothing, granted, slow) to ON,
            listOf(refusedOnce, granted, slow) to ON,
            listOf(nothing, refusedOnce, slow) to OFF,
            // Refused as fast as a finger can
            listOf(nothing, refusedOnce, quick) to OFF,
            // Dismissed after one refusal
            listOf(refusedOnce, refusedOnce, slow) to OFF,
            // Refused twice
            listOf(refusedOnce, nothing, slow) to BLOCKED,
            listOf(refusedOnce, nothing, quick) to BLOCKED,
            // Nobody saw a question: refused for good before Sleet remembered it, or not allowed on this phone
            listOf(nothing, nothing, quick) to BLOCKED,
            // Dismissed without an answer
            listOf(nothing, nothing, slow) to OFF
        )
        table.forEach { (question, expected) ->
            val (before, after, tookMs) = question
            val answers = blocked.answered(before as LocationPermission, after as LocationPermission, tookMs as Long)
            assertEquals("$question", expected, access(after, answers))
        }
    }

    @Test
    fun aPhoneThatIsAskedByItselfIsAskedOnce() {
        listOf(granted, refusedOnce, nothing).forEach { after ->
            val answers = none.answered(nothing, after, 5_000L)
            // "Only this time" is over at the next start
            assertEquals(false, access(nothing, answers) == UNASKED)
        }
    }

    @Test
    fun aPhoneThatWasLocatedByAnOlderVersionIsNotAsked() {
        val located = LocationAnswers.ofOlderVersion(wasLocated = true)
        assertEquals(ON, access(granted, located))
        assertEquals(OFF, access(nothing, located))
        // Nor at the start after that, when only the answers are left of it
        assertEquals(OFF, access(nothing, located.upToDate(nothing)))
        val unlocated = LocationAnswers.ofOlderVersion(wasLocated = false)
        assertEquals(UNASKED, access(nothing, unlocated))
        // Refused once with the button of the older version
        assertEquals(OFF, access(refusedOnce, unlocated))
    }

    @Test
    fun takingThePermissionAwayAndGivingItBackTurnsTheSwitchOn() {
        val away = turnedOff.upToDate(nothing)
        assertEquals(OFF, locationAccess(nothing, away))
        assertEquals(ON, access(granted, away))
        // Without that the switch stays as the user has left it
        assertEquals(OFF, access(granted, turnedOff.upToDate(granted)))
    }

    @Test
    fun aBackupOfAPhoneWithTheLocationOffDoesNotAskOnTheNextOne() {
        assertEquals(OFF, access(nothing, LocationAnswers(isTurnedOff = true)))
    }

    @Test
    fun backgroundLocationPromptOnOpenFiresOnceAndNeverOnFirstStartOrWithoutDeclaration() {
        assertTrue(
            shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = true,
                hasMyLocationWidget = true,
                locationAccess = ON,
                hasBackgroundPermission = false,
                wasAlreadyPrompted = false,
                askedForegroundThisStart = false
            )
        )
        // Build without ACCESS_BACKGROUND_LOCATION (initial Play release): never asks
        assertFalse(
            shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = false,
                hasMyLocationWidget = true,
                locationAccess = ON,
                hasBackgroundPermission = false,
                wasAlreadyPrompted = false,
                askedForegroundThisStart = false
            )
        )
        // No My Location widget placed: never asks
        assertFalse(
            shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = true,
                hasMyLocationWidget = false,
                locationAccess = ON,
                hasBackgroundPermission = false,
                wasAlreadyPrompted = false,
                askedForegroundThisStart = false
            )
        )
        // Never stacked with Android's first-start location question
        assertFalse(
            shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = true,
                hasMyLocationWidget = true,
                locationAccess = ON,
                hasBackgroundPermission = false,
                wasAlreadyPrompted = false,
                askedForegroundThisStart = true
            )
        )
        // Only when foreground location is ON
        listOf(UNASKED, OFF, BLOCKED).forEach { state ->
            assertFalse(
                shouldPromptBackgroundLocationOnOpen(
                    isDeclaredInBuild = true,
                    hasMyLocationWidget = true,
                    locationAccess = state,
                    hasBackgroundPermission = false,
                    wasAlreadyPrompted = false,
                    askedForegroundThisStart = false
                )
            )
        }
        // Already granted or already prompted once: never asks by itself again
        assertFalse(
            shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = true,
                hasMyLocationWidget = true,
                locationAccess = ON,
                hasBackgroundPermission = true,
                wasAlreadyPrompted = false,
                askedForegroundThisStart = false
            )
        )
        assertFalse(
            shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = true,
                hasMyLocationWidget = true,
                locationAccess = ON,
                hasBackgroundPermission = false,
                wasAlreadyPrompted = true,
                askedForegroundThisStart = false
            )
        )
    }

    @Test
    fun settingsBackgroundRowShowsOnlyWithMyLocationWidgetAndMissingPermission() {
        assertTrue(shouldShowBackgroundLocationInSettings(true, true, ON, false))
        assertFalse(shouldShowBackgroundLocationInSettings(false, true, ON, false))
        assertFalse(shouldShowBackgroundLocationInSettings(true, false, ON, false))
        assertFalse(shouldShowBackgroundLocationInSettings(true, true, OFF, false))
        assertFalse(shouldShowBackgroundLocationInSettings(true, true, BLOCKED, false))
        assertFalse(shouldShowBackgroundLocationInSettings(true, true, ON, true))
    }

    @Test
    fun backgroundWatchRegistersOnlyWhenAllConditionsHold() {
        assertTrue(shouldWatchBackgroundLocation(true, true, true, true, true, true))
        assertFalse(shouldWatchBackgroundLocation(false, true, true, true, true, true))
        assertFalse(shouldWatchBackgroundLocation(true, false, true, true, true, true))
        assertFalse(shouldWatchBackgroundLocation(true, true, false, true, true, true))
        assertFalse(shouldWatchBackgroundLocation(true, true, true, false, true, true))
        assertFalse(shouldWatchBackgroundLocation(true, true, true, true, false, true))
        assertFalse(shouldWatchBackgroundLocation(true, true, true, true, true, false))
    }

    @Test
    fun widgetSetupAsksOnlyForMyLocationInBuildWithPermission() {
        assertTrue(shouldAskBackgroundInWidgetSetup(true, true, false))
        assertFalse(shouldAskBackgroundInWidgetSetup(false, true, false))
        assertFalse(shouldAskBackgroundInWidgetSetup(true, false, false))
        assertFalse(shouldAskBackgroundInWidgetSetup(true, true, true))
    }

    @Test
    fun savedLocationJsonRoundTripPreservesWidgetPinnedPlace() {
        val place = SavedLocation(
            id = "${DefaultLocations.WIDGET_PLACE_ID_PREFIX}abc123",
            name = "Zürich",
            admin1 = "Zurich",
            country = "Switzerland",
            latitude = 47.3769,
            longitude = 8.5417,
            timezoneId = "Europe/Zurich",
            isCurrentLocation = false
        )
        assertTrue(place.isWidgetPlace)
        assertEquals(place, SavedLocation.decodeJson(place.encodeJson()))
        assertNull(SavedLocation.decodeJson(null))
        assertNull(SavedLocation.decodeJson("{not-json"))
    }
}
