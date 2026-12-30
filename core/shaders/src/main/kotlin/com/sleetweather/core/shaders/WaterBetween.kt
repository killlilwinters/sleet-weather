package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyMath.mix
import kotlin.math.pow

/** The light on a sea that has pictures for two skies, while the sky is on its way from one to the other. */
internal class WaterBetween {
    private val atRest = SkyFrame()
    private val old = FloatArray(3)
    private val new = FloatArray(3)

    /**
     * How [sky] differs from what is between the pictures of [from] and [to] with [share] of the way done: a factor
     * each for red, green and blue, into [out]. Between night and a grey morning the sky is red for a moment, and then
     * the water is too. At either end all of them are 1.
     */
    fun light(sky: SkyFrame, from: WeatherSceneState, to: WeatherSceneState, share: Float, out: FloatArray) {
        atRest.apply { set(from) }.meanTone(old)
        atRest.apply { set(to) }.meanTone(new)
        sky.meanTone(out)
        for (k in 0..2) out[k] = (out[k] / mix(old[k], new[k], share).coerceAtLeast(0.004f)).pow(MIRRORED).coerceIn(DARKEST, BRIGHTEST)
    }

    private companion object {
        /** Water has a color of its own beside that of the sky it mirrors, and keeps its dark and its bright spots. */
        const val MIRRORED = 0.6f
        const val DARKEST = 0.6f
        const val BRIGHTEST = 2.4f
    }
}
