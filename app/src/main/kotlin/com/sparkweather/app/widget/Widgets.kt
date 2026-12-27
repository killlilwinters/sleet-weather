package com.sparkweather.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.net.toUri
import com.sparkweather.app.AppStrings
import com.sparkweather.app.ContextStrings
import com.sparkweather.app.MainActivity
import com.sparkweather.app.R
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.detail.unitFormat
import com.sparkweather.app.displayLocationName
import com.sparkweather.core.data.DeviceLocationProvider
import com.sparkweather.core.data.PreferencesRepository
import com.sparkweather.core.data.SunCalcService
import com.sparkweather.core.data.WeatherCacheDatabase
import com.sparkweather.core.data.isAwayFrom
import com.sparkweather.core.data.withWavesOf
import com.sparkweather.core.model.DefaultLocations
import com.sparkweather.core.model.SavedLocation
import com.sparkweather.core.model.WeatherSnapshot
import com.sparkweather.core.model.formatTemp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Draws the placed widgets from the app's own cache. Nothing here touches the network. */
internal object Widgets {
    private const val TAG = "PixelWidgets"
    private const val TABLET_DP = 600

    /** For a foldable of whose sizes some are there twice. A widget can hold sixteen. */
    private const val MOST_SIZES = 8
    private const val MOST_CLASSIC_SIZES = 4
    private const val WATCHED_MS = 60_000L

    /** For [update]: whoever calls it has all the time a film takes. */
    const val UNTIL_READY = Long.MAX_VALUE
    private val lock = Mutex()

    /**
     * The film each widget should have and does not have yet. One that was begun for something else is no
     * longer wanted, and one that Android has interrupted is gone on with from here.
     */
    private val wantedFilms = ConcurrentHashMap<Int, Film>()

    /** Those made lately, also for the preview of the setup screen. */
    val films = FilmShelf<WidgetStudio.Making>(bytes = { it.heldBytes })

    /**
     * Since when the user waits for the film of a widget they have just placed or resized. Only such a one
     * says that it is being made. Kept nowhere else: after a start of the phone or of the app nobody waits.
     */
    private val awaited = ConcurrentHashMap<Int, Long>()

    /** To be called when the user has set up the widget. That it was resized is seen when it is drawn. */
    fun await(id: Int) {
        awaited[id] = SystemClock.elapsedRealtime()
    }

    private fun isAwaited(id: Int) = awaited[id]?.let { SystemClock.elapsedRealtime() - it < WATCHED_MS } == true

    /** Until when somebody is likely to look at a widget and wait for it to move. */
    @Volatile
    private var watchedUntilMs = 0L
    private val isWatched get() = SystemClock.elapsedRealtime() < watchedUntilMs

    /** To be called when the user has placed, changed or resized a widget. The forecast may come only after that. */
    fun onWatched() {
        watchedUntilMs = SystemClock.elapsedRealtime() + WATCHED_MS
    }

    /** Whatever else changes, the names of these classes and that they are here must not. */
    val providers = listOf(
        SmallWidgetProvider::class.java to WidgetKind.FORECAST,
        MediumWidgetProvider::class.java to WidgetKind.FORECAST,
        LargeWidgetProvider::class.java to WidgetKind.FORECAST,
        DailyWidgetProvider::class.java to WidgetKind.DAILY,
        DetailsWidgetProvider::class.java to WidgetKind.DETAILS,
        TileWidgetProvider::class.java to WidgetKind.TILE,
        MoonWidgetProvider::class.java to WidgetKind.MOON,
        WavesWidgetProvider::class.java to WidgetKind.WAVES
    )

    fun placedIds(context: Context): IntArray = placed(context) { true }

    /** The Moon is worked out on the phone, so its widgets need nothing from any server. */
    fun idsWithForecast(context: Context): IntArray = placed(context) { it != WidgetKind.MOON }

    fun idsThatMove(context: Context): IntArray = placed(context) { it == WidgetKind.WAVES }

