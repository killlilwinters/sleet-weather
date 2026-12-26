package com.sparkweather.core.shaders

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.IntSize
import java.nio.ShortBuffer
import kotlin.math.ceil

/** [WATER_AGSL], compiled once for every card, with what it always reads. For the main thread. */
private object WaterProgram {
    val shader: RuntimeShader by lazy(LazyThreadSafetyMode.NONE) {
        hdrAwareShader(WATER_AGSL, rawInputs = setOf("uData", "uRipples", "uNet")).apply {
            setInputBuffer("uRipples", numbers(ripples(), Shader.TileMode.REPEAT, BitmapShader.FILTER_MODE_LINEAR))
            setInputBuffer("uNet", numbers(net(), Shader.TileMode.REPEAT, BitmapShader.FILTER_MODE_NEAREST))
        }
    }
    val brush by lazy(LazyThreadSafetyMode.NONE) { ShaderBrush(shader) }
    val upscale by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(NEAREST_UPSCALE_AGSL) }

    /** A shader keeps the texture it first saw, so each picture needs a small object of its own. */
    fun numbers(of: Bitmap, repeats: Shader.TileMode, filter: Int): BitmapShader =
        BitmapShader(of, repeats, repeats).apply { filterMode = filter }

    private fun ripples(): Bitmap {
        val size = WaterRipples.SIZE
        val halves = ShortArray(size * size * 4)
        for (i in 0 until size * size) {
            halves[i * 4] = WaterAtlas.half(WaterRipples.sheet[i])
            halves[i * 4 + 1] = WaterAtlas.half(WaterRipples.across[i])
            halves[i * 4 + 2] = WaterAtlas.half(WaterRipples.along[i])
            halves[i * 4 + 3] = WaterAtlas.half(1f)
        }
        return Bitmap.createBitmap(size, size, Bitmap.Config.RGBA_F16).apply { copyPixelsFromBuffer(ShortBuffer.wrap(halves)) }
    }

    private fun net(): Bitmap {
        val size = FoamNet.SIZE
        val levels = IntArray(size * size) { (0xFF shl 24) or ((FoamNet.net[it] * 255f + 0.5f).toInt() shl 16) }
        return Bitmap.createBitmap(levels, size, size, Bitmap.Config.ARGB_8888)
    }
}

/** The numbers of one [WaterAtlas] for the GPU, and what they were for. */
internal class WaterPicture(columns: Int, rows: Int) {
    val bitmap: Bitmap = Bitmap.createBitmap(columns, rows, Bitmap.Config.RGBA_F16)
    val moment = WaterMoment()

    /** The card's left side then, see [WaterPlace.left]. */
    var left = 0f

    /** Another one each time it is used again. */
    var number = 0

    fun take(atlas: WaterAtlas, buffer: ShortBuffer) {
        // Within what it was made with, so nothing is allocated for a card that is pulled
        if (bitmap.height != atlas.rows) bitmap.reconfigure(atlas.columns, atlas.rows, Bitmap.Config.RGBA_F16)
        buffer.clear()
        buffer.limit(atlas.columns * atlas.rows * 4)
        bitmap.copyPixelsFromBuffer(buffer)
    }
}

/**
 * Draws the water of one card: [WATER_AGSL] at one pixel to a cell, and that enlarged. The picture is made
 * for the card as it is in this frame, also when the water in it is of the one before.
 */
internal class WaterDrawing(private val graphics: GraphicsContext) : RememberObserver {
    private var layer: GraphicsLayer? = null
    private val enlarged = UpscaleEffectCache()
    private val uniforms = WaterMoment.Uniforms { name, values -> WaterProgram.shader.setFloatUniform(name, values) }

    // What the layer shows
    private var number = -1
    private var size = Size.Zero
    private var cellPx = 0f
    private var moved = 0f
    private var right = 0f
    private var bottom = 0f

    /** In a card of [size] px whose left side has [moved] so many dp since the picture was ordered. */
    fun draw(scope: DrawScope, picture: WaterPicture, size: Size, cellPx: Float, radiusPx: Float, moved: Float, words: WordsOverWater) {
        val right = words.right
        val bottom = words.bottom
        val isOther = picture.number != number || size != this.size || cellPx != this.cellPx || moved != this.moved ||
            right != this.right || bottom != this.bottom
        val layer = layer ?: graphics.createGraphicsLayer().also {
            it.clip = true
            layer = it
        }
        if (isOther) {
            number = picture.number
            this.size = size
            this.cellPx = cellPx
            this.moved = moved
            this.right = right
            this.bottom = bottom
            val density = scope.density
            WaterProgram.shader.setInputBuffer("uData", WaterProgram.numbers(picture.bitmap, Shader.TileMode.CLAMP, BitmapShader.FILTER_MODE_LINEAR))
            picture.moment.show(
                uniforms, (size.width - 2f * cellPx) / density, (size.height - 2f * cellPx) / density,
                moved, cellPx / density, radiusPx / density, right, bottom
            )
            record(scope, layer, size, cellPx)
        }
        scope.drawLayer(layer)
    }

    private fun record(scope: DrawScope, layer: GraphicsLayer, size: Size, cellPx: Float) = with(scope) {
        val cells = Size(ceil(size.width / cellPx), ceil(size.height / cellPx))
        layer.renderEffect = enlarged.getOrCreate(WaterProgram.upscale, cellPx, cells.width, cells.height)
        layer.record(this, layoutDirection, IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())) {
            drawRect(WaterProgram.brush, Offset.Zero, cells)
        }
    }

    /** Has the renderer make its programs for the water, and draws nothing that is seen. */
    fun rehearse(scope: DrawScope) {
        val nothing = Bitmap.createBitmap(1, 1, Bitmap.Config.RGBA_F16)
        WaterProgram.shader.setInputBuffer("uData", WaterProgram.numbers(nothing, Shader.TileMode.CLAMP, BitmapShader.FILTER_MODE_LINEAR))
        // A card with no cells inside its rim
        WaterMoment().show(uniforms, 0f, 0f, 0f, 1f, 0f, 0f, 0f)
        val layer = layer ?: graphics.createGraphicsLayer().also { layer = it }
        record(scope, layer, Size(REHEARSED_PX, REHEARSED_PX), 1f)
        scope.drawLayer(layer)
    }

    override fun onRemembered() = Unit
    override fun onAbandoned() = Unit
    override fun onForgotten() {
        layer?.let(graphics::releaseGraphicsLayer)
        layer = null
        number = -1
    }

    private companion object {
        const val REHEARSED_PX = 4f
    }
}

/**
 * Compiles the shader of [WaterInCard] without anything to be seen of it. Where a page has such a card, lay
 * this into the first frame: later it would hold up the frame in which the card comes into view.
 */
@Composable
fun WaterRehearsal(modifier: Modifier = Modifier) {
    val graphics = LocalGraphicsContext.current
    val drawing = remember(graphics) { WaterDrawing(graphics) }
    Spacer(modifier.drawBehind { drawing.rehearse(this) })
}
