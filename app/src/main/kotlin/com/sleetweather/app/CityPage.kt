package com.sleetweather.app

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sleetweather.app.cards.CardBoard
import com.sleetweather.app.cards.CardBoardLayout
import com.sleetweather.app.cards.CardEditing
import com.sleetweather.app.cards.arrangesCards
import com.sleetweather.app.detail.DetailStore
import com.sleetweather.app.detail.unitFormat
import com.sleetweather.app.map.MapMorph
import com.sleetweather.app.map.MapOrigin
import com.sleetweather.app.map.PinSpace
import com.sleetweather.app.map.PrecipitationMapCard
import com.sleetweather.app.map.WindMapCard
import com.sleetweather.app.map.fadesBehindMap
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.DetailMetric
import com.sleetweather.core.model.DetailRequest
import com.sleetweather.core.model.ForecastTab
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SampleWeatherData
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.SizedCard
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherMapLayer
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.CardPinLine
import com.sleetweather.core.shaders.LocalCardPinLine

/** The iPhone's margin beside the cards, and the gap between them. */
private val CardSide = 20.dp
internal val CardGap = 10.dp

/**
 * One city in the pager: the header and all its cards. Everything it is given stays the same while
 * pages are swiped, so a moving page is never recomposed.
 */
@Composable
internal fun CityPage(
    assembly: PageAssembly,
    /** What is on the page, of which most is given in parts below. */
    content: PageContent,
    editing: CardEditing,
    location: SavedLocation,
    mapPins: List<PinSpace>,
    snapshot: WeatherSnapshot,
    demoOverride: WeatherCondition?,
    prefs: AppPreferences,
    forecastTab: ForecastTab,
    detailStore: DetailStore,
    mapMorph: MapMorph,
    /** Null where the user wants none. */
    skylines: CitySkylines?,
    statusBar: Dp,
    navigationBar: Dp,
    note: String?,
    /** Null where nothing stretches. Drawn around the whole pager, not here. */
    overscroll: OverscrollEffect?,
    onArrange: (cards: List<SizedCard>, moved: PageCard) -> Unit,
    onKeepWaves: (Boolean) -> Unit,
    sceneOf: (WeatherSnapshot) -> WeatherSceneState,
    onSelectTab: (ForecastTab) -> Unit,
    onOpenDetail: (DetailRequest) -> Unit,
    onOpenMap: (MapOrigin, WeatherMapLayer) -> Unit,
    onReportIssue: () -> Unit,
    /** Not 0 for a city that is only looked at, see [CityPreview.visit]. */
    visit: Int = 0,
    /** How much of the page's foot is off the screen, on a [CityPreviewSheet]. */
    cutOff: Dp = 0.dp,
    /** The real status bar, which on a sheet is not the page's [statusBar]. */
    windowStatusBar: Dp = statusBar
) {
    val hours = remember(demoOverride, snapshot) { demoOverride?.let { SampleWeatherData.hourlyFor(it) } ?: snapshot.hourly }
    val days = remember(demoOverride, snapshot) { demoOverride?.let { SampleWeatherData.dailyFor(it) } ?: snapshot.daily }
    val sunEvents = remember(demoOverride, snapshot) { if (demoOverride == null) snapshot.sunEvents else emptyList() }
    val strings = rememberAppStrings()
    val units = remember(prefs, strings) { prefs.unitFormat(strings) }
    val windowHeight = LocalWindowInfo.current.containerSize.height
    val cutOffPx = with(LocalDensity.current) { cutOff.roundToPx() }
    val scroll = key(visit) { rememberScrollState() }
    val pinLine = remember(scroll) { CardPinLine { scroll.value } }

    val hasWeather = content.hasWeather
    val plan = content.plan
    val parts = assembly.parts(isScrolled = { scroll.value > 0 })
        .coerceAtMost(if (hasWeather) PageAssembly.COMPLETE else PagePlan.HEADER)

    val board = remember(scroll) { CardBoard(content.rows, scroll).also { it.isFixed = visit > 0 } }
    val view = LocalView.current
    val dockTop = with(LocalDensity.current) { windowHeight - Dock.cover(navigationBar).toPx() }
    val arranged by rememberUpdatedState { cards: List<SizedCard>, moved: PageCard -> onArrange(content.toStore(cards), moved) }
    SideEffect {
        board.viewTop = { pinLine.linePx }
        board.viewBottom = { dockTop }
        board[PageCard.WAVES].sizes = if (content.hasWaveCard) PageCard.WAVES.sizes else listOf(PageCard.WAVES.standardSize)
        // Somebody sees it only on a page in view that is not still being put together
        board.update(if (board.isEditing) content.rowsToArrange else content.rows, moves = assembly.isComplete && assembly.isSeen)
    }
    DisposableEffect(board, editing, view) {
        board.onLift = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }
        board.onStep = { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        board.onArranged = { cards, moved -> arranged(cards, moved) }
        onDispose { if (editing.board === board) editing.stop() }
    }

    // A page that was left scrolled down must not lose its place while it is still too short for it
    val room = if (parts >= plan.size) {
        Modifier
    } else {
        val restored = remember(scroll) { Snapshot.withoutReadObservation { scroll.value } }
        Modifier.heightIn(min = with(LocalDensity.current) { (restored + windowHeight).toDp() })
    }

    CompositionLocalProvider(LocalCardPinLine provides pinLine) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(state = scroll, overscrollEffect = overscroll)
                .then(room)
                .onPlaced { pinLine.content = it }
                .then(if (hasWeather) Modifier.arrangesCards(board, editing) else Modifier)
                .padding(top = statusBar + 18.dp, bottom = Dock.cover(navigationBar) + cutOff, start = CardSide, end = CardSide),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (parts >= PagePlan.HEADER) {
                CollapsingWeatherHeader(
                    snapshot = snapshot,
                    demoOverride = demoOverride,
                    missing = note.takeIf { !hasWeather },
                    skyline = skylines?.takeIf { hasWeather }?.let { shared ->
                        HeaderSkyline(content.skylineOf, content.scene, shared, isSeen = { assembly.isSeen }, pageAlpha = { mapMorph.page.value })
                    },
                    useFahrenheit = prefs.useFahrenheit,
                    scrollState = scroll,
                    pinLine = pinLine,
                    placement = remember(windowHeight, statusBar, windowStatusBar, navigationBar, visit, cutOff) {
                        fun below(statusBar: Dp, height: Int, sideRoom: Dp = 0.dp, onPage: HeaderPlacement? = null) = HeaderPlacement(
                            windowHeightPx = height,
                            columnTop = statusBar + 18.dp,
                            pinnedTop = statusBar + 6.dp,
                            bottomCover = Dock.cover(navigationBar),
                            skyTop = statusBar,
                            sideRoom = sideRoom,
                            onPage = onPage
                        )
                        if (visit == 0) {
                            below(statusBar, windowHeight)
                        } else {
                            below(
                                statusBar,
                                windowHeight - cutOffPx,
                                sideRoom = PreviewButtons.Room - CardSide,
                                onPage = below(windowStatusBar, windowHeight)
                            )
                        }
                    }
                )
            }

            // All but the header makes way for the map
            Column(modifier = Modifier.fadesBehindMap(mapMorph), horizontalAlignment = Alignment.CenterHorizontally) {
                if (hasWeather) {
                    CardBoardLayout(board, isBuilt = { plan.has(it, parts) }, page = { pinLine.content }) { card ->
                        when (card) {
                            PageCard.HOURS -> HourlyForecastCard(
                                selectedTab = forecastTab,
                                onSelectTab = onSelectTab,
                                onOpenDetail = { onOpenDetail(DetailRequest(forecastTab.detailMetric)) },
                                hours = hours,
                                sunEvents = sunEvents,
                                timezoneId = snapshot.location.timezoneId,
                                useFahrenheit = prefs.useFahrenheit,
                                windUnit = prefs.windUnit,
                                isWhole = plan.isWhole(card, parts)
                            )
                            PageCard.DAYS -> TenDayForecastCard(
                                selectedTab = forecastTab,
                                onOpenDay = { onOpenDetail(DetailRequest(forecastTab.detailMetric, it)) },
                                items = days,
                                nowC = demoOverride?.defaultTempC ?: snapshot.current.tempC,
                                timezoneId = snapshot.location.timezoneId,
                                useFahrenheit = prefs.useFahrenheit,
                                windUnit = prefs.windUnit,
                                units = units,
                                isWhole = plan.isWhole(card, parts),
                                isFirst = plan.above(card) == 0f
                            )
                            PageCard.MAP -> if (forecastTab == ForecastTab.WIND) {
                                WindMapCard(location, prefs, snapshot) { onOpenMap(it, WeatherMapLayer.WIND) }
                            } else {
                                PrecipitationMapCard(
                                    location = location,
                                    pins = mapPins,
                                    prefs = prefs,
                                    snapshot = snapshot,
                                    morph = mapMorph,
                                    onOpen = { onOpenMap(it, WeatherMapLayer.PRECIPITATION) }
                                )
                            }
                            PageCard.WAVES -> WaveHeightCard(
                                waves = snapshot.waves,
                                state = content.waveCard,
                                isKept = content.cards.keepsWaves,
                                form = prefs.waveForm,
                                units = units,
                                scene = { remember(snapshot, sceneOf) { sceneOf(snapshot) } },
                                seed = location.id.hashCode(),
                                onKeep = onKeepWaves.takeIf { board.isEditing },
                                onOpen = { onOpenDetail(DetailRequest(DetailMetric.WAVES)) }
                            )
                            else -> MetricPageCard(
                                card = card,
                                snapshot = snapshot,
                                windUnit = prefs.windUnit,
                                units = units,
                                detailStore = detailStore,
                                isSouthernHemisphere = location.latitude < 0.0,
                                onOpenDetail = { onOpenDetail(DetailRequest(it)) }
                            )
                        }
                    }
                }
                if (plan.hasFooter(parts)) {
                    Spacer(modifier = Modifier.height(12.dp))
                    ReportIssueCard(onReportIssue)
                    Spacer(modifier = Modifier.height(20.dp))
                    FooterRows {
                        // The cards are arranged with the dock's buttons, which a city that is only looked at lacks
                        if (visit == 0) ArrangeCardsRow { if (editing.mayStart()) editing.start(board) }
                        OpenInMapsRow(location)
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    DataCredits(note = note, showsMap = true)
                }
            }
        }
    }
}

private val ForecastTab.detailMetric: DetailMetric
    get() = when (this) {
        ForecastTab.CONDITIONS -> DetailMetric.CONDITIONS
        ForecastTab.PRECIPITATION -> DetailMetric.PRECIPITATION
        ForecastTab.WIND -> DetailMetric.WIND
    }
