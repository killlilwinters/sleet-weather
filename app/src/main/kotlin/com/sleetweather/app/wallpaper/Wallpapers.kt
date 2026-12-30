package com.sleetweather.app.wallpaper

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the rest of the app has to know about the live wallpaper. */
internal object Wallpapers {
    private val _news = MutableStateFlow(0)

    /** Counts up whenever something a wallpaper shows may have changed. It runs in the process of the app. */
    val news = _news.asStateFlow()

    /** New weather, another place, other settings. Costs nothing while no wallpaper is on the screen. */
    fun tell() {
        _news.value++
    }

    fun component(context: Context) = ComponentName(context, SleetWallpaperService::class.java)

    /** Whether Sleet is behind the home screen or the lock screen. */
    fun isInUse(context: Context): Boolean {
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
