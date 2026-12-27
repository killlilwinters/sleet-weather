package com.sparkweather.app.widget

import android.app.ActivityManager
import android.app.PendingIntent
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.graphics.drawable.Icon
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import com.sparkweather.app.R
import com.sparkweather.app.detail.UnitFormat
import com.sparkweather.app.displayLocationName
import com.sparkweather.app.zoneOf
import com.sparkweather.core.data.DetailRepository
import com.sparkweather.core.data.DeviceLocationProvider
import com.sparkweather.core.data.MoonAstronomy
import com.sparkweather.core.data.SunCalcService
import com.sparkweather.core.data.WeatherCacheDatabase
import com.sparkweather.core.data.withWavesOf
import com.sparkweather.core.model.AppPreferences
import com.sparkweather.core.model.SavedLocation
import com.sparkweather.core.model.TypographyMode
import com.sparkweather.core.shaders.SeaLight
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.math.roundToInt

/** Makes widgets in the new looks out of what is stored on the phone. Nothing here touches the network. */
internal class WidgetStudio(private val context: Context, prefs: AppPreferences, val units: UnitFormat) {
    private val density = context.resources.displayMetrics.density
    private val strings = units.strings
    private val is24Hour = DateFormat.is24HourFormat(context)
    val painter = WidgetPainter(
        WidgetGlyphs(AndroidWidgetOutlines(context)),
        units,
        WidgetSurroundings(
            density = density,
            pixelSizePx = prefs.pixelSizePx,
            isEasyToRead = prefs.typographyMode == TypographyMode.HYBRID_PIXEL_SANS,
            increaseContrast = prefs.increaseContrast,
            reduceTransparency = prefs.reduceTransparency,
            isWallpaperBright = isWallpaperBright(context),
            // As round as the other widgets on this phone
            cornerDp = (context.resources.getDimension(android.R.dimen.system_app_widget_background_radius) / density).coerceIn(LEAST_CORNER_DP, MOST_CORNER_DP)
        )
    )

    /** Whether there is no sea near [location], which is something else than not knowing yet. */
    suspend fun isInland(location: SavedLocation): Boolean =
        WeatherCacheDatabase.get(context).getSnapshot(location.id)?.withWavesOf(location)?.waves?.isCoastal == false

    /** What [location] has to show in a widget of this [kind] right now. */
    suspend fun subject(kind: WidgetKind, items: List<TileMetric>, location: SavedLocation, nowMs: Long = System.currentTimeMillis()): WidgetSubject {
        if (kind == WidgetKind.MOON) return WidgetSubject.Moon(location, zoneOf(location.timezoneId), nowMs, is24Hour)
        val city = strings.displayLocationName(location)
        val snapshot = WeatherCacheDatabase.get(context).getSnapshot(location.id)?.withWavesOf(location)
            ?: return WidgetSubject.Message(city, strings.get(R.string.widget_no_data_detail))
        if (kind == WidgetKind.WAVES && snapshot.waves?.isCoastal == false) {
            return WidgetSubject.Message(strings.get(R.string.widget_no_sea, city), strings.get(R.string.widget_choose_another))
        }
        val place = snapshot.location
        val sun = SunCalcService()
        val astronomy = sun.compute(place.latitude, place.longitude, place.timezoneId)
        val reading = widgetReading(
            snapshot, nowMs, astronomy, sun.sunEvents(place.latitude, place.longitude, place.timezoneId),
            ZoneId.systemDefault(), strings, is24Hour
        )
        val nowSec = nowMs / 1000
        val moon = MoonAstronomy(place.latitude, place.longitude, zoneOf(place.timezoneId))
        val isUnlocated = location.isCurrentLocation && !DeviceLocationProvider(context).hasLocationPermission()
        return WidgetSubject.Weather(
            city = strings.displayLocationName(place),
            reading = reading,
            note = if (isUnlocated) strings.get(R.string.widget_location_off) else null,
            nowMs = nowMs,
            is24Hour = is24Hour,
            isCurrentLocation = location.isCurrentLocation,
            normals = if (TileMetric.AVERAGES in items) DetailRepository.onlyStored(context).loadClimate(location).getOrNull() else null,
            seaLight = if (kind == WidgetKind.WAVES) SeaLight.of(reading.scene, moon.altitudeDeg(nowSec).toFloat(), moon.illumination(nowSec).toFloat()) else null
        )
    }

