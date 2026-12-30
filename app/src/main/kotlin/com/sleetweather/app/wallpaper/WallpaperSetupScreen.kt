package com.sleetweather.app.wallpaper

import android.annotation.SuppressLint
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sleetweather.app.LocationControl
import com.sleetweather.app.R
import com.sleetweather.app.detail.DetailCard
import com.sleetweather.app.detail.Footnote
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.detail.SegmentedToggle
import com.sleetweather.app.detail.SwitchRow
import com.sleetweather.app.detail.cornerInsets
import com.sleetweather.app.detail.pixelFrame
import com.sleetweather.app.displayLocationName
import com.sleetweather.app.rememberAppStrings
import com.sleetweather.app.widget.SetupScreen
import com.sleetweather.app.widget.WidgetCityChoice
import com.sleetweather.app.widget.rememberMayMove
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.shaders.StarCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/** What is chosen on the setup screen, until it is stored all at once. */
@Stable
internal class WallpaperDraft(city: SavedLocation, scenery: WallpaperScenery, hasSkyline: Boolean) {
    var city by mutableStateOf(city)
    var scenery by mutableStateOf(scenery)
    var hasSkyline by mutableStateOf(hasSkyline)

    /** The check mark was tapped. */
    var isKept by mutableStateOf(false)

    /** What the preview shows of it. */
    var shown by mutableStateOf<WallpaperContent?>(null)

    val choice: WallpaperChoice get() = WallpaperChoice(city, scenery, hasSkyline)
}

/** The wallpaper as it will be, alive and on the whole of a small screen, and below it the little there is to choose. */
@Composable
internal fun WallpaperSetupScreen(
    draft: WallpaperDraft,
    choices: List<WidgetCityChoice>,
    prefs: AppPreferences,
    locationControl: LocationControl,
    wasBackgroundPrompted: Boolean,
    onMarkBackgroundPrompted: () -> Unit,
    onClose: () -> Unit,
    onDone: () -> Unit
) {
    val mayMove = rememberMayMove(prefs)
    SetupScreen(
        title = stringResource(R.string.wallpaper_setup_title),
        cityTitle = stringResource(R.string.wallpaper_setup_city),
        location = draft.city,
        isKept = draft.isKept,
        isProcessing = false,
        isWallpaper = true,
        choices = choices,
        prefs = prefs,
        locationControl = locationControl,
        wasBackgroundPrompted = wasBackgroundPrompted,
        onMarkBackgroundPrompted = onMarkBackgroundPrompted,
        onChooseCity = { draft.city = it },
        onClose = onClose,
        onDone = onDone,
        preview = { WallpaperPreview(draft, prefs, mayMove) }
    ) {
        SceneOptions(draft, prefs, mayMove)
    }
}

@Composable
private fun SceneOptions(draft: WallpaperDraft, prefs: AppPreferences, mayMove: Boolean) {
    val strings = rememberAppStrings()
    val sceneries = WallpaperScenery.entries
    Spacer(Modifier.height(6.dp))
    SegmentedToggle(
        options = listOf(stringResource(R.string.widget_look_sky), stringResource(R.string.wallpaper_scene_sea)),
        selected = sceneries.indexOf(draft.scenery),
        onSelect = { draft.scenery = sceneries[it] }
    )
    // Of the city that is chosen now, and not of the one before it
    val problem = draft.shown?.takeIf { it.place.id == draft.city.id }?.seaProblem
    val city = strings.displayLocationName(draft.city)
    Footnote(
        when {
            draft.scenery == WallpaperScenery.SKY -> stringResource(R.string.wallpaper_scene_sky_note)
            problem == SeaProblem.INLAND -> stringResource(R.string.wallpaper_scene_no_sea, city)
            problem == SeaProblem.UNKNOWN -> stringResource(R.string.wallpaper_scene_sea_unknown, city)
            else -> stringResource(R.string.wallpaper_scene_sea_note)
        }
    )
    if (draft.scenery == WallpaperScenery.SKY) {
        Spacer(Modifier.height(16.dp))
        DetailCard(padding = 0.dp, margin = 12.dp) {
            SwitchRow(
                title = stringResource(R.string.wallpaper_skyline_title),
                caption = stringResource(R.string.wallpaper_skyline_note),
                checked = draft.hasSkyline,
                onCheckedChange = { draft.hasSkyline = it },
                pixelSizePx = prefs.pixelSizePx,
                tint = prefs.tintAmount
            )
        }
    }
    Footnote(stringResource(if (mayMove) R.string.wallpaper_battery_note else R.string.widget_setup_animated_paused))
}

