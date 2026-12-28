package com.sleetweather.core.data

import com.sleetweather.core.model.GeocodingResult
import com.sleetweather.core.model.SamePlace

/** A place the geocoder returned, and whether the name it matched is the whole of what was typed. */
internal data class FoundPlace(
    val result: GeocodingResult,
    /** The GeoNames code of what kind of place it is. Towns and their districts start with PPL. */
    val featureCode: String,
    val isExact: Boolean = false
)

/** Whether an answer of the geocoder is good enough, and how what other languages found joins it. */
internal object CityRanking {
    /** A city that people type the name of without knowing a second one nearby. */
    private const val WELL_KNOWN = 100_000

    /** So large that it is what was meant, even with a small place of exactly the typed name around. */
    private const val HUGE = 1_000_000

    /** The least a place must have to be brought in from another language, if the first answer has any. */
    private const val NOTABLE = 15_000

    /** Places brought in at most. Naming each costs a request. */
    private const val MOST_ADDED = 3

    /** How much more an exact name counts than a person. */
    private const val EXACT_WEIGHT = 100L

    fun isExact(name: String, query: String): Boolean {
        val key = SamePlace.nameKey(query)
        return key != null && key == SamePlace.nameKey(name)
    }

    /**
     * Whether [found] has what was looked for, so that no other language needs asking. A count would
     * not tell: a name in the wrong language still finds a few hamlets. What tells is that no city of
     * note is among them, or only one that has a longer name than a small place that fits exactly.
     * Where the names [isScattered], see [QueryLanguages.isScattered], only a capital or a huge city
     * that fits exactly will do.
     */
    fun isAnswered(found: List<FoundPlace>, isScattered: Boolean = false): Boolean {
        if (isScattered) return found.any { it.isExact && (it.featureCode == "PPLC" || it.result.population >= HUGE) }
        if (found.none { it.isWellKnown }) return false
        val exact = found.filter { it.isExact }
        return exact.isEmpty() || exact.any { it.isWellKnown } || found.first().result.population >= HUGE
    }

    /**
     * [first], in its order, with what [others] found put in where its size and name rank it. Nothing
     * of [first] is dropped. Only towns are brought in: the airports have a list of their own.
     */
    fun merge(first: List<FoundPlace>, others: List<FoundPlace>): List<FoundPlace> {
        val exact = (first + others).filter { it.isExact }.mapTo(HashSet()) { it.result.id }
        fun FoundPlace.marked() = if (result.id in exact) copy(isExact = true) else this

        val known = first.mapTo(HashSet()) { it.result.id }
        val towns = others.filter { it.result.id !in known && it.featureCode.startsWith("PPL") }
            .distinctBy { it.result.id }
        // Hamlets of other languages are only better than nothing
        val notable = towns.filter { it.result.population >= NOTABLE || it.isWellKnown }
            .ifEmpty { if (first.isEmpty()) towns else emptyList() }
            .map { it.marked() }
        // Beside a city that was clearly meant, towns that merely begin alike are noise
        val isFound = notable.any { it.isWellKnown }
        val added = notable.filter { !isFound || it.isWellKnown || it.isExact }
            .sortedByDescending { it.score }
            .take(MOST_ADDED)

        // Another language may show that a place of the first answer has exactly the typed name
        val (raised, rest) = first.partition { !it.isExact && it.result.id in exact }
        val merged = rest.toMutableList()
        for (place in (added + raised.map { it.marked() }).sortedByDescending { it.score }) {
            val at = merged.indexOfFirst { it.score < place.score }
            merged.add(if (at < 0) merged.size else at, place)
        }
        return merged
    }

    /** A large city, but not a district of one, or a capital however small. */
    private val FoundPlace.isWellKnown: Boolean
        get() = featureCode == "PPLC" || result.population >= WELL_KNOWN && featureCode != "PPLX"

    private val FoundPlace.score: Long
        get() = result.population * if (isExact) EXACT_WEIGHT else 1L
}