    /** One size of a widget. It shows the same picture as those it shares its film with, which are [together] with it. */
    private fun picture(
        kind: WidgetKind,
        subject: WidgetSubject,
        look: WidgetLook,
        items: List<TileMetric>,
        size: SizeF,
        together: List<SizeF>,
        isMoving: Boolean
    ): WidgetPicture {
        fun px(dp: Float) = (dp * density).roundToInt()
        return painter.draw(
            kind, subject, look, items, px(size.width), px(size.height), isMoving,
            cutRight = together.maxOf { px(it.width) } - px(size.width),
            cutBottom = together.maxOf { px(it.height) } - px(size.height)
        )
    }

    /** Whether widgets may move at all right now. Android tells no widget when this changes: the next update asks again. */
    private val mayMove = !prefs.reduceMotion && !context.getSystemService(PowerManager::class.java).isPowerSaveMode &&
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

    /** What all widgets have in common and their films depend on. */
    val style: Any = listOf(prefs.pixelSizePx, prefs.typographyMode, prefs.increaseContrast, prefs.reduceTransparency, prefs.distanceUnit, is24Hour, strings.locale)

    /** Whether this widget has a film, which takes seconds to make. */
    fun isMoving(kind: WidgetKind, subject: WidgetSubject, settings: WidgetSettings): Boolean =
        mayMove && kind == WidgetKind.WAVES && !settings.isStill && subject is WidgetSubject.Weather && subject.reading.waveHeightM != null

    /** Everything a film depends on but its place, see [FilmStamp.content]. */
    fun filmContent(kind: WidgetKind, subject: WidgetSubject, items: List<TileMetric>, settings: WidgetSettings): Int {
        val weather = subject as? WidgetSubject.Weather
        return listOf(
            settings.encode(), style, describeWidget(kind, subject, items, units), weather?.reading?.shown?.waves?.checkedAtMs,
            weather?.seaLight?.let(FilmStamp::lightStep)
        ).hashCode()
    }

    /** @param sign says "Processing…" in the corner. */
    fun views(
        kind: WidgetKind,
        subject: WidgetSubject,
        look: WidgetLook,
        items: List<TileMetric>,
        size: SizeF,
        click: PendingIntent?,
        together: List<SizeF> = listOf(size),
        sign: Boolean = false
    ): RemoteViews {
        val picture = picture(kind, subject, look, items, size, together, isMoving = false)
        val content = picture.content
        // The colors of a tinted widget are in its layout, so they follow the wallpaper without waking the app
        val layout = when {
            sign -> if (content == null) R.layout.widget_awaited else R.layout.widget_awaited_tinted
            else -> if (content == null) R.layout.widget_frame else R.layout.widget_tinted
        }
        return RemoteViews(context.packageName, layout).apply {
            setImageViewIcon(R.id.widget_image, encoded(content ?: picture.ground, picture).icon())
            if (content != null) setImageViewIcon(R.id.widget_ground, encoded(picture.ground, picture).icon())
            if (sign) sign(look, picture)
            setContentDescription(R.id.widget_image, describeWidget(kind, subject, items, units))
            if (click != null) setOnClickPendingIntent(R.id.widget_root, click)
        }
    }

