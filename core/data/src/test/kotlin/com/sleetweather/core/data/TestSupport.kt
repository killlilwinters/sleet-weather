package com.sleetweather.core.data

import com.sleetweather.core.model.SavedLocation
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentSkipListMap

/** When the fixtures were captured: 2026-12-25, early morning in Kyiv. */
internal val CAPTURED_AT_MS = Instant.parse("2026-12-25T02:44:16Z").toEpochMilli()

internal val testJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

internal fun fixture(name: String): String =
    checkNotNull(object {}.javaClass.getResource("/$name")) { "Missing fixture $name" }.readText()

internal val kyiv = SavedLocation("kyiv_ua", "Kyiv", latitude = 50.4501, longitude = 30.5234, timezoneId = "Europe/Kyiv")
internal val tokyo = SavedLocation("tokyo_jp", "Tokyo", latitude = 35.6762, longitude = 139.6503, timezoneId = "Asia/Tokyo")
internal val reykjavik =
    SavedLocation("reykjavik_is", "Reykjavik", latitude = 64.1466, longitude = -21.9426, timezoneId = "Atlantic/Reykjavik")

/** Thread-safe like the database: history blocks are written in parallel. */
internal class MemoryStore : DetailCacheStore {
    val entries = ConcurrentSkipListMap<String, ByteArray>()

    private fun path(key: String, kind: String) = "$key|$kind"

    override suspend fun read(key: String, kind: String) = entries[path(key, kind)]

    override suspend fun readAll(key: String, kindPrefix: String) =
        entries.filterKeys { it.startsWith(path(key, kindPrefix)) }.values.toList()

    override suspend fun write(key: String, kind: String, payload: ByteArray, savedAtMs: Long) {
        entries[path(key, kind)] = payload
    }
}

/** Answers each request from [answer] and remembers what was asked. */
internal class FakeHttp(private val answer: suspend (HttpUrl) -> String) : HttpText {
    val urls = java.util.Collections.synchronizedList(ArrayList<HttpUrl>())
    @Volatile var offline = false

    override suspend fun get(url: HttpUrl): String {
        urls += url
        if (offline) throw IOException("offline")
        return answer(url)
    }
}
