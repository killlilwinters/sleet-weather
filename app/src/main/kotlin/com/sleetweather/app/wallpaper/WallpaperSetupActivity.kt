package com.sleetweather.app.wallpaper

import android.content.ActivityNotFoundException
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.lifecycleScope
import com.sleetweather.app.followScreenOrientation
import com.sleetweather.app.locationPermission
import com.sleetweather.app.rememberLocationControl
import com.sleetweather.app.tellShownLanguage
import com.sleetweather.app.widget.BackgroundLocationWatch
import com.sleetweather.app.widget.SetupStyle
import com.sleetweather.app.widget.WidgetCityChoice
import com.sleetweather.app.widget.WidgetStore
import com.sleetweather.app.widget.WidgetWork
import com.sleetweather.app.widget.Widgets
import com.sleetweather.app.widget.ensureHereInSavedList
import com.sleetweather.app.widget.widgetCityChoices
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.WeatherCacheDatabase
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.LocationAnswers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Sets the live wallpaper up. It is opened from Sleet's settings and by Android, whose list of wallpapers knows it from
 * `wallpaper_info.xml`. There Android asks afterwards whether to use it; from the app this has to send for Android.
 */
class WallpaperSetupActivity : ComponentActivity() {
    private class Stored(
        val choices: List<WidgetCityChoice>,
        val draft: WallpaperDraft,
        val prefs: AppPreferences,
        val locationAnswers: LocationAnswers,
        val wasBackgroundPrompted: Boolean
    )

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        followScreenOrientation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT), navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        followScreenOrientation()
        tellShownLanguage()
        setContent {
            val stored by produceState<Stored?>(null) { value = read() }
            stored?.let { data ->
                val prefsRepo = remember { PreferencesRepository(applicationContext) }
                val scope = rememberCoroutineScope()
                val locationControl = rememberLocationControl(start = data.locationAnswers, askOnFirstStart = false) { prefsRepo.setLocationAnswers(it) }
                LaunchedEffect(locationControl) {
                    snapshotFlow { locationControl.access to locationControl.hasBackgroundPermission }.drop(1).collect { (access, _) ->
                        if (access.hasPlace) ensureHereInSavedList(applicationContext)
                        BackgroundLocationWatch.sync(applicationContext)
                        WidgetWork.syncSchedule(applicationContext)
                    }
                }
                SetupStyle(data.prefs) {
                    WallpaperSetupScreen(
                        draft = data.draft,
                        choices = data.choices,
                        prefs = data.prefs,
                        locationControl = locationControl,
                        wasBackgroundPrompted = data.wasBackgroundPrompted,
                        onMarkBackgroundPrompted = { scope.launch { prefsRepo.markBackgroundLocationPrompted() } },
                        onClose = ::finish,
                        onDone = { keep(data.draft, locationControl.access.hasPlace) }
                    )
                }
            }
        }
    }

    private suspend fun read(): Stored {
        val app = applicationContext
        val prefsRepo = PreferencesRepository(app)
        val prefs = prefsRepo.preferences.first()
        val saved = WeatherCacheDatabase.get(app).getSavedLocations()
        val widgets = WidgetStore(app)
        val store = WallpaperStore(app)
        store.settle(saved)
        val current = store.choice(saved)
        val choices = widgetCityChoices(
            saved = saved,
            currentWidgetLocationId = current.city?.id,
            currentWidgetPinned = widgets.pinnedPlace(WallpaperStore.ID),
            otherPinned = widgets.pinnedPlaces(Widgets.placedIds(app))
        )
        val city = choices.firstOrNull { it.location.id == current.city?.id }?.location
            ?: WallpaperStore.defaultCity(choices.map { it.location })
            ?: DefaultLocations.initialList().first()
        val here = saved.firstOrNull { it.isCurrentLocation }
        return Stored(
            choices = choices,
            draft = WallpaperDraft(city, current.scenery, current.hasSkyline ?: prefs.cityLandmarks),
            prefs = prefs,
            locationAnswers = (prefsRepo.locationAnswers() ?: LocationAnswers.ofOlderVersion(wasLocated = here?.isLocated == true)).upToDate(locationPermission(this)),
            wasBackgroundPrompted = prefsRepo.wasBackgroundLocationPrompted()
        )
    }

    private fun keep(draft: WallpaperDraft, hasLocationPlace: Boolean) {
        if (draft.isKept) return
        draft.isKept = true
        lifecycleScope.launch {
            val app = applicationContext
            val repo = WeatherRepository(app)
            val city = draft.city
            if (city.isCurrentLocation && hasLocationPlace) ensureHereInSavedList(app)
            if (city.isWidgetPlace) repo.seedWidgetPlaceSnapshot(DefaultLocations.MY_LOCATION_ID, city)
            WallpaperStore(app).set(draft.choice)
            repo.pruneWidgetSnapshots(WidgetStore(app).activePinnedIds(Widgets.pinningIds(app)))
            BackgroundLocationWatch.sync(app)
            WidgetWork.syncSchedule(app)
            Wallpapers.tell()
            if (Wallpapers.isInUse(app)) WidgetWork.refreshNow(app, isAsked = true)
            else if (intent.getBooleanExtra(FROM_APP, false)) sendForAndroid()
            finish()
        }
    }

    /** Only Android may set a wallpaper, after its user has said yes. */
    private fun sendForAndroid() {
        try {
            startActivity(Wallpapers.askAndroid(this))
        } catch (_: ActivityNotFoundException) {
            runCatching { startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
        }
    }

    companion object {
        private const val FROM_APP = "from_app"

        fun open(context: Context) = context.startActivity(Intent(context, WallpaperSetupActivity::class.java).putExtra(FROM_APP, true))
    }
}
