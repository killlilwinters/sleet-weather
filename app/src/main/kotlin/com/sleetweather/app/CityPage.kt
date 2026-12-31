package com.sleetweather.app

import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import com.sleetweather.app.wear.WearCard
import com.sleetweather.app.wear.WearWords
import com.sleetweather.app.wind.WindTree
import com.sleetweather.app.wind.treeWeather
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
import com.sleetweather.core.model.WindForm
import com.sleetweather.core.shaders.CardPinLine
import com.sleetweather.core.shaders.LocalCardPinLine
import com.sleetweather.app.postcard.PostcardRequest

/** Between the cards. The margins beside them are the window's, see [PageRoom]. */
internal val CardGap = WindowLayout.GAP.dp

/** Under the last line of a page that has no dock. */
private val PageFoot = 28.dp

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
    onSendPostcard: (PostcardRequest) -> Unit,
    /** Not 0 for a city that is only looked at, see [CityPreview.visit]. */
    visit: Int = 0,
    /** How much of the page's foot is off the screen, on a [CityPreviewSheet]. */
    cutOff: Dp = 0.dp,
    /** The real status bar, which on a sheet is not the page's [statusBar]. */
    windowStatusBar: Dp = statusBar,
    /** What moves the page of a wide window, else null. */
    sidebar: Sidebar? = null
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

    val window = LocalWindowLayout.current
    val room = content.page
    val foot = if (window.isWide) navigationBar + PageFoot else Dock.cover(navigationBar)
    val hasLongSkyline = skylines != null && window.hasLongSkyline(room)
    val board = remember(scroll) { CardBoard(content.rows, scroll).also { it.isFixed = visit > 0 } }
    val view = LocalView.current
    val dockTop = with(LocalDensity.current) { windowHeight - foot.toPx() }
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
    val leftRoom = if (parts >= plan.size) {
        Modifier
    } else {
        val restored = remember(scroll) { Snapshot.withoutReadObservation { scroll.value } }
        Modifier.heightIn(min = with(LocalDensity.current) { (restored + windowHeight).toDp() })
    }

    CompositionLocalProvider(LocalCardPinLine provides pinLine) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val content = measurable.measure(constraints)
                    board.stay(pinLine.cardsTopPx)
                    layout(content.width, content.height) { content.place(0, 0) }
                }
                .verticalScroll(state = scroll, overscrollEffect = overscroll)
                .then(leftRoom)
                .onPlaced { pinLine.content = it }
                .then(if (hasWeather) Modifier.arrangesCards(board, editing) else Modifier)
                .padding(top = statusBar + 18.dp, bottom = foot + cutOff, start = room.start.dp, end = room.end.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (parts >= PagePlan.HEADER) {
                Box(if (sidebar == null) Modifier else Modifier.glidesWith(sidebar, window)) {
                    CollapsingWeatherHeader(
                        snapshot = snapshot,
                        demoOverride = demoOverride,
                        missing = note.takeIf { !hasWeather },
                        skyline = skylines?.takeIf { hasWeather }?.let { shared ->
                            HeaderSkyline(content.skylineOf, content.scene, shared, isSeen = { assembly.isSeen }, page = room, pageAlpha = {
                                // It stands on the cards, and so goes and comes with them
                                mapMorph.page.value * (sidebar?.cards ?: 1f)
                            })
                        },
                        useFahrenheit = prefs.useFahrenheit,
                        scrollState = scroll,
                        pinLine = pinLine,
                        placement = remember(windowHeight, statusBar, windowStatusBar, foot, visit, cutOff, room, window, hasLongSkyline) {
                            fun below(statusBar: Dp, height: Int, sideRoom: Dp = 0.dp, onPage: HeaderPlacement? = null) = HeaderPlacement(
                                windowHeightPx = height,
                                columnTop = statusBar + 18.dp,
                                pinnedTop = statusBar + 6.dp,
                                bottomCover = foot,
                                skyTop = statusBar,
                                start = if (window.kind == WindowKind.PHONE) null else window.pageStartOf(visit) + room.start.dp,
                                sideRoom = sideRoom,
                                cardTop = room.cardTop,
                                hasLongSkyline = hasLongSkyline,
                                onPage = onPage
                            )
                            if (visit == 0) {
                                below(statusBar, windowHeight, sideRoom = window.titleSideRoom)
                            } else {
                                below(
                                    statusBar,
                                    windowHeight - cutOffPx,
                                    sideRoom = PreviewButtons.Room - room.start.dp,
                                    onPage = below(windowStatusBar, windowHeight)
                                )
                            }
                        }
                    )
                }
            }

            // All but the header makes way for the map
            Column(modifier = if (sidebar == null) Modifier.fadesBehindMap(mapMorph) else Modifier.fadesBehindMap(mapMorph) { sidebar.cards * sidebar.page }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (hasWeather) {
                    CardBoardLayout(board, isBuilt = { plan.has(it, parts) }, page = { pinLine.content }, columns = room.columns) { card ->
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
                            PageCard.WEAR -> {
                                val is24Hour = rememberIs24Hour()
                                WearCard(
                                    form = prefs.wearForm,
                                    plan = remember(content.wear, snapshot, hours, units, is24Hour) {
                                        content.wear.plan(snapshot, hours.takeIf { demoOverride != null }, WearWords(strings, is24Hour, units::temp))
                                    },
                                    scene = remember(snapshot, sceneOf) { sceneOf(snapshot) },
                                    onOpen = { onOpenDetail(DetailRequest(DetailMetric.WEAR)) }
                                )
                            }
                            PageCard.WIND if prefs.windForm == WindForm.TREE -> {
                                val is24Hour = rememberIs24Hour()
                                val scene = remember(snapshot, sceneOf) { sceneOf(snapshot) }
                                val lab = content.tree
                                // The lab's wind is that of the whole card, or its words would say something else than its tree
                                val shown = remember(snapshot, lab?.copy(sent = 0)) { lab?.on(snapshot) ?: snapshot }
                                val tree = remember(shown, lab, scene, is24Hour) {
                                    WindTree(lab?.weather(snapshot) ?: snapshot.treeWeather(), scene, shown, is24Hour, lab?.sent ?: 0)
                                }
                                MetricPageCard(
                                    card = card,
                                    snapshot = shown,
                                    windUnit = prefs.windUnit,
                                    units = units,
                                    detailStore = detailStore,
                                    isSouthernHemisphere = location.latitude < 0.0,
                                    onOpenDetail = { onOpenDetail(DetailRequest(it)) },
                                    tree = tree
                                )
                            }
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
                    // Under both lanes and in their middle, no wider than a card
                    val footer = if (room.columns == 2) Modifier else Modifier.widthIn(max = room.cardWidth.dp)
                    Spacer(modifier = Modifier.height(12.dp))
                    ReportIssueCard(onReportIssue, footer)
                    Spacer(modifier = Modifier.height(20.dp))
                    FooterRows(footer) {
                        if (demoOverride == null && PostcardRequest.mayBeSent(snapshot)) {
                            SendPostcardRow { onSendPostcard(PostcardRequest(snapshot, note)) }
                        }
                        // The cards are arranged with the dock's buttons, which a city that is only looked at lacks
                        if (visit == 0) ArrangeCardsRow { if (editing.mayStart()) editing.start(board) }
                        OpenInMapsRow(location)
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    DataCredits(note = note, modifier = footer, showsMap = true)
                }
            }
        }
    }
}

/** The header stays in the middle of what the sidebar leaves it, and goes with the page as the city changes. */
private fun Modifier.glidesWith(sidebar: Sidebar, window: WindowLayout): Modifier = graphicsLayer {
    translationX = sidebar.headerShift(window.sidebar.dp.toPx())
    alpha = sidebar.page
}

/** On a sheet the sky begins with the sheet. */
private fun WindowLayout.pageStartOf(visit: Int): Dp = (if (visit > 0) 0f else pageStart).dp

/** Beside the title, for the button that opens the sidebar. */
private val WindowLayout.titleSideRoom: Dp
    get() = if (isWide && !isSidebarOpen) (SidebarStyle.ButtonStart + SidebarStyle.Button + 8.dp - page.start.dp).coerceAtLeast(0.dp) else 0.dp

private val ForecastTab.detailMetric: DetailMetric
    get() = when (this) {
        ForecastTab.CONDITIONS -> DetailMetric.CONDITIONS
        ForecastTab.PRECIPITATION -> DetailMetric.PRECIPITATION
        ForecastTab.WIND -> DetailMetric.WIND
    }
