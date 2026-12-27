package com.sleetweather.app.widget

import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.core.designsystem.SPINNER_SPOKES
import com.sleetweather.core.designsystem.SpinnerGrid
import com.sleetweather.core.designsystem.spinnerLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetSignTest {
    private val text = "Processing…"

    private fun sign(w: Int, h: Int, material: WidgetMaterial = WidgetMaterial.SKY, cell: Float = 5f, density: Float = 2.75f) =
        WidgetPainter(WidgetGlyphs(PreviewOutlines), UnitFormat(TestAppStrings.english()), WidgetSurroundings(density, cell))
            .sign(WidgetLook(material), w, h, text)

    @Test
    fun theSpinnerIsAsWideAsTall() {
        val size = SpinnerGrid.size
        SpinnerGrid.forEachIndexed { y, row ->
            assertEquals(size, row.length)
            row.forEachIndexed { x, spoke ->
                // A quarter turn, and a look from behind, give the same shape
                assertEquals(spoke == '.', SpinnerGrid[x][size - 1 - y] == '.')
                assertEquals(spoke == '.', row[size - 1 - x] == '.')
                // A quarter turn clockwise is two spokes on
                if (spoke != '.') assertEquals((spoke - '1' + 2) % SPINNER_SPOKES, SpinnerGrid[x][size - 1 - y] - '1')
            }
        }
        assertEquals("12345678".toSet() + '.', SpinnerGrid.flatMap { it.toList() }.toSet())
    }

    @Test
    fun theBrightestSpokeGoesRoundClockwiseWithTheOthersFadingBehind() {
        for (step in 0 until SPINNER_SPOKES) {
            assertEquals('1' + step, ('1'..'8').maxBy { spinnerLight(it, step) })
            val behind = (0 until SPINNER_SPOKES).map { spinnerLight('1' + (step - it).mod(SPINNER_SPOKES), step) }
            assertEquals(behind.sortedDescending(), behind)
        }
        assertEquals(0f, spinnerLight('.', 3))
    }

    @Test
    fun itLiesInTheLowerRightCornerOfEverySize() {
        for (cell in listOf(2f, 5f, 8f)) for (density in listOf(2f, 2.75f, 3.5f)) for (dp in listOf(350 to 176, 166 to 176, 350 to 88, 120 to 74, 78 to 88, 60 to 60, 40 to 40, 350 to 376)) {
            val w = (dp.first * density).toInt()
            val h = (dp.second * density).toInt()
            val sign = sign(w, h, cell = cell, density = density)
            val name = "$dp at $density, $cell px"
            assertTrue(name, sign.left >= 0 && sign.top >= 0 && sign.left + sign.width <= w && sign.top + sign.height <= h)
            assertTrue(name, sign.left + sign.width / 2 >= w / 2 - cell && sign.top + sign.height / 2 >= h / 2)
            assertEquals(name, SPINNER_SPOKES, sign.turns.size)
            assertTrue(name, sign.turns.all { it.size == sign.width * sign.height })
            assertEquals("each step differs, $name", SPINNER_SPOKES, sign.turns.map { it.toList() }.distinct().size)
        }
    }

    @Test
    fun wordsOnlyWhereTheyFit() {
        assertTrue(sign(962, 484).let { it.width > 3 * it.height })
        assertTrue(sign(214, 242).let { it.width == it.height })
        assertEquals(text, sign(214, 242).text)
    }

    @Test
    fun onlyATintedOneHasItsPlateApart() {
        assertNotNull(sign(962, 484, WidgetMaterial.TINTED).ground)
        assertNull(sign(962, 484, WidgetMaterial.GLASS).ground)
    }
}
