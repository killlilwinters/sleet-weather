package com.sleetweather.core.data

import com.sleetweather.core.model.GeocodingResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CityRankingTest {
    private fun place(id: Long, name: String, population: Int, code: String = "PPL", isExact: Boolean = false) =
        FoundPlace(GeocodingResult(id, name, "", "", 0.0, 0.0, "UTC", population = population), code, isExact)

    private fun names(list: List<FoundPlace>) = list.map { it.result.name }

    @Test
    fun hamletsAloneAreNoAnswer() {
        assertFalse(CityRanking.isAnswered(emptyList()))
        assertFalse(CityRanking.isAnswered(listOf(place(1, "Kiev", 1), place(2, "Kiyevka", 0))))
    }

    @Test
    fun aLargeCityOrACapitalIsAnAnswer() {
        assertTrue(CityRanking.isAnswered(listOf(place(1, "Los Angeles", 3_820_914, "PPLA2"))))
        assertTrue(CityRanking.isAnswered(listOf(place(1, "Monaco", 32_965, "PPLC", isExact = true))))
        assertFalse(CityRanking.isAnswered(listOf(place(1, "Kyivskyi", 182_900, "PPLX"))))
    }

    @Test
    fun aLargeCityThatOnlyBeginsAlikeIsNotWhatASmallExactPlaceWasTypedFor() {
        val wientian = place(1, "Wientian", 840_940, "PPLC")
        val wien = place(2, "Wien", 0, isExact = true)
        assertFalse(CityRanking.isAnswered(listOf(wientian, wien)))
        // Paris in France, by another name in this language, needs nothing more for the one in Texas
        val paris = place(3, "Париж", 2_138_551, "PPLC")
        assertTrue(CityRanking.isAnswered(listOf(paris, place(4, "Paris", 24_782, isExact = true))))
    }

    @Test
    fun scatteredNamesNeedAHugeCityThatFitsExactly() {
        val ontario = place(1, "伦敦", 422_324, isExact = true)
        assertTrue(CityRanking.isAnswered(listOf(ontario)))
        assertFalse(CityRanking.isAnswered(listOf(ontario), isScattered = true))
        assertTrue(CityRanking.isAnswered(listOf(place(2, "北京", 18_960_744, "PPLC", isExact = true)), isScattered = true))
    }

    @Test
    fun aCityFoundByAnotherNameDoesNotPassOneOfExactlyTheTypedName() {
        val monaco = place(1, "Monaco", 32_965, "PPLC", isExact = true)
        val village = place(2, "Monaco", 0, isExact = true)
        val munich = place(3, "Monaco di Baviera", 1_505_005, "PPLA")
        assertEquals(
            listOf("Monaco", "Monaco di Baviera", "Monaco"),
            names(CityRanking.merge(listOf(monaco, village), listOf(munich)))
        )
    }

    @Test
    fun onlyTownsAreBroughtInAndHamletsOnlyIntoAnEmptyAnswer() {
        val first = listOf(place(1, "Kiev", 1))
        val others = listOf(
            place(2, "Kyivskyi", 182_900, "PPLX"),
            place(3, "Kyiv Airport", 0, "AIRP"),
            place(4, "Kyiv", 108, isExact = true)
        )
        assertEquals(listOf("Kyivskyi", "Kiev"), names(CityRanking.merge(first, others)))
        assertEquals(listOf("Kyiv"), names(CityRanking.merge(emptyList(), listOf(others[1], others[2]))))
    }

    @Test
    fun besideAClearlyMeantCityOthersThatBeginAlikeStayOut() {
        val others = listOf(place(1, "Киев", 2_952_301, "PPLC"), place(2, "Kiyosu", 67_352))
        assertEquals(listOf("Киев", "Kiev"), names(CityRanking.merge(listOf(place(3, "Kiev", 1)), others)))
    }

    @Test
    fun aPlaceOfTheFirstAnswerRisesWhenItTurnsOutToFitExactly() {
        val first = listOf(place(1, "Ashby", 2_000), place(2, "Эшфорд", 62_787))
        val merged = CityRanking.merge(first, listOf(place(2, "Ashford", 62_787, isExact = true)))
        assertEquals(listOf("Эшфорд", "Ashby"), names(merged))
    }

    @Test
    fun accentsCaseAndTheWordForCityDoNotMatter() {
        assertTrue(CityRanking.isExact("München", "munchen"))
        assertTrue(CityRanking.isExact("大阪市", "大阪"))
        assertFalse(CityRanking.isExact("Los Angeles", "Los Ang"))
        assertFalse(CityRanking.isExact("Kyiv", ""))
    }
}
