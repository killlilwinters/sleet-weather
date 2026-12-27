package com.sparkweather.core.shaders

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PanelGiveTest {
    private val most = 36f

    @Test
    fun aPanelGivesWayButNeverRunsAfterTheFinger() {
        assertEquals(Offset.Zero, PanelGive.damped(Offset.Zero, most))
        var last = 0f
        for (px in listOf(10f, 40f, 120f, 400f, 3000f)) {
            val pull = PanelGive.damped(Offset(0f, px), most)
            assertEquals(0f, pull.x, 0f)
            assertTrue(pull.y > last && pull.y <= most)
            last = pull.y
        }
    }

    @Test
    fun aLargePanelGrowsByAsManyPixelsAsASmallOne() {
        fun grown(length: Float) = (PanelGive.stretch(most, 0f, length, 6f) - 1f) * length
        assertEquals(grown(200f), grown(2000f), 0.01f)
        assertTrue(grown(2000f) < most)
        assertEquals(1f, PanelGive.stretch(0f, 0f, 2000f, 0f), 0f)
        assertEquals(1f, PanelGive.stretch(most, 0f, 0f, 6f), 0f)
    }

    @Test
    fun whatAListScrollsByDoesNotPull() {
        val scrolled = ScrolledUnderFinger()
        scrolled.onPostScroll(Offset(0f, -50f), Offset.Zero, NestedScrollSource.UserInput)
        // At its end the list takes nothing more, and a fling has no finger
        scrolled.onPostScroll(Offset.Zero, Offset(0f, -30f), NestedScrollSource.UserInput)
        scrolled.onPostScroll(Offset(0f, -200f), Offset.Zero, NestedScrollSource.SideEffect)
        assertEquals(Offset(0f, -50f), scrolled.by)
    }
}
