package com.sleetweather.app

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sleetweather.app.detail.DetailSheetShell
import com.sleetweather.app.detail.DetailSheetState
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.detail.sheetTop
import com.sleetweather.core.data.REFRESH_AGE_MS
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.PixelLiquidGlassCircleButton
import kotlin.math.abs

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

/**
 * What the page of a [CityPreview] lies on: the sheet of the details. Around any other page it does nothing,
 * so that a page never is composed anew because it becomes a sheet or no longer is one.
 */
@Composable
internal fun CityPreviewSheet(transition: WeatherTransitionState, pixelSizePx: Float, content: @Composable () -> Unit) {
    val isSheet = transition.isSheet
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val cell = LocalPixelCell.current
    val window = LocalWindowLayout.current
    DetailSheetShell(
        state = transition.sheet,
        interactive = isSheet && !transition.isShowingLocations,
        pixelSizePx = pixelSizePx,
        surface = Color.Black,
        isSheet = isSheet,
        movesPicture = true
    ) {
        // The page is that of the main screen, whose parts do not go by the cell of the sheets
        CompositionLocalProvider(LocalPixelCell provides cell) {
            Box(
                Modifier
                    .then(if (isSheet) Modifier.endingBelowWindow(window.sheetTop(statusBar)).pulledByHeader(transition.sheet) else Modifier)
                    .fillMaxSize()
            ) { content() }
        }
    }
}

/** As tall as the window although it begins lower: the sky is not made anew in another size. */
private fun Modifier.endingBelowWindow(top: Dp): Modifier = layout { measurable, constraints ->
    val hiddenPx = top.roundToPx()
    val page = measurable.measure(constraints.copy(maxHeight = constraints.maxHeight + hiddenPx))
    layout(page.width, page.height - hiddenPx) { page.place(0, 0) }
}

/**
 * The header of a page belongs to what scrolls, and that of a detail sheet does not. So that both can be
 * pulled down by it at any time, a finger coming down on the pinned header is taken before the page has it.
 */
@Composable
private fun Modifier.pulledByHeader(sheet: DetailSheetState): Modifier = pointerInput(sheet) {
    val header = PreviewButtons.HeaderHeight.toPx()
    val button = PreviewButtons.Room.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val isOnButton = down.position.x < button || down.position.x > size.width - button
        if (down.position.y > header || isOnButton) return@awaitEachGesture
        val tracker = VelocityTracker().apply { addPointerInputChange(down) }
        var isPulling = false
        do {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            tracker.addPointerInputChange(change)
            if (isPulling) {
                sheet.dragBy(change.positionChange().y)
            } else {
                val moved = change.position - down.position
                val past = moved.y - viewConfiguration.touchSlop
                isPulling = past > 0f && moved.y > abs(moved.x)
                if (isPulling) sheet.dragBy(past)
                // Up or to the side is for the page
                else if (moved.getDistance() > viewConfiguration.touchSlop) break
            }
            if (isPulling) change.consume()
        } while (change.pressed)
        if (isPulling) sheet.release(tracker.calculateVelocity().y)
    }
}

/** Whether a forecast is young enough to be shown again without asking for a new one. */
internal fun WeatherSnapshot?.isRecent(nowMs: Long): Boolean =
    this != null && isLive && nowMs - fetchedAtEpochMs in 0 until REFRESH_AGE_MS

/** The two buttons in the upper corners of a [CityPreviewSheet], as large and as far in as on the iPhone. */
internal object PreviewButtons {
    private val Size = 46.dp
    private val Edge = 16.dp

    /** Inside the sheet, what the status bar is on other pages. */
    val TopRoom = 5.dp

    /** From the sheet's edge to the end of the pinned header. */
    val HeaderHeight = 88.dp

    /** What the city's name leaves free at each side of the window for them. */
    val Room = Edge + Size + 8.dp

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
                .padding(Edge)
                .semantics { contentDescription = description }
        ) {
            PixelTinyIcon(type = icon, modifier = Modifier.size(20.dp))
        }
    }
}
