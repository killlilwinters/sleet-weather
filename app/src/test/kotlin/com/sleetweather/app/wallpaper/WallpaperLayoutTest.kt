package com.sleetweather.app.wallpaper

import com.sleetweather.core.model.AppPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperLayoutTest {
    private val phone = WallpaperLayout(1080, 2400, 2.625f, 5, moves = true)
    private val screens = listOf(1080 to 2400, 1440 to 3200, 2208 to 1840, 2400 to 1080, 720 to 1600)

    @Test
    fun `the picture covers the screen on every page`() {
        for ((width, height) in screens) for (cell in 2..8) for (moves in listOf(true, false)) {
            val layout = WallpaperLayout(width, height, 2.625f, cell, moves)
            for (page in listOf(-0.2f, 0f, 0.33f, 0.5f, 1f, 1.4f)) {
                val left = layout.left(page)
                assertTrue("$layout at $page", left <= 0 && left + layout.columns * cell >= width)
            }
            assertTrue(layout.rows * cell >= height)
        }
    }

    @Test
    fun `the pages move it only a little, and with reduce motion not at all`() {
        assertEquals(0, phone.left(0f))
        assertTrue(-phone.left(1f) <= (WallpaperLayout.PARALLAX_DP + 2) * phone.density)
        assertEquals(0, phone.copy(moves = false).left(1f))
    }

    @Test
    fun `the preview has the same cells, each of whole pixels`() {
        for ((width, height) in screens) for (cell in 2..8) {
            val layout = WallpaperLayout(width, height, 2.625f, cell, moves = true)
            val small = layout.within(0.42f)
            assertEquals("$layout", layout.columns to layout.rows, small.columns to small.rows)
            assertTrue(small.cell in 1..cell && small.width <= width && small.height <= height)
            assertEquals("a dp is as many cells", layout.density / layout.cell, small.density / small.cell, 0.0001f)
        }
    }

    @Test
    fun `follows the pixel size of the app`() {
        assertEquals(8, WallpaperPlayer.layoutOf(1080, 2400, 2.625f, AppPreferences(pixelSizePx = 8f)).cell)
        assertEquals(0, WallpaperPlayer.layoutOf(1080, 2400, 2.625f, AppPreferences(reduceMotion = true)).spare)
    }
}
