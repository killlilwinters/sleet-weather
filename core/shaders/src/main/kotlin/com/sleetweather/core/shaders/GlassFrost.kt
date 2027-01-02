package com.sleetweather.core.shaders

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil

/**
 * How a wide blur is worked out at a fraction of the size. Android's own blur halves its picture until
 * [MOST_SIGMA] is enough, blurs that and enlarges it again, but begins and ends at the full size, which is
 * most of what it costs. Done by the same steps without these two it is the same blur.
 */
internal object FrostSteps {
    const val MOST_SIGMA = 4f

    /** A layer for each time that the widest frost of ours is halved. */
    const val MOST = 4

    /** What Android makes of a blur's radius. */
    fun sigma(radius: Float) = if (radius > 0f) 0.57735f * radius + 0.5f else 0f

    fun halvings(radius: Float): Int {
        var left = sigma(radius)
        var steps = 0
        while (left > MOST_SIGMA && steps < MOST) {
            left /= 2f
            steps++
        }
        return steps
    }

    /** The radius for the picture that has been halved [halvings] times. */
    fun radius(radius: Float, halvings: Int): Float = ((sigma(radius) / (1 shl halvings) - 0.5f) / 0.57735f).coerceAtLeast(0f)

    fun halved(size: IntSize) = IntSize((size.width + 1) / 2, (size.height + 1) / 2)
}

/** A blurred copy of what is behind glass, kept as small as its blur allows. */
@Stable
internal class GlassFrost(
    /** Each half as large as the one before. The last that is used is blurred. */
    private val steps: List<GraphicsLayer>,
    private val copy: GraphicsLayer
) {
    private var halvings = 0
    private var radius = -1f
    private var result: GraphicsLayer? = null

    /** The first step, where there is another after it. */
    val halved: GraphicsLayer? get() = steps[0].takeIf { halvings > 1 }

    /** How many times smaller the copy is than what it shows. */
    val shrunk: Float get() = (1 shl halvings).toFloat()

    /** The size of the copy. */
    var copySize = IntSize.Zero
        private set

    /**
     * Takes [size] px of what [behind] draws, blurred by [frostPx]. What lies beyond that has no part in it.
     * [halved] may have the same already at half the size, with its corner at [halvedAt] in px of this one.
     * [endsHere] if [behind] has nothing beyond [size], and is quick to draw.
     * With [isShared] the result is kept as a texture: each that draws it would blur it again.
     * With [isLoose] there is nothing around what is blurred, and not more of the same.
     */
    fun DrawScope.record(
        size: IntSize,
        frostPx: Float,
        isShared: Boolean,
        halved: GraphicsLayer? = null,
        halvedAt: Offset = Offset.Zero,
        endsHere: Boolean = false,
        isLoose: Boolean = false,
        behind: DrawScope.() -> Unit
    ) {
        if (radius != frostPx) {
            radius = frostPx
            halvings = FrostSteps.halvings(frostPx)
            val last = halvings.coerceAtLeast(1) - 1
            val reach = FrostSteps.radius(frostPx, halvings)
            steps.forEachIndexed { i, step ->
                step.clip = true
                // As a texture, or the next step would draw what is behind once more, and not halve it
                step.compositingStrategy = if (i < last) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                step.renderEffect = if (i == last && reach > 0f) {
                    RenderEffect.createBlurEffect(reach, reach, if (isLoose) Shader.TileMode.DECAL else Shader.TileMode.CLAMP).asComposeRenderEffect()
                } else {
                    null
                }
            }
            copy.compositingStrategy = CompositingStrategy.Offscreen
        }
        var stepSize = size
        if (halvings == 0) {
            steps[0].record(size = size, block = behind)
        } else {
            for (i in 0 until halvings) {
                val before = stepSize
                stepSize = FrostSteps.halved(before)
                steps[i].record(size = stepSize) {
                    // Of an odd size the last pixel is only half covered, and the blur would spread what is
                    // missing. So the same lies under it, stretched until it covers all
                    if ((i > 0 || endsHere) && before != stepSize * 2) {
                        scale(stepSize.width.toFloat() / before.width, stepSize.height.toFloat() / before.height, Offset.Zero) {
                            if (i == 0) behind() else drawLayer(steps[i - 1])
                        }
                    }
                    if (i == 0 && halved != null) {
                        translate(halvedAt.x / 2f, halvedAt.y / 2f) { drawLayer(halved) }
                    } else {
                        // Each pixel lies in the middle of four, so the GPU's filter takes exactly their mean
                        scale(0.5f, 0.5f, Offset.Zero) { if (i == 0) behind() else drawLayer(steps[i - 1]) }
                    }
                }
            }
        }
        val last = steps[halvings.coerceAtLeast(1) - 1]
        if (isShared) copy.record(size = stepSize) { drawLayer(last) }
        result = if (isShared) copy else last
        copySize = stepSize
    }

    /** Draws the copy in its full size, or [shrink] times smaller. Nothing before the first [record]. */
    fun DrawScope.draw(shrink: Float = 1f) {
        val copied = result ?: return
        val enlarged = shrunk / shrink
        scale(enlarged, enlarged, Offset.Zero) { drawLayer(copied) }
    }
}

@Composable
internal fun rememberGlassFrost(): GlassFrost {
    val steps = List(FrostSteps.MOST) { rememberGraphicsLayer() }
    val copy = rememberGraphicsLayer()
    return remember(copy) { GlassFrost(steps, copy) }
}

/** Glass that is worked out at one pixel to a cell and then enlarged, for large pieces: its shader is long. */
@Stable
internal class CellGlass(private val cells: GraphicsLayer) {
    /** Draws [behind], which is given in px, as [glass] shows it, at a pixel to a cell of [cellPx]. */
    fun DrawScope.draw(glass: androidx.compose.ui.graphics.RenderEffect, cellPx: Float, behind: DrawScope.(shrink: Float) -> Unit) {
        cells.clip = true
        cells.renderEffect = glass
        cells.record(size = gridOf(size, cellPx)) { behind(cellPx) }
        drawLayer(cells)
    }

    companion object {
        fun gridOf(size: Size, cellPx: Float) =
            IntSize(ceil(size.width / cellPx).toInt().coerceAtLeast(1), ceil(size.height / cellPx).toInt().coerceAtLeast(1))
    }
}

@Composable
internal fun rememberCellGlass(): CellGlass {
    val cells = rememberGraphicsLayer()
    return remember(cells) { CellGlass(cells) }
}
