package com.sleetweather.app.wallpaper

import android.app.WallpaperColors
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import com.sleetweather.app.BuildConfig
import com.sleetweather.app.widget.BackgroundLocationWatch
import com.sleetweather.app.widget.WidgetStudio
import com.sleetweather.app.widget.WidgetWork
import com.sleetweather.app.widget.Widgets
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.shaders.StarCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The city's living sky or sea behind the home screen and the lock screen. Android stores its name with the
 * wallpaper: renaming it takes the wallpaper off people's phones.
 *
 * Several of its engines may exist at once, such as the one in use and the one Android shows before it asks
 * where to put it. Each has everything of its own, and only the one that is seen does anything.
 */
class SleetWallpaperService : WallpaperService() {
    private val onLab = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = WallpaperLab(context).obey(intent)
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.HAS_DISPLAY_LAB) registerReceiver(onLab, IntentFilter(WallpaperLab.ACTION), RECEIVER_EXPORTED)
    }

    override fun onDestroy() {
        if (BuildConfig.HAS_DISPLAY_LAB) unregisterReceiver(onLab)
        super.onDestroy()
    }

    override fun onCreateEngine(): Engine = SkyEngine()

    private inner class SkyEngine : Engine() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val weather = WallpaperWeather(applicationContext)
        private val player = WallpaperPlayer(applicationContext, onSea = ::onSea)
        private var following: Job? = null
        private var shown: WallpaperContent? = null
        private var colors: WallpaperTones? = null
        private var seaTone = 0
        private var isOutdated = true
        private var isCounted = false

        /** Told only while the wallpaper is seen: whoever is not seen asks again when it is. */
        private val onPowerSave = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                scope.launch { read() }
            }
        }

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            setTouchEventsEnabled(false)
            setOffsetNotificationsEnabled(true)
            scope.launch {
                Wallpapers.news.drop(1).collect {
                    isOutdated = true
                    if (isVisible) read()
                }
            }
            if (isPreview) return
            isCounted = true
            Wallpapers.hasBegun()
            scope.launch(Dispatchers.Default) {
                val saved = WeatherCacheDatabase.get(applicationContext).getSavedLocations()
                val store = WallpaperStore(applicationContext)
                // Set in Android's own list, where nobody has asked for a city
                if (!store.hasChoice) WallpaperStore.defaultCity(saved)?.let { store.set(WallpaperChoice(it)) }
                store.settle(saved)
                // The same half-hourly look at the weather as for a widget, and the same way to follow the phone
                BackgroundLocationWatch.sync(applicationContext)
                WidgetWork.syncSchedule(applicationContext)
                if (Widgets.needsFetch(applicationContext)) WidgetWork.refreshNow(applicationContext)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            following?.cancel()
            following = null
            player.setVisible(visible)
            if (!visible) {
                runCatching { unregisterReceiver(onPowerSave) }
                return
            }
            registerReceiver(onPowerSave, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            following = scope.launch {
                while (true) {
                    read()
                    // The sun moves on, and so does the hour of the forecast
                    delay(READ_AGAIN_MS)
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            player.attach(holder.surface, width, height)
        }

        /** Android waits for the first picture here, and shows none of the empty surface. */
        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            if (shown == null) runBlocking { withTimeoutOrNull(FIRST_READ_MS) { withContext(Dispatchers.Default) { weather.read() } } }?.let(::show)
            player.drawNow()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            player.detach()
            super.onSurfaceDestroyed(holder)
        }

        override fun onOffsetsChanged(xOffset: Float, yOffset: Float, xStep: Float, yStep: Float, xPixels: Int, yPixels: Int) {
            // A launcher with one page, or one that does not tell
            player.setPage(if (xStep <= 0f || xStep > 1f) WallpaperLayout.MIDDLE else xOffset)
        }

        override fun onComputeColors(): WallpaperColors? = colors?.colors

        override fun onDestroy() {
            scope.cancel()
            runCatching { unregisterReceiver(onPowerSave) }
            player.detach()
            if (isCounted) {
                Wallpapers.hasEnded()
                // Another wallpaper, or only another engine: whoever is left says whether anything is still to be asked for
                val app = applicationContext
                CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
                    BackgroundLocationWatch.sync(app)
                    WidgetWork.syncSchedule(app)
                }
            }
            super.onDestroy()
        }

        private suspend fun read() {
            val content = withContext(Dispatchers.Default) {
                StarCatalog.load()
                if (isOutdated) weather.forget()
                isOutdated = false
                weather.read()
            }
            show(content)
        }

        private fun show(content: WallpaperContent) {
            shown = content
            player.show(content, mayMove = WidgetStudio.mayMove(applicationContext, content.prefs))
            tellColors(content)
        }

        private fun onSea(tone: Int) {
            seaTone = tone
            shown?.let(::tellColors)
        }

        /** The phone takes its own colors from these, so they change with the kind of sky and not with every cloud. */
        private fun tellColors(content: WallpaperContent) {
            val tones = WallpaperTones.of(content, seaTone)
            if (tones.kind == colors?.kind) return
            colors = tones
            notifyColorsChanged()
        }
    }

    private companion object {
        const val READ_AGAIN_MS = 5 * 60_000L

        /** On the main thread of a process that has just been started for this. */
        const val FIRST_READ_MS = 1_500L
    }
}
