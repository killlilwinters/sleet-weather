package com.sleetweather.core.data

import android.content.Context
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WaveForecast
import kotlinx.coroutines.CancellationException

/**
 * Which waves may be asked for without the user, by the rules of [RefreshGate] but with holds of its own:
 * a refusal of the marine server says nothing about the ordinary weather, nor the other way round. Only
 * what that server answered is stored for the next start, and one request without an answer holds back
 * no other city. The app and the widgets share it, from any thread.
 */
internal class MarineRequests(
    savedUntilMs: Long = 0L,
    savedNetwork: Long = PhoneNetwork.ANY,
    private val clock: () -> Long = System::currentTimeMillis,
    network: () -> Long = PhoneNetwork::current,
    save: (untilMs: Long, network: Long) -> Unit = { _, _ -> }
) {
    private val gate = RefreshGate(isConnectionForAll = false, network)
        .apply { resume(savedUntilMs, savedNetwork, clock(), save) }

    /**
     * The waves to show at [place]: the [stored] ones while they are recent, else what [ask] brings. If
     * that fails or has to wait, the stored ones stay, unless they are another coast's. What the user
     * asks for ([isAsked]) waits for nothing, as with the weather.
     */
    suspend fun wavesFor(
        place: SavedLocation,
        stored: WaveForecast?,
        isAsked: Boolean,
        onFailure: (Exception) -> Unit = {},
        ask: suspend () -> WaveForecast
    ): WaveForecast? {
        if (stored?.reusableAt(place, clock()) == true) return stored
        val own = stored?.takeIf { it.isFor(place) }
        if (!isAsked && synchronized(gate) { gate.isHeld(place.id, clock()) }) return own
        return try {
            ask().also { synchronized(gate) { gate.succeeded(place.id) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            synchronized(gate) { gate.failed(place.id, e, clock()) }
            onFailure(e)
            own
        }
    }

    /** What failed for the place a city has left says nothing about the new one. */
    fun moved(id: String) = synchronized(gate) { gate.moved(id) }

    companion object {
        private const val UNTIL = "marine_until"
        private const val ON = "marine_on"
        private var shared: MarineRequests? = null

        @Synchronized
        fun get(context: Context): MarineRequests = shared ?: run {
            val file = context.getSharedPreferences("requests", Context.MODE_PRIVATE)
            PhoneNetwork.watch(context)
            MarineRequests(file.getLong(UNTIL, 0L), file.getLong(ON, PhoneNetwork.ANY)) { until, network ->
                file.edit().putLong(UNTIL, until).putLong(ON, network).apply()
            }.also { shared = it }
        }
    }
}