    private fun placed(context: Context, isWanted: (WidgetKind) -> Boolean): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        return providers.filter { isWanted(it.second) }
            .flatMap { manager.getAppWidgetIds(ComponentName(context, it.first)).asList() }.toIntArray()
    }

    fun kindOf(context: Context, id: Int): WidgetKind {
        val name = AppWidgetManager.getInstance(context)?.getAppWidgetInfo(id)?.provider?.className
        return providers.firstOrNull { it.first.name == name }?.second ?: WidgetKind.FORECAST
    }

    /** Stops whatever is being made for widgets that are gone. */
    fun forget(ids: IntArray) = ids.forEach {
        wantedFilms.remove(it)
        awaited.remove(it)
        films.forget(it)
    }

    suspend fun updateAll(context: Context) = update(context, placedIds(context))

    /**
     * Draws the widgets with these [ids]. A film takes seconds, which is more than some callers have, so they
     * say for how long they can work: [filmMs]. For the films that are left then, somebody else is sent for,
     * and meanwhile a widget goes on with the film it has, or shows a still picture.
     */
    suspend fun update(context: Context, ids: IntArray, filmMs: Long = 0L) = withContext(Dispatchers.Default) {
        if (ids.isEmpty()) return@withContext
        val started = SystemClock.elapsedRealtime()
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return@withContext
        val films = ArrayList<Film>()
        lock.withLock {
            val locations = WeatherCacheDatabase.get(app).getSavedLocations()
            val prefs = PreferencesRepository(app).preferences.first()
            val units = prefs.unitFormat(ContextStrings(app))
            val renderer = WidgetRenderer(app, units)
            val studio by lazy { WidgetStudio(app, prefs, units) }
            val store = WidgetStore(app)
            ids.forEach { id ->
                runCatching {
                    val kind = kindOf(app, id)
                    val settings = store.settings(id)
                    val look = settings.look(kind)
                    if (look == null) draw(app, manager, renderer, id, locations, units)
                    else draw(app, manager, studio, id, kind, look, settings, locations)?.let { films += it }
                }
                    .onFailure { Log.w(TAG, "Widget $id not drawn", it) }
            }
        }
        if (films.isEmpty()) return@withContext
        fun hasTime() = SystemClock.elapsedRealtime() - started < filmMs
        // Somebody may resize it while this is at work, and Android tells that only once this is done
        fun isWanted(film: Film) = wantedFilms[film.id] === film && film.fits()
        // Without the lock, or whoever has a few pictures to draw would wait for seconds
        val job = currentCoroutineContext().job
        if (filmMs > 0L) films.forEach { film ->
            runCatching {
                fun mayGoOn() = job.isActive && hasTime() && isWanted(film)
                // Setting it up takes a while too
                if (!mayGoOn()) return@runCatching
                val views = film.make(::mayGoOn) ?: return@runCatching
                lock.withLock {
                    if (!wantedFilms.remove(film.id, film)) return@withLock
                    film.show(views)
                    awaited.remove(film.id)
                }
            }.onFailure {
                job.ensureActive()
                Log.w(TAG, "No film", it)
                lock.withLock {
                    if (!wantedFilms.remove(film.id, film)) return@withLock
                    awaited.remove(film.id)
                    if (film.hasSign) film.giveUp()
                }
            }
            job.ensureActive()
        }
        if (filmMs != UNTIL_READY && films.any(::isWanted)) WidgetWork.film(app, isWatched)
    }

    /** True when a placed widget's city has nothing cached, or the cache is for a place it has left. */
    suspend fun needsFetch(context: Context): Boolean {
        val locations = WeatherCacheDatabase.get(context).getSavedLocations()
        val store = WidgetStore(context)
        return idsWithForecast(context).any { id ->
            val location = locations.firstOrNull { it.id == store.locationId(id) && it.isLocated } ?: return@any false
            val snapshot = WeatherCacheDatabase.get(context).getSnapshot(location.id)
            snapshot == null || snapshot.location.isAwayFrom(location)
        }
    }

    private suspend fun draw(
        context: Context,
        manager: AppWidgetManager,
        renderer: WidgetRenderer,
        id: Int,
        locations: List<SavedLocation>,
        units: UnitFormat
    ) {
        val strings = units.strings
        val cityId = WidgetStore(context).locationId(id)
        val location = locations.firstOrNull { it.id == cityId }
        val content = content(context, cityId, location, strings)
        val click = if (cityId == null || isGone(cityId, location)) configureIntent(context, id) else openAppIntent(context, id, cityId)
        val description = describeWidget(content, units)
        val density = context.resources.displayMetrics.density
        val cellPx = density.roundToInt().coerceAtLeast(2)

        val views = sizes(manager.getAppWidgetOptions(id), MOST_CLASSIC_SIZES).associateWith { size ->
            val width = (size.width * density).roundToInt()
            val height = (size.height * density).roundToInt()
            val image = renderer.encode(content, width, height, cellPx, units.useFahrenheit)
            Log.i(TAG, "Widget $id ${width}x$height px, payload ${image.size} bytes")
            RemoteViews(context.packageName, R.layout.widget_frame).apply {
                setImageViewIcon(R.id.widget_image, Icon.createWithData(image, 0, image.size))
                setContentDescription(R.id.widget_image, description)
                setOnClickPendingIntent(R.id.widget_root, click)
            }
        }
        manager.updateAppWidget(id, views.values.singleOrNull() ?: RemoteViews(views))
    }

    /** The drawing of version 1.2 for the preview of the setup screen, where nothing is to be tapped. */
    suspend fun classicPreview(context: Context, renderer: WidgetRenderer, location: SavedLocation, size: SizeF, units: UnitFormat): RemoteViews {
        val density = context.resources.displayMetrics.density
        val content = content(context, location.id, location, units.strings)
        val image = renderer.encode(
            content, (size.width * density).roundToInt(), (size.height * density).roundToInt(),
            density.roundToInt().coerceAtLeast(2), units.useFahrenheit
        )
        return RemoteViews(context.packageName, R.layout.widget_frame).apply {
            setImageViewIcon(R.id.widget_image, Icon.createWithData(image, 0, image.size))
        }
    }

    /** The size a placed widget has on an upright phone, in dp, and then those that share its film. */
    fun uprightSizes(context: Context, id: Int): List<SizeF> {
        val options = AppWidgetManager.getInstance(context)?.getAppWidgetOptions(id) ?: Bundle()
        val sizes = sizes(options, MOST_SIZES)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
        // Only for the preview: which of several that are nearly alike makes no difference
        val upright = sizes.minBy { hypot(it.width - width, it.height - height) }
        val together = moving(context, sizes).firstOrNull { upright in it }.orEmpty()
        return listOf(upright) + (together - upright)
    }

    /** The same in one of the looks that came after version 1.2. Returns what is left to do for a widget that moves. */
    private suspend fun draw(
        context: Context,
        manager: AppWidgetManager,
        studio: WidgetStudio,
        id: Int,
        kind: WidgetKind,
        look: WidgetLook,
        settings: WidgetSettings,
        locations: List<SavedLocation>
    ): Film? {
        val items = settings.items(kind)
        val cityId = WidgetStore(context).locationId(id)
        val location = locations.firstOrNull { it.id == cityId }
        val strings = studio.units.strings
        val problem = problem(context, cityId, location, strings)
        val subject = problem?.let { WidgetSubject.Message(it.title, it.detail) } ?: studio.subject(kind, items, checkNotNull(location))
        // A widget of the sea in a city without one is set up anew, not opened
        val isMisplaced = isGone(cityId, location) ||
            subject is WidgetSubject.Message && kind == WidgetKind.WAVES && problem == null && studio.isInland(checkNotNull(location))
        val click = if (isMisplaced) configureIntent(context, id) else openAppIntent(context, id, checkNotNull(cityId))
        val sizes = sizes(manager.getAppWidgetOptions(id), MOST_SIZES)
        val filmed = if (studio.isMoving(kind, subject, settings)) moving(context, sizes) else emptyList()
        fun views(makings: List<WidgetStudio.Making> = emptyList(), hasSign: Boolean = false): RemoteViews {
            val sentBytes = makings.sumOf { it.bytes() }
            val views = sizes.associateWith { size ->
                makings.firstOrNull { size in it.sizes }?.views(size, click, sentBytes)
                    ?: filmed.firstOrNull { size in it }.let { together ->
                        studio.views(kind, subject, look, items, size, click, together ?: listOf(size), sign = hasSign && together != null)
                    }
            }
            return views.values.singleOrNull() ?: RemoteViews(views)
        }
        val store = WidgetStore(context)
        if (kind == WidgetKind.WAVES) {
            val now = sizes.toSet().hashCode()
            val before = store.sizes(id)
            if (FilmPlan.isResized(before, now)) await(id)
            if (before != now) store.setSizes(id, now)
        }
        if (!studio.isMoving(kind, subject, settings)) {
            wantedFilms.remove(id)
            awaited.remove(id)
            store.setFilmStamp(id, null)
            manager.updateAppWidget(id, views())
            return null
        }
        // Android forgets what widgets show when the phone starts and when the app is updated
        val stamp = FilmStamp(
            place = listOf(
                Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
                context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime,
                // Launchers may report the same ones in another order
                sizes.toSet(),
                filmed.map { it.toSet() }
            ).hashCode(),
            content = studio.filmContent(kind, subject, items, settings)
        )
        val shown = FilmStamp.decode(store.filmStamp(id))
        val keys = filmed.map { FilmKey(id, stamp.content, it.toSet()) }
        // Another screen may need a film that the setup screen has not made
        val ready = keys.mapNotNull { films[it]?.takeIf { making -> making.isReady } }
        val plan = FilmPlan.of(shown, stamp, isReady = ready.size == filmed.size, isAwaited(id))
        when (plan) {
            FilmPlan.DONE, FilmPlan.SHOW -> {
                if (plan == FilmPlan.SHOW) {
                    manager.updateAppWidget(id, views(ready))
                    store.setFilmStamp(id, stamp.encode())
                }
                wantedFilms.remove(id)
                awaited.remove(id)
                return null
            }
            FilmPlan.GO_ON -> wantedFilms[id]?.takeIf { it.stamp == stamp }?.let { return it }
            FilmPlan.STILL, FilmPlan.SIGN -> {
                wantedFilms[id]?.takeIf { it.stamp == stamp && it.hasSign == (plan == FilmPlan.SIGN) }?.let { return it }
                manager.updateAppWidget(id, views(ready, hasSign = plan == FilmPlan.SIGN))
                store.setFilmStamp(id, null)
            }
        }
        val makings by lazy {
            // Not to be taken for a widget that moves if one of them cannot be made
            filmed.zip(keys) { sizes, key -> films.getOrPut(key) { checkNotNull(studio.making(kind, subject, look, items, sizes)) } }
        }
        return Film(
            id = id,
            stamp = stamp,
            hasSign = plan == FilmPlan.SIGN,
            fits = { sizes(manager.getAppWidgetOptions(id), MOST_SIZES).toSet() == sizes.toSet() },
            make = { isWanted -> if (makings.all { it.goOn(::isWatched, isWanted) }) views(makings) else null },
            show = {
                manager.updateAppWidget(id, it)
                store.setFilmStamp(id, stamp.encode())
                films.tidy()
            },
            giveUp = { manager.updateAppWidget(id, views(ready)) }
        ).also { wantedFilms[id] = it }
    }

    /** A widget that is to move, once somebody has the time to [make] its film. That is null if it was told to stop. */
    private class Film(
        val id: Int,
        val stamp: FilmStamp,
        /** Whether the widget says meanwhile that it is being made. */
        val hasSign: Boolean,
        /** False once the widget has other sizes than those it is made for. */
        val fits: () -> Boolean,
        val make: (isWanted: () -> Boolean) -> RemoteViews?,
        val show: (RemoteViews) -> Unit,
        /** Takes the sign off again. */
        val giveUp: () -> Unit
    )

    /** The sizes worth a film, one list for each film. */
    private fun moving(context: Context, sizes: List<SizeF>): List<List<SizeF>> = FilmSizes.of(
        sizes.map { WidgetDp(it.width, it.height) },
        context.resources.displayMetrics.density,
        isLargeScreen = context.resources.configuration.smallestScreenWidthDp >= TABLET_DP
    ).map { film -> film.map { SizeF(it.width, it.height) } }

    /**
     * The sizes the launcher reports in dp: one for portrait and one for landscape, more where screens
     * differ or their edges do.
     */
    private fun sizes(options: Bundle, most: Int): List<SizeF> {
        val reported = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            .orEmpty()
            .filter { it.width >= 40f && it.height >= 40f }
            .distinct()
        if (reported.isNotEmpty()) return reported.take(most)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return listOf(SizeF(if (width > 0) width.toFloat() else 160f, if (height > 0) height.toFloat() else 160f))
    }

    private suspend fun content(
        context: Context,
        cityId: String?,
        location: SavedLocation?,
        strings: AppStrings
    ): WidgetContent {
        problem(context, cityId, location, strings)?.let { return it }
        checkNotNull(location)
        val permitted = DeviceLocationProvider(context).hasLocationPermission()
        val snapshot = WeatherCacheDatabase.get(context).getSnapshot(location.id)?.withWavesOf(location)
            ?: return WidgetContent.Message(strings.displayLocationName(location), strings.get(R.string.widget_no_data_detail))

        val now = System.currentTimeMillis()
        val sun = SunCalcService().compute(
            snapshot.location.latitude,
            snapshot.location.longitude,
            snapshot.location.timezoneId
        )
        return WidgetContent.Weather(
            city = strings.displayLocationName(snapshot.location),
            forecast = widgetForecast(
                snapshot,
                now,
                sun.solarElevationDeg,
                ZoneId.systemDefault(),
                strings,
                sun.solarAzimuthDeg,
                is24Hour = DateFormat.is24HourFormat(context)
            ),
            note = if (location.isCurrentLocation && !permitted) strings.get(R.string.widget_location_off) else null
        )
    }

    /** The first city that a widget of this [kind] has something to show for: one that is known, and for the waves one with a sea. */
    suspend fun cityFor(context: Context, kind: WidgetKind, locations: List<SavedLocation>, strings: AppStrings): SavedLocation? {
        val cache = WeatherCacheDatabase.get(context)
        return locations.filter { problem(context, it.id, it, strings) == null }
            .firstOrNull { kind != WidgetKind.WAVES || cache.getSnapshot(it.id)?.withWavesOf(it)?.waves?.isCoastal == true }
    }

    /** Why there is no weather to show at all, or null. */
    suspend fun problem(context: Context, cityId: String?, location: SavedLocation?, strings: AppStrings): WidgetContent.Message? {
        if (cityId == null) {
            return WidgetContent.Message(strings.get(R.string.widget_app_name), strings.get(R.string.widget_choose_city))
        }
        if (isGone(cityId, location)) {
            return WidgetContent.Message(strings.get(R.string.widget_city_removed), strings.get(R.string.widget_choose_another))
        }
        if (location?.isLocated == true) return null
        // With the location off there is no such place in the list, except for a widget that is being set up
        if (location == null || !DeviceLocationProvider(context).hasLocationPermission() ||
            PreferencesRepository(context).locationAnswers()?.isTurnedOff == true
        ) {
            return WidgetContent.Message(
                strings.get(R.string.widget_location_off),
                strings.get(R.string.widget_location_off_detail)
            )
        }
        // Being online would not help then
        if (!DeviceLocationProvider(context).isPhoneLocating()) {
            return WidgetContent.Message(strings.displayLocationName(location), strings.get(R.string.location_phone_off))
        }
        return WidgetContent.Message(strings.displayLocationName(location), strings.get(R.string.widget_no_data_detail))
    }

    /** Whether the user has removed the city. "My Location" only goes with the location, and may come back. */
    private fun isGone(cityId: String?, location: SavedLocation?): Boolean =
        location == null && cityId != DefaultLocations.MY_LOCATION_ID

    private fun openAppIntent(context: Context, widgetId: Int, locationId: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setData("sparkweather://widget/$widgetId".toUri())
            .putExtra(MainActivity.EXTRA_LOCATION_ID, locationId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, widgetId, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun configureIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, WidgetConfigActivity::class.java)
            .setData("sparkweather://widget/$widgetId/city".toUri())
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        return PendingIntent.getActivity(context, widgetId, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** What a screen reader says for a widget. */
internal fun describeWidget(content: WidgetContent, units: UnitFormat): String = when (content) {
    is WidgetContent.Message -> "${content.title}. ${content.detail}"
    is WidgetContent.Weather -> buildString {
        val strings = units.strings
        val forecast = content.forecast
        val unknown = strings.get(R.string.unknown)
        fun temp(value: Int?) = value?.let { formatTemp(it, units.useFahrenheit) } ?: unknown
        val summary = strings.get(
            R.string.widget_cd_summary,
            content.city,
            temp(forecast.tempC),
            forecast.conditionLabel,
            temp(forecast.highC),
            temp(forecast.lowC)
        )
        val waves = forecast.waveHeightM?.let { strings.get(R.string.widget_cd_waves, units.waveHeight(it)) }
        append(if (waves == null) summary else strings.get(R.string.sentence_after_sentence, summary, waves))
        content.note?.let { append(" $it.") }
        forecast.updatedLabel?.let { append(" $it.") }
        if (forecast.hours.size > 1) {
            val hoursList = forecast.hours.drop(1).take(5).joinToString { "${it.label} ${temp(it.tempC)}" }
            append(" ")
            append(strings.get(R.string.widget_cd_next_hours, hoursList))
        }
        if (forecast.days.size > 1) {
            val daysList = forecast.days.drop(1).take(5).joinToString {
                strings.get(R.string.widget_cd_day_range, it.label, temp(it.lowC), temp(it.highC))
            }
            append(" ")
            append(strings.get(R.string.widget_cd_next_days, daysList))
        }
    }
}
