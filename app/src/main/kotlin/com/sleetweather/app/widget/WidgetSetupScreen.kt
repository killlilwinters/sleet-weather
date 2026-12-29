package com.sleetweather.app.widget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sleetweather.app.LocationControl
import com.sleetweather.app.R
import com.sleetweather.app.detail.BackgroundLocationDisclosureCard
import com.sleetweather.app.detail.BackgroundLocationSheet
import com.sleetweather.app.detail.DetailCard
import com.sleetweather.app.detail.DetailColors
import com.sleetweather.app.detail.DetailHeaderHeight
import com.sleetweather.app.detail.Footnote
import com.sleetweather.app.detail.LabelledSlider
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.detail.RowRule
import com.sleetweather.app.detail.SectionTitle
import com.sleetweather.app.detail.SegmentedToggle
import com.sleetweather.app.detail.SheetText
import com.sleetweather.app.detail.SwitchRow
import com.sleetweather.app.detail.cornerInsets
import com.sleetweather.app.displayLocationName
import com.sleetweather.app.rememberAnimatorDurationScale
import com.sleetweather.app.rememberAppStrings
import com.sleetweather.core.designsystem.PixelSpinner
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.PixelScale
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.shouldAskBackgroundInWidgetSetup
import com.sleetweather.core.shaders.PixelLiquidGlassCircleButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** What is chosen on the setup screen, until it is stored all at once. */
@Stable
internal class WidgetDraft(val kind: WidgetKind, location: SavedLocation, settings: WidgetSettings) {
    var location by mutableStateOf(location)
    var settings by mutableStateOf(settings)

    /** The check mark was tapped: from now on nothing is chosen any more. */
    var isKept by mutableStateOf(false)

    /** Whether the widget moves with what was chosen when the preview was last drawn. */
    private var moves by mutableStateOf<Pair<Any, Boolean>?>(null)

    fun tellMoves(location: SavedLocation, settings: WidgetSettings, isMoving: Boolean) {
        moves = (location to settings) to isMoving
    }

    /** The widget is being made ready, which takes a while, since it moves. */
    val isProcessing: Boolean get() = isKept && moves == (location to settings) to true

    /** Picks a card of a tile, or adds a line to the details and takes it away again. */
    fun pick(metric: TileMetric) {
        val items = settings.items(kind)
        settings = settings.copy(
            items = if (kind == WidgetKind.TILE) listOf(metric) else if (metric in items) items - metric else items + metric
        )
    }

    companion object {
        /** Null is the drawing of version 1.2, which only the forecast widgets have. */
        fun looks(kind: WidgetKind): List<WidgetMaterial?> =
            if (kind == WidgetKind.FORECAST) listOf(null) + WidgetMaterial.entries else WidgetMaterial.entries
    }
}

