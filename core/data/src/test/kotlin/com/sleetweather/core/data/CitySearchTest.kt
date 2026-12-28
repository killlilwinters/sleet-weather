package com.sleetweather.core.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** With answers of the geocoder as recorded on 2026-12-28, cut down to a few places. */
class CitySearchTest {
    private fun recorded(url: HttpUrl): String {
        val language = url.queryParameter("language")
        val name = url.queryParameter("name")
        return when {
            url.pathSegments.last() == "get" && url.queryParameter("id") == "703448" -> fixture("geocoding_kyiv_get_uk.json")
            name == "киев" && language == "uk" -> fixture("geocoding_kiev_uk.json")
            name == "киев" && language == "ru" -> fixture("geocoding_kiev_ru.json")
            name == "Wien" && language == "en" -> fixture("geocoding_wien_en.json")
            name == "Wien" && language == "de" -> fixture("geocoding_wien_de.json")
            else -> "{}"
        }
    }

    private fun FakeHttp.asked() = urls.map { url ->
        url.queryParameter("name")?.let { "search ${url.queryParameter("language")}" }
            ?: "get ${url.queryParameter("id")} ${url.queryParameter("language")}"
    }.sorted()

    @Test
    fun aCityTypedInAnotherLanguageComesFirstNamedInTheAppsOwn() = runBlocking {
        val http = FakeHttp { recorded(it) }
        val search = CitySearch(http)
        val first = search.first("киев", "uk")
        assertEquals("Kiev", first.first().result.name)
        assertTrue(search.isWorthWidening("киев", "uk", first))

        val cities = search.widen("киев", "uk", first)

        val kyiv = cities.first()
        assertEquals(703448L, kyiv.id)
        assertEquals("geo_703448", kyiv.locationId)
        assertEquals("Київ", kyiv.name)
        assertEquals("Україна", kyiv.country)
        assertEquals("Місто Київ", kyiv.admin1)
        assertEquals(first.map { it.result }, cities.drop(1))
        // One wave was enough
        assertEquals(listOf("get 703448 uk", "search bg", "search ru", "search uk"), http.asked())
    }

    @Test
    fun aCityFoundAtOnceCostsOneRequest() = runBlocking {
        val http = FakeHttp { recorded(it) }
        val search = CitySearch(http)
        assertFalse(search.isWorthWidening("киев", "ru", search.first("киев", "ru")))
        assertEquals(1, http.urls.size)
    }

    @Test
    fun aSmallNamesakeDoesNotHideTheCity() = runBlocking {
        val search = CitySearch(FakeHttp { recorded(it) })
        val first = search.first("Wien", "en")
        assertTrue(search.isWorthWidening("Wien", "en", first))
        val cities = search.widen("Wien", "en", first)
        assertEquals(2761369L, cities.first().id)
        assertEquals(first.size + 1, cities.size)
    }

    @Test
    fun whenTheExtraRequestsFailTheFirstAnswerStays() = runBlocking {
        val http = FakeHttp { url ->
            if (url.queryParameter("language") == "uk") recorded(url) else throw IOException("offline")
        }
        val search = CitySearch(http)
        val first = search.first("киев", "uk")
        assertEquals(first.map { it.result }, search.widen("киев", "uk", first))
        // The second wave was not tried
        assertEquals(3, http.urls.size)
    }

    @Test
    fun whenOneFailsTheOthersStillCount() = runBlocking {
        val http = FakeHttp { url ->
            if (url.queryParameter("language") == "bg") throw IOException("lost") else recorded(url)
        }
        val search = CitySearch(http)
        val cities = search.widen("киев", "uk", search.first("киев", "uk"))
        assertEquals("Київ", cities.first().name)
    }

    @Test
    fun aCityThatCannotBeNamedKeepsTheNameItWasFoundBy() = runBlocking {
        val http = FakeHttp { url ->
            if (url.pathSegments.last() == "get") throw IOException("lost") else recorded(url)
        }
        val search = CitySearch(http)
        val cities = search.widen("киев", "uk", search.first("киев", "uk"))
        assertEquals("Киев", cities.first().name)
    }

    @Test
    fun askingAgainCostsNothing() = runBlocking {
        val http = FakeHttp { recorded(it) }
        val search = CitySearch(http)
        repeat(2) { search.widen("киев", "uk", search.first("киев", "uk")) }
        assertEquals(4, http.urls.size)
    }

    @Test
    fun givingUpASearchStopsItsRequests() = runBlocking {
        val asked = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val http = FakeHttp { url ->
            if (url.queryParameter("language") == "uk") return@FakeHttp recorded(url)
            asked.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                stopped.complete(Unit)
            }
        }
        val search = CitySearch(http)
        val first = search.first("киев", "uk")
        val widening = async { search.widen("киев", "uk", first) }
        asked.await()
        widening.cancel()
        stopped.await()
        val outcome = runCatching { widening.await() }
        assertTrue(outcome.exceptionOrNull() is CancellationException)
    }
}
