package com.sleetweather.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.sleetweather.app.ObeyVibrations
import com.sleetweather.app.accessibilityStyle
import com.sleetweather.app.detail.LocalGlassTint
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.rememberAnimatorDurationScale
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.designsystem.PixelWeatherTheme
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import java.time.ZoneId

/** What the setup of a widget and that of the wallpaper have in common beside their [SetupScreen]. */
@Composable
internal fun SetupStyle(prefs: AppPreferences, content: @Composable () -> Unit) {
    val accessibility = accessibilityStyle(prefs, rememberAnimatorDurationScale())
    ObeyVibrations(prefs.vibrations)
    PixelWeatherTheme(typographyMode = prefs.typographyMode, increaseContrast = accessibility.increaseContrast) {
        CompositionLocalProvider(
            LocalAccessibilityStyle provides accessibility,
            LocalPixelCell provides prefs.pixelSizePx,
            LocalGlassTint provides prefs.tintAmount,
            content = content
        )
    }
}

/** "My Location" was chosen and is allowed, so it belongs to the cities of the app. */
internal suspend fun ensureHereInSavedList(context: Context) {
    val repo = WeatherRepository(context)
    val saved = repo.getSavedLocations()
    if (saved.none { it.isCurrentLocation }) repo.saveLocationList(LocationList.withHere(saved, ZoneId.systemDefault().id))
}
