package com.sleetweather.app

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withResumed
import com.sleetweather.core.data.DeviceLocationProvider
import com.sleetweather.core.model.LocationAccess
import com.sleetweather.core.model.LocationAnswers
import com.sleetweather.core.model.LocationPermission
import com.sleetweather.core.model.locationAccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** In front this long after a question without an answer to it: Android has lost the question. */
private const val QUESTION_LOST_MS = 3_000L

internal fun locationPermission(activity: Activity) = LocationPermission(
    isGranted = activity.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED,
    showsRationale = activity.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
)

/** A question that is on screen. It outlives the activity, as Android's window does. */
@Stable
internal class LocationQuestion(askedAtMs: Long = 0L, showedRationale: Boolean = false) {
    var askedAtMs by mutableLongStateOf(askedAtMs)
    var showedRationale by mutableStateOf(showedRationale)

    companion object {
        val Saver = listSaver<LocationQuestion, Any>(
            save = { listOf(it.askedAtMs, it.showedRationale) },
            restore = { LocationQuestion(it[0] as Long, it[1] as Boolean) }
        )
    }
}

/**
 * The switch for the location: what is allowed, what is asked, and the ways to change it. The rules are
 * [locationAccess] and [LocationAnswers]; this only looks at Android and remembers.
 */
@Stable
internal class LocationControl(
    private val activity: Activity,
    answers: LocationAnswers,
    private val question: LocationQuestion,
    private val store: (LocationAnswers) -> Unit
) {
    private val provider = DeviceLocationProvider(activity)
    private var permission by mutableStateOf(locationPermission(activity))
    private var answers by mutableStateOf(answers)
    private var isBackFromSettings = false
    private var wantsBackgroundAfterForeground = false
    private var backgroundAskedAtMs = 0L
    internal var launch: () -> Unit = {}
    internal var launchBackground: () -> Unit = {}

    val access: LocationAccess get() = locationAccess(permission, answers)

    /** True when this build's merged manifest declares ACCESS_BACKGROUND_LOCATION. */
    val isBackgroundDeclared: Boolean = provider.isBackgroundLocationDeclared()

    /** True only when background location is declared and both foreground and background access are granted. */
    var hasBackgroundPermission by mutableStateOf(provider.hasBackgroundLocationPermission())
        private set

    /** Android's own localized label for "Allow all the time". */
    val backgroundPermissionOptionLabel: String = provider.backgroundPermissionOptionLabel()

    /** True if the first-start automatic foreground location question ran during this start. */
    var askedForegroundOnStart by mutableStateOf(false)
        internal set

    /** The location is off for every app. */
    var isPhoneOff by mutableStateOf(!provider.isPhoneLocating())
        private set

    /** On as well while Android's question is open, so that it goes back only if the answer is no. */
    val isSwitchOn: Boolean
        get() = access == LocationAccess.ON || question.askedAtMs != 0L && access == LocationAccess.OFF

    fun switch(isOn: Boolean) = when {
        !isOn -> keep(answers.copy(isTurnedOff = true))
        permission.isGranted -> keep(answers.copy(isTurnedOff = false))
        else -> ask()
    }

    fun ask() {
        if (question.askedAtMs != 0L) return
        question.showedRationale = permission.showsRationale
        question.askedAtMs = SystemClock.elapsedRealtime()
        launch()
    }

    /**
     * Asks Android for background approximate location, always requesting foreground location first
     * when missing (or opening app settings when Android no longer asks). Never asks in a build that
     * does not declare ACCESS_BACKGROUND_LOCATION.
     */
    fun askBackground() {
        if (!isBackgroundDeclared) return
        look()
        if (answers.isTurnedOff && permission.isGranted) keep(answers.copy(isTurnedOff = false))
        if (hasBackgroundPermission) return
        if (!permission.isGranted) {
            if (access == LocationAccess.BLOCKED) {
                openAppSettings()
            } else {
                wantsBackgroundAfterForeground = true
                ask()
            }
            return
        }
        requestBackgroundPermission()
    }

    private fun requestBackgroundPermission() {
        if (!isBackgroundDeclared) return
        backgroundAskedAtMs = SystemClock.elapsedRealtime()
        launchBackground()
    }

    fun onAnswer() {
        val askedAt = question.askedAtMs.takeIf { it != 0L } ?: return look()
        val before = LocationPermission(isGranted = false, showsRationale = question.showedRationale)
        val after = locationPermission(activity)
        val tookMs = SystemClock.elapsedRealtime() - askedAt
        question.askedAtMs = 0L
        permission = after
        keep(answers.answered(before, after, tookMs))
        hasBackgroundPermission = provider.hasBackgroundLocationPermission()
        Log.i(TAG, "Location $access after $tookMs ms")
        val continueToBackground = wantsBackgroundAfterForeground
        wantsBackgroundAfterForeground = false
        if (continueToBackground && after.isGranted && !hasBackgroundPermission) {
            requestBackgroundPermission()
        }
    }

    fun onBackgroundAnswer() {
        val askedAt = backgroundAskedAtMs
        backgroundAskedAtMs = 0L
        val tookMs = if (askedAt != 0L) SystemClock.elapsedRealtime() - askedAt else Long.MAX_VALUE
        look()
        // If Android auto-denied without opening its location settings screen, open app settings directly
        if (!hasBackgroundPermission && askedAt != 0L && tookMs < LocationAnswers.SEEN_MS) {
            openAppSettings()
        }
    }

    /** Whatever was changed in Android's settings, or has run out, while Sleet was away. */
    fun look() {
        permission = locationPermission(activity)
        isPhoneOff = !provider.isPhoneLocating()
        hasBackgroundPermission = provider.hasBackgroundLocationPermission()
        keep(answers)
    }

    /**
     * Android does not tell whether it would ask again now, only answers in the user's place if not. That
     * shows nothing, and whoever comes back from the settings has just chosen something there.
     */
    fun onReturn() {
        if (!isBackFromSettings) return
        isBackFromSettings = false
        if (access == LocationAccess.BLOCKED) ask()
    }

    /** Sleet has been in front for a while, which it is not under a question. */
    fun forgetLostQuestion() {
        if (SystemClock.elapsedRealtime() - question.askedAtMs !in 0 until QUESTION_LOST_MS) question.askedAtMs = 0L
    }

    /** Sleet's own page in Android's settings. */
    fun openAppSettings() {
        isBackFromSettings = true
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
    }

    /** Where the location is turned on for the whole phone. */
    fun openPhoneSettings() = open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

    private fun open(intent: Intent) {
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No such settings", e)
        }
    }

    private fun keep(next: LocationAnswers) {
        val latest = next.upToDate(permission)
        if (latest == answers) return
        answers = latest
        store(latest)
    }

    private companion object {
        const val TAG = "SleetLocation"
    }
}

