package com.sparkweather.core.model

import com.sparkweather.core.model.LocationAccess.BLOCKED
import com.sparkweather.core.model.LocationAccess.OFF
import com.sparkweather.core.model.LocationAccess.ON
import com.sparkweather.core.model.LocationAccess.UNASKED
import org.junit.Assert.assertEquals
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
            // Nobody saw a question: refused for good before Spark remembered it, or not allowed on this phone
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
}
