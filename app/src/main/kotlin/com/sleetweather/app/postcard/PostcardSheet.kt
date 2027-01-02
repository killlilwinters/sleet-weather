package com.sleetweather.app.postcard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sleetweather.app.R
import com.sleetweather.app.detail.DetailCard
import com.sleetweather.app.detail.DetailColors
import com.sleetweather.app.detail.DetailHeaderHeight
import com.sleetweather.app.detail.DetailSheetShell
import com.sleetweather.app.detail.HeaderCentre
import com.sleetweather.app.detail.LocalGlassTint
import com.sleetweather.app.detail.LocalPixelCell
import com.sleetweather.app.detail.ReportCovering
import com.sleetweather.app.detail.RowRule
import com.sleetweather.app.detail.SegmentedToggle
import com.sleetweather.app.detail.SheetMargin
import com.sleetweather.app.detail.SheetText
import com.sleetweather.app.detail.SwitchRow
import com.sleetweather.app.detail.rememberDetailSheetState
import com.sleetweather.app.fittedTo
import com.sleetweather.app.rememberAppStrings
import com.sleetweather.app.rememberIs24Hour
import com.sleetweather.app.widget.AndroidWidgetOutlines
import com.sleetweather.core.designsystem.PixelSpinner
import com.sleetweather.core.designsystem.PixelTheme
import com.sleetweather.core.designsystem.PixelTinyIcon
import com.sleetweather.core.designsystem.PixelWeatherPalette
import com.sleetweather.core.model.AppPreferences
import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.WeatherSnapshot
import com.sleetweather.core.shaders.LocalAccessibilityStyle
import com.sleetweather.core.shaders.PixelLiquidGlassCircleButton
import com.sleetweather.core.shaders.glassButtonTint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

/**
 * A wish for a postcard of [snapshot], which stays what it was as long as the sheet is open. [note] says how
 * old it is, where the page says so.
 */
internal class PostcardRequest(val snapshot: WeatherSnapshot, val note: String?) {
    companion object {
        /** No postcard without a temperature: there would be nothing to tell. */
        fun mayBeSent(snapshot: WeatherSnapshot): Boolean =
            snapshot.isLive && snapshot.location.isLocated && snapshot.current.tempC != null
    }
}

/** Where a postcard is looked at, chosen and sent. */
@Composable
internal fun PostcardSheet(
    request: PostcardRequest?,
    prefs: AppPreferences,
    allLocations: List<SavedLocation>,
    onRemember: (PostcardStyle, PostcardShape) -> Unit,
    onDismiss: () -> Unit,
    onCoveringChange: (Boolean) -> Unit
) {
    val visible = request != null
    BackHandler(enabled = visible, onBack = onDismiss)
    val sheet = rememberDetailSheetState(onDismiss)
    ReportCovering(sheet, onCoveringChange)
    var shown by remember { mutableStateOf<PostcardRequest?>(null) }
    LaunchedEffect(request) {
        if (request != null) {
            shown = request
            withFrameNanos { }
            sheet.animateTo(0f)
        } else if (shown != null) {
            sheet.animateTo(1f) { shown = null }
        }
    }
    val card = shown ?: return
    DetailSheetShell(state = sheet, interactive = visible, pixelSizePx = prefs.pixelSizePx) {
        CompositionLocalProvider(LocalGlassTint provides prefs.tintAmount) {
            key(card) { PostcardPage(card, prefs, allLocations, onRemember, onDismiss) }
        }
    }
}

