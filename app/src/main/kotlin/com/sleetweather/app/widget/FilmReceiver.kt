package com.sleetweather.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Draws the widgets that somebody waits for, and makes their films. In the background Android leaves an app
 * two slow cores, on which each still picture alone takes seconds. Whoever is sent an urgent message has the
 * fast ones, though only for ten seconds, and up to Android 13 all other urgent messages of the phone wait
 * meanwhile. So each does a little, and what is left goes on with the next one.
 */
class FilmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ids = intent.getIntArrayExtra(IDS) ?: Widgets.idsThatMove(context)
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                Widgets.update(context, ids, FILM_MS)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val IDS = "ids"

        /** Enough for most films. */
        private const val FILM_MS = 3_000L

        /** @param ids the widgets to draw, or null for all that move. */
        fun send(context: Context, ids: IntArray? = null) = context.sendBroadcast(
            Intent(context, FilmReceiver::class.java).putExtra(IDS, ids).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        )
    }
}
