package com.sleetweather.app

import com.sleetweather.core.shaders.CardPinMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CollapsingHeaderTest {
    private fun shift(scroll: Float) = HeaderCollapse.titleShift(scroll, distance = 400f, travel = 33f, cell = 2f)

    @Test
    fun titleRisesOnWholeCellsAndThenStays() {
        assertEquals(0f, shift(0f), 0f)
        assertEquals(16f, shift(200f), 0f)
        assertEquals(32f, shift(400f), 0f)
        assertEquals(32f, shift(4000f), 0f)
        assertEquals(0f, shift(-50f), 0f)
    }

    @Test
    fun titleStaysPutUntilTheHeroIsMeasured() {
        assertEquals(0f, HeaderCollapse.titleShift(100f, distance = 0f, travel = 33f, cell = 2f), 0f)
    }

    @Test
    fun aLineFadesAsTheCardClosesOnIt() {
        assertEquals(1f, HeaderCollapse.fade(gap = 60f, span = 40f), 0f)
        assertEquals(0.5f, HeaderCollapse.fade(gap = 20f, span = 40f), 0f)
        assertEquals(0f, HeaderCollapse.fade(gap = -5f, span = 40f), 0f)
    }

    @Test
    fun aCardIsCutOnlyAboveTheLine() {
        assertEquals(0f, CardPinMath.cut(cardTop = 500f, cardHeight = 300f, line = 250f), 0f)
        assertEquals(150f, CardPinMath.cut(cardTop = 100f, cardHeight = 300f, line = 250f), 0f)
        assertEquals(300f, CardPinMath.cut(cardTop = -900f, cardHeight = 300f, line = 250f), 0f)
    }

    @Test
    fun aCardHeaderStopsAtTheCardsFootAndTheCardFadesFromThere() {
        assertEquals(50f, CardPinMath.headerShift(cut = 50f, cardHeight = 300f, headerRegion = 100f), 0f)
        assertEquals(200f, CardPinMath.headerShift(cut = 260f, cardHeight = 300f, headerRegion = 100f), 0f)
        assertEquals(1f, CardPinMath.alpha(cut = 200f, cardHeight = 300f, headerRegion = 100f), 0f)
        assertEquals(0.4f, CardPinMath.alpha(cut = 260f, cardHeight = 300f, headerRegion = 100f), 1e-4f)
        assertEquals(0f, CardPinMath.alpha(cut = 300f, cardHeight = 300f, headerRegion = 100f), 0f)
    }

    @Test
    fun aCardShorterThanItsHeaderDoesNotFadeAtRest() {
        assertEquals(1f, CardPinMath.alpha(cut = 0f, cardHeight = 60f, headerRegion = 100f), 0f)
        assertEquals(0.5f, CardPinMath.alpha(cut = 30f, cardHeight = 60f, headerRegion = 100f), 0f)
        assertEquals(0f, CardPinMath.headerShift(cut = 30f, cardHeight = 60f, headerRegion = 100f), 0f)
    }

    // The phone, in dp: a 785 window, a 24 status bar, the hero's top no higher than 52
    private fun place(window: Float = 785f, hero: Float = 212f) =
        HeroGeometry.place(window = window, heroHeight = hero, skyTop = 24f, minTop = 52f, minGap = 18f)

    @Test
    fun theFirstCardStartsJustPastTheMiddleOfTheWindow() {
        assertEquals(785f * 0.55f, place().cardTop, 1e-3f)
        assertEquals(900f * 0.55f, place(window = 900f).cardTop, 1e-3f)
    }

    @Test
    fun theHeroIsCentredInTheSky() {
        val place = place()
        assertEquals(place.heroTop - 24f, place.cardTop - (place.heroTop + 212f), 1e-3f)
    }

    @Test
    fun aTallHeroMovesUpBeforeTheCardMovesDown() {
        val tall = place(hero = 340f)
        assertTrue(tall.heroTop < place().heroTop)
        assertEquals(785f * 0.55f, tall.cardTop, 1e-3f)

        val taller = place(hero = 380f)
        assertEquals(52f, taller.heroTop, 0f)
        assertEquals(52f + 380f + 18f, taller.cardTop, 1e-3f)
    }

    @Test
    fun theHeroNeverOverlapsTheFirstCard() {
        for (window in listOf(320f, 393f, 640f, 785f, 1100f)) {
            for (hero in listOf(150f, 212f, 420f)) {
                val place = place(window, hero)
                assertTrue(place.heroTop >= 52f)
                assertTrue(place.cardTop >= place.heroTop + hero + 18f - 1e-3f)
            }
        }
    }

    @Test
    fun theHeroMakesALittleRoomForALongSkyline() {
        fun place(skyline: Float?, hero: Float = 217f) =
            HeroGeometry.place(window = 672f, heroHeight = hero, skyTop = 30f, minTop = 52f, minGap = 18f, skyline = skyline)
        val usual = place(null)
        val high = place(84f)
        assertEquals(usual.cardTop, high.cardTop, 0f)
        assertEquals(84f, high.cardTop - high.heroTop - 217f, 1e-3f)
        assertTrue(usual.heroTop - high.heroTop in 0f..24f)
        // Not where there is room enough, and never into the status bar
        assertEquals(usual.heroTop, place(40f).heroTop, 0f)
        assertEquals(52f, place(84f, hero = 300f).heroTop, 0f)
    }

    @Test
    fun largeTextShrinksOnlyWhenTheHeroWouldNotFit() {
        fun scale(user: Float, room: Float) = HeroGeometry.fontScale(user, textPerScale = 208f, fixed = 4f, room = room)
        assertEquals(1f, scale(user = 1f, room = 555f), 0f)
        assertEquals(2f, scale(user = 2f, room = 555f), 0f)
        assertEquals(0.75f, scale(user = 2f, room = 160f), 1e-4f)
        assertEquals(0.6f, scale(user = 2f, room = 20f), 0f)
    }

    /** Free heights in dp above the first card: on a city's page, and on the sheet that shows it before it is added. */
    private fun rooms(window: Float, statusBar: Float, hero: Int): Pair<Int, Int> {
        fun room(height: Float, bar: Float) = HeroGeometry.place(height, hero.toFloat(), bar, bar + 22f, minGap = 20f).room(hero)
        return room(window, statusBar) to room(window - statusBar - 8f, PreviewButtons.TopRoom.value)
    }

    @Test
    fun aSheetHasOtherRoomSoItTakesTheSkylineOfThePage() {
        var differed = 0
        for (window in 640..960) for (cell in 1..4) {
            val (page, sheet) = rooms(window.toFloat(), statusBar = 40f, hero = 220)
            fun grid(room: Int) = SkylineGrid.fit(width = 330, room = room - 12, most = room, cell = cell)
            if (grid(page) != grid(sheet)) differed++
        }
        // Why the size must not be worked out from the sheet's own height
        assertTrue(differed > 0)
    }

    @Test
    fun theSkylineOfThePageFitsOnTheSheet() {
        // It may use all of the page's room, so a sheet must have as much, but for rounding
        for (window in 560..1000 step 5) for (statusBar in 24..60) for (hero in 180..320 step 10) {
            val (page, sheet) = rooms(window.toFloat(), statusBar.toFloat(), hero)
            assertTrue("$window $statusBar $hero: $page $sheet", sheet >= page - 1)
        }
    }
}
