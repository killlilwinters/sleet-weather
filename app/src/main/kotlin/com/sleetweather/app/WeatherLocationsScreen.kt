package com.sleetweather.app

import androidx.compose.runtime.Stable
import androidx.compose.runtime.SideEffect
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import com.sleetweather.app.detail.GlassMenus
import com.sleetweather.app.detail.MenuHost
import com.sleetweather.app.detail.MenuSpec
import com.sleetweather.app.detail.SheetGlass
import com.sleetweather.app.detail.TriggerGlass
import com.sleetweather.app.detail.opensMenu
import com.sleetweather.app.detail.rememberMenuTrigger
import com.sleetweather.app.detail.turnsIntoMenu
import com.sleetweather.app.detail.withSmallPeriod
import com.sleetweather.core.data.SearchResults
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.GeocodingResult
import com.sleetweather.core.model.LocationList
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.model.formatTemp
import com.sleetweather.core.shaders.CitySkies
import com.sleetweather.core.shaders.CitySkyPicture
import com.sleetweather.core.shaders.GlassTouchState
import com.sleetweather.core.shaders.PixelLiquidGlassCapsule
import com.sleetweather.core.shaders.PixelLiquidGlassCircleButton
import com.sleetweather.core.shaders.PixelLiquidGlassControl
import com.sleetweather.core.shaders.PixelLiquidGlassPanel
import com.sleetweather.core.shaders.PixelQuantizedBox
import com.sleetweather.core.shaders.SkyPoints
import com.sleetweather.core.shaders.recordBackdropOnce
import com.sleetweather.core.shaders.trackGlassTouch
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** Shared by the list and the flying card so both are pixel-identical at the hand-over frame. */
internal val CityCardHeight = 121.dp
internal val CityCardCorner = 24.dp
internal val CityCardSidePadding = 16.dp
internal val CityCardBorder = 1.dp
internal val CityCardBorderColor = Color(0x38FFFFFF)
private val CardSpacing = 12.dp

/**
 * The order in which the hidden city list is composed ahead, one part per frame: all of it at once
 * was the longest frame after a start. A list with n parts has all those below n.
 */
internal object CityListPart {
    /** The list itself, with an empty place for each card. */
    const val LIST = 0
    const val MENU = 1
    const val SEARCH = 2

    /** The first card, then one part for each further one. Cards out of the window compose nothing. */
    const val CARDS = 3
}

/**
 * Saved cities + search. Stays composed underneath the detail view, so anything that changes per
 * frame ([searchBarMorphProvider], [isAway]) comes in as a lambda that is only read while
 * drawing.
 */
