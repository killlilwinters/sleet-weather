package com.sleetweather.app.wallpaper

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.sleetweather.app.widget.WidgetStore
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
    /** The city's skyline at the foot of [WallpaperScenery.SKY]. */
    val hasSkyline: Boolean = false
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
        hasSkyline = prefs.getBoolean(SKYLINE, false)
    )

    fun set(choice: WallpaperChoice) {
        val city = choice.city ?: return
        widgets.setLocationId(ID, city.id)
        widgets.setPinnedPlace(ID, city.takeUnless { it.isCurrentLocation })
        prefs.edit {
            putString(SCENERY, choice.scenery.name)
            putBoolean(SKYLINE, choice.hasSkyline)
        }
    }

    companion object {
        /** Android's widgets have numbers from 1 on. */
        const val ID = -1_001
        private const val SCENERY = "scenery"
        private const val SKYLINE = "skyline"
    }
}
