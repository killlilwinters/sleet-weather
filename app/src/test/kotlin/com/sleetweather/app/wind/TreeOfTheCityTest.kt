package com.sleetweather.app.wind

import com.sleetweather.app.widget.InventedWeather
import com.sleetweather.core.model.PastHour
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.windtree.SnowFall
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TreeOfTheCityTest {
    private val chicago = SavedLocation("chicago", "Chicago", "Illinois", "United States", 41.88, -87.63, "America/Chicago")

    private fun winter(codes: List<Int> = listOf(0), mm: List<Float> = listOf(0f), windMs: Float = 3f): WeatherSnapshot {
        val base = InventedWeather.snapshot(chicago, LocalDateTime.of(2027, 1, 14, 12, 30), -5, codes, mm)
        return base.copy(current = base.current.copy(windSpeedMs = windMs, windGustMs = windMs * 1.5f, windDirDeg = 270f))
    }

    private fun WeatherSnapshot.after(snowMm: Float, hours: Int, gustMs: Float = 5f) =
        copy(pastHours = List(24) { PastHour(hourly.first().epochSec - (24 - it) * 3600L, if (it >= 24 - hours) snowMm else 0f, it >= 24 - hours, -5f, gustMs / 1.5f, gustMs) })

    @Test
    fun theTreeHasTheReadingOfTheCard() {
        val tree = winter().treeWeather()
        assertEquals(3f, tree.speedMs!!, 0f)
        assertEquals(4.5f, tree.gustMs!!, 0f)
        assertEquals(270f, tree.fromDeg!!, 0f)
        assertEquals(14, tree.dayOfYear)
        assertEquals(41.88f, tree.latitude, 0.001f)
    }

    @Test
    fun aWindThatIsNotKnownIsNotMadeUp() {
        val base = winter()
        val tree = base.copy(current = base.current.copy(windSpeedMs = null, windGustMs = null, windDirDeg = null)).treeWeather()
        assertNull(tree.speedMs)
        assertNull(tree.gustMs)
        assertNull(tree.fromDeg)
    }

    @Test
    fun snowLiesOnlyWhereTheHoursBeforeHadSome() {
        // Also in a winter's frost, and in a forecast stored without those hours
        assertEquals(SnowFall.NONE, winter().treeSnow())
        assertEquals(SnowFall.NONE, winter().after(0f, 0).treeSnow())
        val lies = winter().after(1f, 8).treeSnow()
        assertTrue("$lies", lies.onTree > 0.3f && lies.onGround > 0.03f)
        assertEquals(0f, lies.mmPerHour, 0f)
        // A storm has blown it off the tree, but not off the meadow
        val stormy = winter().after(1f, 8, gustMs = 28f).treeSnow()
        assertTrue("$stormy", stormy.onTree < 0.3f * lies.onTree)
        // Without a temperature nobody knows whether it is still there
        val unknown = winter().after(1f, 8).let { it.copy(current = it.current.copy(tempC = null, tempExactC = null)) }
        assertEquals(SnowFall.NONE, unknown.treeSnow())
    }

    @Test
    fun whatFallsIsWhatTheCityHas() {
        val snowing = winter(listOf(73), listOf(1.4f))
        assertTrue(snowing.current.condition.isSnow)
        assertEquals(snowing.current.precipMmHr, snowing.treeSnow().mmPerHour, 0.06f)
        val raining = winter(listOf(63), listOf(3f))
        assertEquals(0f, raining.treeSnow().mmPerHour, 0f)
    }

    @Test
    fun aBuildWithoutTheLabNeverReadsWhatOneWithItHasStored() {
        assertNull(LabTree.first(hasLab = false) { fail("Not even looked for"); null })
        val own = LabTree(12f, 20f, 90f, 300, 0.5f, 2f)
        assertEquals(own, LabTree.first(hasLab = true) { own.copy(sent = 3).text() })
        for (none in listOf(null, "", "something older", "1;2;3", "NaN;1;1;1;1;1")) assertNull(LabTree.first(hasLab = true) { none })
    }

    @Test
    fun theLabsWindIsThatOfTheWholeCard() {
        val lab = LabTree(12f, 20f, 90f)
        val shown = lab.on(winter())
        assertEquals(12f, shown.current.windSpeedMs!!, 0f)
        assertEquals(12f, shown.hourly.maxOf { it.windExactMs!! }, 0.01f)
        assertEquals(20f, shown.hourly.maxOf { it.gustExactMs!! }, 0.01f)
        assertEquals(12f, lab.weather(winter()).speedMs!!, 0f)
        // And nothing else of it changes
        assertEquals(winter().current.tempC, shown.current.tempC)
    }

    @Test
    fun arrowsPointTheWayTheWindBlows() {
        // From the north it blows down, from the west to the right: the tip is the only dot of its row or column
        fun tip(eighth: Int) = WindArrow.cells(eighth)
        assertEquals(listOf(3 to 6), tip(0).filter { it.second == 6 })
        assertEquals(listOf(6 to 3), tip(6).filter { it.first == 6 })
        assertEquals(listOf(3 to 0), tip(4).filter { it.second == 0 })
        assertEquals(listOf(0 to 3), tip(2).filter { it.first == 0 })
        for (i in 0 until 8) assertTrue(tip(i).isNotEmpty())
    }

    @Test
    fun theTreeHasRoomOnEveryPhone() {
        for (card in listOf(320f, 352.7f, 390f)) {
            val cell = (card - 10f) / 2
            val place = WindTreeStyle.place(card, cell, 110f, 91f)
            assertTrue("above the hours on $card", place.footY < card - WindTreeStyle.HOURS)
            assertTrue("below the edge on $card", place.footY - 19f * place.scale > 0f)
            // The figures end above the line of the hours
            assertTrue("figures on $card", cell + WindTreeStyle.FIGURES + WindTreeStyle.FIGURE_EACH + WindTreeStyle.VALUE < card - WindTreeStyle.HOURS)
            assertFalse(place.words.any { it < 0f || it > card })
        }
    }
}
