package com.sleetweather.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryLanguagesTest {
    private fun waves(query: String, asked: String) =
        QueryLanguages.wavesFor(query, asked).map { wave -> wave.map { it.language } }

    private fun asked(query: String, asked: String) = waves(query, asked).flatten()

    @Test
    fun plainLettersAskTheWidestLanguagesFirst() {
        assertEquals(listOf(listOf("ru", "bg"), listOf("sr", "mk", "kk")), waves("киев", "uk"))
        assertEquals(listOf(listOf("de", "fr"), listOf("es", "it", "pl")), waves("Londres", "en"))
    }

    @Test
    fun aLetterOfOneAlphabetNarrowsTheLanguagesDown() {
        assertEquals(listOf(listOf("uk")), waves("Київ", "ru"))
        assertEquals(listOf(listOf("be")), waves("Ўсвяты", "uk"))
        assertEquals(listOf("ru", "be", "kk"), asked("Алматы", "uk"))
        assertEquals(listOf("kk"), asked("Мәскеу", "ru"))
        assertEquals(listOf("sr", "mk"), asked("Софија", "en"))
        assertEquals(listOf("pl"), asked("Łódź", "en"))
        assertEquals(listOf("tr"), asked("Varşova", "en"))
    }

    @Test
    fun theLanguageAskedAlreadyIsNotAskedAgain() {
        assertFalse("de" in asked("Warschau", "de"))
        assertFalse("ru" in asked("киев", "ru"))
        assertTrue(waves("Київ", "uk").isEmpty())
    }

    @Test
    fun otherScriptsAskTheirOwnLanguages() {
        assertEquals(listOf("el"), asked("Αθήνα", "en"))
        assertEquals(listOf("he"), asked("תל אביב", "en"))
        assertEquals(listOf("ar"), asked("القاهرة", "en"))
        assertEquals(listOf("ar", "fa", "ur"), asked("برلن", "en"))
        assertEquals(listOf("fa", "ur"), asked("پاریس", "en"))
        assertEquals(listOf("ja"), asked("ニューヨーク", "en"))
        assertEquals(listOf("ko"), asked("런던이", "en"))
    }

    @Test
    fun chineseCharactersAskAllTheirLanguagesAtOnce() {
        assertEquals(listOf(listOf("zh", "zh-TW", "zh-CN", "ja")), waves("名古屋", "en"))
        assertTrue(QueryLanguages.isScattered("伦敦"))
        assertFalse(QueryLanguages.isScattered("ロンドン"))
        assertFalse(QueryLanguages.isScattered("London"))
    }

    @Test
    fun aNameOfTwoCharactersIsAlsoAskedWithItsWordForCity() {
        val osaka = QueryLanguages.wavesFor("大阪", "en").flatten()
        assertTrue(Lookup("大阪市", "ja") in osaka)
        assertEquals(
            listOf(listOf(Lookup("서울특별시", "ko"), Lookup("서울광역시", "ko"))),
            QueryLanguages.wavesFor("서울", "ko")
        )
        assertFalse(QueryLanguages.wavesFor("名古屋", "en").flatten().any { it.name.endsWith("市") })
    }

    @Test
    fun nothingIsAskedForTooLittleOrForAMixture() {
        assertTrue(waves("ки", "uk").isEmpty())
        assertTrue(waves("Lo", "uk").isEmpty())
        assertTrue(waves("伦", "en").isEmpty())
        assertTrue(waves("1010", "en").isEmpty())
        assertTrue(waves("Нью York", "en").isEmpty())
    }
}
