package com.sleetweather.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle
import com.sleetweather.core.data.WeatherCacheDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Android knows a placed widget by the name of its provider: renaming or removing one takes the widgets
 * off people's home screens. The first three differ only in their default size, and every widget lays
 * itself out by the size it is given. The half-hourly system update redraws from the cache even when offline.
 */
abstract class PixelWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (Widgets.forecastCityIds(context).isNotEmpty()) WidgetWork.ensurePeriodic(context)
        inBackground {
            BackgroundLocationWatch.sync(context)
            WidgetWork.syncSchedule(context)
            Widgets.update(context, appWidgetIds)
            if (Widgets.needsFetch(context)) WidgetWork.refreshNow(context)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        Widgets.onWatched()
        // Not here: a finger that drags the edge sends one of these after another, and each waits for the last
        FilmReceiver.send(context, intArrayOf(appWidgetId))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val store = WidgetStore(context)
        store.remove(appWidgetIds)
        Widgets.forget(context, appWidgetIds)
        inBackground {
            BackgroundLocationWatch.sync(context)
            WidgetWork.syncSchedule(context)
            WeatherCacheDatabase.get(context).pruneWidgetSnapshots(store.activePinnedIds(Widgets.pinningIds(context)))
        }
    }

    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        val store = WidgetStore(context)
        store.move(oldWidgetIds, newWidgetIds)
        Widgets.forget(context, oldWidgetIds)
        inBackground {
            BackgroundLocationWatch.sync(context)
            WidgetWork.syncSchedule(context)
            WeatherCacheDatabase.get(context).pruneWidgetSnapshots(store.activePinnedIds(Widgets.pinningIds(context)))
        }
    }

    private fun inBackground(block: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }
}

class SmallWidgetProvider : PixelWidgetProvider()

class MediumWidgetProvider : PixelWidgetProvider()

class LargeWidgetProvider : PixelWidgetProvider()

class DailyWidgetProvider : PixelWidgetProvider()

class DetailsWidgetProvider : PixelWidgetProvider()

class TileWidgetProvider : PixelWidgetProvider()

class MoonWidgetProvider : PixelWidgetProvider()

class WavesWidgetProvider : PixelWidgetProvider()