@Composable
private fun PostcardPage(
    request: PostcardRequest,
    prefs: AppPreferences,
    allLocations: List<SavedLocation>,
    onRemember: (PostcardStyle, PostcardShape) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val strings = rememberAppStrings()
    val is24Hour = rememberIs24Hour()
    val isStill = LocalAccessibilityStyle.current.reduceMotion
    val locations = remember(request) { allLocations }
    val studio = remember(strings, is24Hour, prefs.useFahrenheit) {
        PostcardStudio(
            scope = scope,
            contentOf = { PostcardContent(request.snapshot, locations, strings, is24Hour, prefs.useFahrenheit, isPlaceHidden = it) },
            makeType = { PostcardType(AndroidWidgetOutlines(context.applicationContext)) }
        )
    }
    val mail = remember(context) { PostcardMail(context.applicationContext) }

    val isHere = request.snapshot.location.isCurrentLocation
    // Never remembered: where somebody is right now is shown only because they said so, each time anew
    var showsCity by remember { mutableStateOf(!isHere) }
    var shape by remember { mutableStateOf(prefs.postcardShape) }
    val pager = rememberPagerState(initialPage = prefs.postcardStyle.ordinal) { PostcardStyle.entries.size }
    val kind = PostcardKind(PostcardStyle.entries[pager.currentPage], shape, isPlaceHidden = !showsCity)
    // The film is on top of the picture: a picture is quicker, and does everywhere
    var isAnimated by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }
    var hasFailed by remember { mutableStateOf(false) }

    LaunchedEffect(studio, kind) { PostcardStudio.orderFrom(kind).forEach { studio.make(it) } }
    LaunchedEffect(studio, kind, isAnimated) {
        if (!isAnimated) return@LaunchedEffect
        // Not for every card that is swiped past
        delay(FILM_AFTER_MS)
        studio.film(kind)
    }
    LaunchedEffect(kind.style, kind.shape) {
        // Not for every card that is swiped past
        delay(REMEMBER_AFTER_MS)
        onRemember(kind.style, kind.shape)
    }

    val title = stringResource(R.string.postcard_title)
    fun send() {
        if (isSending) return
        isSending = true
        hasFailed = false
        scope.launch {
            // The very picture of the preview, waited for if it is not there yet
            val isSent = runCatching {
                val uri = if (isAnimated) {
                    val movie = studio.film(kind)
                    withContext(Dispatchers.Default) { mail.write(movie, kind.shape.scale) }
                } else {
                    val picture = studio.make(kind)
                    withContext(Dispatchers.IO) { mail.write(picture, kind.shape.scale) }
                }
                PostcardMail.send(context, uri, if (isAnimated) PostcardMail.FILM else PostcardMail.IMAGE, title)
            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(false)
            hasFailed = !isSent
            isSending = false
        }
    }

    val layer = rememberGraphicsLayer()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val closeCd = stringResource(R.string.action_close)
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .semantics { paneTitle = title }
    ) {
        val density = LocalDensity.current
        val stage = with(density) {
            PostcardStage(maxWidth.toPx(), (maxHeight - ControlsHeight - navigationBar).toPx(), this.density)
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                // Kept as a layer for the buttons that float over it to refract
                .drawWithContent {
                    layer.record {
                        drawRect(DetailColors.Sheet)
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(layer)
                }
                .verticalScroll(rememberScrollState())
                .padding(bottom = navigationBar + SendRoom)
        ) {
            Box(Modifier.fillMaxWidth().height(DetailHeaderHeight), contentAlignment = Alignment.Center) {
                Text(
                    text = title,
                    style = PixelTheme.typography.heading,
                    modifier = Modifier.offset(y = HeaderCentre - DetailHeaderHeight / 2).semantics { heading() }
                )
            }
            val air = with(density) { stage.airPx.toDp() }
            Spacer(Modifier.height(air))
            Cards(pager, stage, kind, studio, isAnimated) { page -> scope.launch { pager.goTo(page, isStill) } }
            StyleNames(pager) { page -> scope.launch { pager.goTo(page, isStill) } }
            Spacer(Modifier.height(4.dp + air / 2))
            val shapes = listOf(R.string.postcard_shape_portrait, R.string.postcard_shape_story, R.string.postcard_shape_wide)
            SegmentedToggle(shapes.map { stringResource(it) }, shape.ordinal, { shape = PostcardShape.entries[it] })
            Spacer(Modifier.height(if (stage.isTight) 8.dp else 12.dp + air))
            DetailCard(padding = 0.dp, margin = SheetMargin) {
                SwitchRow(
                    title = stringResource(R.string.postcard_show_city),
                    caption = stringResource(if (isHere) R.string.postcard_show_city_note_here else R.string.postcard_show_city_note),
                    checked = showsCity,
                    onCheckedChange = { showsCity = it },
                    pixelSizePx = prefs.pixelSizePx,
                    tint = prefs.tintAmount
                )
                RowRule()
                SwitchRow(
                    title = stringResource(R.string.widget_setup_animated),
                    caption = stringResource(R.string.postcard_animated_note),
                    checked = isAnimated,
                    onCheckedChange = { isAnimated = it },
                    pixelSizePx = prefs.pixelSizePx,
                    tint = prefs.tintAmount
                )
            }
            val note = if (hasFailed) stringResource(R.string.postcard_failed) else request.note
            if (note != null) {
                Text(
                    text = note,
                    style = SheetText.note,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = SheetMargin + 16.dp, vertical = 10.dp)
                )
            }
        }

        PixelLiquidGlassCircleButton(
            onClick = onDismiss,
            size = 44.dp,
            customBackdropLayer = layer,
            customBackdropRootOrigin = origin,
            pixelSizePxOverride = prefs.pixelSizePx,
            tintAmountOverride = prefs.tintAmount,
            customTint = glassButtonTint(prefs.tintAmount),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = HeaderCentre - 22.dp, end = SheetMargin)
                .semantics { contentDescription = closeCd }
        ) {
            PixelTinyIcon(type = "close", modifier = Modifier.align(Alignment.Center).size(20.dp))
        }

        SendButton(
            width = minOf(maxWidth - SheetMargin * 2, SendWidest),
            isBusy = isSending,
            glass = SendGlass(layer, origin, prefs.pixelSizePx, prefs.tintAmount),
            onClick = ::send,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navigationBar + if (stage.isTight) SendFootTight else SendFoot)
        )
    }
}

