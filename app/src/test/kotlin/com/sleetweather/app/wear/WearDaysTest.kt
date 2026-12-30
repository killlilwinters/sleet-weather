package com.sleetweather.app.wear

import androidx.compose.ui.unit.dp
import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.core.model.PrecipUnit
import com.sleetweather.core.model.WeatherSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sheet behind the card: its days, and what it says of each. */
class WearDaysTest {
    private val strings = TestAppStrings.english()
    private val words = WearWords(strings, is24Hour = false, ::celsius)
    private val base = WearDays.mild.snapshot
    private val zone = ZoneId.of(base.location.timezoneId)
    private val today = LocalDate.of(2026, 4, 14)

    /** [count] hours from 10AM of [today] on, as a forecast is stored. */
    private fun stored(count: Int, felt: (Int) -> Float? = { 16f }): WeatherSnapshot {
        val from = LocalDateTime.of(2026, 4, 14, 10, 0).atZone(zone).toEpochSecond()
        return base.copy(hourly = List(count) { base.hourly[0].copy(epochSec = from + it * 3600L, feelsLikeC = felt(it)) })
    }

    private fun days(of: WeatherSnapshot) = wearDays(WearPlan.of(of, words), of, today, words)

    private fun hours(felt: (Int) -> Float, mm: (Int) -> Float = { 0f }, wind: Float = 3f, uv: Float = 0f, isSnow: Boolean = false, isAhead: Boolean = false) =
        WearPlan(List(WearPlan.HOURS) { WearHour(1_776_178_800L + it * 3600L, felt(it), mm(it), isSnow, wind, uv, uv > 0f) }, zone, words, isAhead)

    @Test
    fun todayIsTheCardAndTheOthersBeginInTheMorning() {
        val forecast = stored(72)
        val now = WearPlan.of(forecast, words)
        val all = wearDays(now, forecast, today, words)
        assertEquals(listOf("2026-04-14", "2026-04-15", "2026-04-16"), all.map { it.day.date })
        assertSame(now, all[0].plan)
        for (ahead in all.drop(1)) {
            assertTrue(ahead.plan.isAhead)
            val first = Instant.ofEpochSecond(ahead.plan.hours[0].epochSec).atZone(zone)
            assertEquals(ahead.day.date + " 8", "${first.toLocalDate()} ${first.hour}")
            assertEquals("8AM–8PM", ahead.plan.window)
        }
    }

    @Test
    fun aDayThatTheForecastDoesNotHaveInFullIsLeftOut() {
        // The second day has its hours up to 7PM only, or misses one
        assertEquals(2, days(stored(35)).size)
        assertEquals(1, days(stored(34)).size)
        assertEquals(1, days(stored(35) { if (it == 30) null else 16f }).size)
        // Forecasts of versions before hours had times
        val old = stored(72).let { all -> all.copy(hourly = all.hourly.map { it.copy(epochSec = 0L) }) }
        assertEquals(1, days(old).size)
        assertEquals(1, days(base.copy(hourly = emptyList())).size)
    }

    @Test
    fun ofADayToComeNothingIsNow() {
        val plans = listOf(hours({ 18f }, isAhead = true), hours({ 18f }, { 1f }, isAhead = true), hours({ -18f }, isAhead = true))
        assertEquals(listOf("Good for the whole day.", "Rain all day.", "It will feel as cold as -18°."), plans.map { it.note })
        for (plan in plans) {
            assertFalse(plan.note.contains("now") || plan.note.contains("12 hours"))
            assertTrue(plan.spokenAt(0, "Now").startsWith("8AM: "))
        }
    }

    @Test
    fun everyPieceStandsThereOnceWithItsHours() {
        val day = hours({ if (it >= 4) 23f else 10f }, uv = 4f)
        assertEquals(listOf("Jacket" to null, "T-shirt" to "from 12PM", "Pants" to null), day.pieces().take(3).map { it.label to it.time })
        for (plan in all()) {
            val pieces = plan.pieces().map { it.label }
            assertEquals(pieces.distinct(), pieces)
            assertEquals((listOf(plan.headline) + plan.extras.map { words.say(it.label) }).toSet(), pieces.toSet() - listOfNotNull(plan.change?.second?.let { words.say(it.label) }).minus(plan.headline).toSet())
            // "Why" names the same things, and none of them twice
            val reasons = plan.reasons().flatMap { it.worn }
            assertEquals(reasons.distinct(), reasons)
            assertEquals(pieces.toSet(), reasons.toSet())
        }
        assertTrue(WearPlan(listOf(WearPlan.nothingBut(null)), zone, words).run { pieces().isEmpty() && reasons().isEmpty() })
    }

