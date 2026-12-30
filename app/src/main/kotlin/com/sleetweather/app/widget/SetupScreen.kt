package com.sleetweather.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sleetweather.app.LocationControl
import com.sleetweather.app.R
import com.sleetweather.app.detail.BackgroundLocationDisclosureCard
import com.sleetweather.app.detail.BackgroundLocationSheet
import com.sleetweather.app.detail.DetailCard
import com.sleetweather.app.detail.DetailColors
import com.sleetweather.app.detail.DetailHeaderHeight
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.detail.RowRule
import com.sleetweather.app.detail.SectionTitle
import com.sleetweather.app.detail.SheetText
import com.sleetweather.app.detail.cornerInsets
import com.sleetweather.app.displayLocationName
import com.sleetweather.app.rememberAnimatorDurationScale
import com.sleetweather.app.rememberAppStrings
import com.sleetweather.core.designsystem.PixelSpinner
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.shouldAskBackgroundInWidgetSetup
import com.sleetweather.core.shaders.PixelLiquidGlassCircleButton

/**
 * The frame of every setup: what is set up as it will be, and below it a panel with everything there is to choose, the
 * city last. All that has to be asked about the location is asked here.
 *
 * @param isKept the check mark was tapped, and it is too late for another choice.
 * @param isWallpaper it is set up for the wallpaper and not for a widget, which only the words about the location tell apart.
 */
@Composable
internal fun SetupScreen(
    title: String,
    cityTitle: String,
    location: SavedLocation,
    isKept: Boolean,
    isProcessing: Boolean,
    isWallpaper: Boolean,
    choices: List<WidgetCityChoice>,
    prefs: AppPreferences,
    locationControl: LocationControl,
    wasBackgroundPrompted: Boolean,
    onMarkBackgroundPrompted: () -> Unit,
    onChooseCity: (SavedLocation) -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit,
    preview: @Composable () -> Unit,
    options: @Composable () -> Unit
) {
    var prompted by remember { mutableStateOf(wasBackgroundPrompted) }
    var interactedWithInline by remember { mutableStateOf(false) }
    var showInlineDisclosure by remember {
        mutableStateOf(
            shouldAskBackgroundInWidgetSetup(
                isDeclaredInBuild = locationControl.isBackgroundDeclared,
                isMyLocationSelected = location.isCurrentLocation,
                hasBackgroundPermission = locationControl.hasBackgroundPermission
            ) && !wasBackgroundPrompted
        )
    }
    var showDisclosureSheet by remember { mutableStateOf(false) }

    val needsBackground = shouldAskBackgroundInWidgetSetup(
        isDeclaredInBuild = locationControl.isBackgroundDeclared,
        isMyLocationSelected = location.isCurrentLocation,
        hasBackgroundPermission = locationControl.hasBackgroundPermission
    )
    val inlineDisclosureVisible = showInlineDisclosure && needsBackground && !isKept
    val showTopStatus = interactedWithInline && location.isCurrentLocation &&
        locationControl.isBackgroundDeclared && !inlineDisclosureVisible && !isKept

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
            preview()
            SetupPanel(
                title = title,
                cityTitle = cityTitle,
                chosen = location,
                isKept = isKept,
                isProcessing = isProcessing,
                isWallpaper = isWallpaper,
                choices = choices,
                prefs = prefs,
                locationControl = locationControl,
                showInlineDisclosure = inlineDisclosureVisible,
                showTopStatus = showTopStatus,
                showBackgroundAllowAction = needsBackground && !inlineDisclosureVisible,
                onChooseCity = { choice ->
                    val wasMyLocation = location.isCurrentLocation
                    onChooseCity(choice.location)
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
                options = options,
                modifier = Modifier.weight(1f)
            )
        }
        BackgroundLocationSheet(
            visible = showDisclosureSheet && needsBackground,
            optionLabel = locationControl.backgroundPermissionOptionLabel,
            pixelSizePx = prefs.pixelSizePx,
            tintAmount = prefs.tintAmount,
            isForWallpaper = isWallpaper,
            onContinue = ::onContinueBackground,
            onDecline = ::onDeclineBackground
        )
    }
}

@Composable
private fun SetupPanel(
    title: String,
    cityTitle: String,
    chosen: SavedLocation,
    isKept: Boolean,
    isProcessing: Boolean,
    isWallpaper: Boolean,
    choices: List<WidgetCityChoice>,
    prefs: AppPreferences,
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
    options: @Composable () -> Unit,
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
                .then(if (isKept) Modifier.pointerInput(Unit) { swallowTouches() }.clearAndSetSemantics { } else Modifier)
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
                    Text(text = title, style = SheetText.heading)
                }
                if (showInlineDisclosure) {
                    BackgroundLocationDisclosureCard(
                        optionLabel = locationControl.backgroundPermissionOptionLabel,
                        onContinue = onContinueBackground,
                        onDecline = onDeclineBackground,
                        isForWallpaper = isWallpaper,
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
                options()
                CityOptions(
                    title = cityTitle,
                    chosen = chosen,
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
            PanelButton(stringResource(R.string.action_done), onDone, prefs, layer, origin, Modifier.align(Alignment.TopEnd), isEnabled = !isKept) {
                if (isProcessing) PixelSpinner(it) else PixelTinyIcon("check", modifier = it)
            }
        }
    }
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
internal fun rememberMayMove(prefs: AppPreferences): Boolean {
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

@Composable
private fun CityOptions(
    title: String,
    chosen: SavedLocation,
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
    SectionTitle(title)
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
                isChosen = location.id == chosen.id,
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
internal fun ChoiceRow(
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

private val PANEL_CORNER = 28.dp
private val MOST_WIDTH = 560.dp
