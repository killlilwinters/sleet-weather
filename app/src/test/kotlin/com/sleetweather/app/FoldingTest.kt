package com.sleetweather.app

import android.content.pm.ActivityInfo
import com.sleetweather.app.cards.GridSizes
import com.sleetweather.app.cards.PageView
import com.sleetweather.app.cards.inRows
import com.sleetweather.app.cards.places
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.PageCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What stays and what changes when a phone is folded, unfolded or turned while the app runs. */
class FoldingTest {
    private fun own(card: PageCard): Float? = when (card) {
        PageCard.HOURS -> 214f
        PageCard.DAYS -> 560f
        PageCard.MAP -> 230f
        PageCard.WAVES, PageCard.AIR_QUALITY -> 148f
        else -> null
    }

    private fun view(cell: Float, columns: Int, cardsTop: Float, density: Float = 1f): PageView {
        val sizes = GridSizes(cell * density, 10f * density, columns, density) { own(it)?.times(density) }
        return PageView(cardsTop * density, 110f * density, density, CardLayout.Standard.inRows().places(sizes))
    }

    private val folded = view(cell = 167f, columns = 2, cardsTop = 319f, density = 2.6f)
    private val unfolded = view(cell = 193f, columns = 4, cardsTop = 387f, density = 2.4f)
    private val besideCities = view(cell = 178f, columns = 3, cardsTop = 387f, density = 2.4f)

    @Test
    fun aPageAtItsTopStaysThereAndAHalfCollapsedHeaderStaysHalfCollapsed() {
        assertEquals(0f, unfolded.scrollFor(folded.anchorAt(0f)), 0.001f)
        assertEquals((387 - 110) * 2.4f / 2, unfolded.scrollFor(folded.anchorAt((319 - 110) * 2.6f / 2)), 0.5f)
    }

    @Test
    fun theSameCardIsInViewAfterwards() {
        for (from in listOf(folded, unfolded, besideCities)) for (to in listOf(folded, unfolded, besideCities)) {
            // Until the last card's upper edge is at the header, further than any window lets a page go
            val last = PageCard.entries.maxOf { from.edgesOf(it, 0f).first }.toInt()
            for (scroll in 0..last step 37) {
                val anchor = from.anchorAt(scroll.toFloat())
                val now = to.scrollFor(anchor)
                assertEquals("At $scroll", anchor.card == null, to.anchorAt(now).card == null)
                // Not mostly under the header, and no further below it than half of the longest card, the days
                anchor.card?.let { card ->
                    val (top, bottom) = to.edgesOf(card, now)
                    assertTrue("$card at $scroll: $top to $bottom", top >= -(bottom - top) / 2 - 1f && top < 300f * 2.6f)
                }
                assertEquals("There and back from $scroll", from.scrollFor(anchor), from.scrollFor(from.anchorAt(from.scrollFor(anchor))), 1f)
            }
        }
    }

    @Test
    fun onlyPhonesAreHeldUpright() {
        val upright = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val any = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        for ((width, height) in listOf(360f to 780f, 393f to 852f, 430f to 932f, 480f to 1040f, 466f to 678f, 443f to 969f, 411f to 796f)) {
            assertEquals("$width x $height", upright, orientationFor(width, height))
            assertEquals("$height x $width", upright, orientationFor(height, width))
        }
        for ((width, height) in listOf(932f to 704f, 851f to 882f, 841f to 700f, 800f to 1280f)) {
            assertEquals("$width x $height", any, orientationFor(width, height))
            assertEquals("$height x $width", any, orientationFor(height, width))
        }
    }

    @Test
    fun theListGoesBesideThePageAndASearchIsNeverLost() {
        for (isBusy in listOf(false, true)) {
            assertEquals(ListPlace.HIDDEN, listPlaceAfter(isWide = true, isList = false, isBusy))
            assertEquals(ListPlace.HIDDEN, listPlaceAfter(isWide = false, isList = false, isBusy))
            assertEquals(ListPlace.SIDEBAR, listPlaceAfter(isWide = true, isList = true, isBusy))
        }
        assertEquals(ListPlace.SCREEN, listPlaceAfter(isWide = false, isList = true, isBusy = true))
        // The city beside it was what one looked at
        assertEquals(ListPlace.HIDDEN, listPlaceAfter(isWide = false, isList = true, isBusy = false))
    }

    @Test
    fun aLowWindowHasItsCardsHigherUpAndAPhoneNothingElse() {
        val phone = WindowLayout.of(393f, 852f)
        val passport = WindowLayout.of(466f, 678f)
        assertTrue(phone.skyRoom().isWhole)
        assertTrue(passport.page.cardTop < phone.page.cardTop)
        // The sun and the moon keep their distance from the header, whose middle is that of the cards
        assertEquals((passport.page.start + passport.page.cardWidth / 2) / passport.width, passport.skyRoom().x(0.5f), 0.01f)
        val wide = WindowLayout.of(932f, 704f, isSidebarOpen = true)
        assertEquals((wide.sidebar + wide.width) / 2 / wide.width, wide.skyRoom(wide.sidebar / wide.width).x(0.5f), 0.001f)
    }
}