@Composable
internal fun WeatherLocationsScreen(
    locations: List<SavedLocation>,
    snapshots: Map<String, WeatherSnapshot>,
    useFahrenheit: Boolean,
    epochMinute: State<Long>,
    listState: LazyListState,
    pixelSizePx: Float = 2f,
    tintAmount: Float = 0.5f,
    isActive: () -> Boolean,
    /** True from the tap on a search result until its sheet lies still. */
    isSheetComing: () -> Boolean,
    /** False once a city of the list opens: the search is over then. */
    keepsSearch: () -> Boolean,
    /** True for a city whose card is in the air: its place in the list is empty then. */
    isAway: (String) -> Boolean,
    searchBarMorphProvider: () -> Float,
    skies: ListSkies,
    onCardBoundsChanged: (String, Rect?) -> Unit,
    onSelectLocation: (Int, String) -> Unit,
    onEditLocations: (List<SavedLocation>) -> Unit,
    onSearch: (String) -> Flow<SearchResults>,
    onLookAt: (GeocodingResult) -> Unit,
    onAddCity: (GeocodingResult) -> Unit,
    onSelectFahrenheit: (Boolean) -> Unit,
    onOpenUnits: () -> Unit,
    onOpenSettings: () -> Unit,
    onReportIssue: () -> Unit,
    onOpenLab: () -> Unit,
    modifier: Modifier = Modifier,
    /** Null where the list is a screen of its own. */
    beside: ListBesidePage? = null,
    /** Told whether something is under way that must not be lost: a search, or edit mode. */
    onBusy: (Boolean) -> Unit = {},
    /** How much of it to compose, see [CityListPart]. Read by each part itself. */
    parts: () -> Int = { Int.MAX_VALUE }
) {
    var isEditing by remember { mutableStateOf(false) }
    val editMotion = rememberEditMotion(isEditing, isSeen = isActive)
    /** The city whose red bin is open, see [SwipeToDelete]. */
    var binOf by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isEditing, listState.isScrollInProgress) { binOf = null }
    val menus = remember { MenuHost() }
    val reorder = rememberReorderState(listState)
    // Leaving the list, for instance from a widget, leaves edit mode and closes the menu
    LaunchedEffect(isActive) {
        snapshotFlow { isActive() }.collect { active ->
            if (!active) {
                isEditing = false
                binOf = null
                menus.clear()
            }
        }
    }
    var hasSearchText by remember { mutableStateOf(false) }
    // Read here and not in the effect, which is only run again for what the composition has read
    val isBusy = isEditing || hasSearchText
    SideEffect { onBusy(isBusy) }
    val window = LocalWindowLayout.current
    BackHandler(enabled = isEditing) { isEditing = false }
    BackHandler(enabled = binOf != null) { binOf = null }

    val sceneLayer = rememberGraphicsLayer()
    var sceneOriginInRoot by remember { mutableStateOf(Offset.Zero) }

    // Everything that changes what the glass sees. Read only by the two glass controls, so scrolling
    // recomposes them and nothing else; morph and pinch frames leave it untouched.
    val currentLocations by rememberUpdatedState(locations)
    val currentFahrenheit by rememberUpdatedState(useFahrenheit)
    val backdropRevision = remember(listState, snapshots, isAway, epochMinute) {
        {
            var key = listState.firstVisibleItemIndex.toLong()
            key = key * 31L + listState.firstVisibleItemScrollOffset
            key = key * 31L + epochMinute.value
            key = key * 31L + if (currentFahrenheit) 1L else 0L
            key = key * 31L + (editMotion.shown * 1000f).toInt()
            currentLocations.fold(key) { acc, loc ->
                // By instance: a stored forecast reads anew as time passes, without a new fetch
                ((acc * 31L + loc.id.hashCode()) * 31L + if (isAway(loc.id)) 1L else 0L) * 31L + System.identityHashCode(snapshots[loc.id])
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().tellsOfTouch(skies.skies)) {
        LocationsScene(
            locations = locations,
            snapshots = snapshots,
            useFahrenheit = useFahrenheit,
            epochMinute = epochMinute,
            listState = listState,
            isAway = isAway,
            skies = skies,
            onCardBoundsChanged = onCardBoundsChanged,
            onSelectLocation = onSelectLocation,
            isEditing = isEditing,
            editMotion = editMotion,
            binOf = binOf,
            onOpenBin = { binOf = it },
            reorder = reorder,
            onEditLocations = onEditLocations,
            pixelSizePx = pixelSizePx,
            tintAmount = tintAmount,
            parts = parts,
            beside = beside,
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    val origin = coords.positionInRoot()
                    if (origin != sceneOriginInRoot) sceneOriginInRoot = origin
                }
                .recordBackdropOnce(sceneLayer)
        )

        val hasMenu by remember(parts) { derivedStateOf { parts() > CityListPart.MENU } }
        val hasSearch by remember(parts) { derivedStateOf { parts() > CityListPart.SEARCH } }
        if (!hasMenu) return@Box
        val context = LocalContext.current
        val strings = rememberAppStrings()
        val moreTint = Color(0x1C263442)
        val moreGlyph: @Composable BoxScope.() -> Unit = {
            // One after the other, so that they are never seen through each other
            PixelTinyIcon(
                type = "more",
                tint = PixelWeatherPalette.TextPrimary,
                modifier = Modifier.size(20.dp).graphicsLayer { alpha = 1f - smoothStep(0f, 0.5f, editMotion.shown) }
            )
            PixelTinyIcon(
                type = "check",
                tint = PixelWeatherPalette.TextPrimary,
                modifier = Modifier.size(20.dp).graphicsLayer { alpha = smoothStep(0.5f, 1f, editMotion.shown) }
            )
        }
        val more = rememberMenuTrigger(menus, TriggerGlass(24.dp, moreTint, tintAmount), moreGlyph) {
            val entries = moreEntries(hasLab = BuildConfig.HAS_DISPLAY_LAB)
            MenuSpec(
                items = entries.map { it.toMenuItem(strings) },
                selected = entries.indexOf(if (useFahrenheit) MoreEntry.FAHRENHEIT else MoreEntry.CELSIUS),
                onSelect = { choice ->
                    when (entries[choice]) {
                        MoreEntry.EDIT -> isEditing = true
                        MoreEntry.CELSIUS -> onSelectFahrenheit(false)
                        MoreEntry.FAHRENHEIT -> onSelectFahrenheit(true)
                        MoreEntry.UNITS -> onOpenUnits()
                        MoreEntry.SETTINGS -> onOpenSettings()
                        MoreEntry.LAB -> onOpenLab()
                        MoreEntry.ISSUE -> onReportIssue()
                    }
                }
            )
        }
        val moreButtonCd = stringResource(if (isEditing) R.string.action_done else R.string.locations_more_cd)
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        PixelLiquidGlassCircleButton(
            size = if (beside == null) 48.dp else SidebarStyle.Button,
            onClick = {
                when {
                    // The press has opened the menu itself, and may have chosen "Edit List" since
                    more.gesture.hasOpened -> Unit
                    isEditing -> isEditing = false
                    else -> more.open()
                }
            },
            customBackdropLayer = sceneLayer,
            customBackdropRootOrigin = sceneOriginInRoot,
            backdropRevision = backdropRevision(),
            pixelSizePxOverride = pixelSizePx,
            tintAmountOverride = tintAmount,
            customTint = moreTint,
            opensMenu = !isEditing,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .then(
                    if (beside != null) {
                        Modifier.padding(
                            top = SidebarStyle.buttonTop(statusBar),
                            end = SidebarStyle.ButtonEnd + SidebarStyle.Button + SidebarStyle.ButtonGap
                        )
                    } else {
                        Modifier.statusBarsPadding().padding(top = 10.dp, end = window.stripButtonEnd ?: 16.dp)
                    }
                )
                .semantics { contentDescription = moreButtonCd }
                .turnsIntoMenu(more)
                .opensMenu(more, enabled = !isEditing),
            content = moreGlyph
        )
        if (beside != null) {
            val hideCd = stringResource(R.string.sidebar_hide_cd)
            PixelLiquidGlassCircleButton(
                size = SidebarStyle.Button,
                onClick = beside.onHide,
                customBackdropLayer = sceneLayer,
                customBackdropRootOrigin = sceneOriginInRoot,
                backdropRevision = backdropRevision(),
                pixelSizePxOverride = pixelSizePx,
                tintAmountOverride = tintAmount,
                customTint = moreTint,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = SidebarStyle.buttonTop(statusBar), end = SidebarStyle.ButtonEnd)
                    .semantics { contentDescription = hideCd }
            ) {
                PixelTinyIcon(type = "sidebar", tint = PixelWeatherPalette.TextPrimary, modifier = Modifier.size(SidebarStyle.ButtonIcon))
            }
        }

        if (hasSearch) {
            LocationsSearchLayer(
                sceneLayer = sceneLayer,
                sceneOriginInRoot = sceneOriginInRoot,
                backdropRevision = backdropRevision,
                pixelSizePx = pixelSizePx,
                tintAmount = tintAmount,
                isActive = isActive,
                isSheetComing = isSheetComing,
                keepsSearch = keepsSearch,
                morphProvider = searchBarMorphProvider,
                locations = locations,
                onSearch = onSearch,
                onLookAt = onLookAt,
                onAddCity = onAddCity,
                isBeside = beside != null,
                onText = { hasSearchText = it }
            )
        }

        GlassMenus(menus, SheetGlass(sceneLayer, { sceneOriginInRoot }, pixelSizePx, tintAmount))
    }
}

