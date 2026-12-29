package com.sleetweather.app.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation

/** Which city each placed widget shows, under its id as in every version, and how it looks. */
internal class WidgetStore(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.applicationContext.getSharedPreferences("pixel_widgets", Context.MODE_PRIVATE))

    fun locationId(widgetId: Int): String? = prefs.getString(widgetId.toString(), null)

    fun setLocationId(widgetId: Int, locationId: String) = prefs.edit { putString(widgetId.toString(), locationId) }

    /** Fixed city kept by this widget alone, outside the app's saved list, or null. */
    fun pinnedPlace(widgetId: Int): SavedLocation? = SavedLocation.decodeJson(prefs.getString(placeKey(widgetId), null))

    fun setPinnedPlace(widgetId: Int, place: SavedLocation?) = prefs.edit {
        if (place == null) remove(placeKey(widgetId)) else putString(placeKey(widgetId), place.encodeJson())
    }

    /** Resolves this widget's city from [saved], or from its own pinned place when not in the app's list. */
    fun resolveLocation(widgetId: Int, saved: List<SavedLocation>): SavedLocation? {
        val id = locationId(widgetId) ?: return null
        return saved.firstOrNull { it.id == id } ?: pinnedPlace(widgetId)?.takeIf { it.id == id }
    }

    /** True if any placed widget in [widgetIds] is set to "My Location". */
    fun hasMyLocationWidget(widgetIds: IntArray): Boolean =
        widgetIds.any { locationId(it) == DefaultLocations.MY_LOCATION_ID }

    /** All pinned widget places currently referenced by [widgetIds]. */
    fun pinnedPlaces(widgetIds: IntArray): List<SavedLocation> =
        widgetIds.asList().mapNotNull { id -> pinnedPlace(id)?.takeIf { it.id == locationId(id) } }

    /** Ids of widget-pinned places currently used by [widgetIds]. */
    fun activePinnedIds(widgetIds: IntArray): Set<String> =
        pinnedPlaces(widgetIds).mapTo(HashSet()) { it.id }

    fun settings(widgetId: Int): WidgetSettings = WidgetSettings.decode(prefs.getString(lookKey(widgetId), null))

    fun setSettings(widgetId: Int, settings: WidgetSettings) = prefs.edit { putString(lookKey(widgetId), settings.encode()) }

    /** See [WidgetSettings.isAnimated]. */
    fun isAnimated(widgetId: Int, kind: WidgetKind): Boolean = kind.canMove && settings(widgetId).isAnimated(kind)

    /** What the film on a widget was shown under, or null when it shows a still picture. */
    fun filmStamp(widgetId: Int): String? = prefs.getString(filmKey(widgetId), null)

    fun setFilmStamp(widgetId: Int, stamp: String?) = prefs.edit { putString(filmKey(widgetId), stamp) }

    /** What the pictures in the widget picker were made of, see [WidgetPickerPreviews]. */
    var previewStamp: Int
        get() = prefs.getInt(PREVIEWS, 0)
        set(value) = prefs.edit { putInt(PREVIEWS, value) }

    fun remove(widgetIds: IntArray) = prefs.edit {
        widgetIds.forEach {
            remove(it.toString())
            remove(lookKey(it))
            remove(filmKey(it))
            remove(placeKey(it))
        }
    }

    fun move(oldIds: IntArray, newIds: IntArray) {
        val cities = oldIds.map(::locationId)
        val looks = oldIds.map { prefs.getString(lookKey(it), null) }
        val places = oldIds.map { prefs.getString(placeKey(it), null) }
        prefs.edit {
            oldIds.forEach {
                remove(it.toString())
                remove(lookKey(it))
                remove(filmKey(it))
                remove(placeKey(it))
            }
            newIds.forEachIndexed { index, id ->
                cities.getOrNull(index)?.let { putString(id.toString(), it) }
                looks.getOrNull(index)?.let { putString(lookKey(id), it) }
                places.getOrNull(index)?.let { putString(placeKey(id), it) }
            }
        }
    }

    private fun lookKey(widgetId: Int) = "$widgetId.look"

    private fun filmKey(widgetId: Int) = "$widgetId.film"

    private fun placeKey(widgetId: Int) = "$widgetId.place"

    private companion object {
        const val PREVIEWS = "previews"
    }
}
