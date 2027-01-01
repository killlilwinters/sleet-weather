package com.sleetweather.core.shaders

import android.graphics.RenderEffect
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.OverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.requireLayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.toSize
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** How one piece of glass in a [GlassGroup] looks while nobody touches it. */
internal data class RestingLook(
    val cornerRadiusPx: Float,
    val maxLuma: Float,
    val rim: Float,
    val tint: Color
)

/** One control in a [GlassGroup]. */
@Stable
internal class GlassPiece {
    /** In the group, and not in the root: there it stays the same while the group scrolls. */
    var bounds by mutableStateOf<Rect?>(null)

    /** What is left of [bounds] where a row or the end of the panel cuts it off. */
    var seen by mutableStateOf(Rect.Zero)
    var look by mutableStateOf<RestingLook?>(null)

    /** Asked while drawing. A piece that is touched or moves draws itself. */
    var isAtRest: () -> Boolean = { false }
}

/**
 * Draws all glass controls in it that nobody touches in one go, from one look at what is behind them,
 * as Apple's GlassEffectContainer does. Each on its own needs two layers, and for each of those the renderer
 * goes through everything behind the glass again, which with a screen full of chips was most of a frame.
 *
 * A control that is touched, pulled or on its way back draws itself, and nobody sees it change over: both
 * are the same shader. So does one in a row that is stretched at its end.
 */
@Stable
internal class GlassGroup {
    val pieces = mutableStateListOf<GlassPiece>()
    private val rows = mutableStateListOf<WatchedStretch>()
    private var coordinates: LayoutCoordinates? = null
    var origin by mutableStateOf(Offset.Zero)
        private set

    fun place(at: LayoutCoordinates) {
        coordinates = at
        origin = at.positionInRoot()
    }

    fun place(piece: GlassPiece, at: LayoutCoordinates) {
        val group = coordinates?.takeIf { it.isAttached } ?: return
        piece.bounds = Rect(group.localPositionOf(at, Offset.Zero), at.size.toSize())
        // In the root, as what the group is scrolled in cuts off too: the layer is no larger than what is seen
        piece.seen = at.boundsInRoot().translate(-group.positionInRoot())
    }

    /** True for what lies in a row that is being pulled past its end. */
    fun isStretched(piece: GlassPiece): Boolean {
        if (rows.none { it.isStretched }) return false
        val group = coordinates?.takeIf { it.isAttached } ?: return false
        val middle = piece.bounds?.center ?: return false
        return rows.any { row -> row.isStretched && row.boundsIn(group)?.contains(middle) == true }
    }

    /** Hands out the stretch of the rows in the group, and remembers which of them is stretched. */
    fun watching(factory: OverscrollFactory): OverscrollFactory = WatchedFactory(factory, rows)

    /** Springs back while nothing calls it, so somebody has to ask. */
    suspend fun followStretches() {
        while (rows.any { it.isStretched }) withFrameNanos { rows.forEach { it.look() } }
    }

    val hasStretch get() = rows.any { it.isStretched }
}

/** In sets of [RESTING_GLASS_PIECES], what of [pieces] is to be drawn by their group. */
internal fun restingPieces(pieces: List<GlassPiece>): List<List<GlassPiece>> = pieces
    .filter { piece ->
        piece.look != null && piece.bounds != null && piece.seen.width > 0f && piece.seen.height > 0f && piece.isAtRest()
    }
    .chunked(RESTING_GLASS_PIECES)

/**
 * The area in whole pixels that [pieces] need. At an end where one is cut off it still bends what lies beyond,
 * so there is some more of it than is seen.
 */
internal fun neededArea(pieces: List<GlassPiece>): Rect {
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (piece in pieces) {
        val whole = piece.bounds ?: continue
        val needed = piece.seen.inflate(whole.minDimension / 2f).intersect(whole)
        left = min(left, needed.left)
        top = min(top, needed.top)
        right = max(right, needed.right)
        bottom = max(bottom, needed.bottom)
    }
    return Rect(floor(left), floor(top), ceil(right), ceil(bottom))
}

private fun DrawScope.drawResting(
    group: GlassGroup,
    frost: FrostedBackdrop,
    layers: List<GraphicsLayer>,
    pixelSizePx: Float,
    isDark: Boolean
) {
    restingPieces(group.pieces).forEachIndexed { i, pieces ->
        val layer = layers.getOrNull(i) ?: return
        val area = neededArea(pieces)
        layer.clip = true
        layer.renderEffect = restingEffect(pieces, area, density, pixelSizePx, isDark)
        layer.record(size = IntSize(area.width.toInt(), area.height.toInt())) {
            translate(-group.origin.x - area.left, -group.origin.y - area.top) { with(frost) { drawFrost() } }
        }
        translate(area.left, area.top) { drawLayer(layer) }
    }
}

