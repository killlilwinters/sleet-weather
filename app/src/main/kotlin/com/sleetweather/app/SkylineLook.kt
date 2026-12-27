package com.sleetweather.app

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SceneSky

/**
 * Backlit stone, copper and windows. The higher byte of [far], [roof] and [shade] says how much of
 * the color is left at that distance; the rest is haze in the color of the sky, see [SkylineLook].
 */
internal enum class LandmarkLight(
    val far: Int, val roof: Int, val shade: Int, val ink: Int, val stone: Int, val gold: Int,
    val copper: Int, val red: Int, val lamp: Int, val snow: Int
) {
    DAY(0x643E6995, 0xC8406992.toInt(), 0xEB25496D.toInt(), 0xFF183956.toInt(), 0xFFCEE0E4.toInt(),
        0xFFFFCB73.toInt(), 0xFF4F9897.toInt(), 0xFFF06443.toInt(), 0xFFFFF3CF.toInt(), 0xFFF2FAFF.toInt()),
    DUSK(0x78695276, 0xD3594569.toInt(), 0xF0363157.toInt(), 0xFF252547.toInt(), 0xFFEAAB8D.toInt(),
        0xFFFFCB6C.toInt(), 0xFF786286.toInt(), 0xFFFF7948.toInt(), 0xFFFFEDA3.toInt(), 0xFFFFE6E0.toInt()),
    NIGHT(0x9044598A.toInt(), 0xEB253863.toInt(), 0xFF142444.toInt(), 0xFF09132E.toInt(), 0xFF7984AC.toInt(),
        0xFFFFB459.toInt(), 0xFF3B5882.toInt(), 0xFFFF6931.toInt(), 0xFFFFE799.toInt(), 0xFFA8BFEA.toInt());

    val hasLamps: Boolean get() = this != DAY

    companion object {
        /** By the same signs as the sky's own colors, so an orange sky never stands over midday walls. */
        fun of(scene: WeatherSceneState) = when {
            scene.condition == WeatherCondition.SUNSET -> DUSK
            SceneSky.isNight(scene) -> NIGHT
            else -> DAY
        }
    }
}

/** How much of the city the air hides. */
internal enum class LandmarkHaze(private val thickness: Float) {
    CLEAR(0f), RAIN(0.4f), FOG(1f);

    /** The share that is lost at a [depth] from 0, the trees, to 3, the furthest roofs, [height] of the way up. */
    fun loss(depth: Int, height: Float): Float = (0.12f + 0.16f * depth + 0.32f * (1f - height)) * thickness

    companion object {
        fun of(scene: WeatherSceneState) = when {
            scene.condition.isFog -> FOG
            SceneSky.rains(scene) -> RAIN
            else -> CLEAR
        }
    }
}

/** All that the picture of a skyline takes from the weather. Two scenes with the same look need no new picture. */
internal data class SkylineLook(val light: LandmarkLight, val haze: LandmarkHaze, val isSnowy: Boolean, val sky: Int) {
    companion object {
        /** [top] and [bottom] say where the skyline stands in the window, 0 to 1, [aspect] is the window's. */
        fun of(scene: WeatherSceneState, top: Float = 0.45f, bottom: Float = 0.55f, aspect: Float = 0.5f) = SkylineLook(
            light = LandmarkLight.of(scene),
            haze = LandmarkHaze.of(scene),
            isSnowy = SceneSky.snows(scene),
            // In steps, or every hour's sun would ask for a new picture that nobody can tell from the last
            sky = SceneSky.toneBetween(scene, top, bottom, aspect) and 0xFFF8F8F8.toInt() or 0x040404
        )
    }
}

/** [over] on [under], both opaque, with [share] of 0 to 1. */
internal fun mixColors(under: Int, over: Int, share: Float): Int {
    fun channel(shift: Int): Int {
        val from = under ushr shift and 0xFF
        return (from + ((over ushr shift and 0xFF) - from) * share + 0.5f).toInt()
    }
    return (0xFF shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
