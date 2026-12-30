package com.sleetweather.app.wallpaper

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.sleetweather.app.BuildConfig
import com.sleetweather.app.LabChip
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.shaders.SeaLight

/**
 * The part of the Display Lab for the live wallpaper: any weather and any sea behind the home screen, to be looked at
 * where it will be. It is stored, since the home screen is seen only after the app has been left. English on purpose.
 */
internal class WallpaperLab(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)

    var weather: WeatherCondition?
        get() = prefs.getString(WEATHER, null)?.let { name -> WeatherCondition.entries.firstOrNull { it.name == name } }
        set(value) = prefs.edit { putString(WEATHER, value?.name) }

    /** Meters, or below 0 for those of the forecast. */
    var waves: Float
        get() = prefs.getFloat(WAVES, -1f)
        set(value) = prefs.edit { putFloat(WAVES, value) }

    /** [content] with what the lab wants in it. */
    fun change(content: WallpaperContent, wantsSea: Boolean): WallpaperContent {
        if (!BuildConfig.HAS_DISPLAY_LAB) return content
        val weather = weather
        val waves = waves.takeIf { it >= 0f }
        if (weather == null && waves == null) return content
        val scene = weather?.toSceneState(moonPhase = content.scene.moonPhase)?.copy(seenFrom = content.scene.seenFrom, dayProgress = if (weather == WeatherCondition.SUNSET) 0.96f else 0.35f)
            ?: content.scene
        val height = waves ?: content.sea?.heightM
        val light = if (weather == null && content.sea != null) content.sea.light else SeaLight.of(scene, MOON_DEG, MOON_LIT)
        return WallpaperContent(
            content.place, scene, content.skyline,
            sea = if (wantsSea && height != null) SeaReading(height, light) else null,
            seaProblem = if (height != null) null else content.seaProblem,
            prefs = content.prefs
        )
    }

    /**
     * The same from a computer, for films of one scene after another:
     * `adb shell am broadcast -a com.sleetweather.app.LAB_WALLPAPER -p com.sleetweather.app --es weather SNOW --ef waves 2.5 --es scenery SEA --ez skyline true`
     */
    fun obey(intent: Intent) {
        weather = intent.getStringExtra("weather")?.let { name -> WeatherCondition.entries.firstOrNull { it.name == name } }
        waves = intent.getFloatExtra("waves", -1f)
        prefs.edit {
            intent.getStringExtra("scenery")?.let { putString("scenery", it) }
            if (intent.hasExtra("skyline")) putBoolean("skyline", intent.getBooleanExtra("skyline", false))
        }
        Wallpapers.tell()
    }

    companion object {
        /** Only builds with the Display Lab listen to it. */
        const val ACTION = "com.sleetweather.app.LAB_WALLPAPER"
        private const val WEATHER = "lab_weather"
        private const val WAVES = "lab_waves"
        private const val MOON_DEG = 14f
        private const val MOON_LIT = 0.9f
    }
}

@Composable
internal fun LabWallpaperSection() {
    val context = LocalContext.current
    val lab = remember { WallpaperLab(context) }
    var weather by remember { mutableStateOf(lab.weather) }
    var waves by remember { mutableStateOf(lab.waves) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = "Live wallpaper: weather and waves", style = PixelTheme.typography.caption)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(listOf<WeatherCondition?>(null) + WeatherCondition.entries, key = { it?.name ?: "live" }) { item ->
                LabChip(item?.displayName ?: "Forecast", active = weather == item, onClick = {
                    weather = item
                    lab.weather = item
                    Wallpapers.tell()
                })
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            items(listOf(-1f, 0.2f, 1f, 2.5f, 5f), key = { it }) { item ->
                LabChip(if (item < 0f) "Forecast" else "$item m", active = waves == item, onClick = {
                    waves = item
                    lab.waves = item
                    Wallpapers.tell()
                })
            }
        }
    }
}
