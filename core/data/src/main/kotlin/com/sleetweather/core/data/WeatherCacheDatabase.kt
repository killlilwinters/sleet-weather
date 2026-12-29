package com.sleetweather.core.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/** Stored state of "My Location" read atomically so the open app and background worker stay in step. */
data class StoredCurrentPlace(
    val location: SavedLocation,
    val snapshot: WeatherSnapshot?,
    val fixNanos: Long,
    val version: Long
)

/**
 * Pure conflict-resolution rules for concurrent writes to "My Location" from the open app and
 * background widget worker: whoever holds the newer fix (or newer forecast for the same place) wins.
 */
internal object CurrentPlaceStoreRules {
    fun shouldSaveSnapshot(
        storedLocation: SavedLocation?,
        storedSnapshot: WeatherSnapshot?,
        incoming: WeatherSnapshot,
        incomingFixNanos: Long,
        latestFixNanos: Long,
        isMove: Boolean
    ): Boolean {
        if (!incoming.location.isCurrentLocation) {
            return storedSnapshot == null ||
                !storedSnapshot.isForPlace(incoming.location) ||
                incoming.fetchedAtEpochMs >= storedSnapshot.fetchedAtEpochMs
        }
        if (storedLocation == null) return false
        if (incomingFixNanos > 0L && latestFixNanos > 0L && incomingFixNanos < latestFixNanos) return false
        if (!isMove && storedLocation.isLocated && !incoming.isForPlace(storedLocation)) return false
        if (storedSnapshot != null &&
            storedSnapshot.isForPlace(incoming.location) &&
            incoming.fetchedAtEpochMs < storedSnapshot.fetchedAtEpochMs
        ) {
            return false
        }
        return true
    }

    fun shouldSaveUnfetchedMove(
        storedLocation: SavedLocation?,
        storedSnapshot: WeatherSnapshot?,
        incomingPlace: SavedLocation,
        incomingFixNanos: Long,
        latestFixNanos: Long
    ): Boolean {
        if (storedLocation == null) return false
        if (incomingFixNanos > 0L && latestFixNanos > 0L && incomingFixNanos < latestFixNanos) return false
        if (storedSnapshot != null && storedSnapshot.isForPlace(incomingPlace) && storedSnapshot.isLive) return false
        return true
    }

    fun shouldRename(
        storedLocation: SavedLocation?,
        incomingPlace: SavedLocation,
        incomingFixNanos: Long,
        latestFixNanos: Long
    ): Boolean {
        if (storedLocation == null) return false
        if (incomingFixNanos > 0L && latestFixNanos > 0L && incomingFixNanos < latestFixNanos) return false
        if (storedLocation.isLocated && storedLocation.isOtherPlaceFrom(incomingPlace)) return false
        return true
    }
}

class WeatherCacheDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION), DetailCacheStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    private var currentPlaceFixNanos: Long = 0L
    private val _currentPlaceVersion = MutableStateFlow(0L)

    /** Increments whenever "My Location" or its stored forecast changes in SQLite. */
    val currentPlaceVersion: StateFlow<Long> get() = _currentPlaceVersion

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        schemaStatements(0).forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        schemaStatements(oldVersion).forEach(db::execSQL)
    }

    override suspend fun read(key: String, kind: String): ByteArray? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT payload FROM detail_cache WHERE cache_key = ? AND kind = ?",
            arrayOf(key, kind)
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getBlob(0) else null }
    }

    override suspend fun readAll(key: String, kindPrefix: String): List<ByteArray> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT payload FROM detail_cache WHERE cache_key = ? AND kind LIKE ? ORDER BY kind",
            arrayOf(key, "$kindPrefix%")
        ).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getBlob(0)) }
        }
    }

    override suspend fun write(key: String, kind: String, payload: ByteArray, savedAtMs: Long) =
        withContext(Dispatchers.IO) {
            val values = ContentValues().apply {
                put("cache_key", key)
                put("kind", kind)
                put("payload", payload)
                put("saved_at_ms", savedAtMs)
            }
            writableDatabase.insertWithOnConflict("detail_cache", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            pruneStatements(savedAtMs).forEach(writableDatabase::execSQL)
        }

    suspend fun getSavedLocations(): List<SavedLocation> = withContext(Dispatchers.IO) {
        val list = ArrayList<SavedLocation>()
        readableDatabase.rawQuery(
            "SELECT payload_json FROM saved_locations ORDER BY sort_order ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val raw = cursor.getString(0)
                runCatching { json.decodeFromString(SavedLocation.serializer(), raw) }
                    .getOrNull()
                    ?.let(list::add)
            }
        }
        storedOrFirst(list) { upsertLocationLocked(it) }
    }

    suspend fun upsertLocation(location: SavedLocation) = withContext(Dispatchers.IO) {
        upsertLocationLocked(location)
    }

    private fun upsertLocationLocked(location: SavedLocation) {
        val values = ContentValues().apply {
            put("id", location.id)
            put("payload_json", json.encodeToString(SavedLocation.serializer(), location))
            put("sort_order", location.sortOrder)
        }
        writableDatabase.insertWithOnConflict(
            "saved_locations",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Refreshes a saved place's details, keeping its position; does nothing if it was removed. */
    suspend fun updateLocation(location: SavedLocation) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.rawQuery("SELECT sort_order FROM saved_locations WHERE id = ?", arrayOf(location.id))
                .use { if (it.moveToFirst()) it.getInt(0) else null }
                ?.let { upsertLocationLocked(location.copy(sortOrder = it)) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Replaces the saved list, dropping cached weather of removed cities while keeping widget-pinned places. */
    suspend fun replaceLocations(locations: List<SavedLocation>) = withContext(Dispatchers.IO) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("saved_locations", null, null)
            locations.forEachIndexed { index, location -> upsertLocationLocked(location.copy(sortOrder = index)) }
            db.execSQL(
                "DELETE FROM weather_snapshots WHERE location_id NOT IN (SELECT id FROM saved_locations) " +
                    "AND location_id NOT LIKE '${DefaultLocations.WIDGET_PLACE_ID_PREFIX}%'"
            )
            if (locations.none { it.isCurrentLocation }) currentPlaceFixNanos = 0L
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Removes cached snapshots of widget-pinned places no longer used by any widget or saved city. */
    suspend fun pruneWidgetSnapshots(activeWidgetPlaceIds: Set<String>) = withContext(Dispatchers.IO) {
        inTransaction { db ->
            val prefix = "${DefaultLocations.WIDGET_PLACE_ID_PREFIX}%"
            if (activeWidgetPlaceIds.isEmpty()) {
                db.execSQL(
                    "DELETE FROM weather_snapshots WHERE location_id LIKE ? " +
                        "AND location_id NOT IN (SELECT id FROM saved_locations)",
                    arrayOf(prefix)
                )
            } else {
                val placeholders = activeWidgetPlaceIds.joinToString(",") { "?" }
                val args = arrayOf(prefix) + activeWidgetPlaceIds.toTypedArray()
                db.execSQL(
                    "DELETE FROM weather_snapshots WHERE location_id LIKE ? " +
                        "AND location_id NOT IN (SELECT id FROM saved_locations) " +
                        "AND location_id NOT IN ($placeholders)",
                    args
                )
            }
        }
    }

    /** Copies a valid live snapshot from [fromLocationId] to [targetPlace] if [targetPlace] has none yet. */
    suspend fun seedWidgetPlaceSnapshot(fromLocationId: String, targetPlace: SavedLocation) =
        withContext(Dispatchers.IO) {
            inTransaction { db ->
                if (readSnapshot(db, targetPlace.id) != null) return@inTransaction
                val source = readSnapshot(db, fromLocationId) ?: return@inTransaction
                if (!source.isLive || !source.isForPlace(targetPlace)) return@inTransaction
                val resolved = targetPlace.copy(timezoneId = source.location.timezoneId)
                writeSnapshot(
                    source.copy(
                        location = resolved,
                        waves = source.waves?.takeIf { it.isFor(resolved) }
                    )
                )
            }
        }

    suspend fun getSnapshot(locationId: String): WeatherSnapshot? = withContext(Dispatchers.IO) {
        readSnapshot(readableDatabase, locationId)
    }

    private fun readLocation(db: SQLiteDatabase, locationId: String): SavedLocation? = db.rawQuery(
        "SELECT payload_json FROM saved_locations WHERE id = ? LIMIT 1",
        arrayOf(locationId)
    ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        runCatching {
            json.decodeFromString(SavedLocation.serializer(), cursor.getString(0))
        }.getOrNull()
    }

    /** Reads "My Location" and its cached forecast together for open-app synchronization. */
    suspend fun readCurrentPlace(): StoredCurrentPlace? = withContext(Dispatchers.IO) {
        val db = readableDatabase
        val location = readLocation(db, DefaultLocations.MY_LOCATION_ID) ?: return@withContext null
        val snapshot = readSnapshot(db, DefaultLocations.MY_LOCATION_ID)
        StoredCurrentPlace(
            location = location,
            snapshot = snapshot,
            fixNanos = currentPlaceFixNanos,
            version = _currentPlaceVersion.value
        )
    }

    private fun readSnapshot(db: SQLiteDatabase, locationId: String): WeatherSnapshot? = db.rawQuery(
        "SELECT payload_json FROM weather_snapshots WHERE location_id = ? LIMIT 1",
        arrayOf(locationId)
    ).use { cursor ->
        if (!cursor.moveToFirst()) return null
        runCatching {
            json.decodeFromString(WeatherSnapshot.serializer(), cursor.getString(0))
        }.getOrNull()
    }

    /** When the stored forecast was fetched, without reading the forecast itself. */
    suspend fun getFetchedAt(locationId: String): Long? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT fetched_at_ms FROM weather_snapshots WHERE location_id = ? LIMIT 1",
            arrayOf(locationId)
        ).use { if (it.moveToFirst()) it.getLong(0) else null }
    }

    /**
     * Stores new weather and refreshes its saved place together, keeping the newest waves.
     * Rejects stale writes so an open app and background widget worker never overwrite newer data.
     */
    suspend fun saveSnapshot(
        snapshot: WeatherSnapshot,
        fixNanos: Long = 0L,
        isMove: Boolean = false
    ): WeatherSnapshot = withContext(Dispatchers.IO) {
        var notifyCurrent = false
        val result = inTransaction { db ->
            val sortOrder = sortOrderOf(db, snapshot.location.id)
            val storedLocation = if (snapshot.location.isCurrentLocation) {
                readLocation(db, snapshot.location.id)
            } else {
                null
            }
            val existing = readSnapshot(db, snapshot.location.id)
            if (!CurrentPlaceStoreRules.shouldSaveSnapshot(
                    storedLocation = storedLocation,
                    storedSnapshot = existing,
                    incoming = snapshot,
                    incomingFixNanos = fixNanos,
                    latestFixNanos = currentPlaceFixNanos,
                    isMove = isMove
                )
            ) {
                // Never the stored weather of another place in answer to a request for this one
                return@inTransaction existing?.takeIf { it.isForPlace(snapshot.location) } ?: snapshot
            }
            val saved = snapshot.withNewestWaves(existing?.waves)
            writeSnapshot(saved)
            if (sortOrder != null) upsertLocationLocked(saved.location.copy(sortOrder = sortOrder))
            if (snapshot.location.isCurrentLocation) {
                if (fixNanos > currentPlaceFixNanos) currentPlaceFixNanos = fixNanos
                notifyCurrent = true
            }
            saved
        }
        if (notifyCurrent) _currentPlaceVersion.value++
        result
    }

    /** Records a moved place whose weather could not be fetched yet, dropping the old city's snapshot. */
    suspend fun saveUnfetchedMove(place: SavedLocation, fixNanos: Long = 0L) = withContext(Dispatchers.IO) {
        var notifyCurrent = false
        inTransaction { db ->
            val sortOrder = sortOrderOf(db, place.id) ?: return@inTransaction
            val storedLocation = readLocation(db, place.id)
            val existing = readSnapshot(db, place.id)
            if (!CurrentPlaceStoreRules.shouldSaveUnfetchedMove(
                    storedLocation = storedLocation,
                    storedSnapshot = existing,
                    incomingPlace = place,
                    incomingFixNanos = fixNanos,
                    latestFixNanos = currentPlaceFixNanos
                )
            ) {
                return@inTransaction
            }
            db.delete("weather_snapshots", "location_id = ?", arrayOf(place.id))
            upsertLocationLocked(place.copy(sortOrder = sortOrder))
            if (place.isCurrentLocation) {
                if (fixNanos > currentPlaceFixNanos) currentPlaceFixNanos = fixNanos
                notifyCurrent = true
            }
        }
        if (notifyCurrent) _currentPlaceVersion.value++
    }

    /** Updates a place's name without dropping its forecast while the coordinates stay the same place. */
    suspend fun renamePlace(place: SavedLocation, fixNanos: Long = 0L) = withContext(Dispatchers.IO) {
        var notifyCurrent = false
        inTransaction { db ->
            val sortOrder = sortOrderOf(db, place.id) ?: return@inTransaction
            val storedLocation = readLocation(db, place.id)
            if (!CurrentPlaceStoreRules.shouldRename(
                    storedLocation = storedLocation,
                    incomingPlace = place,
                    incomingFixNanos = fixNanos,
                    latestFixNanos = currentPlaceFixNanos
                )
            ) {
                return@inTransaction
            }
            upsertLocationLocked(place.copy(sortOrder = sortOrder))
            val stored = readSnapshot(db, place.id)
            if (stored != null && stored.isForPlace(place)) {
                writeSnapshot(stored.copy(location = place.copy(timezoneId = stored.location.timezoneId)))
            }
            if (place.isCurrentLocation) {
                if (fixNanos > currentPlaceFixNanos) currentPlaceFixNanos = fixNanos
                notifyCurrent = true
            }
        }
        if (notifyCurrent) _currentPlaceVersion.value++
    }

    private fun sortOrderOf(db: SQLiteDatabase, id: String): Int? =
        db.rawQuery("SELECT sort_order FROM saved_locations WHERE id = ?", arrayOf(id))
            .use { if (it.moveToFirst()) it.getInt(0) else null }

    suspend fun deleteSnapshot(locationId: String) = withContext(Dispatchers.IO) {
        writableDatabase.delete("weather_snapshots", "location_id = ?", arrayOf(locationId))
    }

    suspend fun deleteDetails(keys: Set<String>) = withContext(Dispatchers.IO) {
        keys.forEach { writableDatabase.delete("detail_cache", "cache_key = ?", arrayOf(it)) }
    }

    /** Adds [waves] to the weather stored for a city, whoever has renewed that meanwhile. Nothing if it is gone. */
    suspend fun saveWaves(locationId: String, waves: WaveForecast) = withContext(Dispatchers.IO) {
        inTransaction { db ->
            val stored = readSnapshot(db, locationId) ?: return@inTransaction
            val next = stored.withNewestWaves(waves)
            if (next !== stored) writeSnapshot(next)
        }
    }

    private inline fun <T> inTransaction(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        db.beginTransaction()
        try {
            return block(db).also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    private fun writeSnapshot(snapshot: WeatherSnapshot) {
        val values = ContentValues().apply {
            put("location_id", snapshot.location.id)
            put("payload_json", json.encodeToString(WeatherSnapshot.serializer(), snapshot))
            put("fetched_at_ms", snapshot.fetchedAtEpochMs)
        }
        writableDatabase.insertWithOnConflict(
            "weather_snapshots",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    companion object {
        private const val DB_NAME = "pixel_weather_cache.db"
        private const val DB_VERSION = 2

        @Volatile
        private var instance: WeatherCacheDatabase? = null

        /** The shared instance; separate helpers on one file can block each other's writes. */
        fun get(context: Context): WeatherCacheDatabase = instance ?: synchronized(this) {
            instance ?: WeatherCacheDatabase(context).also { instance = it }
        }
    }
}

/** The statements that bring a database at [fromVersion] (0: empty) up to date without losing rows. */
internal fun schemaStatements(fromVersion: Int): List<String> = buildList {
    if (fromVersion < 1) {
        add(
            """
            CREATE TABLE IF NOT EXISTS saved_locations (
                id TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                sort_order INTEGER NOT NULL
            )
            """.trimIndent()
        )
        add(
            """
            CREATE TABLE IF NOT EXISTS weather_snapshots (
                location_id TEXT PRIMARY KEY,
                payload_json TEXT NOT NULL,
                fetched_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
    }
    if (fromVersion < 2) {
        add(
            """
            CREATE TABLE IF NOT EXISTS detail_cache (
                cache_key TEXT NOT NULL,
                kind TEXT NOT NULL,
                payload BLOB NOT NULL,
                saved_at_ms INTEGER NOT NULL,
                PRIMARY KEY (cache_key, kind)
            )
            """.trimIndent()
        )
    }
}

/** Drops week-old forecasts and keeps the climate history of the twelve most recently added places. */
internal fun pruneStatements(nowMs: Long): List<String> = listOf(
    "DELETE FROM detail_cache WHERE kind = 'detail' AND saved_at_ms < ${nowMs - 7 * 86_400_000L}",
    """
    DELETE FROM detail_cache WHERE cache_key IN (
        SELECT cache_key FROM detail_cache WHERE cache_key LIKE 'climate:%'
        GROUP BY cache_key ORDER BY MAX(saved_at_ms) DESC LIMIT -1 OFFSET 12
    )
    """.trimIndent()
)

/** The cities as [stored]. Only where nothing is stored yet, the first list, which is then to [store]. */
internal fun storedOrFirst(stored: List<SavedLocation>, store: (SavedLocation) -> Unit): List<SavedLocation> =
    stored.ifEmpty { DefaultLocations.initialList().onEach(store) }
