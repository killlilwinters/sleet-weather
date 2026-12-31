package com.sleetweather.app.wear

import com.sleetweather.app.TestAppStrings
import com.sleetweather.core.model.HourlyForecastItem
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WearRulesTest {
    private val english = WearWords(TestAppStrings.english(), is24Hour = false, ::celsius)

    private fun plan(felt: (Int) -> Float?, mm: (Int) -> Float = { 0f }, wind: Float = 3f, uv: Float? = 0f, isSnow: Boolean = false, hours: Int = WearPlan.HOURS, words: WearWords = english, isAhead: Boolean = false) = WearPlan(
        List(hours) { WearHour((8 + it) * 3600L, felt(it), mm(it), isSnow, wind, uv, uv != 0f) }, ZoneOffset.UTC, words, isAhead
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
        assertEquals("Rain from 12PM.", plan({ 0f }, { if (it >= 4) 1f else 0f }, wind = 12f).note)
        assertEquals("Rain from 12PM. Take an umbrella.", plan({ 16f }, { if (it >= 4) 1f else 0f }).note)
    }

    @Test
    fun aChangeHasToLastAndBeClear() {
        assertEquals(null, plan({ if (it == 5) 25f else 18f }).change)
        // Warmer by less than the margin of what is worn is nothing
        assertEquals(null, plan({ if (it in 4..7) 12.4f else 11f }).change)
        // The next step is seen in the hours, and is not worth a word
        assertEquals(null, plan({ if (it in 4..7) 23f else 18f }).change)
        assertEquals(4 to Top.TSHIRT, plan({ if (it in 4..7) 23f else 16f }).change)
        // But to take off a jacket is
        assertEquals(4 to Top.SWEATER, plan({ if (it in 4..7) 14f else 10f }).change)
        assertEquals("Good for the next 12 hours.", plan({ 18f }).note)
    }

    @Test
    fun nothingIsAdvisedWithoutAFeltTemperature() {
        for (unknown in listOf(plan({ if (it == 0) null else 10f }), plan({ null }), plan({ null }, hours = 1))) {
            assertEquals("--", unknown.headline)
            assertEquals("Not in the saved forecast.", unknown.note)
            assertEquals(unknown.note, unknown.spoken)
            assertTrue(unknown.extras.isEmpty() && unknown.outfit(3).isEmpty() && unknown.lines.isEmpty())
            assertEquals(null, unknown.wardrobe().top)
            assertEquals("--", unknown.degreesAt(0))
        }
        assertEquals("--", plan({ null }).range)
        assertNull(plan({ null }).feltChart())
    }

    @Test
    fun aForecastWithoutHoursIsEitherEmptyOrOnlyForNow() {
        val known = WearDays.mild.snapshot
        assertEquals("--", WearPlan.of(known.copy(hourly = emptyList(), current = known.current.copy(feelsLikeC = null)), english).headline)
        val now = WearPlan.of(known.copy(hourly = emptyList(), current = known.current.copy(feelsLikeC = 16)), english)
        assertEquals("Hoodie", now.headline)
        assertEquals("Good for right now.", now.note)
        // The Display Lab's skies have samples, or none
        assertEquals("--", LabWear.FORECAST.plan(known, emptyList<HourlyForecastItem>(), english).headline)
    }

    @Test
    fun nothingIsPromisedForHoursThatTheForecastLacks() {
        for (short in listOf(plan({ 18f }, hours = 5), plan({ if (it < 6) 18f else null }))) assertEquals("Good for right now.", short.note)
        assertEquals("It is raining now.", plan({ 18f }, { 1f }, hours = 4).note)
        assertEquals("Rain for the next 12 hours.", plan({ 18f }, { 1f }).note)
        // Where the end is not in sight, there is none
        val open = plan({ 18f }, { if (it >= 4) 1f else 0f }, hours = 6)
        assertEquals("from 12PM", open.lines.first { it.label == "Umbrella" }.time)
        // A forecast stored before it had a UV index says nothing of the sun
        val old = plan({ 30f }, uv = null)
        assertFalse(Extra.SUNGLASSES in old.extras || Extra.SUN_HAT in old.extras)
        // Strong sun up to the last hour that is known
        assertEquals("Strong sun until\u00a09PM.", plan({ 30f }, uv = 8f).note)
    }

    /** Nobody may leave the umbrella at home because the first shower is over. */
    @Test
    fun rainIsOverOnlyAfterTheLastOfIt() {
        fun rain(vararg wet: Int) = plan({ 18f }, { if (it in wet) 1f else 0f })
        fun WearPlan.umbrella() = lines.first { it.label == "Umbrella" }.time
        assertEquals("Rain until 11AM." to "until 11AM", rain(0, 1, 2).let { it.note to it.umbrella() })
        // An hour without rain is no end, and a longer break is said
        assertEquals("Rain until 1PM." to "until 1PM", rain(0, 1, 3, 4).let { it.note to it.umbrella() })
        assertEquals("Rain on and off." to "until 4PM", rain(0, 1, 6, 7).let { it.note to it.umbrella() })
        assertEquals("Rain from 11AM. Take an umbrella." to "11AM–4PM", rain(3, 7).let { it.note to it.umbrella() })
        assertEquals("Rain on and off." to "all the time", rain(0, 12).let { it.note to it.umbrella() })
    }

    @Test
    fun theRainJacketStaysOnUntilTheHardRainIsOver() {
        val day = plan({ if (it >= 2) 10f else 16f }, { listOf(3f, 0.5f, 0f, 3f, 0.5f).getOrElse(it) { 0f } })
        assertEquals(listOf(true, true, true, true, false, false), List(6, day::isInRainJacket))
        assertEquals("Rain jacket, Umbrella", day.wornAt(3))
        assertEquals("Light jacket, Umbrella", day.wornAt(4))
        // It got colder before, but only then is there something to change
        assertEquals(4 to Top.LIGHT_JACKET, day.change)
        assertEquals(null, plan({ if (it >= 2) 10f else 16f }, { 4f }).change)
        assertFalse(plan({ 16f }, { if (it == 0) 0f else 4f }).isInRainJacket(1))
    }

    @Test
    fun itIsReadAloudWithTheNamesOfTheClothes() {
        assertEquals("Hoodie, Umbrella, Pants. Rain from 12PM. Take an umbrella.", plan({ 16f }, { if (it >= 4) 1f else 0f }).spoken)
        val day = plan({ if (it >= 4) 23f else 10f }, uv = 4f)
        assertEquals("Light jacket, Sweater, Sunglasses, Pants. T-shirt by 12PM.", day.spoken)
        assertEquals("Now: Light jacket, Sunglasses, 10°.", day.spokenAt(0, "Now"))
        assertEquals("12PM: T-shirt, Sunglasses, 23°.", day.spokenAt(4, "Now"))
        assertEquals("12PM: --.", plan({ if (it == 4) null else 10f }).spokenAt(4, "Now"))
    }

    @Test
    fun theLabsDaysAreOnlyForTheLab() {
        assertEquals(LabWear.FORECAST, LabWear.first(hasLab = false) { fail("Not even looked for"); "HOT" })
        assertEquals(LabWear.HOT, LabWear.first(hasLab = true) { "HOT" })
        for (none in listOf(null, "", "something older")) assertEquals(LabWear.FORECAST, LabWear.first(hasLab = true) { none })
        // The forecast is the app's own plan
        val day = WearDays.later
        assertEquals(day.plan.spoken, LabWear.FORECAST.plan(day.snapshot, null, english).spoken)
    }

    /** From any top to any other that is worth a word. */
    private val changes = Top.entries.flatMap { now -> Top.entries.filter { it.isFarFrom(now) }.map { feltFor(now) to feltFor(it) } }

    /** Every sentence that the card can say, on a clock that takes the most room. */
    private fun sentences(strings: TestAppStrings): List<String> {
        val words = WearWords(strings, is24Hour = true, ::celsius)
        fun later(at: Int) = 1f.let { mm -> { i: Int -> if (i >= at) mm else 0f } }
        return listOf(
            plan({ null }, words = words), plan({ 0f }, later(4), wind = 12f, words = words), plan({ 16f }, later(4), words = words), plan({ 16f }, later(4), wind = 12f, words = words),
            plan({ 18f }, { if (it < 5) 1f else 0f }, words = words), plan({ 18f }, { 1f }, words = words), plan({ 18f }, { 1f }, hours = 4, words = words),
            plan({ -18f }, words = words), plan({ 2f }, { if (it < 5) 1f else 0f }, isSnow = true, words = words), plan({ 9f }, wind = 9f, words = words),
            plan({ 18f }, { if (it < 2 || it in 6..7) 1f else 0f }, words = words), plan({ 18f }, { 1f }, words = words, isAhead = true),
            plan({ -18f }, words = words, isAhead = true), plan({ 18f }, words = words, isAhead = true),
            plan({ 30f }, uv = 8f, words = words), plan({ 18f }, words = words), plan({ 18f }, hours = 4, words = words)
        ).map { it.note } + changes.flatMap { (now, then) ->
            listOf(plan({ if (it >= 4) then else now }, words = words), plan({ if (it in 4..8) then else now }, words = words)).map { it.note }
        }
    }

    @Test
    fun everySentenceStandsOnTwoLinesInEveryLanguage() {
        // The small card of a phone 360 dp wide, the narrowest there is, with letters no smaller than the app sets a note
        val tooLong = listOf(false, true).flatMap { isEasy ->
            val studio = CardStudio(1080, 100, density = 3f, isEasy = isEasy)
            val room = studio.px((360f - 2 * 20f - 10f) / 2f - 2 * WearCards.SIDE)
            TestAppStrings.folders().flatMap { (folder, strings) ->
                sentences(strings).distinct().filter { studio.wrap(it, room, 15f * 0.8f).size > 2 }.map { "$folder: $it" }
            }
        }
        assertEquals("", tooLong.joinToString("\n"))
    }

    @Test
    fun theWordsAreInTheUsersLanguage() {
        val english = sentences(TestAppStrings.english())
        assertEquals(english.size, sentences(TestAppStrings.ukrainian()).size)
        for ((folder, strings) in TestAppStrings.folders()) if (folder != "values") {
            assertEquals(folder, emptySet<String>(), sentences(strings).toSet() intersect english.toSet())
        }
    }
}