/** Full-bleed scrolling list: cards pass under both the "..." button and the search bar. */
@Composable
private fun LocationsScene(
    locations: List<SavedLocation>,
    snapshots: Map<String, WeatherSnapshot>,
    useFahrenheit: Boolean,
    epochMinute: State<Long>,
    listState: LazyListState,
    isAway: (String) -> Boolean,
    skies: ListSkies,
    onCardBoundsChanged: (String, Rect?) -> Unit,
    onSelectLocation: (Int, String) -> Unit,
    isEditing: Boolean,
    editMotion: EditMotion,
    binOf: String?,
    onOpenBin: (String?) -> Unit,
    reorder: ReorderState,
    onEditLocations: (List<SavedLocation>) -> Unit,
    pixelSizePx: Float,
    tintAmount: Float,
    parts: () -> Int,
    beside: ListBesidePage?,
    modifier: Modifier = Modifier
) {
    val typo = PixelTheme.typography
    val window = LocalWindowLayout.current
    val (sideStart, sideEnd) = window.citySides
    val statusBarPad = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val sheen = remember { PixelBitmaps.sheen() }
    val sheenLayer = rememberGraphicsLayer()
    val editBackdrop = remember(sheenLayer, pixelSizePx, tintAmount) {
        ListBackdrop(sheenLayer, pixelSizePx, tintAmount)
    }
    val shown = reorder.order ?: locations
    val strings = rememberAppStrings()
    reorder.slotPx = with(LocalDensity.current) { (EditMotion.CardHeight + CardSpacing).toPx() }
    val hasControls by remember(editMotion) { derivedStateOf { editMotion.hasControls } }
    // While the rows change their height they are placed by it, and not each on a spring of its own
    val isChanging by remember(editMotion, isEditing) {
        derivedStateOf { editMotion.room != (if (isEditing) 1f else 0f) }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.drawBehind {
            sheenLayer.record { drawPixelBitmap(sheen) }
            if (beside == null) drawLayer(sheenLayer) else beside.ground(this)
        },
        contentPadding = PaddingValues(
            start = sideStart,
            end = sideEnd,
            top = if (beside == null) statusBarPad else SidebarStyle.buttonTop(statusBarPad),
            bottom = Dock.cover(navBarPad)
        ),
        verticalArrangement = Arrangement.spacedBy(CardSpacing)
    ) {
        item(key = "header", contentType = "header") {
            // End padding keeps the title clear of the floating "..." button
            if (beside != null) {
                // Only the room of the two buttons
                Spacer(Modifier.height(SidebarStyle.Button + SidebarStyle.CardsBelow - CardSpacing))
            } else PixelQuantizedBox(
                modifier = Modifier.padding(start = 2.dp, end = if (window.kind == WindowKind.PASSPORT) 0.dp else 58.dp, top = 14.dp, bottom = 4.dp),
                cell = pixelSizePx
            ) {
                Text(
                    text = stringResource(R.string.locations_title),
                    style = typo.cityTitle.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold)
                )
            }
        }

        itemsIndexed(
            items = shown,
            key = { _, loc -> loc.id },
            contentType = { _, _ -> "city" }
        ) { index, location ->
            DisposableEffect(location.id) {
                onDispose { onCardBoundsChanged(location.id, null) }
            }
            val isDragged = reorder.draggingId == location.id
            val name = strings.displayLocationName(location)
            val isMine = location.isCurrentLocation
            val isRemovable = LocationList.isRemovable(locations, location)
            val deleteCd = stringResource(R.string.locations_delete_cd, name)
            fun delete() = onEditLocations(LocationList.remove(locations, location.id))
            SwipeToDelete(
                cityId = location.id,
                name = name,
                // In edit mode the minus opens the bin; a swipe can only close it again
                isEnabled = isRemovable && (!isEditing || binOf == location.id),
                openId = binOf,
                onOpen = onOpenBin,
                onDelete = ::delete,
                pixelSizePx = pixelSizePx,
                modifier = Modifier
                    .then(
                        when {
                            isDragged -> Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offsetPx }
                            isChanging -> Modifier.animateItem(placementSpec = null)
                            else -> Modifier.animateItem()
                        }
                    )
                    // Nothing to delete here, but a swipe is still no tap that opens the city
                    .then(
                        if (isRemovable) Modifier
                        else Modifier.draggable(
                            state = rememberDraggableState { },
                            orientation = Orientation.Horizontal,
                            onDragStarted = { onOpenBin(null) }
                        )
                    )
                    .fillMaxWidth()
                    .cityRowHeight(editMotion)
            ) { aside ->
                Row(aside.fillMaxSize()) {
                    if (hasControls && !isMine) {
                        Box(Modifier.editSlot(editMotion, isAtStart = true)) {
                            if (isRemovable) {
                                RemoveButton(name, editBackdrop) {
                                    onOpenBin(location.id.takeIf { it != binOf })
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onGloballyPositioned { coords ->
                                // Unclipped slot: a half scrolled-off card is still a full-size target
                                onCardBoundsChanged(
                                    location.id,
                                    Rect(coords.positionInRoot(), coords.size.toSize())
                                )
                            }
                            .graphicsLayer {
                                alpha = if (isAway(location.id)) 0f else 1f
                                shape = CityCardShape
                                clip = true
                            }
                            .clickable {
                                when {
                                    binOf != null -> onOpenBin(null)
                                    !isEditing -> onSelectLocation(index, location.id)
                                }
                            }
                            .semantics {
                                if (isRemovable) {
                                    customActions = listOf(CustomAccessibilityAction(deleteCd) { delete(); true })
                                }
                            }
                    ) {
                        val hasContent by remember(parts, index) { derivedStateOf { parts() > CityListPart.CARDS + index } }
                        if (hasContent) {
                            CityCardSummaryContent(
                                location = location,
                                snapshot = snapshots[location.id],
                                useFahrenheit = useFahrenheit,
                                epochMinute = epochMinute,
                                pixelSizePx = pixelSizePx,
                                isCutShort = true,
                                skies = skies
                            )
                            if (beside != null && beside.openId() == location.id) OpenCityLine()
                        }
                    }
                    if (hasControls && !isMine) {
                        Box(Modifier.editSlot(editMotion, isAtStart = false)) {
                            if (locations.size > 1) DragHandle(location, locations, reorder, onEditLocations)
                        }
                    }
                }
            }
        }

        item(key = "footer", contentType = "footer") {
            DataCredits(
                modifier = Modifier
                    .graphicsLayer {
                        val info = listState.layoutInfo
                        val me = info.visibleItemsInfo.lastOrNull { it.key == "footer" }
                        alpha = if (me == null) {
                            1f
                        } else {
                            Credits.alpha(
                                bottom = (me.offset - info.viewportStartOffset + me.size).toFloat(),
                                barTop = info.viewportSize.height - (Dock.bottom(navBarPad) + Dock.Height).toPx(),
                                fade = 16.dp.toPx()
                            )
                        }
                    }
                    .padding(top = 14.dp)
            )
        }
    }
}

/** Search field, geocoding results and scrim. Owns the query, so typing never touches the list. */
@Composable
private fun LocationsSearchLayer(
    sceneLayer: GraphicsLayer,
    sceneOriginInRoot: Offset,
    backdropRevision: () -> Long,
    pixelSizePx: Float,
    tintAmount: Float,
    isActive: () -> Boolean,
    isSheetComing: () -> Boolean,
    keepsSearch: () -> Boolean,
    morphProvider: () -> Float,
    locations: List<SavedLocation>,
    onSearch: (String) -> Flow<SearchResults>,
    onLookAt: (GeocodingResult) -> Unit,
    onAddCity: (GeocodingResult) -> Unit,
    isBeside: Boolean,
    /** Whether anything is typed. */
    onText: (Boolean) -> Unit
) {
    val window = LocalWindowLayout.current
    val typo = PixelTheme.typography
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var isSearchFocused by remember { mutableStateOf(false) }
    val searchFieldState = rememberTextFieldState()
    val searchQuery = searchFieldState.text.toString()
    val isSearchActive = searchQuery.trim().length >= 2
    SideEffect { onText(searchQuery.isNotEmpty()) }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    val voiceSearchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                searchFieldState.setTextAndPlaceCursorAtEnd(spoken)
            }
        }
    }
    val voicePrompt = stringResource(R.string.locations_search_hint)
    val launchVoiceSearch: () -> Unit = {
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
            }
            voiceSearchLauncher.launch(intent)
        }
    }

    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim()
        if (q.length < 2) {
            results = null
            return@LaunchedEffect
        }
        results = results?.copy(isLoading = true)
        onSearch(q).collect { next ->
            // Keep what is shown until there is something to replace it with
            if (next.items.isNotEmpty() || !next.isLoading) results = next
        }
    }

    // The screen outlives a visit, so drop the keyboard when a city opens, and the query with it unless
    // that is one of the results
    LaunchedEffect(isActive, isSheetComing, keepsSearch) {
        launch {
            // At the tap for a sheet: a keyboard that goes while the sheet comes takes time from its frames
            snapshotFlow { isActive() && !isSheetComing() }.drop(1).collect { active -> if (!active) focusManager.clearFocus() }
        }
        snapshotFlow { keepsSearch() }.collect { keeps -> if (!keeps) searchFieldState.clearText() }
    }

    val navBarPad = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val keyboard = rememberHeldKeyboard(isHeld = isSheetComing, isSeen = isActive)
    Box(modifier = Modifier.fillMaxSize()) {
        // Full-screen dark scrim + bounded scrollable Open-Meteo Geocoding search results
        AnimatedVisibility(
            visible = searchQuery.trim().length >= 2,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            val dismissInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB814151C))
                    .clickable(
                        interactionSource = dismissInteraction,
                        indication = null,
                        onClick = {}
                    )
                    .statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(keyboard))
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 72.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                PixelLiquidGlassPanel(
                    cornerRadius = 26.dp,
                    customBackdropLayer = sceneLayer,
                    customBackdropRootOrigin = sceneOriginInRoot,
                    pixelSizePxOverride = pixelSizePx,
                    tintAmountOverride = tintAmount,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 6.dp)
                    ) {
                        SearchResultRows(
                            results = results,
                            locations = locations,
                            addGlass = { touch ->
                                AddGlass(touch, sceneLayer, sceneOriginInRoot, pixelSizePx, tintAmount)
                            },
                            onLookAt = onLookAt,
                            onAdd = onAddCity
                        )
                    }
                }
            }
        }

        // Beside a narrow column of cards the search is a round button until it is needed
        val isStrip = window.kind == WindowKind.PASSPORT
        var isAsked by remember { mutableStateOf(false) }
        if (isStrip && !isAsked && searchQuery.isEmpty()) {
            val searchCd = stringResource(R.string.locations_search_hint)
            PixelLiquidGlassCircleButton(
                size = Dock.Height,
                onClick = { isAsked = true },
                customBackdropLayer = sceneLayer,
                customBackdropRootOrigin = sceneOriginInRoot,
                backdropRevision = backdropRevision(),
                pixelSizePxOverride = pixelSizePx,
                tintAmountOverride = tintAmount,
                customTint = Color(0x1C263442),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = window.stripButtonEnd ?: 0.dp, bottom = Dock.bottom(navBarPad))
                    .graphicsLayer { alpha = smoothStep(0.02f, 0.25f, morphProvider()) }
                    .semantics { contentDescription = searchCd }
            ) {
                PixelTinyIcon(type = "search", tint = PixelWeatherPalette.TextPrimary, modifier = Modifier.size(20.dp))
            }
            return@Box
        }
        if (isStrip) {
            LaunchedEffect(Unit) {
                if (isAsked) focusRequester.requestFocus()
                // Closed again once the keyboard goes and nothing has been typed
                snapshotFlow { isSearchFocused }.drop(1).collect { if (!it) isAsked = false }
            }
        }

        // Bottom Liquid Glass search bar with full refraction & finger-tracked light-up.
        // Its layout size is constant: resizing the glass would rebuild its RenderEffect every frame.
        // The expansion is a draw-time scale rather than graphicsLayer.scaleX, which would make
        // Compose re-dispatch onGloballyPositioned and shift the refraction origin on every frame.
        PixelLiquidGlassCapsule(
            cornerRadius = Dock.Height / 2,
            customBackdropLayer = sceneLayer,
            customBackdropRootOrigin = sceneOriginInRoot,
            backdropRevision = backdropRevision(),
            pixelSizePxOverride = pixelSizePx,
            enablePull = !isSearchFocused,
            tintAmountOverride = tintAmount,
            customTint = if (isSearchActive) Color(0x8C0C141E) else Color(0x42151F2A),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets(bottom = Dock.bottom(navBarPad))
                        .union(keyboard.add(WindowInsets(bottom = 10.dp)))
                )
                .padding(horizontal = if (isBeside) SidebarStyle.ButtonEnd else Dock.Side)
                .fillMaxWidth()
                .height(Dock.Height)
                .graphicsLayer { alpha = smoothStep(0.02f, 0.25f, morphProvider()) }
                .drawWithContent {
                    scale(scaleX = searchBarScale(morphProvider()), scaleY = 1f) {
                        this@drawWithContent.drawContent()
                    }
                }
        ) {
            val tapFocusInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    // Undo the capsule's stretch: the label is revealed by the edges, never squashed
                    .graphicsLayer { alpha = smoothStep(0.35f, 0.8f, morphProvider()) }
                    .drawWithContent {
                        clipRect {
                            scale(scaleX = 1f / searchBarScale(morphProvider()), scaleY = 1f) {
                                this@drawWithContent.drawContent()
                            }
                        }
                    }
                    .clickable(
                        interactionSource = tapFocusInteraction,
                        indication = null,
                        onClick = { focusRequester.requestFocus() }
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PixelTinyIcon(
                    type = "search",
                    tint = PixelWeatherPalette.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) SearchHint(isNarrow = isBeside)
                    BasicTextField(
                        state = searchFieldState,
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        textStyle = typo.body.copy(color = PixelWeatherPalette.TextPrimary),
                        cursorBrush = SolidColor(PixelWeatherPalette.RainBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .onFocusChanged { isSearchFocused = it.isFocused }
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    val clearSearchCd = stringResource(R.string.locations_clear_search_cd)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable {
                                searchFieldState.clearText()
                                results = null
                            }
                            .semantics { contentDescription = clearSearchCd },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelTinyIcon(
                            type = "close",
                            tint = PixelWeatherPalette.TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                } else {
                    val voiceSearchCd = stringResource(R.string.locations_voice_search_cd)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(onClick = launchVoiceSearch)
                            .semantics { contentDescription = voiceSearchCd },
                        contentAlignment = Alignment.Center
                    ) {
                        PixelTinyIcon(
                            type = "mic",
                            tint = PixelWeatherPalette.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/** The "+" of a search result, and the room in which a finger finds it. */
private val AddSize = 30.dp
private val AddTarget = 48.dp

@Composable
private fun AddGlass(
    touch: GlassTouchState,
    sceneLayer: GraphicsLayer,
    sceneOriginInRoot: Offset,
    pixelSizePx: Float,
    tintAmount: Float
) {
    PixelLiquidGlassControl(
        touch = touch,
        customTint = AddBlue,
        customBackdropLayer = sceneLayer,
        customBackdropRootOrigin = sceneOriginInRoot,
        pixelSizePxOverride = pixelSizePx,
        tintAmountOverride = tintAmount,
        modifier = Modifier.size(AddSize)
    ) {
        PixelTinyIcon(type = "plus", tint = Color.White, modifier = Modifier.size(14.5.dp))
    }
}

/** What to type here. The sidebar is narrower than any phone, so there it is set smaller where it does not fit. */
@Composable
private fun SearchHint(isNarrow: Boolean) {
    val hint = stringResource(R.string.locations_search_hint)
    val style = PixelTheme.typography.body.copy(color = Color(0xD9D0DFEE))
    if (isNarrow) {
        BoxWithConstraints { Text(text = hint, style = style.fittedTo(hint, maxWidth), maxLines = 1, overflow = TextOverflow.Ellipsis) }
    } else {
        Text(text = hint, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * A row opens its place with [onLookAt]; only its "+", drawn by [addGlass], adds it. A place that is among
 * the [locations] already has a check mark instead and says so.
 */
@Composable
private fun SearchResultRows(
    results: SearchResults?,
    locations: List<SavedLocation>,
    addGlass: @Composable (GlassTouchState) -> Unit,
    onLookAt: (GeocodingResult) -> Unit,
    onAdd: (GeocodingResult) -> Unit
) {
    val typo = PixelTheme.typography

    @Composable
    fun Note(text: String, color: Color = PixelWeatherPalette.TextMuted) = Text(
        text = text,
        style = typo.caption.copy(color = color),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
    )

    if (results == null || results.items.isEmpty()) {
        when {
            results == null || results.isLoading -> Note(
                stringResource(R.string.locations_searching),
                PixelWeatherPalette.TextSecondary
            )
            results.citiesUnavailable -> Note(stringResource(R.string.locations_search_offline))
            else -> Note(stringResource(R.string.locations_search_empty))
        }
        return
    }
    val airportCd = stringResource(R.string.locations_airport_cd)
    val openLabel = stringResource(R.string.locations_open_action)
    results.items.forEachIndexed { index, result ->
        if (index > 0) HorizontalDivider(color = PixelWeatherPalette.Divider, thickness = 1.dp)
        val touch = remember { GlassTouchState() }
        val existing = remember(result, locations) { LocationList.find(locations, result.toLocation()) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = null,
                    indication = null,
                    onClickLabel = openLabel,
                    role = Role.Button
                ) { onLookAt(result) }
                .padding(start = 16.dp, end = 16.dp - (AddTarget - AddSize) / 2),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(vertical = 11.dp)) {
                Text(
                    text = result.name,
                    style = typo.metricValue.copy(color = PixelWeatherPalette.TextPrimary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val place = listOf(result.admin1, result.country).filter { it.isNotBlank() }
                val subtitle = if (result.isAirport) {
                    listOf(result.iata, result.icao, place.joinToString(", "))
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                } else {
                    place.joinToString(", ")
                }
                if (subtitle.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (result.isAirport) {
                            PixelTinyIcon(
                                type = "plane",
                                tint = PixelWeatherPalette.RainBlue,
                                modifier = Modifier
                                    .size(14.5.dp)
                                    .semantics { contentDescription = airportCd }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(text = subtitle, style = typo.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (existing != null) {
                    Text(
                        text = stringResource(
                            if (existing.isCurrentLocation) R.string.locations_you_are_here else R.string.locations_in_list
                        ),
                        style = typo.caption.copy(color = PixelWeatherPalette.TextSecondary)
                    )
                }
            }
            if (existing == null) {
                val addCd = stringResource(R.string.locations_add_cd, result.name)
                Box(
                    modifier = Modifier
                        .size(AddTarget)
                        .trackGlassTouch(touch)
                        .clickable(interactionSource = null, indication = null, role = Role.Button) { onAdd(result) }
                        .semantics { contentDescription = addCd },
                    contentAlignment = Alignment.Center
                ) { addGlass(touch) }
            } else {
                Box(Modifier.size(AddTarget), contentAlignment = Alignment.Center) {
                    PixelTinyIcon(
                        type = "check",
                        tint = PixelWeatherPalette.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
    if (results.citiesUnavailable) Note(stringResource(R.string.locations_search_airports_only))
}

/** What the list needs to know where it is a sidebar. */
@Stable
internal class ListBesidePage(
    /** The city whose page stands beside it. */
    val openId: () -> String,
    /** What it lies on, see [rememberSidebarGround]. */
    val ground: DrawScope.() -> Unit,
    val onHide: () -> Unit
)

/** Around the card of the city that is open, a brighter line than every card has. */
@Composable
private fun OpenCityLine() = Spacer(Modifier.fillMaxSize().border(2.dp, Color(0xA6F6FAFF), CityCardShape))

/** The moving skies of the cards, and the weather each city's is made of. */
@Immutable
internal class ListSkies(
    val skies: CitySkies,
    val sceneOf: (SavedLocation, WeatherSnapshot?) -> WeatherSceneState
)

/** Skies leave time for whatever a touch on the list sets in motion. */
private fun Modifier.tellsOfTouch(skies: CitySkies): Modifier = pointerInput(skies) {
    awaitPointerEventScope {
        while (true) {
            skies.onTouch(awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed })
        }
    }
}

private fun searchBarScale(morphT: Float): Float = 0.52f + 0.48f * morphT.coerceIn(0f, 1f)

/**
 * In edit mode a card gives up room at both sides. Its sky keeps the full card's width and is only cut
 * off, so it stays still behind the edges that move in, and is not painted anew for every width between.
 */
@Composable
private fun Modifier.asWideAsAFullCard(): Modifier {
    val window = LocalWindowInfo.current.containerSize.width
    val layout = LocalWindowLayout.current
    val (start, end) = layout.citySides
    return layout { measurable, constraints ->
        val list = if (layout.isWide) layout.sidebar.dp.roundToPx() else window
        val width = maxOf(list - start.roundToPx() - end.roundToPx(), constraints.maxWidth)
        val sky = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
        layout(constraints.maxWidth, sky.height) { sky.place((constraints.maxWidth - width) / 2, 0) }
    }
}

@Composable
internal fun CityCardSummaryContent(
    location: SavedLocation,
    snapshot: WeatherSnapshot?,
    useFahrenheit: Boolean,
    epochMinute: State<Long>,
    pixelSizePx: Float,
    modifier: Modifier = Modifier,
    /** In a lower space the card is cut at the bottom and nothing in it moves, as in edit mode. */
    isCutShort: Boolean = false,
    /** Without them the card has a still picture of its weather, as the widget it stands for does. */
    skies: ListSkies? = null
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(CityCardShape)
            .border(CityCardBorder, CityCardBorderColor, CityCardShape)
    ) {
        val whole = if (isCutShort) {
            Modifier.fillMaxWidth().wrapContentHeight(Alignment.Top, unbounded = true).height(CityCardHeight)
        } else {
            Modifier.fillMaxSize()
        }
        CityCardSky(location, snapshot, pixelSizePx, skies, whole)
        CityCardText(location, snapshot, useFahrenheit, epochMinute, pixelSizePx, whole)
    }
}

/** What a city's card has behind its text. The flying card shows the two apart, see [WeatherMorphHost]. */
@Composable
internal fun CityCardSky(
    location: SavedLocation,
    snapshot: WeatherSnapshot?,
    pixelSizePx: Float,
    skies: ListSkies?,
    modifier: Modifier
) {
    if (skies != null) {
        val scene = remember(skies, location, snapshot) { skies.sceneOf(location, snapshot) }
        CitySkyPicture(skies.skies, location.id, scene, pixelSizePx, modifier.asWideAsAFullCard())
        return
    }
    val condition = snapshot?.current?.condition ?: WeatherCondition.PARTLY_CLOUDY_NIGHT
    val isDaylight = snapshot?.current?.isDay ?: !condition.isNight
    MiniPixelSky(
        condition = condition,
        isDaylight = isDaylight,
        citySeed = location.id.hashCode(),
        seenFrom = remember(location, snapshot) { snapshot?.toSceneState()?.seenFrom ?: SkyPlace.of(location, System.currentTimeMillis() / 1000) },
        modifier = modifier
    )
    // Subtle readability veil (lighter in daylight so daytime cities pop). The living skies are
    // dark enough by themselves, and their sun must stay white
    Box(modifier = modifier.background(if (isDaylight) Color(0x1C08131E) else Color(0x28060B12)))
}

@Composable
internal fun CityCardText(
    location: SavedLocation,
    snapshot: WeatherSnapshot?,
    useFahrenheit: Boolean,
    epochMinute: State<Long>,
    pixelSizePx: Float,
    modifier: Modifier
) {
    val typo = PixelTheme.typography
    val strings = rememberAppStrings()
    val known = snapshot?.takeIf { it.isLive }
    val tempStr = HeaderText.temperature(known?.current?.tempC, useFahrenheit)
    val highStr = HeaderText.temperature(known?.current?.highC, useFahrenheit)
    val lowStr = HeaderText.temperature(known?.current?.lowC, useFahrenheit)
    val label = known?.current?.conditionLabel?.let(strings::displayCondition)
        ?: stringResource(R.string.no_data_yet)
    val subLine = if (location.isCurrentLocation && location.isLocated) {
        stringResource(R.string.my_location)
    } else {
        val minute = epochMinute.value
        val is24Hour = rememberIs24Hour()
        val time = remember(location.timezoneId, minute, is24Hour) {
            clockLabel(minute * 60L, zoneOf(location.timezoneId), is24Hour)
        }
        if (location.airportCode.isEmpty()) time else "${location.airportCode} · $time"
    }

    // The iPhone's lines: name and place at the left, the temperature large and thin at the right
    Row(
        modifier = modifier
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(top = 9.dp, bottom = 13.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = strings.displayLocationName(location),
                    style = typo.metricValueLarge.copy(fontSize = 23.sp, lineHeight = 26.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = withSmallPeriod(subLine),
                    style = typo.body.copy(lineHeight = 18.sp, color = Color(0xDDE0EAF5)),
                    maxLines = 1
                )
            }
            Text(
                text = label,
                style = typo.body.copy(lineHeight = 18.sp, color = Color(0xFFEAF2FA)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column(
            modifier = Modifier.fillMaxHeight().padding(top = 5.dp, bottom = 13.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            PixelQuantizedBox(cell = pixelSizePx) {
                Text(
                    text = tempStr,
                    style = typo.heroTemp.copy(fontSize = 53.sp, lineHeight = 58.sp, letterSpacing = (-1.5).sp),
                    maxLines = 1,
                    softWrap = false
                )
            }
            Text(
                text = stringResource(R.string.header_high_low, highStr, lowStr),
                style = typo.body.copy(lineHeight = 18.sp, color = Color(0xFFEAF2FA)),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Bayer-dithered mini sky: one nearest-neighbour blit of a tiny cached bitmap. */
@Composable
private fun MiniPixelSky(
    condition: WeatherCondition,
    isDaylight: Boolean,
    citySeed: Int,
    seenFrom: SkyPlace,
    modifier: Modifier = Modifier
) {
    val sky = remember(condition, isDaylight, citySeed, seenFrom) {
        PixelBitmaps.miniSky(condition, isDaylight, citySeed, seenFrom)
    }
    Spacer(modifier = modifier.drawBehind { drawPixelBitmap(sky) })
}

private fun DrawScope.drawPixelBitmap(image: ImageBitmap) {
    drawImage(
        image = image,
        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        filterQuality = FilterQuality.None
    )
}

/** Main-thread bitmap cache, so a list card and its flying twin share one texture. */
private object PixelBitmaps {
    private const val MaxSkies = 32
    private val skies = LinkedHashMap<List<Any?>, ImageBitmap>(16, 0.75f, true)
    private var sheen: ImageBitmap? = null

    fun miniSky(condition: WeatherCondition, isDaylight: Boolean, citySeed: Int, seenFrom: SkyPlace): ImageBitmap {
        // By day the hour changes nothing
        val key = listOf(condition, isDaylight, citySeed, seenFrom.takeIf { !isDaylight })
        skies[key]?.let { return it }
        val image = PixelSkyPainter.miniSky(condition, isDaylight, citySeed, seenFrom)
            .toImageBitmap(PixelSkyPainter.SKY_W, PixelSkyPainter.SKY_H)
        skies[key] = image
        if (skies.size > MaxSkies) skies.remove(skies.keys.first())
        return image
    }

    fun sheen(): ImageBitmap = sheen ?: PixelSkyPainter.sheen()
        .toImageBitmap(PixelSkyPainter.SHEEN_W, PixelSkyPainter.SHEEN_H)
        .also { sheen = it }

    private fun IntArray.toImageBitmap(width: Int, height: Int): ImageBitmap =
        Bitmap.createBitmap(this, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
            .apply { prepareToDraw() }
}

/** Pure ARGB pixel generators (no Android types, so they can run and be timed on a plain JVM). */
internal object PixelSkyPainter {
    // About 6 px per cell on a 1080 px wide phone, the density the cards have always had
    const val SKY_W = 164
    const val SKY_H = 55
    const val SHEEN_W = 135
    const val SHEEN_H = 270

    /** One star to so many cells on a clear night. */
    private const val CELLS_TO_A_STAR = 330

    /** Stars at least as yellow as this, some three in ten, have a warm light. */
    private const val WARM_FROM = 1.0f

    private val Bayer8 = intArrayOf(
        0, 32, 8, 40, 2, 34, 10, 42,
        48, 16, 56, 24, 50, 18, 58, 26,
        12, 44, 4, 36, 14, 46, 6, 38,
        60, 28, 52, 20, 62, 30, 54, 22,
        3, 35, 11, 43, 1, 33, 9, 41,
        51, 19, 59, 27, 49, 17, 57, 25,
        15, 47, 7, 39, 13, 45, 5, 37,
        63, 31, 55, 23, 61, 29, 53, 21
    )

    private fun bayer(x: Int, y: Int): Float = (Bayer8[(y and 7) * 8 + (x and 7)] + 0.5f) / 64f

    fun miniSky(
        condition: WeatherCondition,
        isDaylight: Boolean,
        citySeed: Int,
        seenFrom: SkyPlace,
        width: Int = SKY_W,
        height: Int = SKY_H,
        /** How many rows of the picture are 266 dp, see [SkyPoints]. */
        skyRows: Int = height * 266 / 121
    ): IntArray {
        val out = IntArray(width * height)
        val ramp = miniSkyRamp(condition, isDaylight)
        val seedPhase = abs(citySeed % 1000) * 0.137f
        val sunX = (0.68f + abs(citySeed % 17) / 100f).coerceIn(0.62f, 0.84f)
        val showSun = isDaylight &&
            (condition == WeatherCondition.CLEAR_DAY || condition == WeatherCondition.SUNSET)
        val showMoon = !isDaylight && condition == WeatherCondition.CLEAR_NIGHT

        for (y in 0 until height) {
            val v = y / height.toFloat()
            val warp = sin(v * 3.1f + seedPhase * 0.7f) * 0.8f
            for (x in 0 until width) {
                val u = x / width.toFloat()
                val puffA = (sin(u * 4.7f + seedPhase + warp) * 0.5f + 0.5f) * 0.26f
                val puffB = (sin(u * 9.3f - v * 3.9f + seedPhase * 1.9f) * 0.5f + 0.5f) * 0.16f
                val puffC = (sin(u * 15.1f + v * 7.2f - seedPhase * 1.3f) * 0.5f + 0.5f) * 0.08f
                var light = 0.14f + 0.44f * v + (puffA + puffB + puffC) * 0.72f
                if (showSun) {
                    val d = hypot((u - sunX) * 2.4f, v - 0.28f)
                    light += (1f - (d / 0.55f).coerceIn(0f, 1f)) * 0.48f
                } else if (showMoon) {
                    light *= 0.72f
                    val d = hypot((u - 0.54f) * 2.8f, v - 0.28f)
                    if (d < 0.085f) {
                        val edge = (1f - (d / 0.085f)).coerceIn(0f, 1f)
                        light += 0.48f * (edge * 0.7f + 0.3f)
                    }
                }
                out[y * width + x] = ramp.dither(light, x, y)
            }
        }

        // Rain / snow / star accents
        if (condition.defaultPrecipIntensity > 0.2f) {
            val snow = condition.isSnow
            val accent = if (snow) 0xCCF2F7FC.toInt() else 0x88CBE6FA.toInt()
            for (i in 0..16) {
                val x = (scatter(i * 12.9898f + seedPhase, 43758.547f) * width).toInt()
                val y = (scatter(i * 78.233f + seedPhase * 0.5f, 19283.123f) * height).toInt()
                for (dy in 0 until if (snow) 1 else 3) out.blend(width, x, y + dy, accent)
            }
        } else if (showMoon) {
            clearNightStars(out, width, height, SkyPoints(seenFrom, width, height, skyRows, CELLS_TO_A_STAR))
        } else if (!isDaylight) {
            // The few that are bright enough to be seen between clouds
            val stars = SkyPoints(seenFrom, width, height, skyRows, CELLS_TO_A_STAR)
            (0 until stars.size).filter { stars.cell(it) / width < height * 0.55f }.take(9).forEach { k ->
                out.blend(width, stars.cell(k) % width, stars.cell(k) / width, 0xCCD9ECFF.toInt())
            }
        }
        return out
    }

    /** The clear night of the main sky in small: many points of mixed brightness, and the brightest are crosses. */
    private fun clearNightStars(out: IntArray, width: Int, height: Int, stars: SkyPoints) {
        for (k in 0 until stars.size) {
            val x = stars.cell(k) % width
            val y = stars.cell(k) / width
            val r = stars.rank(k)
            val nearHorizon = (y / height.toFloat() - 0.45f).coerceAtLeast(0f)
            val level = (0.22f + 0.72f * r * r) * (1f - nearHorizon * 1.2f)
            val tint = if (stars.color(k) > WARM_FROM) 0xFFF5DB else 0xDBF0FF
            // The moon keeps its glow to itself
            if (hypot((x / width.toFloat() - 0.54f) * 2.8f, y / height.toFloat() - 0.28f) < 0.16f) continue
            fun light(dx: Int, dy: Int, share: Float) =
                out.blend(width, x + dx, y + dy, ((level * share * 255f).toInt() shl 24) or tint)
            light(0, 0, 1f)
            if (r > 1f - 1f / 9f) {
                light(-1, 0, 0.5f)
                light(1, 0, 0.5f)
                light(0, -1, 0.5f)
                light(0, 1, 0.5f)
            }
        }
    }

    /** City-list backdrop: the iPhone's dark grey with a very faint dithered glow falling from the top-right corner. */
    fun sheen(): IntArray {
        val out = IntArray(SHEEN_W * SHEEN_H)
        val ramp = listOf(Color(0xFF14151C), Color(0xFF16181F), Color(0xFF181B24), Color(0xFF1B1F29))
        for (y in 0 until SHEEN_H) {
            for (x in 0 until SHEEN_W) {
                val d = hypot((SHEEN_W - x) / SHEEN_W.toFloat(), y / SHEEN_W.toFloat())
                val glow = (1f - d / 1.25f).coerceIn(0f, 1f)
                out[y * SHEEN_W + x] = ramp.dither(glow * glow, x, y)
            }
        }
        return out
    }

    private fun List<Color>.dither(value: Float, x: Int, y: Int): Int {
        val band = floor(value.coerceIn(0f, 0.999f) * (size - 1) + bayer(x, y)).toInt()
        return this[band.coerceIn(0, lastIndex)].toArgb()
    }

    private fun scatter(phase: Float, amplitude: Float): Float = abs(sin(phase) * amplitude % 1f)

    private fun IntArray.blend(width: Int, x: Int, y: Int, argb: Int) {
        if (x !in 0 until width || y !in 0 until size / width) return
        val i = y * width + x
        val a = argb ushr 24
        val base = this[i]
        fun channel(shift: Int): Int =
            (((argb ushr shift) and 0xFF) * a + ((base ushr shift) and 0xFF) * (255 - a)) / 255
        this[i] = (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}

private fun miniSkyRamp(condition: WeatherCondition, isDaylight: Boolean): List<Color> = when {
    condition == WeatherCondition.CLEAR_DAY -> listOf(
        Color(0xFF144272), Color(0xFF1E5D9B), Color(0xFF2E7AC1), Color(0xFF5BA7DF), Color(0xFFA8D8F5)
    )
    condition == WeatherCondition.SUNSET -> listOf(
        Color(0xFF261421), Color(0xFF5E242E), Color(0xFF9E3C2F), Color(0xFFD66335), Color(0xFFF49D4C)
    )
    condition == WeatherCondition.SNOW -> if (isDaylight) listOf(
        Color(0xFF425466), Color(0xFF5B7085), Color(0xFF7A90A6), Color(0xFFA0B4C7), Color(0xFFD6E2EC)
    ) else listOf(
        Color(0xFF26323F), Color(0xFF3F4F5E), Color(0xFF5F7080), Color(0xFF899AA8), Color(0xFFBCC9D4)
    )
    condition == WeatherCondition.FOG -> listOf(
        Color(0xFF232B3A), Color(0xFF5A3E48), Color(0xFF945457), Color(0xFFC47566), Color(0xFFE4A88B)
    )
    isDaylight -> listOf(
        Color(0xFF2A4A6B), Color(0xFF406587), Color(0xFF5C82A3), Color(0xFF86A9C5), Color(0xFFBDD6EA)
    )
    condition == WeatherCondition.CLEAR_NIGHT -> listOf(
        Color(0xFF030510), Color(0xFF0D0F20), Color(0xFF1D253F), Color(0xFF354567), Color(0xFF7D95AB)
    )
    condition == WeatherCondition.PARTLY_CLOUDY_NIGHT -> listOf(
        Color(0xFF0B121D), Color(0xFF172435), Color(0xFF273A50), Color(0xFF435B73), Color(0xFF7D95AB)
    )
    else -> listOf(
        Color(0xFF101A24), Color(0xFF1D2C3A), Color(0xFF2E4152), Color(0xFF495F71), Color(0xFF7C92A4)
    )
}

private val AddBlue = Color(0x8C3F93CC)
private val CityCardShape = RoundedCornerShape(CityCardCorner)

/** Wall-clock minute, so the local times stay right now that the list is never unmounted. */
@Composable
internal fun rememberEpochMinute(): State<Long> = produceState(System.currentTimeMillis() / 60_000L) {
    while (true) {
        delay(60_000L - System.currentTimeMillis() % 60_000L + 20L)
        value = System.currentTimeMillis() / 60_000L
    }
}