/** Asks Android's question by itself once, over the first frame, if nobody has been asked on this phone. */
@Composable
internal fun rememberLocationControl(
    start: LocationAnswers,
    askOnFirstStart: Boolean = true,
    store: suspend (LocationAnswers) -> Unit
): LocationControl {
    val activity = checkNotNull(LocalActivity.current)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val question = rememberSaveable(saver = LocationQuestion.Saver) { LocationQuestion() }
    val writes = remember { Mutex() }
    val control = remember(activity) {
        LocationControl(activity, start, question) { answers -> scope.launch { writes.withLock { store(answers) } } }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { control.onAnswer() }
    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        control.onBackgroundAnswer()
    }
    control.launch = { launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }
    control.launchBackground = {
        if (control.isBackgroundDeclared) backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    }

    DisposableEffect(control, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) control.look()
            if (event == Lifecycle.Event.ON_RESUME) control.onReturn()
        }
        lifecycle.addObserver(observer)
        // It can be changed from the notification shade too, without leaving Sleet
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = control.look()
        }
        activity.registerReceiver(receiver, IntentFilter(LocationManager.MODE_CHANGED_ACTION), Context.RECEIVER_NOT_EXPORTED)
        onDispose {
            lifecycle.removeObserver(observer)
            activity.unregisterReceiver(receiver)
        }
    }
    LaunchedEffect(control, lifecycle, askOnFirstStart) {
        if (!askOnFirstStart) return@LaunchedEffect
        lifecycle.withResumed { }
        // The picture behind the question has to be there first
        repeat(2) { withFrameNanos { } }
        if (control.access == LocationAccess.UNASKED) {
            control.askedForegroundOnStart = true
            control.ask()
        }
    }
    LaunchedEffect(control, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(QUESTION_LOST_MS)
            control.forgetLostQuestion()
        }
    }
    return control
}