private suspend fun PagerState.goTo(page: Int, isStill: Boolean) {
    if (isStill) scrollToPage(page) else animateScrollToPage(page)
}

/** The cards side by side, with the edge of the next one in sight. */
@Composable
private fun Cards(
    pager: PagerState,
    stage: PostcardStage,
    kind: PostcardKind,
    studio: PostcardStudio,
    isAnimated: Boolean,
    onPick: (page: Int) -> Unit
) = with(LocalDensity.current) {
    val cell = stage.cellOf(kind.shape)
    val width = (kind.shape.columns * cell).toDp()
    BoxWithConstraints(Modifier.fillMaxWidth().height(stage.heightPx.toDp())) {
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            pageSize = PageSize.Fixed(width),
            pageSpacing = PostcardStage.GAP_DP.dp,
            contentPadding = PaddingValues(horizontal = ((maxWidth - width) / 2).coerceAtLeast(0.dp)),
            snapPosition = SnapPosition.Center,
            beyondViewportPageCount = 1,
            key = { PostcardStyle.entries[it].id }
        ) { page ->
            val shown = kind.copy(style = PostcardStyle.entries[page])
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Card(
                    picture = studio.pictureOf(shown),
                    movie = if (isAnimated) studio.movieOf(shown) else null,
                    isFilmed = isAnimated && page == pager.currentPage,
                    modifier = Modifier
                        .size(width, (kind.shape.rows * cell).toDp())
                        .graphicsLayer {
                            // The one that is sent is the bright one
                            val away = ((pager.currentPage - page) + pager.currentPageOffsetFraction).absoluteValue.coerceAtMost(1f)
                            alpha = 1f - BESIDE_DIM * away
                        }
                        .then(
                            if (page == pager.currentPage) Modifier
                            else Modifier.clickable(interactionSource = null, indication = null) { onPick(page) }
                        )
                )
            }
        }
    }
}

/** What the card says, for whoever cannot see it. */
@Composable
private fun PostcardPicture.description(): String =
    if (name == null) stringResource(R.string.postcard_hidden_cd, temp, condition) else stringResource(R.string.postcard_cd, name, temp, condition)

@Composable
private fun Card(picture: PostcardPicture?, movie: PostcardMovie?, isFilmed: Boolean, modifier: Modifier) {
    val isStill = LocalAccessibilityStyle.current.reduceMotion
    val there = animateFloatAsState(if (picture != null) 1f else 0f, tween(if (isStill) 0 else FADE_MS), label = "postcard")
    val making = stringResource(R.string.postcard_making)
    val description = picture?.description() ?: making
    val isWaiting = picture == null || isFilmed && movie == null
    // Which picture of the film it is, read only while drawing
    var frame by remember(movie) { mutableIntStateOf(0) }
    if (movie != null && !isStill) LaunchedEffect(movie) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { now -> frame = ((now - start) / FRAME_NANOS % movie.images.size).toInt() }
    }
    val shade = animateFloatAsState(if (isFilmed && isWaiting) FILM_SHADE else 0f, tween(if (isStill) 0 else FADE_MS), label = "filming")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .drawBehind {
                if (there.value < 1f) drawRect(DetailColors.Card)
                if (picture != null) drawImage(
                    movie?.images?.get(frame) ?: picture.image,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    alpha = there.value,
                    filterQuality = FilterQuality.None
                )
                if (shade.value > 0f) drawRect(Color.Black, alpha = shade.value)
            }
            .semantics {
                contentDescription = description
                if (isWaiting) stateDescription = making
            }
    ) {
        if (isWaiting) Waiting(making)
    }
}

