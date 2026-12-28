package com.sleetweather.core.data

import com.sleetweather.core.model.GeocodingResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Cities by name, from Open-Meteo's geocoder. It is asked in the language of the app first; only where
 * that finds no city of note, also in the other languages the typed letters belong to (see
 * [QueryLanguages]). What those find is then named in the app's language again.
 */
internal class CitySearch(
    /** For what the user asks, which always goes out. */
    private val http: HttpText,
    /** For the requests that only widen an answer, which hold back after a refusal. */
    private val extra: HttpText = http
) {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    /** Recent answers by address: deleting a letter or typing a name again costs no request. */
    private val answers = object : LinkedHashMap<String, List<FoundPlace>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<FoundPlace>>) = size > KEPT
    }

    /** The answer in the app's [language]. Fails as the request does. */
    suspend fun first(query: String, language: String): List<FoundPlace> {
        val name = query.trim()
        if (name.length < 2) return emptyList()
        return search(http, Lookup(name, language))
    }

    /** Whether [widen] has anything to do for this answer. */
    fun isWorthWidening(query: String, language: String, first: List<FoundPlace>): Boolean =
        !isAnswered(query, first) && QueryLanguages.wavesFor(query, language).isNotEmpty()

    private fun isAnswered(query: String, found: List<FoundPlace>): Boolean =
        CityRanking.isAnswered(found, QueryLanguages.isScattered(query))

    /**
     * [first] with what other languages find for [query], all named in [language]. A request that
     * fails or takes too long only leaves out what it would have added.
     */
    suspend fun widen(query: String, language: String, first: List<FoundPlace>): List<GeocodingResult> {
        val others = ArrayList<FoundPlace>()
        var merged = first
        for (wave in QueryLanguages.wavesFor(query, language)) {
            val found = coroutineScope {
                wave.map { lookup -> async { unlessItFails { search(extra, lookup) } } }.awaitAll()
            }
            // Offline or refused: the next wave would fare no better
            if (found.all { it == null }) break
            found.forEach { places -> others += places.orEmpty() }
            merged = CityRanking.merge(first, others)
            if (isAnswered(query, merged)) break
        }
        val known = first.mapTo(HashSet()) { it.result.id }
        return coroutineScope {
            merged.map { place ->
                async {
                    val result = place.result
                    if (result.id in known) result else unlessItFails { named(result.id, language) } ?: result
                }
            }.awaitAll()
        }
    }

    private suspend fun search(from: HttpText, lookup: Lookup): List<FoundPlace> {
        val url = "$HOST/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", lookup.name)
            .addQueryParameter("count", "12")
            .addQueryParameter("language", lookup.language)
            .addQueryParameter("format", "json")
            .build()
        return remembered(from, url) { body ->
            json.decodeFromString(OpenMeteoGeocodingDto.serializer(), body).results.orEmpty()
                .map { it.toFound() }
        // By the name that was asked for, which may have a word for "city" after the typed one
        }.map { it.copy(isExact = CityRanking.isExact(it.result.name, lookup.name)) }
    }

    /** The place [id] as the geocoder names it in [language]. */
    private suspend fun named(id: Long, language: String): GeocodingResult {
        val url = "$HOST/get".toHttpUrl().newBuilder()
            .addQueryParameter("id", id.toString())
            .addQueryParameter("language", language)
            .addQueryParameter("format", "json")
            .build()
        return remembered(extra, url) { body ->
            listOf(json.decodeFromString(OpenMeteoGeoItemDto.serializer(), body).toFound())
        }.first().result
    }

    private suspend fun remembered(
        from: HttpText,
        url: HttpUrl,
        read: (String) -> List<FoundPlace>
    ): List<FoundPlace> {
        val address = url.toString()
        synchronized(answers) { answers[address] }?.let { return it }
        val places = read(from.get(url))
        synchronized(answers) { answers[address] = places }
        return places
    }

    /** Null if [request] fails or takes too long. A search that was given up still cancels. */
    private suspend fun <T : Any> unlessItFails(request: suspend () -> T): T? = try {
        withTimeoutOrNull(EXTRA_TIMEOUT_MS) { request() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun OpenMeteoGeoItemDto.toFound() = FoundPlace(
        GeocodingResult(
            id = id,
            name = name,
            admin1 = admin1.orEmpty(),
            country = country.orEmpty(),
            latitude = latitude,
            longitude = longitude,
            timezoneId = timezone ?: "UTC",
            population = population ?: 0
        ),
        featureCode = featureCode.orEmpty()
    )

    private companion object {
        const val HOST = "https://geocoding-api.open-meteo.com/v1"

        /** The first answer is on screen meanwhile, but the search should come to an end. */
        const val EXTRA_TIMEOUT_MS = 4_000L
        const val KEPT = 64
    }
}
