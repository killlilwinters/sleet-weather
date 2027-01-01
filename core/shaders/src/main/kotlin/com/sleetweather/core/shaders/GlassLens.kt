package com.sleetweather.core.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * All that the selectors and the slider tell [PIXEL_SEGMENTED_LENS_AGSL], in px of their layer. They share
 * the shader, so every one of its uniforms is set here and none is left over from somebody else.
 */
internal class LensLook(
    val trackCenter: Offset,
    val trackHalf: Size,
    val lensCenter: Offset,
    val lensHalf: Size,
    val lift: Float,
    val pixelSizePx: Float,
    val tintAmount: Float,
    val trackTint: Int,
    val trackRim: Float = 0f,
    val backdropDrop: Float = 0f,
    val touch: Offset = Offset.Zero,
    /** Light of a touch on the track. */
    val press: Float = 0f,
    /** The same as HDR sees it in the lens. */
    val shine: Float = 0f,
    /** Opacity of a resting thumb. */
    val body: Float = 0f
) {
    private fun applyTo(shader: RuntimeShader, density: Float) = with(shader) {
        setFloatUniform("uTrackCenter", trackCenter.x, trackCenter.y)
        setFloatUniform("uTrackHalf", trackHalf.width, trackHalf.height)
        setFloatUniform("uLensCenter", lensCenter.x, lensCenter.y)
        setFloatUniform("uLensHalf", lensHalf.width, lensHalf.height)
        setFloatUniform("uLift", lift.coerceIn(0f, 1f))
        setFloatUniform("uDensity", density)
        setFloatUniform("uPixelSize", pixelSizePx)
        setFloatUniform("uIsDark", 1f)
        setFloatUniform("uTintAmount", tintAmount)
        setFloatUniform("uSpecularBoost", trackRim)
        setFloatUniform("uBackdropDrop", backdropDrop)
        setFloatUniform("uTouchPos", touch.x, touch.y)
        setFloatUniform("uPressProgress", press)
        setFloatUniform("uShine", shine)
        setFloatUniform("uBody", body)
        setColorUniform("uCustomTint", trackTint)
    }

    /** For the layer that holds the icons. It takes a copy of the numbers, so each move of the lens needs a new one. */
    fun effect(density: Float, hdr: HdrLight, isLit: Boolean): androidx.compose.ui.graphics.RenderEffect {
        val shader = SharedGlass.lens
        applyTo(shader, density)
        shader.setShinePeak(hdr, isLit)
        return RenderEffect.createRuntimeShaderEffect(shader, "uIcons").asComposeRenderEffect()
    }

    /** At rest nothing is bent, so the glass is only drawn, and its icons or bar need no layer. */
    fun DrawScope.drawResting() {
        val shader = SharedGlass.restingLens
        applyTo(shader, density)
        shader.setFloatUniform("uShinePeak", 1f)
        if (body > 0f) {
            // There is nothing but the thumb, whose outer cells may reach a little past it
            val corner = Offset(lensHalf.width + pixelSizePx, lensHalf.height + pixelSizePx)
            drawRect(SharedGlass.restingLensBrush, lensCenter - corner, Size(2f * corner.x, 2f * corner.y))
        } else {
            drawRect(SharedGlass.restingLensBrush)
        }
    }
}
