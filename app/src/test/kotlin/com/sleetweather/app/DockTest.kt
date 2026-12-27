package com.sleetweather.app

import androidx.compose.ui.unit.dp
import com.sleetweather.core.model.DefaultLocations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockTest {
    @Test
    fun restsWhereTheIPhonesDoes() {
        // 28 pt from the foot with a gesture bar, and clear of a bar with buttons
        assertEquals(28.dp, Dock.bottom(24.dp))
        assertEquals(28.dp, Dock.bottom(0.dp))
        assertEquals(52.dp, Dock.bottom(48.dp))
    }

    @Test
    fun onePageIsARoundButton() {
        assertEquals(Dock.Height, Dock.pagesWidth(0))
        // What a new user has: only the arrow of their own place
        assertEquals(Dock.Height, Dock.pagesWidth(DefaultLocations.initialList(), 0))
        assertTrue(Dock.pagesWidth(1) > Dock.Height)
        // Without a location a city has nothing but its dot
        assertEquals(Dock.Height, Dock.pagesWidth(1, hasArrow = false))
        assertTrue(Dock.pagesWidth(3, hasArrow = false) < Dock.pagesWidth(2))
    }

    @Test
    fun anyNumberOfPagesFitsBetweenTheButtons() {
        val room = 360.dp - (Dock.Side + Dock.Height) * 2
        listOf(1, 5, 14, 15, 60).forEach { count ->
            listOf(0, count / 2, count - 1).forEach { current ->
                val shown = Dock.shownPages(count, current)
                assertTrue("$count/$current", current in shown && shown.first >= 0 && shown.last < count)
                assertTrue("$count/$current", Dock.pagesWidth(shown.count() - 1) <= room)
            }
        }
        assertEquals(0..4, Dock.shownPages(5, 3))
        assertEquals(48..59, Dock.shownPages(60, 59))
    }

    @Test
    fun creditsAreGoneBeforeTheyReachTheSearchBar() {
        assertEquals(1f, Credits.alpha(bottom = 900f, barTop = 1000f, fade = 40f), 0f)
        assertEquals(0.5f, Credits.alpha(bottom = 980f, barTop = 1000f, fade = 40f), 0f)
        assertEquals(0f, Credits.alpha(bottom = 1000f, barTop = 1000f, fade = 40f), 0f)
        assertEquals(0f, Credits.alpha(bottom = 1050f, barTop = 1000f, fade = 40f), 0f)
    }
}
