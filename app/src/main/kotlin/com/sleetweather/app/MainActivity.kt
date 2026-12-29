package com.sleetweather.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.sleetweather.app.widget.BackgroundLocationWatch
import com.sleetweather.app.widget.WidgetWork
import com.sleetweather.core.shaders.prepareStars
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** City a home-screen widget asked to show, until the screen has moved there. */
    private var launchCityId by mutableStateOf<String?>(null)
    private var launchWidgetId by mutableIntStateOf(AppWidgetManager.INVALID_APPWIDGET_ID)
    private var start by mutableStateOf<StartState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        followScreenOrientation()
        tellShownLanguage()
        // A restored activity or a relaunch from Recents must not jump back to the widget's city.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            launchCityId = intent.getStringExtra(EXTRA_LOCATION_ID)
            launchWidgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        }
        lifecycleScope.launch {
            RequestHold.restore(applicationContext)
            val stored = StartState.load(applicationContext, locationPermission(this@MainActivity))
            val first = stored.locations.getOrNull(stored.pageOf(launchCityId))?.let { stored.snapshots[it.id] }
            val screen = windowManager.currentWindowMetrics.bounds
            if (first != null) prepareStars(first.toSceneState(), screen.width(), screen.height(), stored.prefs.pixelSizePx)
            start = stored
            BackgroundLocationWatch.sync(applicationContext)
            WidgetWork.syncSchedule(applicationContext)
        }
        val firstFrame = FirstFrame(window.decorView)
        setContent {
            start?.let {
                Phase1ShowcaseScreen(
                    start = it,
                    launchCityId = launchCityId,
                    launchWidgetId = launchWidgetId,
                    onLaunchCityShown = {
                        launchCityId = null
                        launchWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
                    },
                    onReady = { firstFrame.isReady = true }
                )
            }
        }
    }

    /** Folding, unfolding, turning and splitting the screen all arrive here: nothing is made anew for them. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        followScreenOrientation()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_LOCATION_ID)?.let {
            launchCityId = it
            launchWidgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        }
    }

    companion object {
        const val EXTRA_LOCATION_ID = "com.sleetweather.app.extra.LOCATION_ID"
        const val EXTRA_WIDGET_ID = "com.sleetweather.app.extra.WIDGET_ID"
    }
}

/** Keeps the system's splash screen up until the first real frame, instead of showing an empty one. */
private class FirstFrame(private val view: View) : ViewTreeObserver.OnPreDrawListener {
    var isReady = false

    init {
        view.viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onPreDraw(): Boolean {
        if (isReady) view.viewTreeObserver.removeOnPreDrawListener(this)
        return isReady
    }
}
