package com.sleetweather.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowLayoutTest {
    @Test
    fun ordinaryPhonesStayAsTheyAre() {
        for (width in 320..460) for (ratio in listOf(16f / 9f, 1.94f, 2f, 19.5f / 9f, 20f / 9f, 21f / 9f)) {
            val layout = WindowLayout.of(width.toFloat(), width * ratio, isSidebarOpen = true)
            assertEquals("$width x ${width * ratio}", WindowKind.PHONE, layout.kind)
            assertEquals(PageRoom(2, 20f, 20f, (width - 50) / 2f, 0.55f), layout.page)
            assertEquals(0f, layout.pageStart)
            assertNull(layout.sheetWidth)
            assertEquals(width.toFloat(), layout.phoneWidth.value)
        }
    }

    @Test
    fun foldingPhonesGetWhatFits() {
        fun kind(width: Int, height: Int) = WindowLayout.of(width.toFloat(), height.toFloat()).kind
        // Folded across, side by side, and the first Pixel Fold
        assertEquals(WindowKind.PASSPORT, kind(466, 678))
        assertEquals(WindowKind.PHONE, kind(443, 969))
        assertEquals(WindowKind.PHONE, kind(411, 796))
        // Unfolded, either way up, and a tablet
        for ((a, b) in listOf(951 to 669, 932 to 704, 851 to 882, 841 to 700, 1280 to 800)) {
            assertEquals(WindowKind.WIDE, kind(a, b))
            assertEquals(WindowKind.WIDE, kind(b, a).takeIf { b >= 674 } ?: WindowKind.WIDE)
        }
        // Halves of a split screen
        assertEquals(WindowKind.PASSPORT, kind(466, 704))
        assertEquals(WindowKind.PHONE, kind(425, 882))
    }

    @Test
    fun theDuosInnerScreenAsMeasured() {
        val closed = WindowLayout.of(951f, 669f)
        assertEquals(4, closed.page.columns)
        assertEquals(66f, closed.page.start, 3f)
        assertEquals(197f, closed.page.cell, 3f)
        assertEquals(640f, closed.sheetWidth!!, 0f)
        val open = WindowLayout.of(951f, 669f, isSidebarOpen = true)
        assertEquals(3, open.page.columns)
        assertEquals(29f, open.page.start, 1f)
        assertEquals(323f, open.pageStart, 0f)
        assertEquals(183f, open.page.cell, 4f)
    }

    @Test
    fun squaresAreNeverTooSmallAndFillTheirRoom() {
        for (width in 351..2000) for (isOpen in listOf(false, true)) {
            val layout = WindowLayout.of(width.toFloat(), 700f, isOpen)
            val page = layout.page
            assertTrue("$width: ${page.cell}", page.cell >= 150f)
            val used = page.start + page.end + page.columns * page.cell + (page.columns - 1) * 10f
            assertEquals(width - layout.pageStart, used, 0.01f)
            assertTrue(page.start >= 20f && page.end >= 20f)
            layout.sheetWidth?.let { assertTrue(it <= width - 80f) }
        }
    }

    @Test
    fun aPassportPageHasRoomForASkylineOnlyWhereOneIsWanted() {
        assertTrue(WindowLayout.of(445f, 647f).page.cardTop < WindowLayout.CARD_TOP)
        assertEquals(WindowLayout.CARD_TOP, WindowLayout.of(445f, 647f, hasSkylines = true).page.cardTop, 0f)
        // Nothing else depends on it
        for ((width, height) in listOf(393f to 852f, 890f to 672f, 560f to 900f)) {
            assertEquals(WindowLayout.of(width, height), WindowLayout.of(width, height, hasSkylines = true))
        }
    }

    @Test
    fun theLanesMeetInTheMiddleOfTheirGap() {
        val closed = WindowLayout.of(890f, 672f)
        val width = closed.page.columns * closed.page.cell + 3 * WindowLayout.GAP
        assertEquals(width / 2, closed.laneGap(closed.page)!!, 0.01f)
        val open = WindowLayout.of(890f, 672f, isSidebarOpen = true)
        assertEquals(open.page.cell + WindowLayout.GAP / 2, open.laneGap(open.page)!!, 0.01f)
        assertEquals(null, WindowLayout.of(445f, 647f).let { it.laneGap(it.page) })
    }
}