/** The widget as it will be, over the wallpaper it will lie on, and below it everything there is to choose. */
@Composable
internal fun WidgetSetupScreen(
    widgetId: Int,
    draft: WidgetDraft,
    choices: List<WidgetCityChoice>,
    prefs: AppPreferences,
    sizes: List<SizeF>,
    locationControl: LocationControl,
    wasBackgroundPrompted: Boolean,
    onMarkBackgroundPrompted: () -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit
) {
    var prompted by remember { mutableStateOf(wasBackgroundPrompted) }
    var interactedWithInline by remember { mutableStateOf(false) }
    var showInlineDisclosure by remember {
        mutableStateOf(
            shouldAskBackgroundInWidgetSetup(
                isDeclaredInBuild = locationControl.isBackgroundDeclared,
                isMyLocationSelected = draft.location.isCurrentLocation,
                hasBackgroundPermission = locationControl.hasBackgroundPermission
            ) && !wasBackgroundPrompted
        )
    }
    var showDisclosureSheet by remember { mutableStateOf(false) }

    val needsBackground = shouldAskBackgroundInWidgetSetup(
        isDeclaredInBuild = locationControl.isBackgroundDeclared,
        isMyLocationSelected = draft.location.isCurrentLocation,
        hasBackgroundPermission = locationControl.hasBackgroundPermission
    )
    val mayMove = draft.kind.canMove && rememberMayMove(prefs)
    val inlineDisclosureVisible = showInlineDisclosure && needsBackground && !draft.isKept
    val showTopStatus = interactedWithInline && draft.location.isCurrentLocation &&
        locationControl.isBackgroundDeclared && !inlineDisclosureVisible && !draft.isKept

    fun onContinueBackground() {
        if (showInlineDisclosure) interactedWithInline = true
        showInlineDisclosure = false
        showDisclosureSheet = false
        prompted = true
        onMarkBackgroundPrompted()
        locationControl.askBackground()
    }

    fun onDeclineBackground() {
        if (showInlineDisclosure) interactedWithInline = true
        showInlineDisclosure = false
        showDisclosureSheet = false
        prompted = true
        onMarkBackgroundPrompted()
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            WidgetPreviewBox(widgetId, draft, prefs, sizes, mayMove)
            SetupPanel(
                draft = draft,
                choices = choices,
                prefs = prefs,
                mayMove = mayMove,
                locationControl = locationControl,
                showInlineDisclosure = inlineDisclosureVisible,
                showTopStatus = showTopStatus,
                showBackgroundAllowAction = needsBackground && !inlineDisclosureVisible,
                onChooseCity = { choice ->
                    val wasMyLocation = draft.location.isCurrentLocation
                    draft.location = choice.location
                    if (!choice.location.isCurrentLocation) {
                        showInlineDisclosure = false
                        showDisclosureSheet = false
                    } else if (!wasMyLocation && !prompted &&
                        shouldAskBackgroundInWidgetSetup(
                            isDeclaredInBuild = locationControl.isBackgroundDeclared,
                            isMyLocationSelected = true,
                            hasBackgroundPermission = locationControl.hasBackgroundPermission
                        )
                    ) {
                        showInlineDisclosure = false
                        showDisclosureSheet = true
                    }
                },
                onContinueBackground = ::onContinueBackground,
                onDeclineBackground = ::onDeclineBackground,
                onOpenBackgroundDisclosure = { showDisclosureSheet = true },
                onClose = onClose,
                onDone = {
                    // Whoever keeps the widget with the explanation before them has seen it: not again by itself
                    if (inlineDisclosureVisible) onMarkBackgroundPrompted()
                    onDone()
                },
                modifier = Modifier.weight(1f)
            )
        }
        BackgroundLocationSheet(
            visible = showDisclosureSheet && needsBackground,
            optionLabel = locationControl.backgroundPermissionOptionLabel,
            pixelSizePx = prefs.pixelSizePx,
            tintAmount = prefs.tintAmount,
            onContinue = ::onContinueBackground,
            onDecline = ::onDeclineBackground
        )
    }
}

