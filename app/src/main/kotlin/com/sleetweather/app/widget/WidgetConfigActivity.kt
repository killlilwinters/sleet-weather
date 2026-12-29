package com.sleetweather.app.widget

import com.sleetweather.app.followScreenOrientation
import android.content.res.Configuration
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import com.sleetweather.app.ContextStrings
import com.sleetweather.app.ObeyVibrations
import com.sleetweather.app.accessibilityStyle
import com.sleetweather.app.detail.LocalGlassTint
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.locationPermission
import com.sleetweather.app.rememberAnimatorDurationScale
import com.sleetweather.app.rememberLocationControl
import com.sleetweather.app.tellShownLanguage
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.designsystem.PixelWeatherTheme
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationAnswers
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId

/**
 * Sets one widget up, both when it is added and whenever its owner asks for it again. Its name is stored
 * with every placed widget and must stay.
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        followScreenOrientation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val none = android.graphics.Color.TRANSPARENT
        enableEdgeToEdge(
            // The wallpaper is behind it
            statusBarStyle = if (WidgetStudio.isWallpaperBright(this)) SystemBarStyle.light(none, none) else SystemBarStyle.dark(none),
            navigationBarStyle = SystemBarStyle.dark(none)
        )
        super.onCreate(savedInstanceState)
        followScreenOrientation()
        tellShownLanguage()
        val widgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        setResult(RESULT_CANCELED, resultFor(widgetId))
        // Exported for the launcher, so only act on a widget that is ours.
        if (widgetId !in Widgets.placedIds(this)) {
            finish()
            return
        }
        val kind = Widgets.kindOf(this, widgetId)
        setContent {
            val stored by produceState<Stored?>(null) {
                val app = applicationContext
                val cache = WeatherCacheDatabase.get(app)
                val prefsRepo = PreferencesRepository(app)
                val saved = cache.getSavedLocations()
                val store = WidgetStore(app)
                val currentId = store.locationId(widgetId)
                val currentPinned = store.pinnedPlace(widgetId)
                val otherPinned = store.pinnedPlaces(Widgets.placedIds(app).filter { it != widgetId }.toIntArray())
                val choices = widgetCityChoices(
                    saved = saved,
                    currentWidgetLocationId = currentId,
                    currentWidgetPinned = currentPinned,
                    otherPinned = otherPinned
                )
                val locations = choices.map { it.location }
                val city = locations.firstOrNull { it.id == currentId }
                    ?: Widgets.cityFor(app, kind, locations, ContextStrings(app))
                    ?: locations.firstOrNull() ?: return@produceState
                val permission = locationPermission(this@WidgetConfigActivity)
                val here = saved.firstOrNull { it.isCurrentLocation }
                val remembered = prefsRepo.locationAnswers()
                val answers = (remembered ?: LocationAnswers.ofOlderVersion(wasLocated = here?.isLocated == true))
                    .upToDate(permission)
                val wasPrompted = prefsRepo.wasBackgroundLocationPrompted()
                value = Stored(
                    choices = choices,
                    city = city,
                    settings = store.settings(widgetId),
                    prefs = prefsRepo.preferences.first(),
                    locationAnswers = answers,
                    wasBackgroundPrompted = wasPrompted
                )
            }
            stored?.let { data ->
                val prefsRepo = remember { PreferencesRepository(applicationContext) }
                val scope = rememberCoroutineScope()
                val locationControl = rememberLocationControl(
                    start = data.locationAnswers,
                    askOnFirstStart = false
                ) { prefsRepo.setLocationAnswers(it) }
                val draft = remember { WidgetDraft(kind, data.city, data.settings) }
                LaunchedEffect(locationControl) {
                    snapshotFlow { locationControl.access to locationControl.hasBackgroundPermission }
                        .drop(1)
                        .collect { (access, _) ->
                            if (access.hasPlace) ensureHereInSavedList()
                            BackgroundLocationWatch.sync(applicationContext)
                            WidgetWork.syncSchedule(applicationContext)
                        }
                }
                Styled(data.prefs) {
                    WidgetSetupScreen(
                        widgetId = widgetId,
                        draft = draft,
                        choices = data.choices,
                        prefs = data.prefs,
                        sizes = remember { Widgets.uprightSizes(this, widgetId) },
                        locationControl = locationControl,
                        wasBackgroundPrompted = data.wasBackgroundPrompted,
                        onMarkBackgroundPrompted = {
                            scope.launch { prefsRepo.markBackgroundLocationPrompted() }
                        },
                        onClose = ::finish,
                        onDone = { keep(widgetId, draft, locationControl.access.hasPlace) }
                    )
                }
            }
        }
    }

    private suspend fun ensureHereInSavedList() {
        val repo = WeatherRepository(applicationContext)
        val saved = repo.getSavedLocations()
        if (saved.none { it.isCurrentLocation }) {
            repo.saveLocationList(LocationList.withHere(saved, ZoneId.systemDefault().id))
        }
    }

    @Composable
    private fun Styled(prefs: AppPreferences, content: @Composable () -> Unit) {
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

    /** Set while the widget is being made ready. */
    private var keeping: Job? = null

    /**
     * Stores what was chosen and closes the screen once the widget is ready, a moving one with its film.
     * Whoever does not want to wait for that leaves as usual: the widget stays, and says itself that it is
     * being made.
     */
    private fun keep(widgetId: Int, draft: WidgetDraft, hasLocationPlace: Boolean) {
        if (keeping != null) return
        val app = applicationContext
        Widgets.onWatched()
        val store = WidgetStore(app)
        store.apply {
            setLocationId(widgetId, draft.location.id)
            setPinnedPlace(widgetId, draft.location.takeIf { it.isWidgetPlace })
            setSettings(widgetId, draft.settings)
            // Whatever moves on it is not what was chosen now
            setFilmStamp(widgetId, null)
        }
        if (draft.kind.canMove && Widgets.idsThatMove(app).isEmpty()) WidgetWork.cancelFilms(app)
        draft.isKept = true
        setResult(RESULT_OK, resultFor(widgetId))
        keeping = lifecycleScope.launch {
            val repo = WeatherRepository(app)
            if (draft.location.isCurrentLocation && hasLocationPlace) ensureHereInSavedList()
            if (draft.location.isWidgetPlace) {
                repo.seedWidgetPlaceSnapshot(DefaultLocations.MY_LOCATION_ID, draft.location)
            }
            repo.pruneWidgetSnapshots(store.activePinnedIds(Widgets.placedIds(app)))
            BackgroundLocationWatch.sync(app)
            WidgetWork.syncSchedule(app)
            Widgets.update(app, intArrayOf(widgetId), Widgets.UNTIL_READY)
            askForWeather(draft.kind)
            keeping = null
            finish()
        }
    }

    private fun askForWeather(kind: WidgetKind) {
        if (kind == WidgetKind.MOON) return
        WidgetWork.ensurePeriodic(applicationContext)
        WidgetWork.refreshNow(applicationContext, isAsked = true)
    }

    override fun onStop() {
        super.onStop()
        if (keeping == null) return
        // The user has left: the rest is work in the background
        val app = applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            BackgroundLocationWatch.sync(app)
            WidgetWork.syncSchedule(app)
        }
        askForWeather(WidgetKind.WAVES)
        // One that stands still only has to be drawn, and nothing is planned for it
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId in Widgets.idsThatMove(app)) WidgetWork.film(app, isUrgent = true) else FilmReceiver.send(app, intArrayOf(widgetId))
    }

    private fun resultFor(widgetId: Int) = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)

    private data class Stored(
        val choices: List<WidgetCityChoice>,
        val city: SavedLocation,
        val settings: WidgetSettings,
        val prefs: AppPreferences,
        val locationAnswers: LocationAnswers,
        val wasBackgroundPrompted: Boolean
    )
}
