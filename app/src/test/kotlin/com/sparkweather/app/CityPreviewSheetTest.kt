package com.sparkweather.app

import androidx.compose.runtime.BroadcastFrameClock
import com.sparkweather.app.detail.DetailSheetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page of a city that is only looked at, on the sheet of the details. */
class CityPreviewSheetTest {
    private val clock = BroadcastFrameClock()
    private val scope = CoroutineScope(Dispatchers.Unconfined + clock)
    private val sheet = DetailSheetState(scope).apply {
        heightPx = 1000f
        dismissVelocityPx = 2000f
    }
    private val state = WeatherTransitionState("here", sheet)
    private var gone = 0
    private var nowNanos = 0L

    init {
        sheet.onDismiss = ::close
        // From the list, where the search is
        scope.launch { state.closeToLocations("here") }
        frames(120)
    }

    @After
    fun tearDown() = scope.cancel()

    private fun close() = state.closeSheet { gone++ }

    private fun frames(count: Int) = repeat(count) {
        nowNanos += 16_000_000L
        clock.sendFrame(nowNanos)
    }

    private fun bringUp() {
        scope.launch { state.openSheet() }
    }

    private fun open() {
        state.readySheet("lisbon")
        bringUp()
        frames(120)
    }

    @Test
    fun waitsBelowUntilItsPageIsMadeAndDrawn() {
        state.readySheet("lisbon")
        assertTrue(state.isSheetWaiting)
        assertFalse(state.isListUnderSheet)
        bringUp()
        assertFalse(state.isSheetWaiting)
        assertTrue(state.showDetailLayer)
        frames(2)
        assertEquals(1f, sheet.hidden)
        frames(4)
        assertTrue(sheet.hidden < 1f)
    }

    @Test
    fun closedBeforeItMovesItDoesNotComeUp() {
        state.readySheet("lisbon")
        bringUp()
        close()
        frames(60)
        assertEquals(1, gone)
        assertFalse(state.isSheet)
        assertEquals(1f, sheet.hidden)
    }

    @Test
    fun theSearchHoldsStillFromTheTapUntilTheSheetLiesStill() {
        assertFalse(state.isSheetComing)
        state.readySheet("lisbon")
        assertTrue(state.isSheetComing)
        bringUp()
        frames(6)
        assertTrue(state.isSheetComing)
        frames(120)
        assertFalse(state.isSheetComing)
        close()
        frames(4)
        assertFalse(state.isSheetComing)
        frames(120)
        assertFalse(state.isSheetComing)
    }

    @Test
    fun comesUpFromBelowAndRestsOverTheList() {
        state.readySheet("lisbon")
        assertEquals(1f, sheet.hidden)
        bringUp()
        assertTrue(state.inMotion)
        assertTrue(state.isSheetMoving)
        assertTrue(state.showLocationsLayer)
        frames(120)
        assertFalse(state.isSheetMoving)
        assertEquals(0f, sheet.hidden)
        assertFalse(state.inMotion)
        // For a screen reader the list is gone, but above the sheet it can be seen
        assertFalse(state.showLocationsLayer)
        assertTrue(state.isListUncovered)
        assertTrue(state.isListUnderSheet)
        assertFalse(state.canBeginPinch())
    }

    @Test
    fun pulledTooLittleItSpringsBack() {
        open()
        assertEquals(200f, sheet.dragBy(200f), 0.01f)
        assertFalse(state.isListUnderSheet)
        assertTrue(state.inMotion)
        sheet.release(0f)
        frames(120)
        assertEquals(0f, sheet.hidden)
        assertTrue(state.isSheet)
        assertEquals(0, gone)
    }

    @Test
    fun pulledFarOrFlungItGoesAwayOnce() {
        for ((pull, speed) in listOf(300f to 0f, 60f to 2500f)) {
            gone = 0
            open()
            sheet.dragBy(pull)
            sheet.release(speed)
            assertTrue(state.isShowingLocations)
            assertFalse(state.isListUnderSheet)
            assertTrue(state.inMotion)
            frames(120)
            assertEquals(1, gone)
            assertFalse(state.isSheet)
            assertFalse(state.inMotion)
            assertEquals(1f, state.morphT)
        }
    }

    @Test
    fun openedAgainWhileItGoesAwayItStays() {
        open()
        close()
        frames(4)
        state.readySheet("lisbon")
        bringUp()
        frames(120)
        assertEquals(0, gone)
        assertTrue(state.isSheet)
        assertEquals(0f, sheet.hidden)
    }

    @Test
    fun anotherCityTakesItsPlaceAtOnce() {
        open()
        state.dropSheet()
        assertFalse(state.isSheet)
        assertFalse(state.inMotion)
        assertEquals(0f, state.morphT)
        assertEquals(1f, sheet.hidden)
    }

    @Test
    fun underReduceMotionItFadesFromRestAndStillFollowsAFinger() {
        sheet.reduceMotion = true
        state.readySheet("lisbon")
        bringUp()
        frames(5)
        assertEquals(0f, sheet.shiftPx(1000f, 5f))
        assertTrue(sheet.alpha in 0f..0.99f)
        frames(30)
        sheet.dragBy(103f)
        assertEquals(105f, sheet.shiftPx(1000f, 5f))
        assertEquals(1f, sheet.alpha)
    }
}
