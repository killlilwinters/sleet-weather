package com.sparkweather.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FilmPlanTest {
    private val shown = FilmStamp(place = 1, content = 10)

    private fun plan(shown: FilmStamp?, wanted: FilmStamp, isReady: Boolean = false, isAwaited: Boolean = false) = FilmPlan.of(shown, wanted, isReady, isAwaited)

    @Test
    fun newWeatherOrLightNeverSaysThatItIsBeingMade() {
        val later = shown.copy(content = 11)
        assertEquals(FilmPlan.GO_ON, plan(shown, later))
        // Not even right after the user has resized it
        assertEquals(FilmPlan.GO_ON, plan(shown, later, isAwaited = true))
        assertEquals(FilmPlan.SHOW, plan(shown, later, isReady = true))
        assertEquals(FilmPlan.DONE, plan(shown, shown))
    }

    @Test
    fun aStartOfThePhoneOrAnUpdateOfTheAppLeavesAStillPicture() {
        assertEquals(FilmPlan.STILL, plan(shown, shown.copy(place = 2)))
        assertEquals(FilmPlan.STILL, plan(null, shown))
        assertFalse(FilmPlan.isResized(before = 7, now = 7))
        // Nor one that an older version has drawn
        assertFalse(FilmPlan.isResized(before = null, now = 7))
    }

    @Test
    fun whoPlacesOrResizesAWidgetIsTold() {
        assertTrue(FilmPlan.isResized(before = 7, now = 8))
        assertEquals(FilmPlan.SIGN, plan(shown, shown.copy(place = 2), isAwaited = true))
        assertEquals(FilmPlan.SIGN, plan(null, shown, isAwaited = true))
        // A film that is there already needs no sign
        assertEquals(FilmPlan.SHOW, plan(null, shown, isReady = true, isAwaited = true))
    }

    private fun key(sizes: Int, content: Int = 1, id: Int = 5) = FilmKey(id, content, setOf(sizes))

    @Test
    fun theFilmOfTheSizeBeforeIsStillThere() {
        val shelf = FilmShelf<String>(mostBytes = 100) { 40 }
        shelf.getOrPut(key(1)) { "large" }
        shelf.getOrPut(key(2)) { "small" }
        assertEquals("large", shelf.getOrPut(key(1)) { "again" })
        shelf.getOrPut(key(3)) { "third" }
        // The one used longest ago makes room
        assertNull(shelf[key(2)])
        assertEquals("large", shelf[key(1)])
    }

    @Test
    fun theShelfHoldsNoOldWeatherAndNoDeletedWidgets() {
        val shelf = FilmShelf<String> { 1 }
        shelf.getOrPut(key(1)) { "today" }
        shelf.getOrPut(key(1, id = 6)) { "other widget" }
        shelf.getOrPut(key(1, content = 2)) { "tomorrow" }
        assertNull(shelf[key(1)])
        assertEquals("other widget", shelf[key(1, id = 6)])
        shelf.forget(6)
        assertNull(shelf[key(1, id = 6)])
    }

    @Test
    fun whoeverIsSecondGetsTheFilmThatIsUnderWay() {
        val shelf = FilmShelf<StringBuilder>(mostBytes = 1) { 10 }
        val first = shelf.put(key(1), StringBuilder())
        assertSame(first, shelf.put(key(1), StringBuilder()))
        // However large it is, the last one stays
        shelf.tidy()
        assertSame(first, shelf[key(1)])
    }
}
