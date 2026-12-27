package com.sparkweather.app

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sparkweather.core.data.REFRESH_AGE_MS
import com.sparkweather.core.designsystem.PixelTinyIcon
import com.sparkweather.core.model.LocationList
import com.sparkweather.core.model.SavedLocation
import com.sparkweather.core.model.WeatherSnapshot
import com.sparkweather.core.shaders.PixelLiquidGlassCircleButton

/**
 * A city that was found by searching and is looked at without being in the list. It has a page behind
 * those of the list and nothing else: no card, no dot, no pin on other maps, and nothing of it is stored.
 * That is the page it keeps if it is added, so adding it changes nothing on screen.
 */
@Stable
internal class CityPreview {
    /** Null once it is closed or added. */
    var city by mutableStateOf<SavedLocation?>(null)
        private set

    /** The city whose page was open before. */
    var returnTo: String? = null
        private set

    /** Counts up, so that every look at a city starts at the top of its page. */
    var visit = 0
        private set

    fun pages(shown: List<SavedLocation>): List<SavedLocation> =
        city?.takeIf { looked -> shown.none { it.id == looked.id } }?.let { shown + it } ?: shown

    /**
     * Somebody taps [place] among the search results. Returns the card it has already, else null: then
     * [city] is what to show. [all] is the stored list, and [open] the city whose page is open.
     */
    fun lookAt(all: List<SavedLocation>, place: SavedLocation, open: String?): SavedLocation? {
        val existing = LocationList.find(LocationList.shown(all), place)
        if (existing != null) {
            close()
            return existing
        }
        if (city == null) returnTo = open
        city = LocationList.entryOf(all, place)
        visit++
        return null
    }

    /** The stored list with [place] in it, or null if it has a card already. */
    fun add(all: List<SavedLocation>, place: SavedLocation): List<SavedLocation>? {
        if (LocationList.find(LocationList.shown(all), place) != null) return null
        val added = LocationList.add(all, place)
        if (city?.id == LocationList.entryOf(all, place).id) close()
        return added
    }

    /** Forgets the city and returns the one to go back to. */
    fun close(): String? {
        city = null
        return returnTo.also { returnTo = null }
    }

    companion object {
        /**
         * A screen that is made anew forgets the city, but not where to go back to. It goes on counting, or
         * the next city would open where the last one had been scrolled to.
         */
        val Saver = listSaver<CityPreview, Any?>(
            save = { listOf(it.returnTo, it.visit) },
            restore = { (returnTo, visit) ->
                CityPreview().also {
                    it.returnTo = returnTo as String?
                    it.visit = visit as Int
                }
            }
        )
    }
}

/** Whether a forecast is young enough to be shown again without asking for a new one. */
internal fun WeatherSnapshot?.isRecent(nowMs: Long): Boolean =
    this != null && isLive && nowMs - fetchedAtEpochMs in 0 until REFRESH_AGE_MS

/** The two buttons above a [CityPreview], where the list has its own. */
internal object PreviewButtons {
    private val Size = 48.dp
    private val Side = 16.dp

    /** What the city's name leaves free at each side of the window for them. */
    val Room = Side + Size + 8.dp

    @Composable
    fun BoxScope.Buttons(cityName: String, onClose: () -> Unit, onAdd: () -> Unit) {
        Button("close", stringResource(R.string.action_close), Alignment.TopStart, onClose)
        Button("plus", stringResource(R.string.locations_add_cd, cityName), Alignment.TopEnd, onAdd)
    }

    @Composable
    private fun BoxScope.Button(icon: String, description: String, place: Alignment, onClick: () -> Unit) {
        PixelLiquidGlassCircleButton(
            size = Size,
            onClick = onClick,
            modifier = Modifier
                .align(place)
                .statusBarsPadding()
                .padding(top = 10.dp, start = Side, end = Side)
                .semantics { contentDescription = description }
        ) {
            PixelTinyIcon(type = icon, modifier = Modifier.size(20.dp))
        }
    }
}
