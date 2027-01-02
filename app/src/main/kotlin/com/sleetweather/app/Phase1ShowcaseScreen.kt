package com.sleetweather.app

import androidx.compose.foundation.layout.widthIn
import com.sleetweather.app.wear.LabWear
import com.sleetweather.app.wind.LabTree
import com.sleetweather.app.wear.wearDays
import com.sleetweather.core.shaders.SkyRoom
import android.appwidget.AppWidgetManager
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.app.postcard.PostcardMail
import com.sleetweather.app.postcard.PostcardRequest
import com.sleetweather.app.postcard.PostcardSheet
import com.sleetweather.app.detail.DetailStore
import com.sleetweather.app.detail.WeatherDetailHost
import com.sleetweather.app.detail.AppSettingsSheet
import com.sleetweather.app.detail.BackgroundLocationSheet
import com.sleetweather.app.detail.IssueMailSheet
import com.sleetweather.app.detail.UnitsSheet
import com.sleetweather.app.detail.drawnAboveSheet
import com.sleetweather.app.cards.CardEditing
import com.sleetweather.app.detail.sheetTop
import com.sleetweather.app.map.MapOrigin
import com.sleetweather.app.map.WeatherMapHost
import com.sleetweather.app.map.pinSpaces
import com.sleetweather.app.map.rememberMapMorph
import com.sleetweather.app.widget.BackgroundLocationWatch
import com.sleetweather.app.widget.MyLocationOutside
import com.sleetweather.app.widget.WidgetStore
import com.sleetweather.app.widget.WidgetSync
import com.sleetweather.app.widget.WidgetWork
import com.sleetweather.app.widget.Widgets
import com.sleetweather.core.data.LocateTrigger
import com.sleetweather.core.data.PreferencesRepository
import com.sleetweather.core.data.REFRESH_AGE_MS
import com.sleetweather.core.data.RefreshGate
import com.sleetweather.core.data.WeatherRepository
import com.sleetweather.core.data.isFor
import com.sleetweather.core.data.resolvePlaceChange
import com.sleetweather.core.data.reusableSavedForecast
import com.sleetweather.core.data.withWavesOf
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.designsystem.PixelWeatherTheme
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.DailyForecastItem
import com.sleetweather.core.model.DefaultLocations
import com.sleetweather.core.model.DetailRequest
import com.sleetweather.core.model.ForecastTab
import com.sleetweather.core.model.GeocodingResult
import com.sleetweather.core.model.HourlyForecastItem
import com.sleetweather.core.model.HourlyIconKind
import com.sleetweather.core.model.LocationAccess
import com.sleetweather.core.model.SampleWeatherData
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.TypographyMode
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherMapLayer
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.data.shortAirportName
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.PixelScale
import com.sleetweather.core.model.WaveForm
import com.sleetweather.core.model.WindForm
import com.sleetweather.core.model.WindUnit
import com.sleetweather.core.model.formatTemp
import com.sleetweather.core.model.shouldPromptBackgroundLocationOnOpen
import com.sleetweather.core.shaders.HoistedBackdropHost
import com.sleetweather.core.shaders.LightningControl
import com.sleetweather.core.shaders.GlassTouchState
import com.sleetweather.core.shaders.PixelLiquidGlassControl
import com.sleetweather.core.shaders.PixelLiquidGlassPanel
import com.sleetweather.core.shaders.PixelLiquidGlassSlider
import com.sleetweather.core.shaders.RecordedBackdropProvider
import com.sleetweather.core.shaders.SkyHandover
import com.sleetweather.core.shaders.ScreenGravity
import com.sleetweather.core.shaders.rememberScreenGravity
import com.sleetweather.core.shaders.recordBackdropOnce
import com.sleetweather.core.shaders.rememberSceneStretch
import com.sleetweather.core.shaders.stretchesPages
import com.sleetweather.core.shaders.trackGlassTouch
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import com.sleetweather.core.shaders.LocalHdrLight
import com.sleetweather.core.shaders.LocalWaterStage
import com.sleetweather.core.shaders.TreeRehearsal
import com.sleetweather.core.shaders.WaterRehearsal
import com.sleetweather.core.shaders.WaterStage
import com.sleetweather.core.shaders.PinnedCardColumn
import com.sleetweather.core.shaders.PixelLiquidGlassCard
import com.sleetweather.core.shaders.FreezableGlassCircleButton
import com.sleetweather.core.shaders.PixelLiquidGlassSegmentedPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
internal fun Phase1ShowcaseScreen(
    start: StartState,
    launchCityId: String? = null,
    launchWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    onLaunchCityShown: () -> Unit = {},
    /** The first frame is all there. */
    onReady: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val strings = rememberAppStrings()
    val scope = rememberCoroutineScope()
    val repository = remember(context) { WeatherRepository(context.applicationContext) }
    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    val prefs by prefsRepo.preferences.collectAsState(initial = start.prefs)
    ObeyVibrations(prefs.vibrations)

    val skylines = remember { CitySkylines() }
    val awaitsSkyline = remember(start) {
        val opened = LocationList.shown(start.locations).getOrNull(start.pageOf(launchCityId))
        start.prefs.cityLandmarks && opened != null && start.snapshots[opened.id]?.isLive == true
    }
    if (awaitsSkyline) {
        LaunchedEffect(skylines) {
            skylines.awaitFirst()
            onReady()
        }
    } else {
        SideEffect {
            skylines.started()
            onReady()
        }
    }

    // Kept here, so that cards stay where they were let go and need not wait for the disk
    var cardLayout by remember { mutableStateOf(start.prefs.cardLayout) }
    // Without them, or storing the layout would compose every page anew
    val pagePrefs = remember(prefs) { prefs.copy(cardLayout = CardLayout()) }
    val editing = remember { CardEditing() }
    fun arrange(layout: CardLayout) {
        cardLayout = layout
        scope.launch { prefsRepo.setCardLayout(layout) }
    }

    // As stored. What has a card and a page is [savedLocations]: "My Location" stands for the city it is in
    var allLocations by remember { mutableStateOf(start.locations) }
    val savedLocations by remember {
        derivedStateOf(structuralEqualityPolicy()) { LocationList.shown(allLocations) }
    }
    val preview = rememberSaveable(saver = CityPreview.Saver) { CityPreview() }
    // Those of the list and, behind them, the city that is only looked at
    val pages by remember {
        derivedStateOf(structuralEqualityPolicy()) { preview.pages(savedLocations) }
    }
    // Fetched forecasts go in; what comes out reads them for the present, see [PresentSnapshots]
    val forecasts = remember { PresentSnapshots(start.snapshots) }
    val snapshotsById = forecasts.shown
    val locationControl = rememberLocationControl(start.locationAnswers) { prefsRepo.setLocationAnswers(it) }
    // Without "My Location" as long as nobody knows where that is: the map has no place for it
    val mapLocations by remember { derivedStateOf { savedLocations.filter { it.isLocated } } }
    val mapPins by remember(snapshotsById) {
        derivedStateOf { pinSpaces(mapLocations, snapshotsById) }
    }
    // On the map of a city that is only looked at, that one has a pin too
    val mapPages by remember { derivedStateOf { pages.filter { it.isLocated } } }
    val previewPins by remember(snapshotsById) {
        derivedStateOf { pinSpaces(mapPages, snapshotsById) }
    }
    var demoOverride by remember { mutableStateOf<WeatherCondition?>(null) }
    // The rain, snow or fog of the lab, in place of the demo sky's own. Its kind is always demoOverride
    var labFall by remember { mutableStateOf<LabFall?>(null) }
    // From the lab, waves of so many meters in all cities, to see their card anywhere
    var labWaves by remember { mutableStateOf<Float?>(null) }
    // Whose day the card of what to wear is for. Without the lab nothing is read, also not what a build with it has stored
    val labContext = LocalContext.current
    var labWear by remember { mutableStateOf(LabWear.first(BuildConfig.HAS_DISPLAY_LAB) { LabWear.stored(labContext) }) }
    // The same for the wind, season and snow of the tree on the wind card
    var labTree by remember { mutableStateOf(LabTree.first(BuildConfig.HAS_DISPLAY_LAB) { LabTree.stored(labContext) }) }
    // From the lab, for the ice on the glass only: no figure on screen is made up from it
    var labCold by remember { mutableStateOf<LabCold?>(null) }
    var forecastTab by remember { mutableStateOf(ForecastTab.CONDITIONS) }
    var showTuningDrawer by remember { mutableStateOf(false) }
    val gravity = rememberScreenGravity()
    var labPose by remember { mutableStateOf<ScreenGravity.Pose?>(null) }
    var showUnits by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showBackgroundLocationSheet by remember { mutableStateOf(false) }
    var hasMyLocationWidget by remember { mutableStateOf(false) }
    // The same for the live wallpaper, if no widget is there to be named
    var isMyLocationInWallpaperOnly by remember { mutableStateOf(false) }
    var postcard by remember { mutableStateOf<PostcardRequest?>(null) }
    // Only where the phone has no mail app
    var showIssueMail by remember { mutableStateOf(false) }
    val reportIssue = remember(context) { { if (!context.writeIssueMail()) showIssueMail = true } }
    var openDetail by remember { mutableStateOf<DetailRequest?>(null) }
    var showMap by remember { mutableStateOf(false) }
    val mapMorph = rememberMapMorph()
    val dockMapOrigin = remember { MapOrigin(30.dp) }
    var detailCovering by remember { mutableStateOf(false) }
    // The same for the other sheets. Apart, as only the one with details takes the light of HDR from the sky:
    // Settings shows it in its preview
    var settingsCovering by remember { mutableStateOf(false) }
    var unitsCovering by remember { mutableStateOf(false) }
    var postcardCovering by remember { mutableStateOf(false) }
    val sheetCovering = detailCovering || settingsCovering || unitsCovering || postcardCovering
    val detailStore = remember(context) { DetailStore.get(context) }
    var mapLayer by remember { mutableStateOf<WeatherMapLayer?>(null) }
    var mapCovering by remember { mutableStateOf(false) }
    // Requests that are out
    var refreshing by remember { mutableIntStateOf(0) }
    val isRefreshing = refreshing > 0
    val gate = RefreshGate.ofThisRun
    val locationRunner = rememberForegroundLocationRunner()
    val refreshWakes = remember { Channel<LocateTrigger>(Channel.CONFLATED) }
    val statusNotes = remember {
        mutableStateMapOf<String, String>().apply {
            snapshotsById.values.filter { it.isLive }.forEach {
                put(it.location.id, context.getString(R.string.status_cached_at, formatEpochTime(it.fetchedAtEpochMs)))
            }
        }
    }

    val transitionState = rememberWeatherTransitionState(DefaultLocations.MY_LOCATION_ID)
    val sidebar = remember { Sidebar(scope) }
    val listBusy = remember { booleanArrayOf(false) }
    val isWide = rememberWindowLayout(isSidebarOpen = false).isWide
    // Before anything asks where the list is, so that the first frame after unfolding is right already
    remember(isWide) {
        val wasBeside = transitionState.isBeside
        val isList = if (wasBeside) sidebar.isOpen else transitionState.isShowingLocations || transitionState.isSheet
        val place = listPlaceAfter(isWide, isList, listBusy[0])
        sidebar.jumpTo(place == ListPlace.SIDEBAR)
        // Under a sheet it stays the sky of the page that is behind it
        if (!transitionState.isSheet) sidebar.letSkyGo()
        transitionState.changeForm(isBeside = isWide, isList = place == ListPlace.SCREEN)
    }
    val window = rememberWindowLayout(sidebar.isPageNarrow, prefs.cityLandmarks)
    val pagerState = rememberPagerState(
        initialPage = start.pageOf(launchCityId),
        pageCount = { pages.size.coerceAtLeast(1) }
    )
    // The screen was made anew while a city was looked at: its page is gone
    remember(pagerState) {
        if (preview.city == null) {
            preview.close()?.let { pagerState.requestScrollToPage(LocationList.pageOf(allLocations, it).coerceAtLeast(0)) }
        }
    }
    val assemblies = rememberPageAssemblies(
        pagerState,
        isInFlight = { transitionState.isUnsettled },
        isBehindScenes = { transitionState.isSheetWaiting }
    )
    val windowHeightDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp().value }
    SideEffect {
        editing.mayStart = { transitionState.showDetailLayer && !transitionState.isSheet && !transitionState.inMotion && !pagerState.isScrollInProgress && !mapMorph.isOnItsWay }
        transitionState.isHeld = editing.isActive
    }
    ReadForecastsForNow(forecasts, pagerState, repository::withSkyOfNow)

    /** Cities may come and go by this, but not the one that is open. */
    fun replaceLocations(next: List<SavedLocation>) {
        val open = pages.getOrNull(pagerState.currentPage)?.id
        allLocations = next
        val page = if (preview.city?.id == open) pages.indexOfFirst { it.id == open } else LocationList.pageOf(next, open)
        if (page >= 0 && page != pagerState.currentPage) pagerState.requestScrollToPage(page)
    }

    /** Where a city is by now: "My Location" may have moved while a request was out. */
    fun placeOf(id: String, asked: SavedLocation) = allLocations.firstOrNull { it.id == id } ?: asked

    /** Neither pages nor a [CityPreview]'s sheet are changed while they move. */
    suspend fun awaitRest() {
        if (transitionState.isSheet) snapshotFlow { transitionState.inMotion }.first { !it }
        pagerState.awaitRest()
    }

    fun isInList(id: String) = preview.city?.id != id && allLocations.any { it.id == id }

    /** The waves at [place], once its weather is on screen, which never waits for them. */
    suspend fun fetchWaves(place: SavedLocation, isAsked: Boolean) {
        val waves = repository.refreshWaves(place, isAsked, known = forecasts.fetched(place.id)?.waves) ?: return
        awaitRest()
        if (waves.isFor(placeOf(place.id, place))) forecasts.addWaves(place.id, waves)
    }

    /** Sends one forecast request on [scope] so an already-sent call finishes even if the app is left. */
    suspend fun fetchSnapshot(place: SavedLocation, isStored: Boolean): Result<WeatherSnapshot> =
        scope.async {
            gate.started(place.id)
            refreshing++
            try {
                repository.refresh(place, isStored)
                    .onSuccess { gate.succeeded(place.id) }
                    .onFailure { gate.failed(place.id, it, System.currentTimeMillis()) }
            } finally {
                gate.ended(place.id)
                refreshing--
            }
        }.await()

    /** [isAsked] when it is the user's own wish, see [RefreshGate]. */
    suspend fun fetch(place: SavedLocation, isAsked: Boolean) {
        if (!place.isLocated) return
        scope.async {
            val isStored = isInList(place.id)
            val result = fetchSnapshot(place, isStored)
            awaitRest()
            // The location was turned off meanwhile
            if (place.isCurrentLocation && allLocations.none { it.id == place.id && it.isLocated }) return@async
            result.onSuccess { liveSnap ->
                // Added while its weather was on the way
                if (!isStored && isInList(place.id)) scope.launch { repository.keep(liveSnap) }
                scope.launch { fetchWaves(place, isAsked) }
                // An airport arrives without a time zone; the forecast is what knows it
                val zone = liveSnap.location.timezoneId
                if (allLocations.any { it.id == place.id && it.timezoneId != zone }) {
                    allLocations = allLocations.map { if (it.id == place.id) it.copy(timezoneId = zone) else it }
                }
                forecasts[liveSnap.location.id] = liveSnap.withWavesOf(placeOf(liveSnap.location.id, liveSnap.location))
                statusNotes[liveSnap.location.id] = context.getString(
                    R.string.status_live_at,
                    formatEpochTime(liveSnap.fetchedAtEpochMs)
                )
            }.onFailure {
                val existing = snapshotsById[place.id]
                statusNotes[place.id] = if (existing?.isLive == true) {
                    context.getString(R.string.status_cached_offline)
                } else {
                    context.getString(R.string.no_weather_data)
                }
            }
        }.await()
    }

    fun millisUntilRefresh(city: SavedLocation): Long =
        gate.millisUntilRefresh(city, forecasts.fetched(city.id), System.currentTimeMillis())

    suspend fun loadNewerFromCache(city: SavedLocation) {
        repository.loadNewer(city, forecasts.fetched(city.id)?.fetchedAtEpochMs ?: 0L)?.let {
            pagerState.awaitRest()
            if (allLocations.any { loc -> loc.id == city.id }) forecasts[city.id] = it
        }
    }

    fun noteIfHeldWithoutData(city: SavedLocation) {
        if (city.isLocated && !gate.isAsking(city.id) &&
            forecasts.fetched(city.id)?.isLive != true && millisUntilRefresh(city) > 0L
        ) {
            statusNotes[city.id] = context.getString(R.string.no_weather_data)
        }
    }

    suspend fun refreshOtherIfAged(city: SavedLocation) {
        if (city.isLocated) loadNewerFromCache(city)
        if (!city.isLocated) return
        if (millisUntilRefresh(city) <= 0L) fetch(city, isAsked = false) else noteIfHeldWithoutData(city)
    }

    /** Updates "My Location" in [allLocations] and refreshes any hidden saved city that just reappeared. */
    fun commitCurrentPlace(place: SavedLocation) {
        val hiddenBefore = allLocations - savedLocations.toSet()
        replaceLocations(allLocations.map { if (it.id == place.id) place else it })
        val revealed = hiddenBefore.filter { it in savedLocations }
        if (revealed.isNotEmpty()) scope.launch { revealed.forEach { refreshOtherIfAged(it) } }
    }

    /** Adopts a newer "My Location" stored by the background widget worker without a jump. */
    suspend fun syncExternalCurrentPlace() {
        val stored = repository.readCurrentPlace() ?: return
        adoptExternalCurrentPlace(
            stored = stored,
            currentLocation = { allLocations.firstOrNull { it.isCurrentLocation } },
            currentSnapshot = { forecasts.fetched(DefaultLocations.MY_LOCATION_ID) },
            canCommit = { locationControl.access == LocationAccess.ON && allLocations.any { it.isCurrentLocation } },
            clearSky = repository::clearSky,
            awaitRest = ::awaitRest,
            onAdoptedLive = { place, snap ->
                commitCurrentPlace(place)
                forecasts[place.id] = snap.withWavesOf(place)
                statusNotes[place.id] = context.getString(
                    R.string.status_cached_at,
                    formatEpochTime(snap.fetchedAtEpochMs)
                )
                if (stored.fixNanos > 0L) {
                    locationRunner.schedule.recordExternalFix(stored.fixNanos, SystemClock.elapsedRealtime())
                }
            },
            onAdoptedEmpty = { place, emptySky ->
                commitCurrentPlace(place)
                forecasts[place.id] = emptySky
                statusNotes[place.id] = context.getString(R.string.no_weather_data)
                if (stored.fixNanos > 0L) {
                    locationRunner.schedule.recordExternalFix(stored.fixNanos, SystemClock.elapsedRealtime())
                }
            },
            onAdoptedRenamed = { place ->
                commitCurrentPlace(place)
                forecasts.rename(place)
            }
        )
    }

    LaunchedEffect(repository) {
        repository.currentPlaceVersion.drop(1).collect { syncExternalCurrentPlace() }
    }

    suspend fun refreshHere(city: SavedLocation, trigger: LocateTrigger, fromLoop: Boolean) {
        syncExternalCurrentPlace()
        val current = allLocations.firstOrNull { it.id == city.id } ?: return
        locationRunner.run(
            known = current,
            trigger = trigger,
            canLocate = { locationControl.access == LocationAccess.ON && !locationControl.isPhoneOff },
            isForecastDue = { millisUntilRefresh(it) <= 0L },
            hasGeocoder = repository::hasGeocoder,
            fromLoop = fromLoop,
            onRetryScheduled = { refreshWakes.trySend(LocateTrigger.SCHEDULED) }
        ) { timeoutMs ->
            syncExternalCurrentPlace()
            val latest = allLocations.firstOrNull { it.id == city.id } ?: return@run false
            val retryScheduled = refreshCurrentLocation(
                known = latest,
                trigger = trigger,
                schedule = locationRunner.schedule,
                canLocate = { locationControl.access == LocationAccess.ON && !locationControl.isPhoneOff },
                canCommit = { locationControl.access == LocationAccess.ON && allLocations.any { it.id == latest.id } },
                isForecastDue = { millisUntilRefresh(it) <= 0L },
                nowMs = SystemClock::elapsedRealtime,
                timeoutMs = timeoutMs,
                hasGeocoder = repository::hasGeocoder,
                locate = { nothingYet, allowRecentCache, lastFixNanos, budgetMs ->
                    locationRunner.checkForeground()
                    repository.locateCurrentPlace(nothingYet, allowRecentCache, lastFixNanos, budgetMs)
                },
                geocode = { place ->
                    locationRunner.checkForeground()
                    repository.reverseGeocodePlace(place)
                },
                resolve = { known, found -> resolvePlaceChange(known, found, allLocations) },
                onMoved = { moved ->
                    gate.moved(moved.id)
                    repository.wavesMoved(moved.id)
                },
                fetchWeather = { place, _ -> fetchSnapshot(place, isStored = false) },
                reusableSaved = { place ->
                    reusableSavedForecast(place, allLocations, forecasts::fetched, System.currentTimeMillis())
                },
                clearSky = repository::clearSky,
                awaitRest = ::awaitRest,
                onCommitLive = { resolved, liveSnap, isAsked ->
                    val fixNanos = locationRunner.schedule.lastFixNanos
                    commitCurrentPlace(resolved)
                    forecasts[resolved.id] = liveSnap.withWavesOf(resolved)
                    statusNotes[resolved.id] = context.getString(
                        R.string.status_live_at,
                        formatEpochTime(liveSnap.fetchedAtEpochMs)
                    )
                    scope.launch { repository.keep(liveSnap, fixNanos = fixNanos, isMove = true) }
                    scope.launch { fetchWaves(resolved, isAsked) }
                },
                onCommitReused = { resolved, reused ->
                    val fixNanos = locationRunner.schedule.lastFixNanos
                    commitCurrentPlace(resolved)
                    forecasts[resolved.id] = reused
                    statusNotes[resolved.id] = context.getString(R.string.status_cached_offline)
                    scope.launch { repository.keep(reused, fixNanos = fixNanos, isMove = true) }
                },
                onCommitMovedEmpty = { place, emptySky ->
                    val fixNanos = locationRunner.schedule.lastFixNanos
                    commitCurrentPlace(place)
                    forecasts[place.id] = emptySky
                    statusNotes[place.id] = context.getString(R.string.no_weather_data)
                    scope.launch { repository.saveUnfetchedMove(place, fixNanos = fixNanos) }
                },
                onCommitRenamed = { place ->
                    val fixNanos = locationRunner.schedule.lastFixNanos
                    commitCurrentPlace(place)
                    forecasts.rename(place)
                    scope.launch { repository.renamePlace(place, fixNanos = fixNanos) }
                },
                onRefreshUnchanged = { place, isAsked -> fetch(place, isAsked) },
                runUninterrupted = { block -> scope.async { block() }.await() }
            )
            allLocations.firstOrNull { it.id == city.id }?.let(::noteIfHeldWithoutData)
            retryScheduled
        }
    }

    /** What the user asks for always goes out, however young the forecasts and whatever failed. */
    suspend fun refreshAllLocations(checkGps: Boolean) {
        refreshCitiesConcurrently(
            savedLocations = { savedLocations },
            allLocations = { allLocations },
            currentPage = { pagerState.currentPage },
            refreshHere = { city ->
                if (checkGps) refreshHere(city, LocateTrigger.USER_ASKED, fromLoop = false) else fetch(city, isAsked = true)
            },
            refreshOther = { city -> fetch(city, isAsked = true) }
        )
    }

    /** A tap on the city that is open already, which on a phone is one on the dock's pages. */
    fun askAnew() {
        demoOverride = null
        labFall = null
        val isLost = savedLocations.any { !it.isLocated }
        when {
            locationControl.access == LocationAccess.UNASKED -> locationControl.ask()
            isLost && locationControl.isPhoneOff -> locationControl.openPhoneSettings()
            else -> scope.launch { refreshAllLocations(checkGps = true) }
        }
    }

    /** Asks only for what has aged, see [RefreshGate] and [LocationSchedule]. Returns ms until next due check. */
    suspend fun refreshAged(trigger: LocateTrigger): Long {
        pagerState.awaitRest()
        refreshCitiesConcurrently(
            savedLocations = { savedLocations },
            allLocations = { allLocations },
            currentPage = { pagerState.currentPage },
            refreshHere = { city -> refreshHere(city, trigger, fromLoop = true) },
            refreshOther = ::refreshOtherIfAged
        )
        return nextRefreshWaitMs(
            savedLocations = savedLocations,
            canLocate = locationControl.access == LocationAccess.ON && !locationControl.isPhoneOff,
            millisUntilForecast = ::millisUntilRefresh,
            millisUntilLocateRetry = locationRunner::millisUntilRetry
        )
    }

    /** Puts [place] at the end of the list, once. False if it is there already. */
    fun addCity(place: SavedLocation): Boolean {
        val open = pages.getOrNull(pagerState.currentPage)?.id
        val updated = preview.add(allLocations, place) ?: return false
        val entry = LocationList.entryOf(allLocations, place)
        val known = forecasts.fetched(entry.id)?.takeIf { it.isLive }
        // An airport arrives without a time zone; the forecast is what knows it
        val added = if (known == null) entry else entry.copy(timezoneId = known.location.timezoneId)
        allLocations = updated.map { if (it.id == added.id) added else it }
        // A city that had been taken for where the phone is gets its old place back, and others move up
        val page = pages.indexOfFirst { it.id == open }
        if (page >= 0 && page != pagerState.currentPage) pagerState.requestScrollToPage(page)
        if (known == null) forecasts[added.id] = repository.clearSky(added)
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        scope.launch {
            repository.upsertLocation(added)
            if (known != null) repository.keep(known)
            if (!known.isRecent(System.currentTimeMillis()) && !gate.isAsking(added.id)) fetch(added, isAsked = true)
        }
        return true
    }

    /** Shows a city that was found, over the search. It is not added by that, nor stored. */
    fun lookAt(place: SavedLocation) {
        val existing = preview.lookAt(allLocations, place, open = pages.getOrNull(pagerState.currentPage)?.id)
        val city = preview.city
        if (existing != null || city == null) {
            val page = LocationList.pageOf(allLocations, existing?.id).coerceAtLeast(0)
            if (transitionState.isBeside) {
                sidebar.changeCity { pagerState.scrollToPage(page) }
            } else {
                scope.launch {
                    pagerState.scrollToPage(page)
                    if (existing != null) transitionState.openFromCard(existing.id)
                }
            }
            return
        }
        // What was looked at before stays at hand for as long as it need not be asked for again
        val nowMs = System.currentTimeMillis()
        snapshotsById.keys
            .filter { id -> id != city.id && allLocations.none { it.id == id } && !forecasts.fetched(id).isRecent(nowMs) }
            .forEach { id ->
                forecasts.remove(id)
                statusNotes.remove(id)
            }
        if (city.id !in snapshotsById) forecasts[city.id] = repository.clearSky(city)
        // Beside the list the page stays to be seen behind the sheet
        if (!transitionState.isBeside) transitionState.readySheet(city.id)
        scope.launch {
            if (transitionState.isBeside) {
                transitionState.freezePage()
                sidebar.holdSky()
                if (preview.city?.id != city.id) return@launch
                transitionState.readySheet(city.id)
            }
            val page = pages.indexOfFirst { it.id == city.id }.coerceAtLeast(0)
            pagerState.scrollToPage(page)
            if (!forecasts.fetched(city.id).isRecent(nowMs) && !gate.isAsking(city.id)) {
                launch { fetch(city, isAsked = true) }
            }
            // All of it in one frame was a tap without an answer for a tenth of a second
            assemblies.awaitFirstPicture(page)
            if (preview.city?.id == city.id) transitionState.openSheet()
        }
    }

    /** Back to the search, or to the list if the city was added. */
    fun closePreview() {
        transitionState.closeSheet {
            val back = preview.close()?.let { LocationList.pageOf(allLocations, it).coerceAtLeast(0) }
            scope.launch {
                if (back != null) pagerState.scrollToPage(back)
                if (!transitionState.isPageCovered) return@launch
                assemblies.awaitFirstPicture(pagerState.currentPage)
                repeat(2) { withFrameNanos { } }
                sidebar.letSkyGo()
                transitionState.thawPage()
            }
        }
    }

    fun addPreview() {
        val city = preview.city ?: return
        val isNew = addCity(city)
        scope.launch {
            // The list lies behind the page, and is to show the new card when that is gone
            if (isNew) transitionState.awaitCard(city.id)
            closePreview()
        }
    }

    /** "My Location" comes and goes with the switch for it, whoever has turned that. */
    fun followLocation(hasPlace: Boolean) {
        val old = allLocations
        val here = old.firstOrNull { it.isCurrentLocation }
        val next = if (hasPlace) LocationList.withHere(old, ZoneId.systemDefault().id) else LocationList.withoutHere(old)
        if (next == old) return
        val isLooking = preview.city != null && pages.getOrNull(pagerState.currentPage)?.id == preview.city?.id
        val listPage = LocationList.pageAfterChange(savedLocations, LocationList.shown(next), pagerState.currentPage)
        allLocations = next
        // A city that is only looked at stays open, behind however many there are now
        val page = if (isLooking) pages.lastIndex else listPage
        if (here != null && !hasPlace) {
            locationRunner.reset()
            forecasts.remove(here.id)
            statusNotes.remove(here.id)
        }
        next.filter { it.id !in snapshotsById }.forEach { forecasts[it.id] = repository.clearSky(it) }
        pagerState.requestScrollToPage(page)
        scope.launch { if (here != null && !hasPlace) repository.leaveHere(here, next) else repository.saveLocationList(next) }
    }
    LaunchedEffect(locationControl) {
        snapshotFlow { locationControl.access to locationControl.isPhoneOff }.drop(1).collect { (access, isPhoneOff) ->
            followLocation(access.hasPlace)
            handleLocationToggle(
                isUsable = access == LocationAccess.ON && !isPhoneOff,
                scope = scope,
                onReset = locationRunner::reset,
                onWakeLoop = { refreshWakes.trySend(LocateTrigger.SCHEDULED) },
                startImmediateLocate = {
                    allLocations.firstOrNull { it.isCurrentLocation }?.let {
                        refreshHere(it, LocateTrigger.LOCATION_TURNED_ON, fromLoop = false)
                    }
                }
            )
        }
    }
    // Apart from the above: "Allow all the time" alone is no reason to look for the phone again
    LaunchedEffect(locationControl) {
        snapshotFlow {
            Triple(locationControl.access, locationControl.isPhoneOff, locationControl.hasBackgroundPermission)
        }.drop(1).collect { (access, isPhoneOff, _) ->
            withContext(Dispatchers.IO) {
                BackgroundLocationWatch.sync(context)
                WidgetWork.syncSchedule(context)
                if (!access.hasPlace || isPhoneOff) Widgets.updateAll(context)
            }
        }
    }

    val screenLifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(screenLifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    withContext(Dispatchers.IO) { MyLocationOutside.of(context) }.let {
                        hasMyLocationWidget = it.isAnywhere
                        isMyLocationInWallpaperOnly = it.isInWallpaperOnly
                    }
                }
            }
        }
        screenLifecycle.addObserver(observer)
        onDispose { screenLifecycle.removeObserver(observer) }
    }

    // One-time explanation when the app opens with an existing My Location widget and missing background permission.
    // Runs one frame after LocationControl's first-start prompt check so two prompts never stack.
    LaunchedEffect(locationControl, screenLifecycle) {
        screenLifecycle.withResumed { }
        repeat(3) { withFrameNanos { } }
        val outside = withContext(Dispatchers.IO) { MyLocationOutside.of(context) }
        val placedMyLocation = outside.isAnywhere
        hasMyLocationWidget = placedMyLocation
        isMyLocationInWallpaperOnly = outside.isInWallpaperOnly
        val alreadyPrompted = prefsRepo.wasBackgroundLocationPrompted()
        if (shouldPromptBackgroundLocationOnOpen(
                isDeclaredInBuild = locationControl.isBackgroundDeclared,
                hasMyLocationWidget = placedMyLocation,
                locationAccess = locationControl.access,
                hasBackgroundPermission = locationControl.hasBackgroundPermission,
                wasAlreadyPrompted = alreadyPrompted,
                askedForegroundThisStart = locationControl.askedForegroundOnStart
            )
        ) {
            prefsRepo.markBackgroundLocationPrompted()
            showBackgroundLocationSheet = true
        }
    }

    KeepForecastsFresh(remember(refreshWakes) { refreshWakes.receiveAsFlow() }) { refreshAged(it) }

    LaunchedEffect(launchCityId, launchWidgetId) {
        val id = launchCityId ?: return@LaunchedEffect
        val index = LocationList.pageOf(allLocations, id)
        if (index >= 0) {
            preview.close()
            transitionState.dropSheet()
            sidebar.letSkyGo()
            openDetail = null
            showMap = false
            showTuningDrawer = false
            showUnits = false
            showSettings = false
            showIssueMail = false
            postcard = null
            pagerState.scrollToPage(index)
            if (transitionState.isShowingLocations) transitionState.openFromCard(savedLocations[index].id)
        } else if (launchWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val pinned = withContext(Dispatchers.IO) {
                WidgetStore(context).pinnedPlace(launchWidgetId)?.takeIf { it.id == id }
            }
            if (pinned != null) {
                openDetail = null
                showMap = false
                showTuningDrawer = false
                showUnits = false
                showSettings = false
                showIssueMail = false
                postcard = null
                val existing = LocationList.find(savedLocations, pinned)
                if (existing != null) {
                    val existingPage = LocationList.pageOf(allLocations, existing.id)
                    if (existingPage >= 0) {
                        preview.close()
                        transitionState.dropSheet()
                        sidebar.letSkyGo()
                        pagerState.scrollToPage(existingPage)
                        if (transitionState.isShowingLocations) transitionState.openFromCard(existing.id)
                    }
                } else {
                    if (pinned.id !in snapshotsById) {
                        val cached = repository.loadCachedOrClearSky(pinned)
                        if (cached.isLive) forecasts[pinned.id] = cached
                    }
                    lookAt(pinned)
                }
            }
        }
        onLaunchCityShown()
    }

    LaunchedEffect(context) {
        // Long after the start, which it must not slow down
        delay(TIDY_AFTER_MS)
        withContext(Dispatchers.IO) { PostcardMail(context.applicationContext).tidy() }
    }

    WidgetSync(prefs = prefs, locations = allLocations, snapshots = snapshotsById)

    val safePage = pagerState.currentPage.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
    val activeLocation = pages.getOrNull(safePage) ?: DefaultLocations.losAngeles
    val activeSnapshot = snapshotsById[activeLocation.id] ?: remember(activeLocation) { repository.clearSky(activeLocation) }

    fun sceneOf(forecast: WeatherSnapshot): WeatherSceneState {
        val real = forecast.toSceneState()
        val moonPhase = forecast.astronomy.moonPhase
        // Whatever the lab makes of the weather, the stars are those of the city
        return (labFall?.scene(moonPhase) ?: demoOverride?.toSceneState(moonPhase = moonPhase))?.copy(seenFrom = real.seenFrom) ?: real
    }
    val scene = remember(demoOverride, labFall, activeSnapshot) { sceneOf(activeSnapshot) }
    val pageScene = remember(demoOverride, labFall) { { forecast: WeatherSnapshot -> sceneOf(forecast) } }

    val accessibility = accessibilityStyle(prefs, rememberAnimatorDurationScale())

    // The weather of every page, for the sky between two cities. Asked on the sky's ticks, not here:
    // the pager's position in composition would compose the whole screen on every frame of a swipe.
    val pageScenes = remember { PageScenes() }
    val scrub = rememberPageScrub(pagerState, isCalm = accessibility.reduceMotion)
    val pagerSky = remember(pagerState, scrub) {
        PagerSky(
            pager = pagerState,
            sceneOf = { page ->
                val city = pages.getOrNull(page) ?: pages.lastOrNull() ?: DefaultLocations.losAngeles
                val forecast = snapshotsById[city.id]
                val override = labFall ?: demoOverride
                pageScenes.find(page, forecast ?: city, override)
                    ?: pageScenes.put(page, forecast ?: city, override, sceneOf(forecast ?: repository.clearSky(city)))
            },
            cityOf = { page -> pages.getOrNull(page)?.id },
            target = { scrub.target },
            changesInPlace = { sidebar.isCityChanging }
        )
    }

    WeatherBackHandler(
        transitionState = transitionState,
        isDrawerOpen = { showTuningDrawer },
        onCloseDrawer = { showTuningDrawer = false },
        onClosePreview = ::closePreview,
        sidebar = sidebar,
        onOpenDetail = {
            scope.launch { transitionState.openFromCard(activeLocation.id) }
        }
    )

    // Comes last, so it is asked first
    BackHandler(enabled = editing.isActive) { editing.stop() }
    // Nobody can swipe meanwhile, but a widget's tap or a new location can bring another page
    LaunchedEffect(pagerState, editing) {
        snapshotFlow { pagerState.currentPage to pages.getOrNull(pagerState.currentPage)?.id }.drop(1).collect { editing.stop() }
    }

    val statusBarPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    SideEffect {
        transitionState.reduceMotion = accessibility.reduceMotion
        sidebar.reduceMotion = accessibility.reduceMotion
    }
    LaunchedEffect(savedLocations) { gravity.declinationDeg = declinationDeg(savedLocations, System.currentTimeMillis()) }
    val frost = rememberCityFrost(
        isEnabled = prefs.frozenGlass,
        pager = pagerState,
        fades = accessibility.reduceMotion,
        isHidden = { !transitionState.showDetailLayer || detailCovering || mapCovering },
        target = { scrub.target }
    ) { page ->
        val city = pages.getOrNull(page)
        val cityId = city?.id.orEmpty()
        val testC = labCold?.takeIf { it.cityId == cityId }?.tempC ?: demoOverride?.defaultTempC?.toFloat()
        if (testC != null) CityCold(ThawedGlass.inLab(cityId), testC)
        else CityCold(cityId, snapshotsById[cityId]?.frostTemperatureC())
    }
    // A bolt is felt only on a city's own screen at rest: not under a sheet or the map, in the list,
    // between two cities, or while the window is behind something
    val thunder = rememberThunderHaptics()
    val isInFront by rememberUpdatedState(LocalWindowInfo.current.isWindowFocused)
    // The water of a card moves only on a page that is seen and stands still
    val waterStage = remember(gravity, pagerState) {
        WaterStage(gravity).apply {
            mayMove = {
                !detailCovering && !mapCovering && openDetail == null && !showMap && !showUnits && !showSettings &&
                    !showIssueMail && postcard == null && !showBackgroundLocationSheet &&
                    !transitionState.isShowingLocations && !transitionState.isUnsettled && !mapMorph.isOnItsWay &&
                    !sidebar.isMoving &&
                    !pagerState.isScrollInProgress
            }
        }
    }
    val skyHandover = remember { SkyHandover() }
    val lightning = remember(pagerState, thunder) {
        LightningControl().apply {
            mayBeFelt = {
                isInFront && openDetail == null && !showMap && !showUnits && !showSettings &&
                    !showIssueMail && postcard == null && !showBackgroundLocationSheet &&
                    transitionState.showDetailLayer && !pagerState.isScrollInProgress
            }
            onStroke = thunder::play
        }
    }
    val listScene = remember(demoOverride, labFall) {
        { city: SavedLocation, forecast: WeatherSnapshot? -> sceneOf(forecast ?: repository.clearSky(city)) }
    }
    val isListShown = transitionState.isShowingLocations
    val hdrLight = rememberHdrLight(
        isEnabled = prefs.hdrEnabled,
        intensity = prefs.hdrIntensity,
        skyRoom = if (isListShown) {
            // The brightest city of the list; its card may be further down
            remember(savedLocations, snapshotsById.toMap(), listScene) {
                savedLocations.maxOfOrNull { desiredHeadroom(listScene(it, snapshotsById[it.id])) } ?: 1f
            }
        } else {
            desiredHeadroom(scene)
        },
        shownSky = when {
            detailCovering || mapCovering -> ShownSky.NONE
            isListShown -> ShownSky.LIST
            else -> ShownSky.CITY
        }
    )

    val appLayer = key(hdrLight.layerEpoch) { rememberGraphicsLayer() }
    // A texture: every piece of glass in the drawer samples it without replaying the app below
    remember(appLayer) { appLayer.compositingStrategy = CompositingStrategy.Offscreen }

    PixelWeatherTheme(typographyMode = prefs.typographyMode, increaseContrast = accessibility.increaseContrast) {
        // Android's stretch at the ends of whatever scrolls, sheets and menus included
        val overscroll = LocalOverscrollFactory.current.takeUnless { accessibility.reduceMotion }
        CompositionLocalProvider(
            LocalAccessibilityStyle provides accessibility,
            LocalHdrLight provides hdrLight,
            LocalOverscrollFactory provides overscroll,
            LocalWaterStage provides waterStage,
            LocalWindowLayout provides window
        ) {
        Box(modifier = Modifier.fillMaxSize()) {
            WeatherMorphHost(
                // Not drawn at all behind an open map and only above an open sheet, where it stands
                // still, so the sky and rain cost no GPU time
                modifier = Modifier
                    // Not taken away: the layers of a whole page made anew are a late frame as the map closes
                    .graphicsLayer { alpha = if (mapCovering) 0f else 1f }
                    .drawnAboveSheet(window, statusBarPad) { sheetCovering }
                    // A screen reader stays in the sheet
                    .then(if (detailCovering) Modifier.clearAndSetSemantics {} else Modifier)
                    // Both screens at once, so the drawer's glass stays right while one turns into the other
                    .then(if (showTuningDrawer) Modifier.recordBackdropOnce(appLayer) else Modifier),
                transitionState = transitionState,
                locations = savedLocations,
                snapshots = snapshotsById,
                activeLocation = activeLocation,
                useFahrenheit = prefs.useFahrenheit,
                pixelSizePx = prefs.pixelSizePx,
                tintAmount = prefs.tintAmount,
                sceneOf = listScene,
                isListCovered = { sheetCovering || mapCovering },
                sidebar = sidebar,
                onListBusy = { listBusy[0] = it },
                onSelectLocation = { idx, locId ->
                    if (isWide) {
                        val page = idx.coerceIn(0, savedLocations.lastIndex.coerceAtLeast(0))
                        if (locId == activeLocation.id) askAnew() else sidebar.changeCity { pagerState.scrollToPage(page) }
                    } else scope.launch {
                        pagerState.scrollToPage(idx.coerceIn(0, savedLocations.lastIndex.coerceAtLeast(0)))
                        transitionState.openFromCard(locId)
                    }
                },
                onEditLocations = { updated ->
                    val old = savedLocations
                    val page = LocationList.pageAfterChange(old, updated, pagerState.currentPage)
                    allLocations = LocationList.afterEdit(allLocations, updated)
                    (old.map { it.id } - updated.mapTo(HashSet()) { it.id }).forEach { id ->
                        forecasts.remove(id)
                        statusNotes.remove(id)
                    }
                    pagerState.requestScrollToPage(page)
                    scope.launch { repository.saveLocationList(allLocations) }
                },
                onSearch = repository::search,
                onSelectFahrenheit = { scope.launch { prefsRepo.setUseFahrenheit(it) } },
                onOpenUnits = { showUnits = true },
                onOpenSettings = { showSettings = true },
                onReportIssue = reportIssue,
                onLookAt = { lookAt(it.asPlace()) },
                onAddCity = { addCity(it.asPlace()) },
                isLookingAt = { preview.city != null },
                onClosePreview = ::closePreview,
                onOpenLab = { showTuningDrawer = true },
                awaitDetailBuilt = assemblies::awaitDone,
                skyHandover = skyHandover
            ) { pinchProgress ->
                val stretch = rememberSceneStretch()
                HoistedBackdropHost(
                    scene = scene,
                    pixelSizePx = prefs.pixelSizePx,
                    tintAmount = prefs.tintAmount,
                    isDark = true,
                    modifier = Modifier.fillMaxSize(),
                    isPaused = sheetCovering || mapCovering || !transitionState.showDetailLayer,
                    isUnseen = { transitionState.isPageUnseen },
                    isMoving = { pagerState.isScrollInProgress || mapMorph.isOnItsWay || transitionState.isUnsettled || sidebar.isMoving },
                    isFading = { mapMorph.isPageFaded },
                    isFlying = { transitionState.isFlying },
                    isCovered = { transitionState.paintsSky },
                    isHeld = { transitionState.isSheetMoving },
                    skyAim = pagerSky,
                    gravity = gravity,
                    gravityEffects = prefs.gravityEffects,
                    // The lab's pose has a heading of its own, on a phone without a compass too
                    compassEffects = prefs.compassEffects && (gravity.hasCompass || labPose != null),
                    stretch = stretch,
                    lightning = lightning,
                    handover = skyHandover,
                    // A sheet has a sky of its own
                    skyRoom = { if (transitionState.isSheet) SkyRoom.Whole else sidebar.skyRoom(window) },
                    skyHidden = { if (transitionState.isSheet || !isWide) 0f else sidebar.hiddenSky(window) },
                    scrollableContent = {
                        // White text over a bright daytime sky needs the sky turned down
                        if (accessibility.increaseContrast) {
                            Box(Modifier.fillMaxSize().background(CONTRAST_SHADE))
                        }
                        // The first frame is where a shader may take its time to compile
                        if (start.prefs.waveForm == WaveForm.WATER) WaterRehearsal(Modifier.size(1.dp))
                        if (start.prefs.windForm == WindForm.TREE) TreeRehearsal(Modifier.size(1.dp))
                        HorizontalPager(
                            state = pagerState,
                            // While cards are arranged a finger to the side belongs to them, and a city that is
                            // only looked at has no neighbors
                            userScrollEnabled = !editing.isActive && !transitionState.isSheet,
                            // The neighbours stand ready beside the page, see [PageAssemblies]
                            beyondViewportPageCount = PageAssemblies.READY_BESIDE,
                            overscrollEffect = stretch?.ofPager,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (isWide && !transitionState.isSheet) Modifier.padding(start = window.pageStart.dp) else Modifier)
                                .stretchesPages(stretch)
                        ) { pageIdx ->
                            // Reads nothing of the current page: a swipe past the middle must not
                            // recompose the cards that are moving
                            val loc = pages.getOrNull(pageIdx) ?: pages.lastOrNull() ?: DefaultLocations.losAngeles
                            val isPreview = transitionState.isSheet && loc.id == transitionState.activeCityId
                            val known = snapshotsById[loc.id] ?: remember(loc) { repository.clearSky(loc) }
                            val snap = remember(known, labWaves) { labWaves?.let { known.copy(waves = labSea(it)) } ?: known }
                            val is24Hour = rememberIs24Hour()
                            val latest = PageContent(
                                location = loc,
                                snapshot = snap,
                                demoOverride = demoOverride,
                                forecastTab = forecastTab,
                                note = when {
                                    // Not even a forecast to wait for
                                    !loc.isLocated && demoOverride == null -> stringResource(
                                        if (locationControl.isPhoneOff) R.string.location_phone_off else R.string.location_searching
                                    )
                                    demoOverride != null -> stringResource(
                                        R.string.status_demo_preview,
                                        stringResource(demoOverride!!.stringRes())
                                    )
                                    !snap.isLive && snap.isOutdated && !isRefreshing ->
                                        stringResource(R.string.no_weather_data)
                                    !snap.isLive -> statusNotes[loc.id].takeIf { !isRefreshing }
                                        ?: stringResource(R.string.state_loading)
                                    isRefreshing -> stringResource(R.string.status_updating_open_meteo)
                                    snap.isOutdated -> savedNote(
                                        snap.fetchedAtEpochMs,
                                        System.currentTimeMillis(),
                                        zoneOf(loc.timezoneId),
                                        is24Hour,
                                        strings
                                    )
                                    else -> null
                                },
                                cards = cardLayout,
                                windowHeightDp = windowHeightDp,
                                page = if (isPreview) window.sheetPage else window.page,
                                scene = remember(snap, demoOverride, labFall) { sceneOf(snap) },
                                skylineOf = remember(loc, allLocations) { LocationList.standsFor(loc, allLocations) ?: loc },
                                wear = labWear,
                                tree = labTree
                            )
                            val assembly = assemblies.rememberPage(pageIdx, pagerState, latest)
                            val content = assembly.content(latest)
                            CityPage(
                                assembly = assembly,
                                content = content,
                                editing = editing,
                                location = content.location,
                                mapPins = if (isPreview) previewPins else mapPins,
                                snapshot = content.snapshot,
                                demoOverride = content.demoOverride,
                                prefs = pagePrefs,
                                forecastTab = content.forecastTab,
                                detailStore = detailStore,
                                mapMorph = mapMorph,
                                skylines = skylines.takeIf { prefs.cityLandmarks },
                                statusBar = if (isPreview) PreviewButtons.TopRoom else statusBarPad,
                                navigationBar = navBarPad,
                                note = content.note,
                                overscroll = remember(stretch) { stretch?.ofPage() },
                                onArrange = { cards, moved -> arrange(cardLayout.with(cards, moved)) },
                                onKeepWaves = { arrange(cardLayout.copy(keepsWaves = it)) },
                                sceneOf = pageScene,
                                onSelectTab = { forecastTab = it },
                                onOpenDetail = { openDetail = it },
                                onOpenMap = { origin, layer ->
                                    mapMorph.from(origin)
                                    mapLayer = layer
                                    showMap = true
                                },
                                onReportIssue = reportIssue,
                                onSendPostcard = { postcard = it },
                                visit = if (isPreview) preview.visit else 0,
                                cutOff = if (isPreview) window.sheetTop(statusBarPad) else 0.dp,
                                windowStatusBar = statusBarPad,
                                sidebar = sidebar.takeIf { isWide && !isPreview }
                            )
                        }
                    },
                    overlayChrome = {
                        // Top status-bar gradient scrim. A sheet begins below that bar
                        if (!transitionState.isSheet) Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(statusBarPad + 22.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color(0x7A09111A), Color.Transparent)
                                    )
                                )
                        )

                        // Bottom vignette
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(navBarPad + 100.dp)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, Color(0x2E0B131C))
                                    )
                                )
                        )

                        if (transitionState.isSheet) {
                            with(PreviewButtons) {
                                Buttons(strings.displayLocationName(activeLocation), onClose = ::closePreview, onAdd = ::addPreview)
                            }
                        }

                        if (!transitionState.isSheet) {
                            val isArranging = editing.isActive
                            // While cards are arranged the outer buttons are for that, and the pages stand still
                            val arranging = animateFloatAsState(if (isArranging) 1f else 0f, tween(DockTurnMs), label = "dock")
                            CityButtons(
                                window = window,
                                sidebar = sidebar,
                                navigationBar = navBarPad,
                                statusBar = statusBarPad,
                                locations = savedLocations,
                                page = safePage,
                                hasMap = mapLocations.isNotEmpty(),
                                hasArrow = locationControl.access.hasPlace,
                                cityName = strings.displayLocationName(activeLocation),
                                frost = frost,
                                scrub = scrub,
                                mapOrigin = dockMapOrigin,
                                isArranging = isArranging,
                                isStandard = cardLayout.isStandard,
                                arranging = { arranging.value },
                                pinchProgress = pinchProgress,
                                onRestore = { arrange(CardLayout()) },
                                onDone = editing::stop,
                                onMap = {
                                    mapMorph.from(dockMapOrigin)
                                    mapLayer = null
                                    showMap = true
                                },
                                onPages = {
                                    scope.launch {
                                        if (accessibility.reduceMotion) pagerState.scrollToPage(0) else pagerState.animateScrollToPage(0)
                                    }
                                    askAnew()
                                },
                                onList = { scope.launch { transitionState.closeToLocations(activeLocation.id) } }
                            )
                            }
                        if (isWide) LendSkyTo(sidebar)
                    }
                )
            }

            // The drawer would draw above whatever opens, and its glass shows only the screens below
            val isCovered = openDetail != null || showMap || showUnits
            LaunchedEffect(isCovered) {
                if (isCovered) showTuningDrawer = false
            }

            WeatherDetailHost(
                request = openDetail,
                snapshot = activeSnapshot,
                store = detailStore,
                prefs = prefs,
                prefsRepository = prefsRepo,
                wearDays = remember(forecasts, labWear, demoOverride) {
                    { shown, today, words ->
                        val now = labWear.plan(shown, demoOverride?.let(SampleWeatherData::hourlyFor), words)
                        // With all of its hours: a reading hands on only those of one day
                        wearDays(now, forecasts.fetched(shown.location.id) ?: shown, today, words)
                    }
                },
                onOpenWindMap = {
                    mapMorph.from(it)
                    mapLayer = WeatherMapLayer.WIND
                    showMap = true
                },
                onDismiss = { openDetail = null },
                onCoveringChange = { detailCovering = it }
            )

            // Above the sheets: the wind sheet opens it too
            WeatherMapHost(
                visible = showMap,
                morph = mapMorph,
                activeLocation = activeLocation.takeIf { it.isLocated } ?: mapLocations.firstOrNull() ?: activeLocation,
                locations = mapPages,
                saved = mapLocations,
                snapshots = snapshotsById,
                prefs = prefs,
                initialLayer = mapLayer,
                onDismiss = { showMap = false },
                onReopen = { showMap = true },
                onCoveringChange = { mapCovering = it }
            )

            UnitsSheet(
                visible = showUnits,
                prefs = prefs,
                prefsRepository = prefsRepo,
                onDismiss = { showUnits = false },
                onCoveringChange = { unitsCovering = it }
            )

            AppSettingsSheet(
                visible = showSettings,
                prefs = prefs,
                prefsRepository = prefsRepo,
                scene = scene,
                location = locationControl,
                hasMyLocationWidget = hasMyLocationWidget,
                isMyLocationInWallpaperOnly = isMyLocationInWallpaperOnly,
                onDismiss = { showSettings = false },
                onCoveringChange = { settingsCovering = it }
            )

            BackgroundLocationSheet(
                visible = showBackgroundLocationSheet,
                optionLabel = locationControl.backgroundPermissionOptionLabel,
                pixelSizePx = prefs.pixelSizePx,
                tintAmount = prefs.tintAmount,
                onContinue = {
                    showBackgroundLocationSheet = false
                    locationControl.askBackground()
                },
                onDecline = { showBackgroundLocationSheet = false },
                isForWallpaper = isMyLocationInWallpaperOnly
            )

            PostcardSheet(
                request = postcard,
                prefs = prefs,
                allLocations = allLocations,
                onRemember = { style, shape -> scope.launch { prefsRepo.setPostcard(style, shape) } },
                onDismiss = { postcard = null },
                onCoveringChange = { postcardCovering = it }
            )

            IssueMailSheet(
                visible = showIssueMail,
                pixelSizePx = prefs.pixelSizePx,
                tintAmount = prefs.tintAmount,
                onDismiss = { showIssueMail = false }
            )

            // Shader, Units & Font Lab drawer rendered ABOVE both detail & locations screens
            AnimatedVisibility(
                visible = showTuningDrawer,
                enter = if (accessibility.reduceMotion) {
                    fadeIn(tween(180))
                } else {
                    fadeIn(tween(180)) + slideInVertically { it / 2 }
                },
                exit = if (accessibility.reduceMotion) {
                    fadeOut(tween(140))
                } else {
                    fadeOut(tween(140)) + slideOutVertically { it / 2 }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 480.dp)
                    .padding(start = 14.dp, end = 14.dp, bottom = Dock.bottom(navBarPad) + Dock.Height + 12.dp)
            ) {
                RecordedBackdropProvider(appLayer, prefs.pixelSizePx, prefs.tintAmount) {
                ShaderTuningSheet(
                    demoOverride = demoOverride,
                    onSelectLive = {
                        demoOverride = null
                        labFall = null
                        scope.launch { refreshAllLocations(checkGps = true) }
                    },
                    onSelectCondition = {
                        demoOverride = it
                        labFall = null
                        ThawedGlass.ofThisRun.refreezeLab()
                    },
                    labColdC = labCold?.tempC,
                    onLabCold = { cold ->
                        labCold = cold?.let { LabCold(activeLocation.id, it) }
                        ThawedGlass.ofThisRun.refreezeLab()
                    },
                    onRefresh = {
                        demoOverride = null
                        labFall = null
                        scope.launch { refreshAllLocations(checkGps = true) }
                    },
                    prefs = prefs,
                    onSelectTypography = { mode ->
                        scope.launch { prefsRepo.setTypographyMode(mode) }
                    },
                    onToggleTempUnit = { useF ->
                        scope.launch { prefsRepo.setUseFahrenheit(useF) }
                    },
                    onSelectWindUnit = { unit ->
                        scope.launch { prefsRepo.setWindUnit(unit) }
                    },
                    onTintAmountChange = { v ->
                        scope.launch { prefsRepo.setTintAmount(v) }
                    },
                    fall = labFall,
                    onFall = {
                        labFall = it
                        demoOverride = it.kind
                    },
                    onCompass = { scope.launch { prefsRepo.setCompassEffects(it) } },
                    gravity = gravity,
                    pose = labPose,
                    onPoseChange = {
                        labPose = it
                        gravity.override = it
                    },
                    waves = labWaves,
                    onWaves = { labWaves = it },
                    wear = labWear,
                    onWear = { wear ->
                        labWear = wear
                        LabWear.store(labContext, wear)
                        labFall = null
                        demoOverride = wear.sky
                    },
                    tree = labTree,
                    onTree = {
                        labTree = it
                        LabTree.store(labContext, it)
                    },
                    onStrikeBolt = lightning::strikeBolt,
                    onFlashCloud = lightning::flashCloud,
                    onPixelSizeChange = { px ->
                        scope.launch { prefsRepo.setPixelSizePx(px) }
                    },
                    motionReducedBySystem = accessibility.reduceMotion && !prefs.reduceMotion,
                    onReduceTransparency = { scope.launch { prefsRepo.setReduceTransparency(it) } },
                    onReduceMotion = { scope.launch { prefsRepo.setReduceMotion(it) } },
                    onIncreaseContrast = { scope.launch { prefsRepo.setIncreaseContrast(it) } },
                    onClose = { showTuningDrawer = false }
                )
                }
            }
        }
        }
    }
}

/** Own scope: opening or closing the city list must not recompose the whole showcase screen. */
@Composable
private fun WeatherBackHandler(
    transitionState: WeatherTransitionState,
    isDrawerOpen: () -> Boolean,
    onCloseDrawer: () -> Unit,
    onClosePreview: () -> Unit,
    sidebar: Sidebar,
    onOpenDetail: () -> Unit
) {
    BackHandler(enabled = isDrawerOpen() || transitionState.isShowingLocations || transitionState.isSheet || sidebar.isOpen) {
        when {
            isDrawerOpen() -> onCloseDrawer()
            transitionState.isSheet -> onClosePreview()
            sidebar.isOpen -> sidebar.goTo(open = false)
            else -> onOpenDetail()
        }
    }
}

/** A search result as it stands in the list. */
private fun GeocodingResult.asPlace(): SavedLocation =
    toLocation().let { if (isAirport) it.copy(name = shortAirportName(it.name)) else it }

private val UpdatedTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private fun formatEpochTime(epochMs: Long): String = runCatching {
    Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(UpdatedTimeFormatter)
}.getOrDefault("--:--")

/** When old postcards are thrown away. */
private const val TIDY_AFTER_MS = 15_000L
