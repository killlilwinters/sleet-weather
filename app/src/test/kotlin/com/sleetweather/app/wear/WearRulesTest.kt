package com.sleetweather.app.wear

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearRulesTest {
    private fun plan(felt: (Int) -> Float?, mm: (Int) -> Float = { 0f }, wind: Float = 3f) = WearPlan(
        List(WearPlan.HOURS) { WearHour((8 + it) * 3600L, felt(it), mm(it), false, wind, 0f, false) }, ZoneOffset.UTC
    )

    @Test
    fun noUmbrellaInAStorm() {
        val later = plan({ 16f }, { if (it >= 4) 1f else 0f }, wind = 12f)
        assertFalse(Extra.UMBRELLA in later.extras)
        assertTrue(Extra.RAIN_JACKET in later.extras)
        assertEquals("Rain from 12PM. Take a rain jacket.", later.note)
        // Also over a T-shirt, or there would be nothing against the rain
        assertEquals("Rain jacket", plan({ 23f }, { 1f }, wind = 12f).headline)
        // A warm coat is enough, and nothing is promised that is not shown
        assertEquals("Rain from 12PM.", plan({ 4f }, { if (it >= 4) 1f else 0f }, wind = 12f).note)
        assertEquals("Rain from 12PM. Take an umbrella.", plan({ 16f }, { if (it >= 4) 1f else 0f }).note)
    }

    @Test
    fun aChangeHasToLastAndBeClear() {
        assertEquals(null, plan({ if (it == 5) 25f else 18f }).change)
        assertEquals(null, plan({ if (it in 4..7) 20.4f else 18f }).change)
        assertEquals(4 to Top.TSHIRT, plan({ if (it in 4..7) 22f else 18f }).change)
        assertEquals("Good for the next 12 hours.", plan({ 18f }).note)
    }

    @Test
    fun nothingIsAdvisedWithoutAFeltTemperature() {
        val unknown = plan({ if (it == 0) null else 10f })
        assertEquals("--", unknown.headline)
        assertTrue(unknown.extras.isEmpty() && unknown.outfit(3).isEmpty())
    }
}
