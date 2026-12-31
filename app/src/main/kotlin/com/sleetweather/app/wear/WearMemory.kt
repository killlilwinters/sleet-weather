package com.sleetweather.app.wear

import com.sleetweather.core.model.WeatherSnapshot

/**
 * What the card has said of each place lately, so that a renewed forecast, a few tenths warmer, does not have
 * it say something else, and the next one the first thing again. It only ever decides within a degree of a
 * limit, where both are right. Not kept over a restart, and only asked on the main thread.
 */
internal class WearMemory {
    private class Entry(val epochSec: Long, val said: WearSaid)

    private val byPlace = HashMap<String, Entry>()

    fun plan(snapshot: WeatherSnapshot, words: WearWords): WearPlan {
        val place = snapshot.location.id
        val hour = snapshot.hourly.firstOrNull()?.epochSec ?: 0L
        val before = byPlace[place]?.takeIf { hour - it.epochSec in 0..LASTS_S }?.said
        return WearPlan.of(snapshot, words, before).also { if (it.top != null) byPlace[place] = Entry(hour, it.said) }
    }

    companion object {
        /** After this long somebody looks anew, as in the morning. */
        private const val LASTS_S = 3 * 3600L

        val ofTheCard = WearMemory()
    }
}
