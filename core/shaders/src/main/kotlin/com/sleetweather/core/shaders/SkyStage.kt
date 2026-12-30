package com.sleetweather.core.shaders

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState

/**
 * How far the sky is on its way from one weather to another in the same place, for what stands
 * before it and changes with it. Written on the sky's ticks and only while something changes, so
 * reading it while drawing costs nothing at rest.
 */
@Stable
class SkyStage internal constructor() {
    /** The weather the sky has or is changing to; null while pages move and it is between two cities. */
    var goal by mutableStateOf<WeatherSceneState?>(null)
        private set

    /** How much of the light and the clouds is the new weather's. */
    var look by mutableFloatStateOf(1f)
        private set

    /** How much of the old weather's snow still lies, and how much of the new one's lies already. */
    var oldSnow by mutableFloatStateOf(0f)
        private set
    var newSnow by mutableFloatStateOf(1f)
        private set

    /** False once the sky is simply that of [goal]. */
    var isChanging by mutableStateOf(false)
        private set

    internal fun show(goal: WeatherSceneState?, isChanging: Boolean, look: Float = 1f, oldSnow: Float = 1f, newSnow: Float = 1f) {
        this.goal = goal
        this.look = look
        this.oldSnow = oldSnow
        this.newSnow = newSnow
        this.isChanging = isChanging
    }
}

/** What the sky makes of a scene, for whatever has to look right in front of it. */
object SceneSky {
    /** It really snows or rains: a weather code with next to nothing falling leaves the sky empty. */
    fun snows(scene: WeatherSceneState): Boolean = scene.condition.isSnow && scene.precipIntensity > SkyDirector.PRECIP_SEEN
    fun rains(scene: WeatherSceneState): Boolean =
        (scene.condition.isStorm || scene.condition == WeatherCondition.HEAVY_RAIN) && scene.precipIntensity > SkyDirector.PRECIP_SEEN

    /** The moon's sky and not the sun's. */
    fun isNight(scene: WeatherSceneState): Boolean = SkyDisc.isMoon(scene)

    /** Which of the few sets of tones it is drawn in. While that is the same, it is the same kind of picture. */
    fun kindOf(scene: WeatherSceneState): Int = SkyRamp.kindOf(scene.condition)

    /**
     * The mean color of the sky between two heights, 0 at the top of the window and 1 at its foot,
     * without sun, stars and whatever falls. For a window with [aspect] = width / height.
     */
    fun toneBetween(scene: WeatherSceneState, top: Float, bottom: Float, aspect: Float): Int {
        val columns = (SAMPLED_ROWS * aspect).toInt().coerceAtLeast(8)
        val from = (top * SAMPLED_ROWS).toInt().coerceIn(0, SAMPLED_ROWS - 1)
        val to = (bottom * SAMPLED_ROWS).toInt().coerceIn(from + 1, SAMPLED_ROWS)
        val calm = IntArray(columns * to)
        StillSky.paint(scene, StillSkyView(columns, to, SAMPLED_ROWS, hasDisc = false), calm)
        var r = 0
        var g = 0
        var b = 0
        for (i in from * columns until to * columns) {
            r += calm[i] shr 16 and 0xFF
            g += calm[i] shr 8 and 0xFF
            b += calm[i] and 0xFF
        }
        val n = (to - from) * columns
        return (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or (b / n)
    }

    /** Enough for every step of the dither to be in the mean. */
    private const val SAMPLED_ROWS = 64
}
