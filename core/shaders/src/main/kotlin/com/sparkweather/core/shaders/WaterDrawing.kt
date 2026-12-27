package com.sparkweather.core.shaders

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.nio.ShortBuffer
import kotlin.math.ceil
import kotlin.math.roundToInt

/** [WATER_AGSL], compiled once for every card, with what it always reads. For the main thread. */
private object WaterProgram {
    val shader: RuntimeShader by lazy(LazyThreadSafetyMode.NONE) {
        hdrAwareShader(WATER_AGSL, rawInputs = setOf("uData", "uRipples", "uNet")).apply {
            setInputBuffer("uRipples", numbers(ripples(), Shader.TileMode.REPEAT, BitmapShader.FILTER_MODE_LINEAR))
            setInputBuffer("uNet", numbers(net(), Shader.TileMode.REPEAT, BitmapShader.FILTER_MODE_NEAREST))
        }
    }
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
 * Draws the water of one card: [WATER_AGSL] at one pixel to a cell, over the sky that lies behind the card
 * and is seen through the water, and that enlarged. The picture is made for the card as it is in this
 * frame, also when the water in it is of the one before.
 */
internal class WaterDrawing(private val graphics: GraphicsContext) : RememberObserver {
    private var cells: GraphicsLayer? = null
    private var card: GraphicsLayer? = null
    private val enlarged = UpscaleEffectCache()
    private val uniforms = WaterMoment.Uniforms { name, values -> WaterProgram.shader.setFloatUniform(name, values) }

    // What the layer shows
    private var number = -1
    private var size = Size.Zero
    private var cellPx = 0f
    private var moved = 0f
    private var right = 0f
    private var bottom = 0f
    private var sky: GraphicsLayer? = null
    private var skyAt = IntOffset.Zero
    private val behind = LightBehind()
    private val behindNow = LightBehind()

    /**
     * In a card of [size] px whose left side has [moved] so many dp since the picture was ordered, and whose
     * corner is [origin] px from that of the sky in [backdrop]. Without one the water is opaque. What is
     * bright in that sky shines through the water, above white if [hdr] has the room.
     */
    fun draw(
        scope: DrawScope, picture: WaterPicture, size: Size, cellPx: Float, radiusPx: Float, moved: Float, words: WordsOverWater,
        backdrop: LiquidGlassBackdropState?, origin: Offset, hdr: HdrLight
    ) {
        val right = words.right
        val bottom = words.bottom
        val sky = backdrop?.skyLowResLayer
        // By whole cells, as everything behind glass
        val skyAt = if (sky == null) IntOffset.Zero else IntOffset((origin.x / cellPx).roundToInt(), (origin.y / cellPx).roundToInt())
        look(behindNow, backdrop, skyAt, cellPx, scope.density, picture.moment.discBody, hdr)
        val isOther = !behindNow.isSameAs(behind) || picture.number != number || size != this.size || cellPx != this.cellPx || moved != this.moved ||
            right != this.right || bottom != this.bottom || sky != this.sky || skyAt != this.skyAt
        if (isOther) {
            number = picture.number
            this.size = size
            this.cellPx = cellPx
            this.moved = moved
            this.right = right
            this.bottom = bottom
            this.sky = sky
            this.skyAt = skyAt
            behind.copyFrom(behindNow)
            val density = scope.density
            WaterProgram.shader.setInputBuffer("uData", WaterProgram.numbers(picture.bitmap, Shader.TileMode.CLAMP, BitmapShader.FILTER_MODE_LINEAR))
            picture.moment.show(
                uniforms, (size.width - 2f * cellPx) / density, (size.height - 2f * cellPx) / density,
                moved, cellPx / density, radiusPx / density, right, bottom, isClear = sky != null, behind
            )
            record(scope, size, cellPx)
        }
        card?.let { scope.drawLayer(it) }
    }

    /** Where the lights of the sky are behind the card. Read while drawing, so a light that changes has it drawn anew. */
    private fun look(into: LightBehind, backdrop: LiquidGlassBackdropState?, skyAt: IntOffset, cellPx: Float, density: Float, body: Float, hdr: HdrLight) {
        if (backdrop == null) return into.clear()
        val lights = backdrop.lights
        val wide = backdrop.blurScaleX * SKY_BLUR_W
        val high = backdrop.blurScaleY * SKY_BLUR_H
        fun put(to: FloatArray, light: SkyLights.Light) {
            // The water begins inside the rim, which is one cell wide
            to[0] = (light.x * wide - (skyAt.x + 1) * cellPx) / density
            to[1] = (light.y * high - (skyAt.y + 1) * cellPx) / density
            to[2] = light.radius * high / density
            to[3] = if (lights.revision >= 0) light.level else 0f
        }
        put(into.disc, lights.disc)
        put(into.flash, lights.lightning)
        into.giveRoom(hdr.headroom, body, into.disc[3])
    }

    private fun record(scope: DrawScope, size: Size, cellPx: Float) = with(scope) {
        val cells = cells ?: newLayer().also { cells = it }
        val card = card ?: newLayer().also { card = it }
        val columns = ceil(size.width / cellPx).toInt()
        val rows = ceil(size.height / cellPx).toInt()
        // An effect keeps the numbers it was made with, so each picture takes a small object of its own
        cells.renderEffect = RenderEffect.createRuntimeShaderEffect(WaterProgram.shader, "uBehind").asComposeRenderEffect()
        cells.record(this, layoutDirection, IntSize(columns, rows)) {
            // An effect on nothing would not run
            drawRect(Color.Black)
            sky?.let { translate(-skyAt.x.toFloat(), -skyAt.y.toFloat()) { drawLayer(it) } }
        }
        card.renderEffect = enlarged.getOrCreate(WaterProgram.upscale, cellPx, columns.toFloat(), rows.toFloat())
        card.record(this, layoutDirection, IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())) { drawLayer(cells) }
    }

    private fun newLayer(): GraphicsLayer = graphics.createGraphicsLayer().apply { clip = true }

    /** Has the renderer make its programs for the water, and draws nothing that is seen. */
    fun rehearse(scope: DrawScope) {
        val nothing = Bitmap.createBitmap(1, 1, Bitmap.Config.RGBA_F16)
        WaterProgram.shader.setInputBuffer("uData", WaterProgram.numbers(nothing, Shader.TileMode.CLAMP, BitmapShader.FILTER_MODE_LINEAR))
        // A card with no cells inside its rim
        WaterMoment().show(uniforms, 0f, 0f, 0f, 1f, 0f, 0f, 0f, isClear = false, behind)
        record(scope, Size(REHEARSED_PX, REHEARSED_PX), 1f)
        card?.let { scope.drawLayer(it) }
    }

    override fun onRemembered() = Unit
    override fun onAbandoned() = Unit
    override fun onForgotten() {
        cells?.let(graphics::releaseGraphicsLayer)
        card?.let(graphics::releaseGraphicsLayer)
        cells = null
        card = null
        sky = null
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
