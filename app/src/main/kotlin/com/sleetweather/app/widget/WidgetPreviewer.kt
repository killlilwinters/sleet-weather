package com.sleetweather.app.widget

import android.content.Context
import android.util.SizeF
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import com.sleetweather.app.ContextStrings
import com.sleetweather.app.R
import com.sleetweather.app.detail.unitFormat
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.SavedLocation

/**
 * Makes the very views a launcher would get, for a widget that is still being set up. Off the main thread.
 * @param sizes the one that is shown, and then those that share its film, as the widget takes that over.
 */
internal class WidgetPreviewer(
    private val widgetId: Int,
    private val context: Context,
    prefs: AppPreferences,
    private val kind: WidgetKind,
    private val sizes: List<SizeF>,
    @param:LayoutRes private val frame: Int = R.layout.widget_frame
) {
    private val size = sizes.first()
    private val units = prefs.unitFormat(ContextStrings(context))
    private val classic by lazy { WidgetRenderer(context, units) }
    private val studio by lazy { WidgetStudio(context, prefs, units) }

    /** The widget standing still, and whether it is going to move. */
    suspend fun still(location: SavedLocation, settings: WidgetSettings): Pair<RemoteViews, Boolean> {
        val look = settings.look(kind) ?: return Widgets.classicPreview(context, classic, location, size, units, frame) to false
        val items = settings.items(kind)
        val subject = subject(location, items)
        val isMoving = studio.isMoving(kind, subject, settings)
        // Exactly what will begin to move
        return studio.views(kind, subject, look, items, size, click = null, if (isMoving) sizes else listOf(size), frame = frame) to isMoving
    }

    /** The same with its film, or null for a widget that stands still or once [isWanted] says no. */
    suspend fun moving(location: SavedLocation, settings: WidgetSettings, isWanted: () -> Boolean): RemoteViews? {
        val look = settings.look(kind) ?: return null
        val items = settings.items(kind)
        val subject = subject(location, items)
        if (!studio.isMoving(kind, subject, settings)) return null
        // Here in front the phone's fast cores work on it, so the widget takes it over as far as it has come
        val making = Widgets.films.getOrPut(FilmKey(widgetId, studio.filmContent(kind, subject, items, settings), sizes.toSet())) {
            studio.making(kind, subject, look, items, sizes) ?: return null
        }
        making.goOn(isUrgent = { true }, isWanted)
        val reel = making.reel ?: return null
        val edge = reel.edges.first { it.size == size.dp() }
        return reel.views(context, edge, look.material == WidgetMaterial.TINTED, describeWidget(kind, subject, items, units), click = null)
    }

    private suspend fun subject(location: SavedLocation, items: List<TileMetric>): WidgetSubject =
        Widgets.problem(context, location.id, location, units.strings)?.let { WidgetSubject.Message(it.title, it.detail) }
            ?: studio.subject(kind, items, location)
}