@Composable
private fun WidgetPreviewBox(widgetId: Int, draft: WidgetDraft, prefs: AppPreferences, sizes: List<SizeF>, mayMove: Boolean) {
    val size = sizes.first()
    val context = LocalContext.current
    val screen = LocalConfiguration.current
    val scale = minOf(1f, (screen.screenWidthDp - 32f) / size.width, screen.screenHeightDp * MOST_OF_SCREEN / size.height)
    // Not the app's context, which is a moment late when its language was just changed
    val previewer = remember(prefs, sizes, mayMove) { WidgetPreviewer(widgetId, context, prefs, draft.kind, sizes) }
    var views by remember { mutableStateOf<RemoteViews?>(null) }
    LaunchedEffect(previewer) {
        var film: Job? = null
        // The widget itself goes on with the film as far as it has come
        launch { snapshotFlow { draft.isKept }.first { it }.also { film?.cancel() } }
        snapshotFlow { draft.location to draft.settings }.conflate().collect { (location, settings) ->
            film?.cancel()
            val (still, isMoving) = withContext(Dispatchers.Default) { previewer.still(location, settings) }
            views = still
            draft.tellMoves(location, settings, isMoving)
            if (draft.isKept) return@collect
            film = launch(Dispatchers.Default) {
                // Not while something is still being changed: a film takes seconds
                delay(FILM_AFTER_MS)
                previewer.moving(location, settings) { isActive }?.let { withContext(Dispatchers.Main) { views = it } }
            }
        }
    }
    val isProcessing = draft.isProcessing
    val dim by animateFloatAsState(if (isProcessing) 1f else 0f, tween(DIM_MS), label = "widgetDim")
    val spoken = stringResource(if (isProcessing) R.string.widget_processing else R.string.widget_setup_preview)
    Box(
        Modifier
            .padding(vertical = 18.dp)
            .size((size.width * scale).dp, (size.height * scale).dp)
            .clearAndSetSemantics {
                contentDescription = spoken
                if (isProcessing) liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { host ->
                AppWidgetHostView(host).apply {
                    setAppWidget(widgetId, AppWidgetManager.getInstance(host).getAppWidgetInfo(widgetId))
                    setPadding(0, 0, 0, 0)
                }
            },
            update = { host -> views?.let(host::updateAppWidget) },
            modifier = Modifier
                .requiredSize(size.width.dp, size.height.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    renderEffect = if (dim > 0f) dimming(dim) else null
                }
        )
        if (isProcessing) {
            Text(
                text = stringResource(R.string.widget_processing),
                style = SheetText.heading,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun SetupPanel(
    draft: WidgetDraft,
    choices: List<WidgetCityChoice>,
    prefs: AppPreferences,
    mayMove: Boolean,
    locationControl: LocationControl,
    showInlineDisclosure: Boolean,
    showTopStatus: Boolean,
    showBackgroundAllowAction: Boolean,
    onChooseCity: (WidgetCityChoice) -> Unit,
    onContinueBackground: () -> Unit,
    onDeclineBackground: () -> Unit,
    onOpenBackgroundDisclosure: () -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier
) {
    val layer = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val cell = LocalPixelCell.current
    Box(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { origin = it.positionInRoot() }
            // Its own surface, so that the corners can be erased from it
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val insets = cornerInsets(PANEL_CORNER.toPx(), cell)
                onDrawWithContent {
                    drawRect(DetailColors.Sheet)
                    drawContent()
                    insets.forEachIndexed { row, inset ->
                        val corner = Size(inset, cell)
                        drawRect(Color.Black, Offset(0f, row * cell), corner, blendMode = BlendMode.Clear)
                        drawRect(Color.Black, Offset(this.size.width - inset, row * cell), corner, blendMode = BlendMode.Clear)
                    }
                }
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // Too late for another choice
                .then(if (draft.isKept) Modifier.pointerInput(Unit) { swallowTouches() }.clearAndSetSemantics { } else Modifier)
                // Kept as a layer for the buttons to refract
                .drawWithContent {
                    layer.record {
                        drawRect(DetailColors.Sheet)
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(layer)
                }
                .verticalScroll(rememberScrollState())
                .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.widthIn(max = MOST_WIDTH)) {
                Box(Modifier.fillMaxWidth().height(DetailHeaderHeight), contentAlignment = Alignment.Center) {
                    Text(text = stringResource(R.string.widget_setup_title), style = SheetText.heading)
                }
                if (showInlineDisclosure) {
                    BackgroundLocationDisclosureCard(
                        optionLabel = locationControl.backgroundPermissionOptionLabel,
                        onContinue = onContinueBackground,
                        onDecline = onDeclineBackground,
                        modifier = Modifier.padding(bottom = 14.dp)
                    )
                } else if (showTopStatus) {
                    val status = widgetMyLocationStatus(
                        isBackgroundDeclared = locationControl.isBackgroundDeclared,
                        locationAccess = locationControl.access,
                        hasBackgroundPermission = locationControl.hasBackgroundPermission,
                        isPhoneOff = locationControl.isPhoneOff
                    )
                    DetailCard(padding = 14.dp, margin = 12.dp, modifier = Modifier.padding(bottom = 14.dp)) {
                        Text(
                            text = stringResource(status.noteRes),
                            style = SheetText.note
                        )
                    }
                }
                LookOptions(draft, prefs, mayMove)
                ItemOptions(draft)
                CityOptions(
                    draft = draft,
                    choices = choices,
                    locationControl = locationControl,
                    showBackgroundAllowAction = showBackgroundAllowAction,
                    onChooseCity = onChooseCity,
                    onOpenBackgroundDisclosure = onOpenBackgroundDisclosure
                )
            }
        }
        Box(Modifier.widthIn(max = MOST_WIDTH).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            PanelButton(stringResource(R.string.action_close), onClose, prefs, layer, origin, Modifier.align(Alignment.TopStart)) { PixelTinyIcon("close", modifier = it) }
            PanelButton(stringResource(R.string.action_done), onDone, prefs, layer, origin, Modifier.align(Alignment.TopEnd), isEnabled = !draft.isKept) {
                if (draft.isProcessing) PixelSpinner(it) else PixelTinyIcon("check", modifier = it)
            }
        }
    }
}

/** Darkens the widget and not the wallpaper around it. Clear glass becomes denser too, or words could not be read on it. */
private fun dimming(amount: Float): RenderEffect {
    val light = 1f - DIMMED * amount
    val body = 1f + DENSER * amount
    val matrix = floatArrayOf(light, 0f, 0f, 0f, 0f, 0f, light, 0f, 0f, 0f, 0f, 0f, light, 0f, 0f, 0f, 0f, 0f, body, 0f)
    return android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(matrix)).asComposeRenderEffect()
}

private suspend fun PointerInputScope.swallowTouches() = awaitPointerEventScope {
    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
}

@Composable
private fun PanelButton(
    spoken: String,
    onClick: () -> Unit,
    prefs: AppPreferences,
    layer: GraphicsLayer,
    origin: Offset,
    modifier: Modifier,
    isEnabled: Boolean = true,
    icon: @Composable (Modifier) -> Unit
) = PixelLiquidGlassCircleButton(
    onClick = onClick,
    size = 48.dp,
    customBackdropLayer = layer,
    customBackdropRootOrigin = origin,
    pixelSizePxOverride = prefs.pixelSizePx,
    tintAmountOverride = prefs.tintAmount,
    isEnabled = isEnabled,
    modifier = modifier.semantics { contentDescription = spoken }
) {
    icon(Modifier.align(Alignment.Center).size(20.dp))
}

/** [WidgetStudio.mayMove], followed while the screen is up: Battery Saver is only a swipe away. */
@Composable
private fun rememberMayMove(prefs: AppPreferences): Boolean {
    val context = LocalContext.current
    val animatorScale = rememberAnimatorDurationScale()
    var saverChanges by remember { mutableIntStateOf(0) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saverChanges++
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), Context.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    return remember(prefs, animatorScale, saverChanges) { WidgetStudio.mayMove(context, prefs) }
}

/** @param mayMove whether anything on the home screen can move right now, whatever is chosen here. */
@Composable
private fun LookOptions(draft: WidgetDraft, prefs: AppPreferences, mayMove: Boolean) {
    val settings = draft.settings
    val looks = remember(draft.kind) { WidgetDraft.looks(draft.kind) }
    // What a widget without a choice looks like depends on its kind
    val shown = settings.look(draft.kind)?.material
    Spacer(Modifier.height(6.dp))
    SegmentedToggle(
        options = looks.map { stringResource(it.nameRes) },
        selected = looks.indexOf(shown),
        onSelect = { draft.settings = draft.settings.copy(material = looks[it]) }
    )
    Footnote(stringResource(shown.noteRes))
    if (shown == null) return

    Spacer(Modifier.height(16.dp))
    DetailCard(padding = 0.dp, margin = 12.dp) {
        if (shown != WidgetMaterial.SKY) {
            val percent = (settings.opacity * 100).roundToInt()
            Column(Modifier.padding(horizontal = 16.dp)) {
                LabelledSlider(
                    title = stringResource(R.string.settings_glass_opacity),
                    value = settings.opacity,
                    shown = stringResource(R.string.percent, percent),
                    spoken = stringResource(R.string.settings_percent_spoken, percent),
                    ends = stringResource(R.string.settings_opacity_clear) to stringResource(R.string.settings_opacity_frosted),
                    pixelSizePx = prefs.pixelSizePx,
                    // In steps as stored, or every hair's breadth would draw the preview anew
                    onChange = { draft.settings = draft.settings.copy(opacity = (it * 100).roundToInt() / 100f) },
                    onCommit = {}
                )
                if (prefs.reduceTransparency) Text(stringResource(R.string.settings_reduce_transparency_note), style = SheetText.note)
            }
        }
        if (draft.kind.canMove) {
            // The switch keeps what the user wants. Why nothing moves all the same, its note says
            val isPaused = !settings.isStill && !mayMove
            SwitchRow(
                title = stringResource(R.string.widget_setup_animated),
                caption = stringResource(if (isPaused) R.string.widget_setup_animated_paused else R.string.widget_setup_animated_note),
                checked = !settings.isStill,
                onCheckedChange = { draft.settings = draft.settings.copy(isStill = !it) },
                pixelSizePx = prefs.pixelSizePx,
                tint = prefs.tintAmount
            )
        }
        SwitchRow(
            title = stringResource(R.string.widget_setup_app_pixels),
            caption = stringResource(R.string.widget_setup_app_pixels_note),
            checked = settings.pixelSizePx == null,
            onCheckedChange = { draft.settings = draft.settings.copy(pixelSizePx = if (it) null else PixelScale.clean(prefs.pixelSizePx)) },
            pixelSizePx = prefs.pixelSizePx,
            tint = prefs.tintAmount
        )
        settings.pixelSizePx?.let { own ->
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                LabelledSlider(
                    title = stringResource(R.string.settings_pixel_size),
                    value = PixelScale.position(own),
                    shown = PixelScale.label(own),
                    spoken = stringResource(R.string.settings_pixel_scale_spoken, PixelScale.label(own).removeSuffix("x")),
                    ends = stringResource(R.string.settings_pixel_fine) to stringResource(R.string.settings_pixel_bold),
                    pixelSizePx = prefs.pixelSizePx,
                    onChange = { draft.settings = draft.settings.copy(pixelSizePx = PixelScale.atPosition(it)) },
                    onCommit = {}
                )
            }
        }
    }
}

@Composable
private fun ItemOptions(draft: WidgetDraft) {
    val isSingle = draft.kind == WidgetKind.TILE
    if (!isSingle && draft.kind != WidgetKind.DETAILS) return
    val picked = draft.settings.items(draft.kind)
    SectionTitle(stringResource(if (isSingle) R.string.widget_setup_card else R.string.widget_setup_details))
    DetailCard(padding = 0.dp, margin = 12.dp, modifier = if (isSingle) Modifier.selectableGroup() else Modifier) {
        (if (isSingle) TileMetric.OfTiles else TileMetric.entries).forEachIndexed { i, metric ->
            if (i > 0) RowRule()
            val place = picked.indexOf(metric)
            ChoiceRow(
                isChosen = place >= 0,
                isSingle = isSingle,
                icon = metric.icon,
                name = stringResource(metric.nameRes),
                order = if (!isSingle && place >= 0) place + 1 else null
            ) { draft.pick(metric) }
        }
    }
    if (!isSingle) Footnote(stringResource(R.string.widget_setup_details_note))
}

@Composable
private fun CityOptions(
    draft: WidgetDraft,
    choices: List<WidgetCityChoice>,
    locationControl: LocationControl,
    showBackgroundAllowAction: Boolean,
    onChooseCity: (WidgetCityChoice) -> Unit,
    onOpenBackgroundDisclosure: () -> Unit
) {
    val strings = rememberAppStrings()
    val myLocationStatus = widgetMyLocationStatus(
        isBackgroundDeclared = locationControl.isBackgroundDeclared,
        locationAccess = locationControl.access,
        hasBackgroundPermission = locationControl.hasBackgroundPermission,
        isPhoneOff = locationControl.isPhoneOff
    )
    SectionTitle(stringResource(R.string.widget_config_title))
    val hasIcons = choices.any { it.kind == WidgetCityChoiceKind.MY_LOCATION }
    DetailCard(padding = 0.dp, margin = 12.dp, modifier = Modifier.selectableGroup()) {
        choices.forEachIndexed { i, choice ->
            if (i > 0) RowRule()
            val location = choice.location
            val isMyLocation = choice.kind == WidgetCityChoiceKind.MY_LOCATION
            val name = when {
                isMyLocation && locationControl.isBackgroundDeclared ->
                    stringResource(R.string.widget_city_my_location_follows)
                isMyLocation ->
                    stringResource(R.string.my_location)
                else -> strings.displayLocationName(location)
            }
            val note = when (choice.kind) {
                WidgetCityChoiceKind.MY_LOCATION -> stringResource(myLocationStatus.noteRes)
                WidgetCityChoiceKind.CURRENT_FIXED -> stringResource(R.string.widget_city_fixed_note)
                WidgetCityChoiceKind.SAVED -> null
            }
            ChoiceRow(
                isChosen = location.id == draft.location.id,
                isSingle = true,
                icon = if (isMyLocation) "nav" else null,
                hasIconColumn = hasIcons,
                name = name,
                note = note
            ) { onChooseCity(choice) }
            if (isMyLocation && showBackgroundAllowAction) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Button,
                            onClick = onOpenBackgroundDisclosure
                        )
                        .heightIn(min = 48.dp)
                        .padding(start = if (hasIcons) 48.dp else 16.dp, end = 16.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = stringResource(R.string.settings_location_widget_background_action),
                        style = SheetText.row.copy(color = DetailColors.Accent)
                    )
                }
            }
        }
    }
}

