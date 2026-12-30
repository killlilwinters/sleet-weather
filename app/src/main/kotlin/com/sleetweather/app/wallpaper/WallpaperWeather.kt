package com.sleetweather.app.wallpaper

import android.content.Context
import com.sleetweather.app.CitySkyline
import com.sleetweather.app.skyline
import com.sleetweather.app.widget.Widgets
import com.sleetweather.app.zoneOf
import com.sleetweather.core.data.MoonAstronomy
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.data.isOtherPlaceFrom
import com.sleetweather.core.data.readAt
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.SeaLight
import kotlinx.coroutines.flow.first

/** Why there is no sea in a wallpaper that should have one. */
internal enum class SeaProblem {
    /** There is none near the city. */
    INLAND,

    /** Nobody knows how high the waves are now, or whether there are any. */
    UNKNOWN
}

/** The sea as it is now. */
internal data class SeaReading(val heightM: Float, val light: SeaLight)

/** All that a wallpaper shows at one moment. */
internal class WallpaperContent(
    val place: SavedLocation,
    val scene: WeatherSceneState,
    val skyline: CitySkyline?,
    val sea: SeaReading?,
    val seaProblem: SeaProblem?,
    val prefs: AppPreferences
)

/**
 * Reads what a wallpaper shows from what is stored, by the rules of the widgets. Nothing here touches the network.
 * What was read is kept until there is news, so waking up the screen only moves it on to the present.
 */
internal class WallpaperWeather(private val context: Context) {
    private val repository by lazy { WeatherRepository(context) }
    private var stored: Stored? = null

    private class Stored(val place: SavedLocation, val snapshot: WeatherSnapshot?, val prefs: AppPreferences)

    /** There is news: the next [read] looks again. */
    fun forget() {
        stored = null
    }

    /** [choice] of the moment, or by default what the user has chosen. */
    suspend fun read(choice: WallpaperChoice? = null, nowMs: Long = System.currentTimeMillis()): WallpaperContent {
        val saved = if (choice?.city == null) WeatherCacheDatabase.get(context).getSavedLocations() else emptyList()
        val wanted = choice ?: WallpaperStore(context).choice(saved)
        // Nothing chosen, or the location was turned off: then the sky of the time zone is all that is known
        val place = wanted.city
            ?: (if (WallpaperStore(context).hasChoice) null else WallpaperStore.defaultCity(saved))
            ?: DefaultLocations.initialList().first()
        val known = stored?.takeIf { it.place == place } ?: Stored(
            place = place,
            snapshot = if (!place.isLocated) null
            else Widgets.snapshotForWidget(context, place)?.takeIf { !it.location.isOtherPlaceFrom(place) },
            prefs = PreferencesRepository(context).preferences.first()
        ).also { stored = it }

        val shown = known.snapshot?.let { repository.withSkyOfNow(it).run { readAt(nowMs, astronomy, sunEvents) } }
            ?.takeIf { it.isLive }
            ?: repository.clearSky(place)
        val scene = shown.toSceneState()
        val wantsSea = wanted.scenery == WallpaperScenery.SEA
        val waves = known.snapshot?.waves
        val height = waves?.heightAt(nowMs / 1000)
        return WallpaperContent(
            place = place,
            scene = scene,
            skyline = if ((wanted.hasSkyline ?: known.prefs.cityLandmarks) && !wantsSea) place.skyline() else null,
            sea = if (wantsSea && height != null) SeaReading(height, light(shown, scene, nowMs / 1000)) else null,
            seaProblem = when {
                height != null -> null
                waves?.isCoastal == false -> SeaProblem.INLAND
                else -> SeaProblem.UNKNOWN
            },
            prefs = known.prefs
        ).let { WallpaperLab(context).change(it, wantsSea) }
    }

    private fun light(shown: WeatherSnapshot, scene: WeatherSceneState, nowSec: Long): SeaLight {
        val moon = MoonAstronomy(shown.location.latitude, shown.location.longitude, zoneOf(shown.location.timezoneId))
        return SeaLight.of(scene, moon.altitudeDeg(nowSec).toFloat(), moon.illumination(nowSec).toFloat())
    }
}
