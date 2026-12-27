package com.sparkweather.app.widget

import com.sparkweather.core.model.DistanceUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class FilmPlanTest {
    private val shown = FilmStamp(place = 1, content = 10)

    private fun plan(shown: FilmStamp?, wanted: FilmStamp, isReady: Boolean = false, hasWater: Boolean = false) = FilmPlan.of(shown, wanted, isReady, hasWater)

    @Test
    fun newWeatherOrLightNeverSaysThatItIsBeingMade() {
        val later = shown.copy(content = 11)
        assertEquals(FilmPlan.GO_ON, plan(shown, later))
        assertEquals("it still shows its water, so nothing is handed over twice", FilmPlan.GO_ON, plan(shown, later, hasWater = true))
        assertEquals(FilmPlan.SHOW, plan(shown, later, isReady = true))
        assertEquals(FilmPlan.DONE, plan(shown, shown))
    }

    @Test
    fun aStartOfThePhoneOrAnUpdateOfTheAppGivesTheFilmBackAtOnce() {
        val restarted = shown.copy(place = 2)
        assertEquals("nothing else has changed", FilmPlan.SHOW, plan(shown, restarted, isReady = true, hasWater = true))
        assertEquals("the weather has", FilmPlan.OLD_WATER, plan(shown, restarted.copy(content = 11), hasWater = true))
        // From then on it is a widget with a film of older weather like any other
        assertEquals(FilmPlan.GO_ON, plan(FilmStamp(2, 10), FilmStamp(2, 11), hasWater = true))
    }

    @Test
    fun aWidgetWithoutAFilmSaysSoWhateverTheReason() {
        assertEquals("no film on disk after a restart", FilmPlan.SIGN, plan(shown, shown.copy(place = 2)))
        assertEquals("just placed, or never finished", FilmPlan.SIGN, plan(null, shown))
        assertEquals("a film that is there already needs no sign", FilmPlan.SHOW, plan(null, shown, isReady = true))
    }

    @Test
    fun aStampIsTheSameInEveryRunOfTheApp() {
        // The hash of an enum is not, so it must be its name that counts
        assertEquals("[KM, [1, 2], null, 2.5]".hashCode(), FilmStamp.numberOf(DistanceUnit.KM, listOf(1, 2), null, 2.5f))
        assertNotEquals(FilmStamp.numberOf(DistanceUnit.KM), FilmStamp.numberOf(DistanceUnit.MI))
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
