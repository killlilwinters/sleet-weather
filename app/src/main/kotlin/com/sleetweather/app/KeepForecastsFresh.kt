package com.sleetweather.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sleetweather.core.data.LocateTrigger
import com.sleetweather.core.data.PhoneNetwork
import com.sleetweather.core.data.REFRESH_AGE_MS
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withTimeoutOrNull

/** However soon something is due, the next look waits this long, so this can never spin. */
private const val MIN_WAIT_MS = 30_000L

/** A new network needs a moment to work, and one that comes and goes must not cause a look each time. */
private const val NETWORK_SETTLES_MS = 3_000L

/**
 * Calls [refresh] at launch and at every return to the app, then whenever it says the next forecast
 * or location retry comes due, [wakes] asks for a look, or the phone is on another network, for as
 * long as the app stays in front. Runs in STARTED so nothing locates in the background.
 */
@Composable
internal fun KeepForecastsFresh(
    wakes: Flow<LocateTrigger>,
    refresh: suspend (trigger: LocateTrigger) -> Long
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latest by rememberUpdatedState(refresh)
    LaunchedEffect(lifecycle, wakes) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            runRefreshLoop(
                wakes = wakes,
                networkChanges = PhoneNetwork.changes,
                currentNetwork = PhoneNetwork::current,
                refresh = { latest(it) }
            )
        }
    }
}

/**
 * Foreground refresh loop behind [KeepForecastsFresh]: runs an initial [LocateTrigger.ARRIVAL],
 * then sleeps until the returned wait elapses, [wakes] fires, or the phone switches networks.
 * [awaitWake] and [pause] default to real time; tests pass a virtual clock.
 */
internal suspend fun runRefreshLoop(
    wakes: Flow<LocateTrigger>,
    networkChanges: Flow<Long>,
    currentNetwork: () -> Long,
    refresh: suspend (trigger: LocateTrigger) -> Long,
    awaitWake: suspend (timeoutMs: Long, block: suspend () -> LocateTrigger) -> LocateTrigger? = { ms, block ->
        withTimeoutOrNull(ms) { block() }
    },
    pause: suspend (Long) -> Unit = { delay(it) }
) {
    var trigger = LocateTrigger.ARRIVAL
    while (true) {
        val network = currentNetwork()
        val wait = refresh(trigger)
        val next = awaitWake(wait.coerceIn(MIN_WAIT_MS, REFRESH_AGE_MS)) {
            merge(
                wakes,
                networkChanges.filter { it != network }.map { LocateTrigger.NETWORK_CHANGED }
            ).first()
        }
        if (next == LocateTrigger.NETWORK_CHANGED) pause(NETWORK_SETTLES_MS)
        trigger = next ?: LocateTrigger.SCHEDULED
    }
}