private fun restingEffect(
    pieces: List<GlassPiece>,
    area: Rect,
    density: Float,
    pixelSizePx: Float,
    isDark: Boolean
): androidx.compose.ui.graphics.RenderEffect {
    val bounds = FloatArray(4 * RESTING_GLASS_PIECES)
    val seen = FloatArray(2 * RESTING_GLASS_PIECES)
    val looks = FloatArray(4 * RESTING_GLASS_PIECES)
    val tints = FloatArray(4 * RESTING_GLASS_PIECES)
    pieces.forEachIndexed { i, piece ->
        val at = piece.bounds ?: return@forEachIndexed
        val look = piece.look ?: return@forEachIndexed
        val radius = look.cornerRadiusPx.coerceIn(0f, min(at.width, at.height) * 0.5f)
        bounds.put(4 * i, at.left - area.left, at.top - area.top, at.width, at.height)
        seen[2 * i] = piece.seen.left - area.left
        seen[2 * i + 1] = piece.seen.right - area.left
        looks.put(4 * i, radius, glassBevel(at.width, at.height, radius, density), look.maxLuma, look.rim)
        tints.put(4 * i, look.tint.red, look.tint.green, look.tint.blue, look.tint.alpha)
    }
    val shader = SharedGlass.resting
    shader.setFloatUniform("uDensity", density)
    shader.setFloatUniform("uPixelSize", pixelSizePx)
    shader.setFloatUniform("uFoldStrength", GlassControlStyle.FOLD)
    shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
    shader.setFloatUniform("uShinePeak", 1f)
    shader.setIntUniform("uCount", pieces.size)
    shader.setFloatUniform("uPieces", bounds)
    shader.setFloatUniform("uSeen", seen)
    shader.setFloatUniform("uLooks", looks)
    shader.setFloatUniform("uTints", tints)
    return RenderEffect.createRuntimeShaderEffect(shader, "uSharp").asComposeRenderEffect()
}

private fun FloatArray.put(at: Int, a: Float, b: Float, c: Float, d: Float) {
    this[at] = a
    this[at + 1] = b
    this[at + 2] = c
    this[at + 3] = d
}

internal val LocalGlassGroup = staticCompositionLocalOf<GlassGroup?> { null }

/**
 * A column of controls on glass whose chips and buttons are drawn together while nobody touches them, see
 * [GlassGroup]. For long ones: put the scrolling on [modifier]. It needs [RecordedBackdropProvider] around it
 * and is a plain column without.
 */
@Composable
fun PixelGlassColumn(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    val frost = LocalFrostedBackdrop.current
    val backdrop = LocalGlassBackdrop.current
    if (frost == null || backdrop == null) {
        Column(modifier, verticalArrangement, content = content)
        return
    }
    val group = remember { GlassGroup() }
    val layers = List(MOST_PASSES) { rememberGraphicsLayer() }
    val stretch = LocalOverscrollFactory.current
    val watched = remember(group, stretch) { stretch?.let(group::watching) }
    if (group.hasStretch) LaunchedEffect(group) { group.followStretches() }
    Box(
        propagateMinConstraints = true,
        modifier = modifier
            .onGloballyPositioned(group::place)
            .drawBehind { drawResting(group, frost, layers, backdrop.pixelSizePx, backdrop.isDark) }
    ) {
        CompositionLocalProvider(LocalGlassGroup provides group, LocalOverscrollFactory provides watched) {
            Column(verticalArrangement = verticalArrangement, content = content)
        }
    }
}

/** More chips than these hold draw themselves. */
private const val MOST_PASSES = 3

/** Android's stretch at the end of a row, and whether it is stretched right now. */
@Stable
private class WatchedStretch(private val inner: OverscrollEffect) : OverscrollEffect by inner {
    var isStretched by mutableStateOf(false)
        private set

    fun look() {
        // A row that is gone never springs back
        isStretched = node.node.isAttached && inner.isInProgress
    }

    fun boundsIn(group: LayoutCoordinates): Rect? =
        node.takeIf { it.node.isAttached }?.requireLayoutCoordinates()?.let { group.localBoundingBoxOf(it, clipBounds = false) }

    override fun applyToScroll(
        delta: Offset,
        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
        performScroll: (Offset) -> Offset
    ): Offset = inner.applyToScroll(delta, source, performScroll).also { look() }

    override suspend fun applyToFling(velocity: Velocity, performFling: suspend (Velocity) -> Velocity) {
        inner.applyToFling(velocity, performFling)
        look()
    }
}

private class WatchedFactory(private val inner: OverscrollFactory, private val made: MutableList<WatchedStretch>) : OverscrollFactory {
    override fun createOverscrollEffect(): OverscrollEffect = WatchedStretch(inner.createOverscrollEffect()).also { made += it }
    override fun equals(other: Any?) = other is WatchedFactory && other.inner == inner && other.made === made
    override fun hashCode() = inner.hashCode()
}
