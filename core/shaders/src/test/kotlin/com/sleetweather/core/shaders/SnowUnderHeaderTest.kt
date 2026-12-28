package com.sleetweather.core.shaders

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Snow that has settled on a card goes under the page's pinned header together with it. */
class SnowUnderHeaderTest {
    private var scroll by mutableIntStateOf(0)
    private val line = CardPinLine { scroll }.apply { linePx = LINE }
    private val pin = CardPinState(line)
    private val card = CardWeatherBounds(Rect.Zero, RADIUS, collidesWithWeather = true)
    private val simulation = PrecipitationSimulation(WeatherCardBoundsRegistry().apply { register("first", card) })
    private val batch = PixelQuadBatch()
    private var frame = 0L

    /** One frame of a page scrolled to [scrolled] that begins [pageTop] below the window's top edge. */
    private fun frame(scrolled: Int, pageTop: Float, isSnow: Boolean = true) {
        scroll = scrolled
        pin.place(CARD_TOP, HEIGHT)
        card.moveTo(Offset(SIDE, pageTop + CARD_TOP - scrolled), Size(WIDTH, HEIGHT), pin)
        frame++
        simulation.step(
            frameNanos = frame * 16_666_667L, precip = 0.8f, isSnow = isSnow, windSpeed = 0f,
            rightPageFrom = 2f, snowsOnLeft = isSnow, snowsOnRight = false,
            viewportW = 1080f, viewportH = 2160f, pixelSizePx = CELL, density = 2.75f, rootX = 0f, rootY = pageTop
        )
        batch.begin(null)
        simulation.draw(batch)
    }

    /** Top edges of the settled snow's cells, by their colors: what falls has others. */
    private fun snowTops(): List<Float> = (0 until batch.quadCount)
        .filter { (batch.colors[it * 4] and 0xFFFFFF) in SETTLED }
        .map { batch.verts[it * 8 + 1] }

    private fun snowsFor(pageTop: Float) = repeat(600) { frame(0, pageTop) }

    @Test
    fun noSnowIsEverAboveTheHeadersLineAndNoneIsLeftOfACutCard() {
        // A page that fills the window, and one on a sheet
        for (pageTop in listOf(0f, 110f)) {
            snowsFor(pageTop)
            for (scrolled in 0..(CARD_TOP + HEIGHT).toInt() step 3) {
                frame(scrolled, pageTop)
                val tops = snowTops()
                val top = CARD_TOP - scrolled
                val text = "page at $pageTop, card at $top: $tops"
                assertTrue(text, tops.all { it >= LINE })
                if (top <= LINE - CELL) assertTrue(text, tops.isEmpty())
                if (top >= LINE) assertTrue(text, tops.isNotEmpty())
            }
        }
    }

    @Test
    fun aCardOnASheetIsCutWhereItIsOnAnyPage() {
        frame(500, pageTop = 0f)
        val onPage = card.rectInRoot
        frame(500, pageTop = 110f)
        assertEquals(onPage.translate(0f, 110f), card.rectInRoot)
        assertEquals(LINE, onPage.top, 0f)
    }

    @Test
    fun theCapStaysWholeUntilTheHeaderTouchesItAndIsThereWhenTheCardComesBack() {
        snowsFor(0f)
        val before = snowTops()
        val highest = before.min()
        // As far as the cap reaches above the card, it is only moved
        val free = (highest - LINE).toInt()
        frame(free, 0f)
        assertEquals(highest - free, snowTops().min(), CELL)
        repeat(60) { frame((CARD_TOP + HEIGHT).toInt(), 0f) }
        assertTrue(snowTops().isEmpty())
        frame(0, 0f)
        assertEquals(highest, snowTops().min(), CELL)
    }

    @Test
    fun theCapGoesUnderEvenly() {
        snowsFor(0f)
        var last = snowArea()
        val whole = last
        for (scrolled in (CARD_TOP - LINE).toInt() - 40..(CARD_TOP - LINE + CELL).toInt()) {
            frame(scrolled, 0f)
            val now = snowArea()
            // No step larger than a row of cells or so at a time
            assertTrue("at $scrolled: $last to $now of $whole", last - now < WIDTH * CELL)
            last = now
        }
        assertEquals(0f, last, 0f)
    }

    private fun snowArea(): Float {
        var area = 0f
        for (q in 0 until batch.quadCount) {
            if ((batch.colors[q * 4] and 0xFFFFFF) !in SETTLED) continue
            area += (batch.verts[q * 8 + 6] - batch.verts[q * 8]) * (batch.verts[q * 8 + 7] - batch.verts[q * 8 + 1])
        }
        return area
    }

    private companion object {
        const val LINE = 240f
        const val CARD_TOP = 700f
        const val HEIGHT = 500f
        const val WIDTH = 960f
        const val SIDE = 60f
        const val RADIUS = 82f
        const val CELL = 4f
        val SETTLED = setOf(0xF7FBFF, 0xD4E4F2, 0x9BB2C7)
    }
}
