package com.sleetweather.app.wear

import com.sleetweather.app.TestAppStrings
import com.sleetweather.core.model.WeatherSnapshot
import java.time.ZoneOffset
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A felt temperature in the middle of what [top] is for. */
internal fun feltFor(top: Top): Float = when (top) {
    Top.TANK_TOP -> 36f
    Top.PARKA -> -14f
    else -> (top.fromC + Top.entries[top.ordinal - 1].fromC) / 2
}

/** From a tank top to a parka in small steps. */
class WearLadderTest {
    private val words = WearWords(TestAppStrings.english(), is24Hour = false, ::celsius)

    private fun plan(felt: Float, mm: Float = 0f, wind: Float = 3f, uv: Float = 0f, isSnow: Boolean = false, before: WearSaid? = null) =
        WearPlan(List(WearPlan.HOURS) { WearHour(it * 3600L, felt, mm, isSnow, wind, uv, uv > 0f) }, ZoneOffset.UTC, words, before = before)

    private fun WearPlan.worn(): Set<String> = (listOf(headline) + listOfNotNull(under?.label?.let(words::say)) + extras.map { words.say(it.label) }).toSet()

    /** All that is looked at here: from -30 to 42 in tenths of a degree. */
    private val degrees = (-300..420).map { it / 10f }

    @Test
    fun oneDegreeChangesOneThing() {
        val skies = listOf<(Float) -> WearPlan>(
            { plan(it) }, { plan(it, uv = 8f) }, { plan(it, mm = 1f) }, { plan(it, mm = 4f) }, { plan(it, mm = 9f) }, { plan(it, mm = 1f, wind = 12f) }, { plan(it, mm = 1f, isSnow = true) }
        )
        for ((n, sky) in skies.withIndex()) for (felt in degrees) {
            val (here, there) = sky(felt).worn() to sky(felt + 0.95f).worn()
            // One piece goes, one comes, or one takes the place of another
            assertTrue("Sky $n at $felt: $here, then $there", (here - there).size <= 1 && (there - here).size <= 1)
        }
    }

    @Test
    fun noTwoLimitsAreAtTheSameDegree() {
        val limits = Top.entries.dropLast(1).map { it.fromC } + listOf(WearPlan.SANDALS_C, WearPlan.SHORTS_C, WearPlan.HAT_C, WearPlan.GLOVES_C, WearPlan.BOOTS_C, WearPlan.SCARF_C, WearPlan.WARM_PANTS_C)
        val sorted = limits.sorted()
        for ((one, next) in sorted.zipWithNext()) assertTrue("$one and $next", next - one >= 1f)
        assertEquals(Top.entries.map { it.fromC }.sortedDescending(), Top.entries.map { it.fromC })
    }

    /** In clo, by the tables of ISO 9920; a hat, gloves, a scarf and padded pants by judgment. */
    private fun warmth(plan: WearPlan): Float {
        val top = when (plan.top!!) {
            Top.TANK_TOP -> 0.04f
            Top.TSHIRT -> 0.09f
            Top.LONG_SLEEVES -> 0.20f
            Top.HOODIE -> 0.34f
            Top.SWEATER -> 0.44f
            Top.LIGHT_JACKET -> 0.44f + 0.25f
            Top.JACKET -> 0.44f + 0.45f
            Top.COAT -> 0.44f + 0.60f
            Top.PARKA -> 0.44f + 0.70f
        }
        return top + plan.extras.sumOf { extra ->
            when (extra) {
                Extra.SHORTS -> 0.08
                Extra.PANTS -> 0.25
                Extra.WARM_PANTS -> 0.45
                Extra.HAT, Extra.GLOVES, Extra.SCARF -> 0.05
                else -> 0.0
            }
        }.toFloat()
    }

    @Test
    fun colderIsAlwaysWarmerDressedAndNeverByMuch() {
        for ((one, next) in degrees.zipWithNext()) {
            val less = warmth(plan(one)) - warmth(plan(next))
            assertTrue("At $next: $less clo", less in -0.001f..0.26f)
        }
        assertTrue(warmth(plan(-25f)) > 1.6f && warmth(plan(35f)) < 0.2f)
    }

    private fun forecast(felt: Float, hour: Int = 0, place: String = "here"): WeatherSnapshot = WearDays.mild.snapshot.let { base ->
        base.copy(
            location = base.location.copy(id = place),
            current = base.current.copy(feelsLikeC = null),
            hourly = List(WearPlan.HOURS) { base.hourly[0].copy(epochSec = (hour + it) * 3600L, feelsLikeC = felt) }
        )
    }

    /** The hours of [forecast], whose first one is on the page as a whole degree. */
    private fun WearMemory.at(felt: Int, hour: Int = 0, place: String = "here"): WearPlan =
        forecast(felt.toFloat(), hour, place).let { plan(it.copy(current = it.current.copy(feelsLikeC = felt)), words) }

    @Test
    fun aRenewedForecastDoesNotTurnTheCardToAndFro() {
        for (limit in -12..35) {
            val memory = WearMemory()
            // It goes to and fro between two degrees, and the clothes change once at most
            val said = List(8) { memory.at(limit - it % 2, hour = it / 4).worn() }
            assertTrue("$limit: $said", said.zipWithNext().count { (one, next) -> one != next } <= 1)
        }
    }

    @Test
    fun whatIsWornGivesWayToARealDifference() {
        val memory = WearMemory()
        assertEquals("Light jacket", memory.at(8).headline)
        assertEquals("Light jacket", memory.at(7).headline)
        assertEquals("Jacket", memory.at(6).headline)
        assertEquals("Jacket", memory.at(8).headline)
        // Asked again it says the same
        assertEquals("Jacket", memory.at(8).headline)
        // The same in great heat
        assertEquals(listOf("Tank top", "Tank top", "T-shirt", "T-shirt", "Tank top"), listOf(33, 32, 31, 33, 34).map { memory.at(it, place = "hot").headline })
        // Another place has its own, and after some hours somebody looks anew
        assertEquals("Light jacket", memory.at(8, place = "there").headline)
        assertEquals("Light jacket", memory.at(8, hour = 4).headline)
    }

    /** With a hat that only stays because it is on, no hour is below its limit. */
    @Test
    fun everythingThatIsKeptHasItsHours() {
        for (limit in listOf(WearPlan.HAT_C, WearPlan.GLOVES_C, WearPlan.SCARF_C, WearPlan.WARM_PANTS_C, WearPlan.SHORTS_C, WearPlan.SANDALS_C)) for (off in listOf(-0.4f, 0.4f)) {
            val before = plan(limit - 1f * if (limit > 20) -1 else 1).said
            val kept = plan(limit + off, before = before)
            assertEquals(before.extras, kept.said.extras)
            assertTrue(kept.lines.all { it.time == "all the time" })
        }
    }

    @Test
    fun overTheHoursATopIsKeptUntilItIsADegreeOff() {
        val day = listOf(13f, 11.4f, 12.3f, 10.6f, 12f, 10.4f, 11.9f, 12.4f, 12.6f, 13f, 13f, 13f, 13f)
        val plan = WearPlan(day.mapIndexed { i, felt -> WearHour(i * 3600L, felt, 0f, false, 3f, 0f, false) }, ZoneOffset.UTC, words)
        assertEquals(List(5) { Top.SWEATER } + List(3) { Top.LIGHT_JACKET } + List(5) { Top.SWEATER }, day.indices.map(plan::topAt))
        for (i in day.indices) assertTrue(abs(WearPlan.topFor(plan.hours[i].degree!!).ordinal - plan.topAt(i)!!.ordinal) <= 1)
    }
}
