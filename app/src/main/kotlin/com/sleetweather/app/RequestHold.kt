package com.sleetweather.app

import android.content.Context
import com.sleetweather.core.data.PhoneNetwork
import com.sleetweather.core.data.RefreshGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps how long the server said to wait, and on which network, for the next start of the app. See [RefreshGate.resume]. */
internal object RequestHold {
    private const val FILE = "requests"
    private const val UNTIL = "held_until"
    private const val ON = "held_on"

    /** Call from the main thread, before the first forecast is asked for. */
    suspend fun restore(context: Context) {
        val file = withContext(Dispatchers.IO) {
            PhoneNetwork.watch(context)
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).also { it.all }
        }
        val savedNetwork = file.getLong(ON, PhoneNetwork.ANY)
        RefreshGate.ofThisRun.resume(file.getLong(UNTIL, 0L), savedNetwork, System.currentTimeMillis()) { until, network ->
            file.edit().putLong(UNTIL, until).putLong(ON, network).apply()
        }
    }
}
