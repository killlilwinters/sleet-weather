package com.sparkweather.app.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.sparkweather.app.RequestHold
import com.sparkweather.core.data.RefreshGate
import com.sparkweather.core.data.WeatherCacheDatabase
import com.sparkweather.core.data.WeatherRepository
import com.sparkweather.core.data.isAwayFrom
import com.sparkweather.core.model.SavedLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

private const val PeriodicName = "widget-refresh"
private const val NowName = "widget-refresh-now"
private const val FilmName = "widget-film"
private const val FilmAfterAllName = "widget-film-after-all"

/** Longer than the films take that somebody waits for, on most phones. */
private const val AfterAllSeconds = 30L
private const val IsAsked = "asked"

/** The app and the worker share the cache, so anything younger than this is not fetched again. */
private const val FreshForMs = 25 * 60_000L

/** Fetches the cities that placed widgets show, then redraws them. */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val ids = Widgets.idsWithForecast(context)
        if (ids.isEmpty()) {
            WidgetWork.cancel(context)
            return Result.success()
        }
        val cache = WeatherCacheDatabase.get(context)
        val repository = WeatherRepository(context)
        val store = WidgetStore(context)
        val cityIds = ids.map(store::locationId).toSet()
        var failed = false
        // The current location uses the coordinates the app last saved: no background location.
        val cities = cache.getSavedLocations().filter { it.id in cityIds && it.isLocated }
        cities.forEach { location ->
            val snapshot = cache.getSnapshot(location.id)
            val fresh = snapshot != null && !snapshot.location.isAwayFrom(location) &&
                System.currentTimeMillis() - snapshot.fetchedAtEpochMs < FreshForMs
            if (!fresh && !fetch(repository, location)) failed = true
        }
        Widgets.update(context, ids)
        // Only now, as the weather never waits for the server of the waves
        val gotWaves = cities.map { location ->
            val stored = cache.getSnapshot(location.id) ?: return@map false
            repository.refreshWaves(location).let { it != null && it != stored.waves }
        }
        if (true in gotWaves) Widgets.update(context, ids)
        // A periodic run just waits for its next turn; a one-off has no other.
        return if (failed && NowName in tags && runAttemptCount < 3) Result.retry() else Result.success()
    }

    /**
     * As in the app, nothing is asked while the server or a failure says to wait, unless somebody has just
     * set up the widget. The gate is that of the app, so each knows what the other has been told.
     */
    private suspend fun fetch(repository: WeatherRepository, location: SavedLocation): Boolean =
        withContext(Dispatchers.Main) {
            RequestHold.restore(applicationContext)
            val gate = RefreshGate.ofThisRun
            val isAsked = inputData.getBoolean(IsAsked, false) && runAttemptCount == 0
            if (gate.isAsking(location.id)) return@withContext true
            if (!isAsked && gate.isHeld(location.id, System.currentTimeMillis())) return@withContext false
            gate.started(location.id)
            try {
                repository.refresh(location)
                    .onSuccess { gate.succeeded(location.id) }
                    .onFailure { gate.failed(location.id, it, System.currentTimeMillis()) }
                    .isSuccess
            } finally {
                gate.ended(location.id)
            }
        }
}

/**
 * Makes the films of widgets that move, from what is stored. Nothing plans it: it follows an update that
 * found a widget whose film is no longer right, while the phone is awake for that anyway.
 */
class WidgetFilmWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Widgets.update(applicationContext, Widgets.idsThatMove(applicationContext), Widgets.UNTIL_READY)
        return Result.success()
    }
}

/** Scheduled only while a widget is placed. WorkManager restores it after a reboot. */
internal object WidgetWork {
    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(online)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PeriodicName, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** [isAsked]: somebody has just set up a widget, which waits for no earlier refusal. */
    fun refreshNow(context: Context, isAsked: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setConstraints(online)
            .setInputData(workDataOf(IsAsked to isAsked))
            .addTag(NowName)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NowName, ExistingWorkPolicy.REPLACE, request)
    }

    /** @param isUrgent somebody has just placed or changed the widget and looks at it. */
    fun film(context: Context, isUrgent: Boolean) {
        // Whatever is under way is gone on with, see [WidgetStudio.Making]
        if (isUrgent) {
            FilmReceiver.send(context)
            // A message is gone with the app, should Android end it, as it does on a full phone that has just started
            val afterAll = OneTimeWorkRequestBuilder<WidgetFilmWorker>().setInitialDelay(AfterAllSeconds, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(FilmAfterAllName, ExistingWorkPolicy.KEEP, afterAll)
            return
        }
        val request = OneTimeWorkRequestBuilder<WidgetFilmWorker>()
            // The setup screen that asks for it is gone by then, and need not be spared
            .setInitialDelay(1, TimeUnit.SECONDS)
            .build()
        // One that is under way may have begun with older weather, so this one comes after it
        WorkManager.getInstance(context).enqueueUniqueWork(FilmName, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** All that somebody waited for is there. */
    fun filmsDone(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(FilmAfterAllName)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PeriodicName)
        WorkManager.getInstance(context).cancelUniqueWork(NowName)
    }
}