/** Only where it takes a moment: most cards are made before they are swiped to. */
@Composable
private fun Waiting(text: String) {
    var isLong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(PATIENCE_MS)
        isLong = true
    }
    if (!isLong) return
    if (LocalAccessibilityStyle.current.reduceMotion) {
        Text(text = text, style = SheetText.note, color = PixelWeatherPalette.TextPrimary, textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
    } else {
        PixelSpinner(Modifier.size(32.dp))
    }
}

/** The names of the styles, which lead there by a tap, over a dot that goes with the cards. */
@Composable
private fun StyleNames(pager: PagerState, onPick: (page: Int) -> Unit) {
    val names = listOf(R.string.postcard_style_stamps, R.string.postcard_style_glass, R.string.postcard_style_hours)
    val cell = LocalPixelCell.current.coerceAtLeast(1f)
    val dot = PixelWeatherPalette.TextPrimary
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val room = minOf(maxWidth / names.size, NameWidest)
        Row(
            Modifier
                .selectableGroup()
                .drawBehind {
                    val side = (DotSize.toPx() / cell).roundToInt().coerceAtLeast(2) * cell
                    val at = (pager.currentPage + pager.currentPageOffsetFraction + 0.5f) * room.toPx() - side / 2
                    drawRect(dot, Offset((at / cell).roundToInt() * cell, size.height - side - DotFoot.toPx()), Size(side, side))
                }
        ) {
            names.forEachIndexed { page, name ->
                val text = stringResource(name)
                val isChosen = page == pager.currentPage
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(room, NamesHeight)
                        .selectable(selected = isChosen, interactionSource = null, indication = null, role = Role.Tab) { onPick(page) }
                ) {
                    Text(
                        text = text,
                        style = SheetText.subtitle.fittedTo(text, room - 12.dp),
                        color = if (isChosen) PixelWeatherPalette.TextPrimary else DetailColors.Muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private class SendGlass(
    val layer: GraphicsLayer,
    val origin: Offset,
    val pixelSizePx: Float,
    val tintAmount: Float
)

@Composable
private fun SendButton(width: Dp, isBusy: Boolean, glass: SendGlass, onClick: () -> Unit, modifier: Modifier) {
    val isStill = LocalAccessibilityStyle.current.reduceMotion
    val send = stringResource(R.string.postcard_send)
    val making = stringResource(R.string.postcard_making)
    PixelLiquidGlassCircleButton(
        onClick = onClick,
        size = SendHeight,
        width = width,
        customBackdropLayer = glass.layer,
        customBackdropRootOrigin = glass.origin,
        pixelSizePxOverride = glass.pixelSizePx,
        tintAmountOverride = glass.tintAmount,
        customTint = SendBlue,
        isEnabled = !isBusy,
        modifier = modifier.semantics {
            contentDescription = send
            if (isBusy) stateDescription = making
        }
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.Center).widthIn(max = width - 32.dp)
        ) {
            if (isBusy && !isStill) PixelSpinner(Modifier.size(20.dp)) else PixelTinyIcon(type = "share", modifier = Modifier.size(20.dp))
            val text = if (isBusy && isStill) making else send
            Text(text = text, style = SheetText.row, color = Color.White, maxLines = 1)
        }
    }
}

/** What is not a card on the sheet, without the navigation bar. More than it, with a large font, scrolls. */
private val ControlsHeight = DetailHeaderHeight + 48.dp + 4.dp + 44.dp + 12.dp + 132.dp + 78.dp

private val NamesHeight = 48.dp
private val NameWidest = 116.dp
private val DotSize = 4.dp
private val DotFoot = 5.dp

private val SendHeight = 50.dp
private val SendFoot = 12.dp
private val SendFootTight = 4.dp
private val SendRoom = SendHeight + SendFoot + 16.dp
private val SendWidest = 420.dp
private val SendBlue = Color(0xD90A7BEA)

/** How much darker the cards beside the chosen one are. */
private const val BESIDE_DIM = 0.55f
private const val FADE_MS = 180
private const val PATIENCE_MS = 250L
private const val REMEMBER_AFTER_MS = 600L
private const val FILM_AFTER_MS = 300L

/** Over the still picture while its film is made. */
private const val FILM_SHADE = 0.45f
private const val FRAME_NANOS = (1_000_000_000L / PostcardFilm.FPS).toLong()
