package com.sleetweather.app.widget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sleetweather.app.LocationControl
import com.sleetweather.app.R
import com.sleetweather.app.detail.DetailCard
import com.sleetweather.app.detail.Footnote
import com.sleetweather.app.detail.LabelledSlider
import com.sleetweather.app.detail.RowRule
import com.sleetweather.app.detail.SectionTitle
import com.sleetweather.app.detail.SegmentedToggle
import com.sleetweather.app.detail.SheetText
import com.sleetweather.app.detail.SwitchRow
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.PixelScale
import com.sleetweather.core.model.SavedLocation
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
    val mayMove = draft.kind.canMove && rememberMayMove(prefs)
    SetupScreen(
        title = stringResource(R.string.widget_setup_title),
        cityTitle = stringResource(R.string.widget_config_title),
        location = draft.location,
        isKept = draft.isKept,
        isProcessing = draft.isProcessing,
        isWallpaper = false,
        choices = choices,
        prefs = prefs,
        locationControl = locationControl,
        wasBackgroundPrompted = wasBackgroundPrompted,
        onMarkBackgroundPrompted = onMarkBackgroundPrompted,
        onChooseCity = { draft.location = it },
        onClose = onClose,
        onDone = onDone,
        preview = { WidgetPreviewBox(widgetId, draft, prefs, sizes, mayMove) }
    ) {
        LookOptions(draft, prefs, mayMove)
        ItemOptions(draft)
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

/** Darkens the widget and not the wallpaper around it. Clear glass becomes denser too, or words could not be read on it. */
private fun dimming(amount: Float): RenderEffect {
    val light = 1f - DIMMED * amount
    val body = 1f + DENSER * amount
    val matrix = floatArrayOf(light, 0f, 0f, 0f, 0f, 0f, light, 0f, 0f, 0f, 0f, 0f, light, 0f, 0f, 0f, 0f, 0f, body, 0f)
    return android.graphics.RenderEffect.createColorFilterEffect(android.graphics.ColorMatrixColorFilter(matrix)).asComposeRenderEffect()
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
