package com.sleetweather.app.wallpaper

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.sleetweather.app.widget.WidgetStore
import com.sleetweather.app.widget.widgetPlaceId
import com.sleetweather.core.model.SavedLocation

/** What is behind the home screen. The names are stored. */
internal enum class WallpaperScenery {
    /** The sky of the city, as on its page. */
    SKY,

    /** The same sky over the sea of the Waves widget. */
    SEA;

    companion object {
        fun of(stored: String?): WallpaperScenery = entries.firstOrNull { it.name == stored } ?: SKY
    }
}

/** How the user wants the wallpaper. [city] is null as long as nothing was chosen. */
internal data class WallpaperChoice(
    val city: SavedLocation?,
    val scenery: WallpaperScenery = WallpaperScenery.SKY,
    /** The city's skyline at the foot of [WallpaperScenery.SKY]. Null is as in the app: City Landmarks says it. */
    val hasSkyline: Boolean? = null
)

/**
 * The one choice for the home screen and the lock screen. The city is kept where the widgets keep theirs,
 * as that of a widget with a number that Android gives to none, so all that the widgets know about cities is
 * true for the wallpaper too. In contrast to them it always keeps the whole place: one that the user
 * removes from the list stays in the wallpaper, which could not say that it is gone.
 */
internal class WallpaperStore(private val widgets: WidgetStore, private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        WidgetStore(context),
        context.applicationContext.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
    )

    val hasChoice: Boolean get() = widgets.locationId(ID) != null

    /** [saved] are the cities of the app. A place it has moved to counts, and not the one that was stored here. */
    fun choice(saved: List<SavedLocation>) = WallpaperChoice(
        city = widgets.resolveLocation(ID, saved),
        scenery = WallpaperScenery.of(prefs.getString(SCENERY, null)),
        hasSkyline = if (prefs.contains(SKYLINE)) prefs.getBoolean(SKYLINE, false) else null
    )

    fun set(choice: WallpaperChoice) {
        val city = choice.city ?: return
        widgets.setLocationId(ID, city.id)
        widgets.setPinnedPlace(ID, city.takeUnless { it.isCurrentLocation })
        prefs.edit {
            putString(SCENERY, choice.scenery.name)
            choice.hasSkyline?.let { putBoolean(SKYLINE, it) }
        }
    }

    /**
     * To be called with the cities of the app. One that was taken off its list stays in the wallpaper as a place of
     * its own, whose forecast is kept as that of a widget's place. True if that has just happened.
     */
    fun settle(saved: List<SavedLocation>): Boolean {
        val city = widgets.pinnedPlace(ID)?.takeIf { it.id == widgets.locationId(ID) } ?: return false
        if (city.isWidgetPlace || saved.isEmpty() || saved.any { it.id == city.id }) return false
        val own = city.copy(id = widgetPlaceId(city))
        widgets.setLocationId(ID, own.id)
        widgets.setPinnedPlace(ID, own)
        return true
    }

    companion object {
        /** Android's widgets have numbers from 1 on. */
        const val ID = -1_001
        /** For whoever sets the wallpaper without having chosen: where the user is, or the first city. */
        fun defaultCity(saved: List<SavedLocation>): SavedLocation? =
            saved.firstOrNull { it.isCurrentLocation && it.isLocated } ?: saved.filter { it.isLocated }.minByOrNull { it.sortOrder }

        private const val SCENERY = "scenery"
        private const val SKYLINE = "skyline"
    }
}
