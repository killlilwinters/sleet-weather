package com.sleetweather.app.map

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Size
import com.sleetweather.core.data.GridSource
import com.sleetweather.core.data.GridStatus
import com.sleetweather.core.data.GridWindow
import com.sleetweather.core.data.MapForecasts
import com.sleetweather.core.model.GridVariable
import com.sleetweather.core.model.PointSeries
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherGrid
import com.sleetweather.core.model.WeatherMapLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.floor

internal sealed interface MapDataStatus {
    data object Loading : MapDataStatus
    data object Ready : MapDataStatus
    /** Shown, but some places have no value from the source. */
    data object Partial : MapDataStatus
    data class Offline(val savedAtMs: Long) : MapDataStatus
    data class RateLimited(val retryAtMs: Long) : MapDataStatus
    data object Failed : MapDataStatus
}

/** What the map shows at this moment. Where the timeline stands is no part of it: every answer has all hours. */
internal class ForecastView(
    val layer: WeatherMapLayer,
    val source: GridSource,
    val camera: MapCamera,
    val viewport: Size,
    val density: Float,
    /** By a finger, a fling or a flight. */
    val isMoved: Boolean,
    val nowSec: Double,
    val places: List<SavedLocation>
)

/** The forecast of the full map, kept to what is on screen. */
@Stable
internal class MapForecast(
    private val grids: MapForecasts,
    private val build: suspend (WeatherMapLayer, WeatherGrid) -> MapField = { layer, grid -> MapField.build(layer, grid) }
) {
    var field by mutableStateOf<MapField?>(null)
        private set
    /** Where the forecast on screen has thunderstorms. Null if it has none, or on another layer. */
    var storms by mutableStateOf<Thunderstorms?>(null)
        private set
    var places by mutableStateOf<Map<String, PointSeries>>(emptyMap())
        private set
    var status by mutableStateOf<MapDataStatus>(MapDataStatus.Loading)
        private set
    /** The forecast that took the place of one already on screen, gaps or not: it must not vanish. */
    private var successor by mutableStateOf<MapField?>(null)

    /** False only until the first forecast of [layer] is in: half of it would show as gaps in the data. */
    fun isReady(layer: WeatherMapLayer): Boolean =
        field?.let { it.layer == layer && (it.isComplete || it === successor) } == true ||
            status != MapDataStatus.Loading

    private data class Need(
        val layer: WeatherMapLayer,
        val source: GridSource,
        val window: GridWindow,
        val places: List<SavedLocation>,
        val step: Long
    )

    /**
     * Loads the forecast for what is on screen: cache first, then the network once the map rests.
     * While a finger or its fling moves the map, the forecast on it stays and moves along. It waits
     * for nothing else, neither the timeline nor an answer for where the map was before.
     */
    suspend fun maintain(view: () -> ForecastView?) {
        var held: GridWindow? = null
        var isFirst = true
        snapshotFlow {
            val now = view() ?: return@snapshotFlow null
            // The short span is a second download on top of the first, so it goes without spare points
            val spare = if (now.source == GridSource.PRECIPITATION_15MIN) 0 else 1
            val exact = gridWindow(now.camera, now.viewport.width, now.viewport.height, now.density, spare)
            val window = held?.takeIf { now.isMoved || it.stillServes(exact, spare) } ?: exact
            Need(now.layer, now.source, window, now.places, floor(now.nowSec / now.source.stepSec).toLong())
        }.distinctUntilChanged().collectLatest { need ->
            if (need == null) return@collectLatest
            held = need.window
            show(need, isFinal = false)
            if (field?.let { it.layer == need.layer && it.isComplete && it.grid.matches(need.window) } != true) {
                status = MapDataStatus.Loading
            }
            if (!isFirst) {
                delay(SETTLE_MS)
                // The answer for the last view may just have come, and have some of this one
                show(need, isFinal = false)
            }
            isFirst = false
            while (true) {
                // Several answers can be on their way, as the map was moved before the first was there
                val result = grids.refresh(need.source, need.window, need.places) { show(need, isFinal = false) }
                show(need, isFinal = true)
                val shown = field?.takeIf { it.layer == need.layer }
                status = when (result) {
                    GridStatus.Complete -> if (shown?.isComplete == false) MapDataStatus.Partial else MapDataStatus.Ready
                    GridStatus.Offline ->
                        MapDataStatus.Offline(shown?.grid?.takeIf { it.touches(need.window) }?.fetchedAtMs ?: 0L)
                    is GridStatus.RateLimited -> MapDataStatus.RateLimited(result.retryAtMs)
                    is GridStatus.Failed -> MapDataStatus.Failed
                }
                when (result) {
                    GridStatus.Complete -> break
                    is GridStatus.RateLimited ->
                        delay((result.retryAtMs - System.currentTimeMillis()).coerceAtLeast(5_000L))
                    GridStatus.Offline -> delay(15_000L)
                    is GridStatus.Failed -> delay(60_000L)
                }
            }
        }
    }

    /** Shows what is known by now. [isFinal] says that no more of it is on its way. */
    private suspend fun show(need: Need, isFinal: Boolean) {
        places = grids.cachedPlaces(need.source, need.places)
        showCached(need.layer, need.source, need.window, isFinal)
    }

    private suspend fun showCached(layer: WeatherMapLayer, source: GridSource, window: GridWindow, isFinal: Boolean) {
        val grid = grids.cached(source, window)
        val old = field?.takeIf { it.layer == layer && it.grid.stepSec == source.stepSec }
        if (old != null && !(grid.covers && grid.mayReplace(old.grid, layer.mainVariable, isFinal))) return
        if (!isFinal && old != null && grid.tellsNoMoreThan(old.grid, layer.mainVariable)) {
            if (isReady(layer)) successor = old
            return
        }
        // Thunder is only in the hourly forecast; the short span reads it from what is saved of that
        val hourly = when {
            layer != WeatherMapLayer.PRECIPITATION -> null
            source == GridSource.WEATHER -> grid
            else -> grids.cached(GridSource.WEATHER, window)
        }
        storms = hourly?.let(::Thunderstorms)?.takeIf { it.isForecast }
        if (grid.covers) {
            val next = build(layer, grid)
            if (old != null && isReady(layer)) successor = next
            field = next
        } else {
            // Another layer's colours would be read with the wrong legend, and another span's times
            // with the wrong clock
            field = null
        }
    }

    /** Whether any of the saved forecast lies in [window]: the camera may have left it behind. */
    private fun WeatherGrid.touches(window: GridWindow): Boolean {
        val step = 1.0 / WeatherGrid.pointsPerWorld(window.level)
        return firstColumn * spacing < (window.firstColumn + window.columns - 1) * step &&
            (firstColumn + columns - 1) * spacing > window.firstColumn * step &&
            firstRow * spacing < (window.firstRow + window.rows - 1) * step &&
            (firstRow + rows - 1) * spacing > window.firstRow * step
    }

    /** The same view at the same hour with as many gaps: no reason to make its pictures again. */
    private fun WeatherGrid.tellsNoMoreThan(other: WeatherGrid, variable: GridVariable): Boolean {
        fun WeatherGrid.gaps() = (0 until steps).sumOf { step -> slice(variable, step)?.count { it.isNaN() } ?: 0 }
        return level == other.level && firstColumn == other.firstColumn && firstRow == other.firstRow &&
            columns == other.columns && rows == other.rows && startStep == other.startStep &&
            fetchedAtMs == other.fetchedAtMs && gaps() == other.gaps()
    }

    private fun WeatherGrid.matches(window: GridWindow): Boolean =
        level == window.level && firstColumn == window.firstColumn && firstRow == window.firstRow &&
            columns == window.columns && rows == window.rows

    private companion object {
        /** Somebody who lifts the finger often drags on at once: each request costs quota. */
        const val SETTLE_MS = 380L
    }
}
