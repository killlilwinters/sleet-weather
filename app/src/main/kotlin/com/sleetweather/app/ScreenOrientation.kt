package com.sleetweather.app

import android.app.Activity
import android.content.pm.ActivityInfo

/** From this width of the shorter side on, in dp, Android calls a screen large, and from version 16 on ignores what an app wants there. */
private const val LARGE_SCREEN_DP = 600f

/** Phones are held upright. A tablet or an unfolded phone is held either way, and each way has its layout. */
internal fun orientationFor(widthDp: Float, heightDp: Float): Int =
    if (minOf(widthDp, heightDp) >= LARGE_SCREEN_DP) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

/**
 * Asks for what fits the screen that the activity is on, which is another one after folding. By the whole
 * screen and not by the window, which can be half of it. In the manifest it is "nosensor": a phone starts
 * upright however it is held, and an unfolded one as it is made.
 */
internal fun Activity.followScreenOrientation() {
    val screen = windowManager.maximumWindowMetrics.bounds
    val density = resources.displayMetrics.density
    // Never compared with what is set: where Android ignores it, it also says that nothing is
    requestedOrientation = orientationFor(screen.width() / density, screen.height() / density)
}