    @Test
    fun onlyWhatCountsIsAReason() {
        fun causes(plan: WearPlan) = plan.reasons().map { it.cause }
        assertEquals(listOf(WearCause.FELT), causes(hours({ 18f }, uv = 2f)))
        assertEquals(listOf(WearCause.FELT, WearCause.RAIN), causes(hours({ 18f }, { 1f })))
        assertEquals(listOf(WearCause.FELT, WearCause.RAIN, WearCause.WIND), causes(hours({ 23f }, { 1f }, wind = 12f)))
        assertEquals(listOf(WearCause.FELT, WearCause.SNOW), causes(hours({ -2f }, { 1f }, isSnow = true)))
        assertEquals(listOf(WearCause.FELT, WearCause.WIND), causes(hours({ 9f }, wind = 9f)))
        assertEquals(listOf(WearCause.FELT, WearCause.UV), causes(hours({ 30f }, uv = 8f)))
        // In warm air nobody minds the wind
        assertEquals(listOf(WearCause.FELT), causes(hours({ 23f }, wind = 9f)))
    }

    @Test
    fun valuesAreTheForecastsInTheUnitsOfTheUser() {
        val plan = hours({ if (it == 12) 12f else 16f }, { if (it < 2 || it == 12) 5f else 0f }, wind = 12f, uv = 6.6f)
        val metric = UnitFormat(strings)
        assertEquals("12° to 16°", plan.valueOf(WearCause.FELT, metric))
        // What falls from 8PM on is no longer a part of these hours
        assertEquals(metric.precipAmount(10f), plan.valueOf(WearCause.RAIN, metric))
        assertEquals(UnitFormat(strings, precip = PrecipUnit.INCH).precipAmount(10f), plan.valueOf(WearCause.RAIN, UnitFormat(strings, precip = PrecipUnit.INCH)))
        assertEquals(metric.speed(12f), plan.valueOf(WearCause.WIND, metric))
        assertEquals("7", plan.valueOf(WearCause.UV, metric))
    }

    @Test
    fun signsStandWhereSomethingElseIsPutOn() {
        val day = hours({ if (it >= 4) 23f else 10f }, { if (it in 6..7) 1f else 0f })
        assertEquals(listOf(0 to 4, 4 to 12), day.topStretches().map { it.from to it.until })
        assertEquals(listOf(GarmentIcons.Jacket, GarmentIcons.TShirt), day.topStretches().map { it.grid })
        assertEquals(listOf(Triple(6, 8, GarmentIcons.Umbrella)), day.besidesStretches().map { Triple(it.from, it.until, it.grid) })
        for (plan in all()) {
            // What the chart shows is among the clothes above it, or a garment for less than two hours
            val named = plan.pieces().map { it.grid } + Top.entries.map { it.grid }
            for (sign in plan.topStretches() + plan.besidesStretches()) assertTrue(plan.note, sign.grid in named)
            assertEquals(0 to 12, plan.topStretches().let { it.first().from to it.last().until })
        }
    }

    @Test
    fun namesHaveRoomInTheirRow() {
        assertEquals(listOf(1, 2, 3, 2, 3, 3, 3), (1..7).map { piecesInARow(it, 310.dp) })
        assertEquals(listOf(4, 5, 6), (4..6).map { piecesInARow(it, 600.dp) })
        assertEquals(1, piecesInARow(3, 60.dp))
    }

    /** All kinds of days, some of them in ways that are rare. */
    private fun all(): List<WearPlan> = listOf(-18f, -5f, 2f, 9f, 16f, 23f, 30f).flatMap { felt ->
        listOf<(Int) -> Float>({ 0f }, { 1f }, { 9f }, { if (it in 3..5) 3f else 0f }).flatMap { mm ->
            listOf(3f, 12f).flatMap { wind -> listOf(false, true).map { isSnow -> hours({ felt }, mm, wind, uv = 4f, isSnow = isSnow && felt < 3f) } + hours({ if (it > 5) felt + 7f else felt }, mm, wind, uv = 8f) }
        }
    } + WearDays.six.map { it.plan }
}
