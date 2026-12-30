package com.sleetweather.app.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.sleetweather.app.widget.WidgetWork
import com.sleetweather.core.model.SavedLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** What the rest of the app has to know about the live wallpaper. */
internal object Wallpapers {
    private val _news = MutableStateFlow(0)

    /** Counts up whenever something a wallpaper shows may have changed. It runs in the process of the app. */
    val news = _news.asStateFlow()

    /** New weather, another place, other settings. Costs nothing while no wallpaper is on the screen. */
    fun tell() {
        _news.value++
    }

    /** How many engines there are that Android has not only made for a preview. */
    private var running = 0

    fun hasBegun() {
        running++
    }

    fun hasEnded() {
        running--
    }

    /** The app's cities, weather or settings have changed. */
    suspend fun follow(context: Context, saved: List<SavedLocation>) {
        val isAlone = withContext(Dispatchers.Default) { WallpaperStore(context).settle(saved) && isInUse(context) }
        // Its forecast has gone with the city
        if (isAlone) WidgetWork.refreshNow(context)
        tell()
    }

    fun isSupported(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER) && WallpaperManager.getInstance(context).isSetWallpaperAllowed

    fun component(context: Context) = ComponentName(context, SleetWallpaperService::class.java)

    /** Whether Sleet is behind the home screen or the lock screen. */
    fun isInUse(context: Context): Boolean {
        if (running > 0) return true
        val manager = WallpaperManager.getInstance(context)
        fun isOurs(find: () -> android.app.WallpaperInfo?) = runCatching { find()?.component == component(context) }.getOrDefault(false)
        if (isOurs { manager.wallpaperInfo }) return true
        // Before Android 14 a live wallpaper is always on both
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            isOurs { manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK) }
    }

    /** Android's own screen, which shows the wallpaper and asks where to put it. */
    fun askAndroid(context: Context): Intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(context))
}