/**
 * The real wallpaper with the cells of the whole screen, each a few pixels smaller. So the film of its sea is the very
 * one that the home screen will show, and is ready by then.
 */
@Composable
private fun WallpaperPreview(draft: WallpaperDraft, prefs: AppPreferences, mayMove: Boolean) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val screen = remember(configuration) { context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds }
    val layout = remember(screen, prefs, density.density) { WallpaperPlayer.layoutOf(screen.width(), screen.height(), density.density, prefs, SHARE_OF_SCREEN) }
    val player = remember { WallpaperPlayer(context.applicationContext, SHARE_OF_SCREEN) }
    val weather = remember { WallpaperWeather(context.applicationContext) }

    LaunchedEffect(player) {
        withContext(Dispatchers.Default) { StarCatalog.load() }
        snapshotFlow { draft.choice }.collectLatest { choice ->
            draft.shown = withContext(Dispatchers.Default) { weather.read(choice) }
        }
    }
    val shown = draft.shown
    LaunchedEffect(player, shown, mayMove) { shown?.let { player.show(it, mayMove) } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            player.setVisible(true)
            try {
                awaitCancellation()
            } finally {
                player.setVisible(false)
            }
        }
    }

    val spoken = stringResource(R.string.wallpaper_setup_preview)
    val cell = LocalPixelCell.current
    val size = with(density) { Modifier.size(layout.width.toDp(), layout.height.toDp()) }
    Box(
        Modifier
            .padding(vertical = 14.dp)
            .then(size)
            .clearAndSetSemantics { contentDescription = spoken }
            .pixelFrame(CORNER)
            // Its own surface, so that the corners can be erased from it
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val insets = cornerInsets(CORNER.toPx(), cell)
                onDrawWithContent {
                    drawContent()
                    insets.forEachIndexed { row, inset ->
                        val corner = Size(inset, cell)
                        for (y in floatArrayOf(row * cell, this.size.height - (row + 1) * cell)) for (x in floatArrayOf(0f, this.size.width - inset)) {
                            drawRect(Color.Black, Offset(x, y), corner, blendMode = BlendMode.Clear)
                        }
                    }
                }
            }
    ) {
        // Another view for another size: a texture never has two surfaces
        key(layout) {
            AndroidView(
                factory = { TextureView(it).apply { isOpaque = false; surfaceTextureListener = SurfaceOf(player, layout, screen.width(), screen.height()) } },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Lends the player the surface of a view for as long as there is one. */
@SuppressLint("Recycle") // The surface is given back in onSurfaceTextureDestroyed
private class SurfaceOf(
    private val player: WallpaperPlayer,
    private val layout: WallpaperLayout,
    private val screenWidth: Int,
    private val screenHeight: Int
) : TextureView.SurfaceTextureListener {
    private var surface: Surface? = null

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) = begin(texture)

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = begin(texture)

    private fun begin(texture: SurfaceTexture) {
        texture.setDefaultBufferSize(layout.width, layout.height)
        player.attach(surface ?: Surface(texture).also { surface = it }, screenWidth, screenHeight)
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        player.detach()
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

/** So much of the screen's width and height at most, or there is no room for what can be chosen. */
private const val SHARE_OF_SCREEN = 0.42f
private val CORNER = 22.dp