    /**
     * The sign turns by itself, like a film. So does it go away: the launcher turns it over to an empty page
     * after a minute, as Android may stop the app at any moment and then nobody would take it off.
     */
    private fun RemoteViews.sign(look: WidgetLook, picture: WidgetPicture) {
        val sign = painter.sign(look, picture.width, picture.height, strings.get(R.string.widget_processing))
        val isTinted = sign.ground != null
        val page = RemoteViews(context.packageName, if (isTinted) R.layout.widget_sign_tinted else R.layout.widget_sign).apply {
            sign.ground?.let { setImageViewIcon(R.id.widget_ground, encode(it, sign.width, sign.height).icon()) }
            sign.turns.zip(SignTurns).forEach { (turn, view) -> setImageViewIcon(view, encode(turn, sign.width, sign.height).icon()) }
            setContentDescription(R.id.widget_sign_page, sign.text)
        }
        val pages = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(2)
            .addItem(0L, page)
            .addItem(1L, RemoteViews(context.packageName, R.layout.widget_sign_gone))
        setRemoteAdapter(R.id.widget_sign, pages.build())
        setDisplayedChild(R.id.widget_sign, 0)
        setViewLayoutWidth(R.id.widget_sign, sign.width.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutHeight(R.id.widget_sign, sign.height.toFloat(), TypedValue.COMPLEX_UNIT_PX)
        // From the corner it belongs to: while a finger resizes the widget, the picture is stretched
        setViewLayoutMargin(R.id.widget_sign, RemoteViews.MARGIN_RIGHT, (picture.width - sign.left - sign.width).toFloat(), TypedValue.COMPLEX_UNIT_PX)
        setViewLayoutMargin(R.id.widget_sign, RemoteViews.MARGIN_BOTTOM, (picture.height - sign.top - sign.height).toFloat(), TypedValue.COMPLEX_UNIT_PX)
    }

    /** Begins the film that all [sizes] share, or null if there is nothing that moves. Quick: the work is in [Making.goOn]. */
    fun making(kind: WidgetKind, subject: WidgetSubject, look: WidgetLook, items: List<TileMetric>, sizes: List<SizeF>): Making? {
        val pictures = sizes.associateWith { picture(kind, subject, look, items, it, sizes, isMoving = true) }
        if (pictures.values.any { it.film == null }) return null
        return Making(context.packageName, pictures, look.material == WidgetMaterial.TINTED, describeWidget(kind, subject, items, units))
    }

    /**
     * A film on its way, for one size or for several that are nearly alike. Android stops work in the
     * background whenever it likes, on a warm phone after seconds, so it can be left at any picture and
     * gone on with later.
     */
    class Making(private val app: String, pictures: Map<SizeF, WidgetPicture>, private val isTinted: Boolean, private val description: String) {
        /** One size: what is behind its film and on it, and where in it the film is. */
        private class Around(picture: WidgetPicture, val film: Int) {
            val ground = encoded(picture.ground, picture)
            val content = encoded(checkNotNull(picture.content), picture)
            val margins = checkNotNull(picture.film).let {
                listOf(
                    RemoteViews.MARGIN_LEFT to it.left,
                    RemoteViews.MARGIN_TOP to it.top,
                    RemoteViews.MARGIN_RIGHT to picture.width - it.left - it.width,
                    RemoteViews.MARGIN_BOTTOM to picture.height - it.top - it.height
                )
            }
        }

        private val around: Map<SizeF, Around>
        private val name: String

        private val work = ReentrantLock()

        /** For each moment its picture in all films. */
        private val frames = ArrayList<List<ByteArray>>()
        private var painters = 1

        /** Null once the film is ready: whoever keeps it needs none of what it was made with. */
        private var coming: Iterator<List<ByteArray>>?
        private var spentNs = 0L

        init {
            val films = pictures.values.map { checkNotNull(it.film) }.distinctBy { it.width to it.height }
            around = pictures.mapValues { (_, picture) -> Around(picture, films.indexOfFirst { it.width == picture.film?.width && it.height == picture.film.height }) }
            name = films.joinToString { "${it.width}x${it.height}" }
            coming = WidgetFilm.together(films) { painters }.iterator()
        }

        val sizes: Set<SizeF> get() = around.keys

        /** Never waits, unlike [goOn] while somebody else is at it. */
        @Volatile
        var isReady = false
            private set

        /** How much memory its pictures take so far. */
        @Volatile
        var heldBytes = 0
            private set

        /** Works until the film is ready, and true then, or until it is not wanted ([isWanted]) any more. [isUrgent]: somebody waits for it. */
        fun goOn(isUrgent: () -> Boolean, isWanted: () -> Boolean): Boolean {
            // Somebody else may be at it, and whoever asks has not always the time to wait for them
            while (!work.tryLock(WAIT_MS, TimeUnit.MILLISECONDS)) if (!isWanted()) return isReady
            return try {
                paint(isUrgent, isWanted)
            } finally {
                work.unlock()
            }
        }

        private fun paint(isUrgent: () -> Boolean, isWanted: () -> Boolean): Boolean {
            val coming = coming ?: return true
            val started = System.nanoTime()
            // Asked anew for each picture: the setup screen, or the app, may have gone meanwhile
            while (frames.size < SeaWindow.FRAMES && isWanted()) paced(isUrgent()) { threads ->
                painters = threads
                frames += coming.next().also { all -> heldBytes += all.sumOf { it.size } }
            }
            spentNs += System.nanoTime() - started
            Log.i(TAG, "$name px film, ${frames.size} of ${SeaWindow.FRAMES}, ${heldBytes / 1024} KB, made in ${spentNs / 1_000_000} ms by $painters")
            if (frames.size < SeaWindow.FRAMES) return false
            this.coming = null
            isReady = true
            return true
        }

        /** How much the views of all [sizes] hold, once the film is ready. */
        fun bytes(): Int = around.values.sumOf { mine -> frames.sumOf { it[mine.film].size } }

        /**
         * What the launcher gets for one of the [sizes], once the film is ready.
         * @param sentBytes how much film goes there in the same message.
         */
        fun views(size: SizeF, click: PendingIntent?, sentBytes: Int = bytes()): RemoteViews {
            val mine = around.getValue(size)
            // See PalettePng.padded: a few small pictures may go as they are
            val least = if (sentBytes > MOST_INLINE_BYTES) SHARED_FROM_BYTES else 0
            val all = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
            frames.forEachIndexed { i, frame ->
                all.addItem(i.toLong(), RemoteViews(app, if (isTinted) R.layout.widget_film_frame_tinted else R.layout.widget_film_frame).apply {
                    setImageViewIcon(R.id.widget_image, PalettePng.padded(frame[mine.film], least).icon())
                })
            }
            return RemoteViews(app, if (isTinted) R.layout.widget_film_tinted else R.layout.widget_film).apply {
                setImageViewIcon(R.id.widget_ground, mine.ground.icon())
                setImageViewIcon(R.id.widget_image, mine.content.icon())
                setRemoteAdapter(R.id.widget_film, all.build())
                mine.margins.forEach { (side, px) -> setViewLayoutMargin(R.id.widget_film, side, px.toFloat(), TypedValue.COMPLEX_UNIT_PX) }
                setContentDescription(R.id.widget_image, description)
                if (click != null) setOnClickPendingIntent(R.id.widget_root, click)
            }
        }
    }

    companion object {
        private const val TAG = "PixelWidgets"
        private val SignTurns = listOf(
            R.id.widget_sign_1, R.id.widget_sign_2, R.id.widget_sign_3, R.id.widget_sign_4,
            R.id.widget_sign_5, R.id.widget_sign_6, R.id.widget_sign_7, R.id.widget_sign_8
        )

        /** A message between apps holds a megabyte for all that is under way, and only half of one to a launcher. */
        private const val MOST_INLINE_BYTES = 150 * 1024

        /** Android shares the memory of anything larger than 16 KB instead. */
        private const val SHARED_FROM_BYTES = 16 * 1024 + 64
        private const val WAIT_MS = 50L
        private const val LEAST_CORNER_DP = 16f
        private const val MOST_CORNER_DP = 28f

        /** Android tells this without showing the wallpaper itself. Where it does not, the glass is made for a dark one. */
        fun isWallpaperBright(context: Context): Boolean = runCatching {
            val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
            colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        }.getOrDefault(false)

        private fun ByteArray.icon(): Icon = Icon.createWithData(this, 0, size)

        private fun encoded(pixels: IntArray, picture: WidgetPicture): ByteArray = encode(pixels, picture.width, picture.height)
            .also { Log.i(TAG, "${picture.width}x${picture.height} px, payload ${it.size} bytes") }

        /** While the app itself is on the screen, a film for the home screen must not cost it a frame. */
        private fun <T> paced(isUrgent: Boolean, make: (painters: Int) -> T): T {
            if (isUrgent || !isInFront()) return make((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4))
            val thread = Process.myTid()
            val usual = Process.getThreadPriority(thread)
            // Any lower, and Android would put it on a tenth of one core
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
            return try {
                make(1)
            } finally {
                Process.setThreadPriority(usual)
            }
        }

        private fun isInFront(): Boolean = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
            .importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