/** One of a list of choices: a check mark on the one that is chosen, or its place where several are. */
@Composable
private fun ChoiceRow(
    isChosen: Boolean,
    isSingle: Boolean,
    icon: String?,
    name: String,
    note: String? = null,
    order: Int? = null,
    hasIconColumn: Boolean = true,
    onChoose: () -> Unit
) {
    val choice = if (isSingle) {
        Modifier.selectable(isChosen, interactionSource = null, indication = null, role = Role.RadioButton, onClick = onChoose)
    } else {
        Modifier.toggleable(isChosen, interactionSource = null, indication = null, role = Role.Checkbox) { onChoose() }
    }
    Row(
        modifier = Modifier.fillMaxWidth().then(choice).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (icon != null) PixelTinyIcon(type = icon, modifier = Modifier.size(20.dp)) else if (hasIconColumn) Spacer(Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text(text = name, style = SheetText.row)
            if (note != null) Text(text = note, style = SheetText.note)
        }
        if (order != null) Text(text = "$order", style = SheetText.row.copy(color = DetailColors.Accent))
        if (isChosen) PixelTinyIcon(type = "check", tint = DetailColors.Accent, modifier = Modifier.size(20.dp)) else Spacer(Modifier.width(20.dp))
    }
}

private val WidgetMyLocationStatus.noteRes: Int
    get() = when (this) {
        WidgetMyLocationStatus.NO_BACKGROUND_IN_BUILD -> R.string.widget_location_on_open_note
        WidgetMyLocationStatus.LOCATION_OFF -> R.string.widget_location_off_detail
        WidgetMyLocationStatus.PHONE_LOCATION_OFF -> R.string.location_phone_off
        WidgetMyLocationStatus.FOLLOWS_IN_BACKGROUND -> R.string.widget_bg_location_active_note
        WidgetMyLocationStatus.FOLLOWS_ON_OPEN -> R.string.widget_location_on_open_note
    }

private val WidgetMaterial?.nameRes: Int
    get() = when (this) {
        null -> R.string.widget_look_classic
        WidgetMaterial.SKY -> R.string.widget_look_sky
        WidgetMaterial.GLASS -> R.string.widget_look_glass
        WidgetMaterial.TINTED -> R.string.widget_look_tinted
    }

private val WidgetMaterial?.noteRes: Int
    get() = when (this) {
        null -> R.string.widget_look_classic_note
        WidgetMaterial.SKY -> R.string.widget_look_sky_note
        WidgetMaterial.GLASS -> R.string.widget_look_glass_note
        WidgetMaterial.TINTED -> R.string.widget_look_tinted_note
    }

/** A large widget is shown smaller, so that there is room for what can be chosen. */
private const val MOST_OF_SCREEN = 0.36f
private const val FILM_AFTER_MS = 600L

/** White words have to be read on it, also over a bright sky. */
private const val DIMMED = 0.62f
private const val DENSER = 0.9f
private const val DIM_MS = 180
private val PANEL_CORNER = 28.dp
private val MOST_WIDTH = 560.dp
