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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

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
        // In the root, as what the group is scrolled in cuts off too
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

/** In passes of up to [RESTING_GLASS_PIECES], what of [pieces] is to be drawn by their group. */
internal fun restingPieces(pieces: List<GlassPiece>): List<List<GlassPiece>> = pieces
    .filter { piece ->
        piece.look != null && piece.bounds != null && piece.seen.width > 0f && piece.seen.height > 0f && piece.isAtRest()
    }
    .chunked(RESTING_GLASS_PIECES)

/** The layers of one pass: [cells] holds all pieces at a pixel to a cell, [placed] the same in their size and places. */
private class GlassPass(val cells: GraphicsLayer, val placed: GraphicsLayer)

/**
 * The shader for glass is long, and the area in which the chips of a panel lie is mostly empty. So it runs once for
 * each cell of a chip, in a picture that is as small as that, and a short one enlarges the chips and puts them in
 * their places.
 */
private fun DrawScope.drawResting(
    group: GlassGroup,
    frost: FrostedBackdrop,
    passes: List<GlassPass>,
    pixelSizePx: Float,
    isDark: Boolean
) {
    val cellPx = max(pixelSizePx, 1f)
    restingPieces(group.pieces).forEachIndexed { i, pieces ->
        val pass = passes.getOrNull(i) ?: return
        val atlas = GlassAtlas.of(pieces.map { CellGlass.gridOf(it.bounds?.size ?: Size.Zero, cellPx) })
        val behind = frost.smallSize
        pass.cells.clip = true
        pass.cells.renderEffect = restingEffect(pieces, atlas, frost, group.origin, density, cellPx, isDark)
        pass.cells.record(size = stepped(max(atlas.size.width, behind.width), atlas.size.height + behind.height)) {
            translate(top = atlas.size.height.toFloat()) { with(frost) { drawSmall() } }
        }
        val places = GlassPlaces.of(pieces.map { (it.bounds ?: Rect.Zero) to it.seen })
        pass.placed.clip = true
        pass.placed.renderEffect = placingEffect(places, atlas, cellPx)
        pass.placed.record(size = stepped(max(places.size.width, atlas.size.width), max(places.size.height, atlas.size.height))) {
            drawLayer(pass.cells)
        }
        translate(places.corner.x, places.corner.y) { drawLayer(pass.placed) }
    }
}

/** Where the pieces of one pass are drawn, in whole px from the [corner] of all of them. */
internal class GlassPlaces(val corner: Offset, val size: IntSize, val corners: List<Offset>, val seen: List<Rect>) {
    companion object {
        /** Of [pieces], each with what is seen of it. Only a row cuts them off here: what scrolls does so itself. */
        fun of(pieces: List<Pair<Rect, Rect>>): GlassPlaces {
            val left = pieces.minOfOrNull { (at, _) -> round(at.left) } ?: 0f
            val top = pieces.minOfOrNull { (at, _) -> round(at.top) } ?: 0f
            val corners = pieces.map { (at, _) -> Offset(round(at.left) - left, round(at.top) - top) }
            val seen = pieces.mapIndexed { i, (at, seen) ->
                val from = corners[i]
                Rect(
                    left = max(from.x, round(seen.left) - left),
                    top = from.y,
                    right = min(from.x + ceil(at.width), round(seen.right) - left),
                    bottom = from.y + ceil(at.height)
                )
            }
            val size = IntSize(seen.maxOfOrNull { it.right.toInt() } ?: 0, seen.maxOfOrNull { it.bottom.toInt() } ?: 0)
            return GlassPlaces(Offset(left, top), size, corners, seen)
        }
    }
}

private fun placingEffect(places: GlassPlaces, atlas: GlassAtlas, cellPx: Float): androidx.compose.ui.graphics.RenderEffect {
    val seen = FloatArray(4 * RESTING_GLASS_PIECES)
    val corners = FloatArray(4 * RESTING_GLASS_PIECES)
    places.seen.forEachIndexed { i, rect ->
        seen.put(4 * i, rect.left, rect.top, rect.right, rect.bottom)
        corners.put(4 * i, places.corners[i].x, places.corners[i].y, atlas.slots[i].x.toFloat(), atlas.slots[i].y.toFloat())
    }
    val shader = SharedGlass.placing
    shader.setFloatUniform("uPixelSize", cellPx)
    shader.setFloatUniform("uSeen", seen)
    shader.setFloatUniform("uPlaces", corners)
    return RenderEffect.createRuntimeShaderEffect(shader, "uCells").asComposeRenderEffect()
}

/** What is behind them grows and shrinks as they scroll, and a texture of another size has to be made anew. */
private fun stepped(width: Int, height: Int) = IntSize((width + 63) / 64 * 64, (height + 63) / 64 * 64)

private fun restingEffect(
    pieces: List<GlassPiece>,
    atlas: GlassAtlas,
    frost: FrostedBackdrop,
    origin: Offset,
    density: Float,
    cellPx: Float,
    isDark: Boolean
): androidx.compose.ui.graphics.RenderEffect {
    val slots = FloatArray(4 * RESTING_GLASS_PIECES)
    val bounds = FloatArray(4 * RESTING_GLASS_PIECES)
    val looks = FloatArray(4 * RESTING_GLASS_PIECES)
    val tints = FloatArray(4 * RESTING_GLASS_PIECES)
    val corner = origin - frost.origin
    pieces.forEachIndexed { i, piece ->
        val at = piece.bounds ?: return@forEachIndexed
        val look = piece.look ?: return@forEachIndexed
        val grid = CellGlass.gridOf(at.size, cellPx)
        val radius = look.cornerRadiusPx.coerceIn(0f, min(at.width, at.height) * 0.5f)
        slots.put(4 * i, atlas.slots[i].x.toFloat(), atlas.slots[i].y.toFloat(), grid.width.toFloat(), grid.height.toFloat())
        bounds.put(4 * i, round(at.left) + corner.x, round(at.top) + corner.y, at.width, at.height)
        looks.put(4 * i, radius, glassBevel(at.width, at.height, radius, density), look.maxLuma, look.rim)
        tints.put(4 * i, look.tint.red, look.tint.green, look.tint.blue, look.tint.alpha)
    }
    val shader = SharedGlass.resting
    shader.setFloatUniform("uDensity", density)
    shader.setFloatUniform("uPixelSize", cellPx)
    shader.setFloatUniform("uFoldStrength", GlassControlStyle.FOLD)
    shader.setFloatUniform("uIsDark", if (isDark) 1f else 0f)
    shader.setFloatUniform("uShinePeak", 1f)
    shader.setFloatUniform("uSlotsEnd", atlas.size.height.toFloat())
    shader.setFloatUniform("uFrost", 0f, atlas.size.height.toFloat(), frost.smallSize.width.toFloat(), frost.smallSize.height.toFloat())
    shader.setFloatUniform("uShrunk", frost.shrunk)
    shader.setFloatUniform("uSlots", slots)
    shader.setFloatUniform("uPieces", bounds)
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
    val passes = List(MOST_PASSES) {
        val cells = rememberGraphicsLayer()
        val placed = rememberGraphicsLayer()
        remember(cells, placed) { GlassPass(cells, placed) }
    }
    val stretch = LocalOverscrollFactory.current
    val watched = remember(group, stretch) { stretch?.let(group::watching) }
    if (group.hasStretch) LaunchedEffect(group) { group.followStretches() }
    Box(
        propagateMinConstraints = true,
        modifier = modifier
            .onGloballyPositioned(group::place)
            .drawBehind { drawResting(group, frost, passes, backdrop.pixelSizePx, backdrop.isDark) }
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
