package com.sleetweather.core.data

import java.text.Normalizer
import java.util.Locale

/** One more way to ask the geocoder: for [name], among the names it has filed under [language]. */
internal data class Lookup(val name: String, val language: String)

/**
 * The geocoder finds a place only by the names it has in the language that is asked for, and the
 * English or local ones. So a name typed in another language needs asking for in that language. Which
 * one it is cannot be told, but which ones can be written with these letters can.
 */
internal object QueryLanguages {
    /** One language and the letters it is written with. */
    private class Alphabet(val language: String, letters: String) {
        private val letters = letters.toSet()

        fun writes(query: List<Int>): Boolean = query.all { it <= Char.MAX_VALUE.code && it.toChar() in letters }
    }

    private const val AZ = "abcdefghijklmnopqrstuvwxyz"

    // In each list, the language whose names find the most comes first.
    private val Latin = listOf(
        Alphabet("de", AZ + "äöüß"),
        Alphabet("fr", AZ + "àâæçéèêëîïôœùûüÿ"),
        Alphabet("es", AZ + "áéíñóúü"),
        Alphabet("it", AZ + "àèéìíîòóùú"),
        Alphabet("pl", AZ + "ąćęłńóśźż"),
        Alphabet("pt", AZ + "áâãàçéêíóôõú"),
        Alphabet("nl", AZ + "áéèëíïóöúü"),
        Alphabet("cs", AZ + "áčďéěíňóřšťúůýž"),
        Alphabet("tr", AZ + "âçğıîöşûü"),
        Alphabet("sv", AZ + "åäéö"),
        Alphabet("no", AZ + "åæéòóø")
    )

    private val Cyrillic = listOf(
        Alphabet("ru", "абвгдеёжзийклмнопрстуфхцчшщъыьэюя"),
        Alphabet("uk", "абвгґдеєжзиіїйклмнопрстуфхцчшщьюя"),
        Alphabet("be", "абвгдеёжзійклмнопрстуўфхцчшыьэюя"),
        Alphabet("bg", "абвгдежзийклмнопрстуфхцчшщъьюя"),
        Alphabet("sr", "абвгдђежзијклљмнњопрстћуфхцчџш"),
        Alphabet("mk", "абвгдѓежзѕијклљмнњопрстќуфхцчџш"),
        Alphabet("kk", "аәбвгғдеёжзийкқлмнңоөпрстуұүфхһцчшщъыіьэюя")
    )

    private val Arabic = listOf(
        Alphabet("ar", "ءآأؤإئابةتثجحخدذرزسشصضطظعغفقكلمنهوىي"),
        Alphabet("fa", "ءآأؤئابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"),
        Alphabet("ur", "ءآأؤئابپتٹثجچحخدڈذرڑزژسشصضطظعغفقکگلمنںوہھۃیےۓ")
    )

    /** Scripts that one language stands for here, by their [Character.UnicodeScript]. */
    private val OwnScript = mapOf(
        Character.UnicodeScript.GREEK to listOf("el"),
        Character.UnicodeScript.HEBREW to listOf("he"),
        Character.UnicodeScript.THAI to listOf("th"),
        Character.UnicodeScript.DEVANAGARI to listOf("hi"),
        Character.UnicodeScript.BENGALI to listOf("bn"),
        Character.UnicodeScript.TAMIL to listOf("ta"),
        Character.UnicodeScript.GEORGIAN to listOf("ka"),
        Character.UnicodeScript.ARMENIAN to listOf("hy"),
        Character.UnicodeScript.HANGUL to listOf("ko"),
        Character.UnicodeScript.HAN to listOf("zh", "zh-TW", "zh-CN", "ja")
    )

    /**
     * A name of two characters only matches exactly, and these are filed with their word for "city":
     * 大阪 as 大阪市, 서울 as 서울특별시.
     */
    private val CityWords = mapOf(
        Character.UnicodeScript.HAN to listOf("市" to "ja"),
        Character.UnicodeScript.HANGUL to listOf("특별시" to "ko", "광역시" to "ko")
    )

    /** Languages asked for one query, at most. Each is a request of the free quota. */
    private const val MOST = 5

    /** How many are asked at once, before it is seen whether the rest are needed. */
    private const val AT_ONCE = 2

    /** Letters from which on the geocoder matches the beginning of a name, and a query is worth asking about. */
    private const val FEWEST_LETTERS = 3
    private const val FEWEST_CHARACTERS = 2

    /**
     * Whether the names in these letters are strewn over several of the geocoder's languages, each with
     * some: 伦敦 is London in Ontario under "zh" and the one in England under "zh-CN". Then they are all
     * asked, at once, unless the answer holds a city that nobody can have meant another by.
     */
    fun isScattered(query: String): Boolean = scriptOf(lettersOf(query)) == Character.UnicodeScript.HAN

    /** Without the marks of no script, such as the ー of Japanese. */
    private fun lettersOf(query: String): List<Int> = Normalizer.normalize(query, Normalizer.Form.NFC)
        .lowercase(Locale.ROOT).codePoints().toArray()
        .filter { Character.isLetter(it) && Character.UnicodeScript.of(it) != Character.UnicodeScript.COMMON }

    /** The one script of [letters], or null. Japanese, which mixes its own two with the Chinese one, is HIRAGANA. */
    private fun scriptOf(letters: List<Int>): Character.UnicodeScript? {
        val scripts = letters.mapTo(HashSet()) { Character.UnicodeScript.of(it) }
        val isKana = Character.UnicodeScript.HIRAGANA in scripts || Character.UnicodeScript.KATAKANA in scripts
        return if (isKana) Character.UnicodeScript.HIRAGANA else scripts.singleOrNull()
    }

    /**
     * What else to ask for [query], after the language [asked], in waves of requests that can run
     * together. Empty where there is nothing more to try.
     */
    fun wavesFor(query: String, asked: String): List<List<Lookup>> {
        val name = Normalizer.normalize(query.trim(), Normalizer.Form.NFC)
        val letters = lettersOf(name)
        val script = scriptOf(letters) ?: return emptyList()
        val isKana = script == Character.UnicodeScript.HIRAGANA
        val isShortName = script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HANGUL || isKana
        if (letters.size < if (isShortName) FEWEST_CHARACTERS else FEWEST_LETTERS) return emptyList()

        val languages = when {
            isKana -> listOf("ja")
            script == Character.UnicodeScript.LATIN -> Latin.filter { it.writes(letters) }.map { it.language }
            script == Character.UnicodeScript.CYRILLIC -> Cyrillic.filter { it.writes(letters) }.map { it.language }
            script == Character.UnicodeScript.ARABIC -> Arabic.filter { it.writes(letters) }.map { it.language }
            else -> OwnScript[script].orEmpty()
        }
        val lookups = languages.filter { it != asked }.take(MOST).map { Lookup(name, it) }
        val atOnce = if (script == Character.UnicodeScript.HAN) MOST else AT_ONCE
        val waves = listOf(lookups.take(atOnce), lookups.drop(atOnce)).filter { it.isNotEmpty() }

        val isTwoCharacters = name.codePointCount(0, name.length) == FEWEST_CHARACTERS
        val withCityWord = if (isTwoCharacters) {
            CityWords[script].orEmpty().map { (word, language) -> Lookup(name + word, language) }
        } else {
            emptyList()
        }
        return when {
            withCityWord.isEmpty() -> waves
            waves.isEmpty() -> listOf(withCityWord)
            else -> waves.dropLast(1) + listOf(waves.last() + withCityWord)
        }
    }
}
