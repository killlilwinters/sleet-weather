package com.sleetweather.app.wallpaper

import android.app.WallpaperColors
import android.graphics.Color
import com.sleetweather.core.shaders.SceneSky

/** What the launcher is told about the colors of a wallpaper, for its own text and for those of the phone. */
internal class WallpaperTones(val kind: Kind, private val top: Int, private val middle: Int, private val bottom: Int) {
    /** While this stays, the phone is told of no other colors. */
    data class Kind(val sky: Int, val isNight: Boolean, val hasSea: Boolean, val isBright: Boolean)

    val colors: WallpaperColors
        get() = WallpaperColors(
            Color.valueOf(middle), Color.valueOf(top), Color.valueOf(bottom),
            if (kind.isBright) WallpaperColors.HINT_SUPPORTS_DARK_TEXT else 0
        )

    companion object {
        /** Black letters can be read on it better than white ones, with some room for the darker dots of the dither. */
        private const val BRIGHT_FROM = 0.40f

        /** [sea] is the color of the water at the foot of it, or 0. */
        fun of(content: WallpaperContent, sea: Int = 0): WallpaperTones {
            val scene = content.scene
            fun tone(top: Float, bottom: Float) = SceneSky.toneBetween(scene, top, bottom, aspect = 0.5f)
            val tones = listOf(tone(0f, 0.3f), tone(0.3f, 0.7f), if (sea != 0) sea else tone(0.7f, 1f))
            return WallpaperTones(
                Kind(SceneSky.kindOf(scene), SceneSky.isNight(scene), hasSea = sea != 0, isBright = tones.all { isBright(it) }),
                tones[0], tones[1], tones[2]
            )
        }

        /** Whether dark text is easier to read on all of [argb] than white. */
        fun isBright(argb: Int): Boolean = luminance(argb) >= BRIGHT_FROM

        private fun luminance(argb: Int): Float {
            fun linear(channel: Int): Float {
                val c = (channel and 0xFF) / 255f
                return if (c <= 0.04045f) c / 12.92f else Math.pow((c + 0.055) / 1.055, 2.4).toFloat()
            }
            return 0.2126f * linear(argb shr 16) + 0.7152f * linear(argb shr 8) + 0.0722f * linear(argb)
        }
    }
}
