package com.sleetweather.app

import com.sleetweather.app.cards.inOrder
import com.sleetweather.app.cards.inRows
import com.sleetweather.core.model.AirQualityInfo
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.ForecastTab
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PageAssemblyTest {
    private val conditions = PageContent(
        location = tokyo,
        snapshot = DefaultLocations.fallbackSnapshot(tokyo),
        demoOverride = null,
        forecastTab = ForecastTab.CONDITIONS,
        note = null,
        windowHeightDp = 785f
    )
    private val plan = conditions.plan
    private val wind = conditions.copy(forecastTab = ForecastTab.WIND)

    private fun page(isInView: Boolean = false) = PageAssembly(startsInView = isInView, first = conditions) { isInView }

    private fun PageAssembly.finish() = apply { repeat(plan.size) { advance() } }

    @Test
    fun aPageOutOfSightGrowsByOnePartATurn() {
        val page = page()
        assertEquals(0, page.parts { false })
        page.advance()
        assertEquals(1, page.parts { false })
        page.finish()
        assertEquals(PageAssembly.COMPLETE, page.parts { false })
        assertFalse(page.hasWork)
    }

    @Test
    fun aPageInViewIsNeverShorterThanTheScreen() {
        assertEquals(plan.fillsScreen, page(isInView = true).parts { false })
        var isInView = false
        val early = PageAssembly(startsInView = false, first = conditions) { isInView }
        isInView = true
        assertEquals(plan.fillsScreen, early.parts { false })
        // Scrolled down, it may show any part
        assertEquals(PageAssembly.COMPLETE, early.parts { true })
    }

    @Test
    fun aPageInViewShowsNewsAtOnceAndOthersOnTheirTurn() {
        assertEquals(wind, page(isInView = true).content(wind))
        val beside = page().finish()
        beside.update(wind)
        assertEquals(conditions, beside.content(wind))
        assertTrue(beside.hasWork)
        beside.advance()
        assertEquals(wind, beside.content(wind))
        assertFalse(beside.hasWork)
    }

    @Test
    fun theNearestPageHasTheFirstTurn() {
        val near = page()
        val pages = mapOf(0 to page(), 2 to page(isInView = true).finish(), 3 to near, 5 to page())
        assertSame(near, PageAssemblies.nextPage(pages, current = 2, isScrolling = false))
        near.finish()
        assertSame(pages[0], PageAssemblies.nextPage(pages, current = 2, isScrolling = false))
    }

    @Test
    fun aSwipeWaitsOnlyForANeighbourThatCannotFillTheScreen() {
        val neighbour = page()
        val pages = mapOf(0 to page(), 2 to page(isInView = true), 3 to neighbour)
        repeat(plan.fillsScreen) {
            assertSame(neighbour, PageAssemblies.nextPage(pages, current = 2, isScrolling = true))
            neighbour.advance()
        }
        assertNull(PageAssemblies.nextPage(pages, current = 2, isScrolling = true))
    }

    @Test
    fun aPageFurtherAwayIsBuiltOnlyAsFarAsAFlingShowsIt() {
        val far = page()
        val pages = mapOf(0 to page(isInView = true).finish(), 1 to page().finish(), 2 to far)
        repeat(plan.fillsScreen) {
            assertSame(far, PageAssemblies.nextPage(pages, current = 0, isScrolling = false))
            far.advance()
        }
        assertNull(PageAssemblies.nextPage(pages, current = 0, isScrolling = false))
        // New data still reaches it, and next door it gets the rest
        far.update(wind)
        assertSame(far, PageAssemblies.nextPage(pages, current = 0, isScrolling = false))
        far.advance()
        assertNull(PageAssemblies.nextPage(pages, current = 0, isScrolling = false))
        assertSame(far, PageAssemblies.nextPage(pages, current = 1, isScrolling = false))
    }

    @Test
    fun theFirstPictureReachesTheEdgesOfTheWindow() {
        // Up to the right edge, wherever the strip starts
        for (width in listOf(320f, 392f, 411f, 600f, 1280f)) {
            assertTrue(FirstPicture.hours(width) * ForecastChartStyle.COLUMN >= width)
        }
        // Down to the lower edge, with rows at their lowest and the cards as high as they go
        for (height in listOf(480f, 640f, 785f, 914f, 1280f)) {
            val top = height * HeroGeometry.CardTop + 131f
            assertTrue(top + FirstPicture.days(height) * 50f >= height)
            assertTrue(height * HeroGeometry.CardTop + FirstPicture.days(height, isFirst = true) * 50f >= height)
        }
    }

    private fun plan(cards: List<SizedCard>, height: Float = 785f) = PagePlan(cards.inRows(), height)

    /** Which cards are there with every number of parts, and what is new with each part. */
    private fun order(plan: PagePlan, cards: List<SizedCard>) =
        (1..plan.size).map { built -> cards.filter { plan.has(it.card, built) && !plan.has(it.card, built - 1) }.map { it.card } }

    @Test
    fun theStandardPageIsBuiltAsItAlwaysWas() {
        // Without the study of what to wear, which only the Display Lab puts on a page
        val standard = CardLayout.Standard.filter { it.card != PageCard.WEAR }
        val plan = plan(standard)
        // The header, the hours and the days at once, what these leave out, and then one row after another
        assertEquals(3, plan.fillsScreen)
        assertEquals(
            listOf(
                emptyList(), listOf(PageCard.HOURS), listOf(PageCard.DAYS), emptyList(), emptyList(),
                listOf(PageCard.MAP), listOf(PageCard.WAVES), listOf(PageCard.AIR_QUALITY),
                listOf(PageCard.FEELS_LIKE, PageCard.WIND), listOf(PageCard.MOON, PageCard.SUN), listOf(PageCard.UV, PageCard.AVERAGES),
                listOf(PageCard.PRECIPITATION, PageCard.VISIBILITY), listOf(PageCard.HUMIDITY, PageCard.PRESSURE), emptyList()
            ),
            order(plan, standard)
        )
        assertFalse(plan.isWhole(PageCard.HOURS, 3))
        assertTrue(plan.isWhole(PageCard.HOURS, 4))
        assertFalse(plan.isWhole(PageCard.DAYS, 4))
        assertTrue(plan.isWhole(PageCard.DAYS, 5))
        assertFalse(plan.hasFooter(plan.size - 1))
    }

    @Test
    fun anyOrderFillsTheScreenFirstAndMissesNothing() {
        val random = Random(5)
        repeat(300) {
            val cards = PageCard.entries.shuffled(random).map { SizedCard(it, it.sizes.random(random)) }.inRows().inOrder()
            val plan = plan(cards)
            // Never more than two rows of squares or their like in the first picture of a phone
            assertTrue(plan.fillsScreen in 2..5)
            val shown = cards.filter { plan.has(it.card, plan.fillsScreen) }
            assertEquals(cards.take(shown.size), shown)
            // Everything is there in the end, and nothing twice
            assertEquals(cards.map { it.card }, order(plan, cards).flatten())
            assertTrue(plan.isWhole(PageCard.DAYS, plan.size) && plan.isWhole(PageCard.HOURS, plan.size))
            // Two cards with charts never in one part, and beside a tall card two small ones
            assertTrue(order(plan, cards).all { it.size <= if (PageCard.WEAR in it) 3 else 2 })
        }
    }

    @Test
    fun aCardThatComesLaterDoesNotTakeAFinishedPageApart() {
        val page = page().finish()
        val snapshot = conditions.snapshot.copy(airQuality = AirQualityInfo(europeanAqi = 30, usAqi = 40, category = "", pm25 = 5f, pm10 = 9f, no2 = 4f, o3 = 60f))
        page.update(conditions.copy(snapshot = snapshot))
        page.advance()
        assertTrue(page.isComplete)
        assertFalse(page.hasWork)
    }
}
