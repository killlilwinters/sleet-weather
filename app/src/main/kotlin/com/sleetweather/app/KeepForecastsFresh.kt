package com.sleetweather.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sleetweather.core.data.PhoneNetwork
import com.sleetweather.core.data.REFRESH_AGE_MS
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** However soon something is due, the next look waits this long, so this can never spin. */
private const val MIN_WAIT_MS = 30_000L

/** A new network needs a moment to work, and one that comes and goes must not cause a look each time. */
private const val NETWORK_SETTLES_MS = 3_000L

/**
 * Calls [refresh] at launch and at every return to the app, then whenever it says the next forecast
 * comes of age or the phone is on another network, for as long as the app stays in front. [refresh] returns that wait, and is told
 * whether this is an arrival rather than a later look.
 */
@Composable
internal fun KeepForecastsFresh(refresh: suspend (isArrival: Boolean) -> Long) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(refresh)
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var isArrival = true
            while (true) {
                val network = PhoneNetwork.current()
                // In the screen's scope: a request that is out is not thrown away when the app is left
                val wait = scope.async { latest(isArrival) }.await()
                isArrival = false
                val isElsewhere = withTimeoutOrNull(wait.coerceIn(MIN_WAIT_MS, REFRESH_AGE_MS)) {
                    PhoneNetwork.changes.first { it != network }
                } != null
                if (isElsewhere) delay(NETWORK_SETTLES_MS)
            }
        }
    }
}
