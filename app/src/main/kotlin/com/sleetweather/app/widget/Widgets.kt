package com.sleetweather.app.widget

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
import androidx.annotation.LayoutRes
import androidx.core.net.toUri
import com.sleetweather.app.AppStrings
import com.sleetweather.app.ContextStrings
import com.sleetweather.app.MainActivity
import com.sleetweather.app.R
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.detail.unitFormat
import com.sleetweather.app.displayLocationName
import com.sleetweather.app.wallpaper.WallpaperStore
import com.sleetweather.app.wallpaper.Wallpapers
import com.sleetweather.core.data.DeviceLocationProvider
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.SunCalcService
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.data.isOtherPlaceFrom
import com.sleetweather.core.data.withWavesOf
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.formatTemp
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

    /** The launcher takes the sign off by itself, see `widget_sign_ms`. Well before that it is told again that it stays. */
    private const val SIGN_STAYS_MS = 45_000L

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

    fun placedIds(context: Context): IntArray = placed(context) { _, _ -> true }

    /** The Moon is worked out on the phone, so its widgets need nothing from any server. */
    fun idsWithForecast(context: Context): IntArray = placed(context) { _, kind -> kind != WidgetKind.MOON }

    /**
     * Whose cities have to be known: all widgets and, while it is in use, the live wallpaper, which counts as one of
     * them in everything that is about a city. Nothing can be drawn by these numbers.
     */
    fun cityIds(context: Context): IntArray = placedIds(context) + wallpaperId(context)

    /** Those of them that show a forecast. */
    fun forecastCityIds(context: Context): IntArray = idsWithForecast(context) + wallpaperId(context)

    /** Those that may keep a place of their own, also a wallpaper that is only just being set. */
    fun pinningIds(context: Context): IntArray = placedIds(context) + WallpaperStore.ID

    private fun wallpaperId(context: Context) = if (Wallpapers.isInUse(context)) intArrayOf(WallpaperStore.ID) else IntArray(0)

    /** Those a film may be made for. One that its owner has made stand still is none of them, so work on the others leaves it alone. */
    fun idsThatMove(context: Context): IntArray {
        val store = WidgetStore(context)
        return placed(context, store::isAnimated)
    }

    private fun placed(context: Context, isWanted: (id: Int, WidgetKind) -> Boolean): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        return providers.flatMap { (provider, kind) ->
            manager.getAppWidgetIds(ComponentName(context, provider)).filter { isWanted(it, kind) }
        }.toIntArray()
    }

    fun kindOf(context: Context, id: Int): WidgetKind {
        val name = AppWidgetManager.getInstance(context)?.getAppWidgetInfo(id)?.provider?.className
        return providers.firstOrNull { it.first.name == name }?.second ?: WidgetKind.FORECAST
    }

    /** Stops whatever is being made for widgets that are gone or are to stand still, and throws away what was kept for them. */
    fun forget(context: Context, ids: IntArray) {
        val archive = FilmArchive(context)
        ids.forEach {
            wantedFilms.remove(it)
            films.forget(it)
            archive.delete(it)
        }
    }

    suspend fun updateAll(context: Context) = update(context, placedIds(context))

    /**
     * Draws the widgets with these [ids]. A film takes seconds, which is more than some callers have, so they
     * say for how long they can work: [filmMs]. For the films that are left then, somebody else is sent for,
     * and meanwhile a widget goes on with the film it has, or says that it is being made.
     *
     * The first call after the phone or the app has started finds widgets that Android has emptied. Those with
     * a film on disk get it back before anything is painted, also when the call is about others.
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
            (emptied(app, manager, store).asList() + ids.asList()).distinct().forEach { id ->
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
        fun isWanted(film: Film) = (wantedFilms[film.id] === film && film.fits()).also { if (it) keepSign(film) }
        // Without the lock, or whoever has a few pictures to draw would wait for seconds
        val job = currentCoroutineContext().job
        // Whoever waits for one widget does not wait for others as well
        val (asked, others) = films.partition { it.id in ids }
        if (filmMs > 0L) asked.forEach { film ->
            runCatching {
                fun mayGoOn() = job.isActive && hasTime() && isWanted(film)
                // Setting it up takes a while too
                if (!mayGoOn()) return@runCatching
                val roll = film.make(::mayGoOn) ?: return@runCatching
                lock.withLock {
                    if (wantedFilms.remove(film.id, film)) film.show(roll)
                }
            }.onFailure {
                job.ensureActive()
                Log.w(TAG, "No film", it)
                lock.withLock {
                    if (wantedFilms.remove(film.id, film) && film.sign != null) film.giveUp()
                }
            }
            job.ensureActive()
        }
        val left = (if (filmMs == UNTIL_READY) others else films).filter(::isWanted)
        if (left.isNotEmpty()) WidgetWork.film(app, isUrgent = isWatched || left.any { it.sign != null })
        else if (filmMs in 1 until UNTIL_READY) WidgetWork.filmsDone(app)
    }

    /** Under the lock, or the sign might come back onto a widget that has just been drawn without it. If that is taken, the next picture asks again. */
    private fun keepSign(film: Film) {
        if (!film.isSignDue || !lock.tryLock()) return
        try {
            if (wantedFilms[film.id] === film) film.keepSign()
        } finally {
            lock.unlock()
        }
    }

    @Volatile
    private var hasLooked = false

    /** Those that moved and show nothing any more, although there is a film for them. Only a new process can find any. */
    private fun emptied(context: Context, manager: AppWidgetManager, store: WidgetStore): IntArray {
        if (hasLooked) return IntArray(0)
        hasLooked = true
        val archive = FilmArchive(context)
        return idsThatMove(context).filter { id ->
            val shown = FilmStamp.decode(store.filmStamp(id))
            val sizes = sizes(manager.getAppWidgetOptions(id), MOST_SIZES)
            shown != null && archive.has(id) && shown.place != placeOf(context, sizes, moving(context, sizes))
        }.toIntArray()
    }

    /** See [FilmStamp.place]. Android forgets what widgets show when the phone starts and when the app is updated. */
    private fun placeOf(context: Context, sizes: List<SizeF>, filmed: List<List<SizeF>>): Int {
        // Launchers may report the same ones in another order
        fun List<SizeF>.sorted() = map { it.toString() }.toSet().sorted()
        return FilmStamp.numberOf(
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
            context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime,
            sizes.sorted(),
            filmed.map { it.sorted() }
        )
    }

    /** True when the city of a placed widget or of the wallpaper has nothing cached, or the cache is for a place it has left. */
    suspend fun needsFetch(context: Context): Boolean {
        val cache = WeatherCacheDatabase.get(context)
        val locations = cache.getSavedLocations()
        val store = WidgetStore(context)
        val provider = DeviceLocationProvider(context)
        val isLocationOn = provider.hasLocationPermission() &&
            PreferencesRepository(context).locationAnswers()?.isTurnedOff != true
        return forecastCityIds(context).any { id ->
            val location = store.resolveLocation(id, locations)?.takeIf { it.isLocated } ?: return@any false
            if (location.isCurrentLocation && !isLocationOn) return@any false
            val snapshot = cache.getSnapshot(location.id)
            snapshot == null || snapshot.location.isOtherPlaceFrom(location)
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
        val store = WidgetStore(context)
        val cityId = store.locationId(id)
        val location = store.resolveLocation(id, locations)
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
    suspend fun classicPreview(
        context: Context,
        renderer: WidgetRenderer,
        location: SavedLocation,
        size: SizeF,
        units: UnitFormat,
        @LayoutRes frame: Int
    ): RemoteViews {
        val density = context.resources.displayMetrics.density
        val content = content(context, location.id, location, units.strings)
        val image = renderer.encode(
            content, (size.width * density).roundToInt(), (size.height * density).roundToInt(),
            density.roundToInt().coerceAtLeast(2), units.useFahrenheit
        )
        return RemoteViews(context.packageName, frame).apply {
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
        val store = WidgetStore(context)
        val cityId = store.locationId(id)
        val location = store.resolveLocation(id, locations)
        val strings = studio.units.strings
        val problem = problem(context, cityId, location, strings)
        val subject = problem?.let { WidgetSubject.Message(it.title, it.detail) } ?: studio.subject(kind, items, checkNotNull(location))
        // A widget of the sea in a city without one is set up anew, not opened
        val isMisplaced = isGone(cityId, location) ||
            subject is WidgetSubject.Message && kind == WidgetKind.WAVES && problem == null && studio.isInland(checkNotNull(location))
        val click = if (isMisplaced) configureIntent(context, id) else openAppIntent(context, id, checkNotNull(cityId))
        val sizes = sizes(manager.getAppWidgetOptions(id), MOST_SIZES)
        val filmed = if (studio.isMoving(kind, subject, settings)) moving(context, sizes) else emptyList()
        val archive = FilmArchive(context)
        /** Without a film. While it is being made, the sizes that never move can wait: a phone shows them only when it is turned. */
        fun views(hasSign: Boolean = false): RemoteViews {
            val views = sizes.filter { size -> !hasSign || filmed.any { size in it } }.associateWith { size ->
                studio.views(kind, subject, look, items, size, click, filmed.firstOrNull { size in it } ?: listOf(size), sign = hasSign)
            }
            return views.values.singleOrNull() ?: RemoteViews(views)
        }
        if (!studio.isMoving(kind, subject, settings)) {
            // Under Battery Saver it only pauses and keeps its film. Switched off, it needs none any more
            if (settings.isAnimated(kind)) wantedFilms.remove(id) else if (kind.canMove) forget(context, intArrayOf(id))
            store.setFilmStamp(id, null)
            manager.updateAppWidget(id, views())
            return null
        }
        val stamp = FilmStamp(placeOf(context, sizes, filmed), studio.filmContent(kind, subject, items, settings))
        val shown = FilmStamp.decode(store.filmStamp(id))
        val keys = filmed.map { FilmKey(id, stamp.content, it.toSet()) }
        val filmLook = studio.filmLook(settings, cityId)
        val inPlace = sizes - filmed.flatten().toSet()
        val description = describeWidget(kind, subject, items, studio.units)
        /** Null unless all films are there, be it that another screen needs one the setup screen has not made. */
        fun ready(): FilmRoll? {
            val reels = keys.map { films[it]?.reel ?: return null }
            return FilmRoll(filmLook, stamp.content, look.material == WidgetMaterial.TINTED, description, reels, inPlace.map { studio.still(kind, subject, look, items, it) })
        }
        fun show(roll: FilmRoll) {
            manager.updateAppWidget(id, roll.views(context, click))
            store.setFilmStamp(id, FilmStamp(stamp.place, roll.content).encode())
        }
        val hasFilms = keys.all { films[it]?.reel != null }
        val kept = if (hasFilms || shown?.place == stamp.place) null else {
            archive.read(id)?.takeIf { it.look == filmLook && it.fits(filmed.map { film -> film.map(SizeF::dp).toSet() }, inPlace.map(SizeF::dp).toSet()) }
        }
        val plan = FilmPlan.of(shown, stamp, isReady = hasFilms || kept?.content == stamp.content, hasWater = kept != null)
        var sign: RemoteViews? = null
        when (plan) {
            FilmPlan.DONE, FilmPlan.SHOW -> {
                if (plan == FilmPlan.SHOW) {
                    val roll = kept ?: checkNotNull(ready())
                    show(roll)
                    if (kept == null) archive.write(id, roll, placedIds(context).toSet())
                }
                wantedFilms.remove(id)
                return null
            }
            FilmPlan.GO_ON -> wantedFilms[id]?.takeIf { it.stamp == stamp }?.let { return it }
            FilmPlan.OLD_WATER -> {
                val roll = checkNotNull(kept)
                show(roll.with(description) { edge -> studio.words(kind, subject, look, items, edge, roll.reels.first { edge in it.edges }) })
            }
            FilmPlan.SIGN -> {
                wantedFilms[id]?.takeIf { it.stamp == stamp && it.sign != null }?.let { return it }
                sign = views(hasSign = true)
                manager.updateAppWidget(id, sign)
                store.setFilmStamp(id, null)
            }
        }
        val makings by lazy {
            val parts = filmed.map { FilmStamp.numberOf(stamp.content, it.map(SizeF::toString)) }
            archive.dropPartsBut(id, parts)
            // Not to be taken for a widget that moves if one of them cannot be made
            filmed.indices.map { i -> films.getOrPut(keys[i]) { checkNotNull(studio.making(kind, subject, look, items, filmed[i]) { archive.part(id, parts[i], it) }) } }
        }
        return Film(
            id = id,
            stamp = stamp,
            sign = sign,
            fits = { sizes(manager.getAppWidgetOptions(id), MOST_SIZES).toSet() == sizes.toSet() },
            make = { isWanted -> if (makings.all { it.goOn(::isWatched, isWanted) }) ready() else null },
            show = {
                show(it)
                archive.write(id, it, placedIds(context).toSet())
                films.tidy()
            },
            say = { manager.updateAppWidget(id, it) },
            giveUp = { manager.updateAppWidget(id, views()) }
        ).also { wantedFilms[id] = it }
    }

    /** A widget that is to move, once somebody has the time to [make] its film. That is null if it was told to stop. */
    private class Film(
        val id: Int,
        val stamp: FilmStamp,
        /** What the widget shows meanwhile, if that says that it is being made. */
        val sign: RemoteViews?,
        /** False once the widget has other sizes than those it is made for. */
        val fits: () -> Boolean,
        val make: (isWanted: () -> Boolean) -> FilmRoll?,
        val show: (FilmRoll) -> Unit,
        private val say: (RemoteViews) -> Unit,
        /** Takes the sign off again. */
        val giveUp: () -> Unit
    ) {
        @Volatile
        private var saidMs = SystemClock.elapsedRealtime()
        val isSignDue: Boolean get() = sign != null && SystemClock.elapsedRealtime() - saidMs >= SIGN_STAYS_MS

        /** The launcher takes the sign off after a while, in case that nobody comes to do it. Whoever is at work says that it stays. */
        fun keepSign() {
            if (sign == null || !isSignDue) return
            saidMs = SystemClock.elapsedRealtime()
            say(sign)
        }
    }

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
        val snapshot = snapshotForWidget(context, location)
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

    /**
     * Reads [location]'s stored forecast, falling back to My Location's valid snapshot while previewing
     * a brand-new fixed widget city before it has been saved.
     */
    suspend fun snapshotForWidget(context: Context, location: SavedLocation): WeatherSnapshot? {
        val cache = WeatherCacheDatabase.get(context)
        cache.getSnapshot(location.id)?.withWavesOf(location)?.let { return it }
        if (!location.isWidgetPlace) return null
        return cache.getSnapshot(DefaultLocations.MY_LOCATION_ID)
            ?.takeIf { it.isLive && !it.location.isOtherPlaceFrom(location) }
            ?.copy(location = location.copy(timezoneId = location.timezoneId))
            ?.withWavesOf(location)
    }

    /** The first city that a widget of this [kind] has something to show for: one that is known, and for the waves one with a sea. */
    suspend fun cityFor(context: Context, kind: WidgetKind, locations: List<SavedLocation>, strings: AppStrings): SavedLocation? {
        return locations.filter { problem(context, it.id, it, strings) == null }
            .firstOrNull { kind != WidgetKind.WAVES || snapshotForWidget(context, it)?.waves?.isCoastal == true }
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
            .setData("sleetweather://widget/$widgetId".toUri())
            .putExtra(MainActivity.EXTRA_LOCATION_ID, locationId)
            .putExtra(MainActivity.EXTRA_WIDGET_ID, widgetId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, widgetId, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun configureIntent(context: Context, widgetId: Int): PendingIntent {
        val intent = Intent(context, WidgetConfigActivity::class.java)
            .setData("sleetweather://widget/$widgetId/city".toUri())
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
