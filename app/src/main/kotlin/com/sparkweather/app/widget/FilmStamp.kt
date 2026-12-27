package com.sparkweather.app.widget

import com.sparkweather.core.shaders.SeaLight
import kotlin.math.roundToInt

/**
 * What the film on a widget was made of. Making one takes seconds, and widgets are redrawn on several
 * occasions that often come together, so a film that is still right is not made again.
 *
 * @param place the phone's start, the version of the app and the sizes: when they change, the widget shows no film any more.
 * @param content everything else it depends on.
 */
internal data class FilmStamp(val place: Int, val content: Int) {
    fun encode() = "$place $content"

    companion object {
        fun decode(stored: String?): FilmStamp? {
            val parts = stored?.split(' ')?.takeIf { it.size == 2 } ?: return null
            return FilmStamp(parts[0].toIntOrNull() ?: return null, parts[1].toIntOrNull() ?: return null)
        }

        /** Changes when the light on the water does visibly: fast while the sun or moon is low, slowly above, and not at night. */
        fun lightStep(light: SeaLight): List<Int> {
            val height = light.elevationDeg.coerceIn(BELOW_ALL_DEG, 90f)
            val step = if (height < LOW_DEG) height / 2f else LOW_DEG / 2f + (height - LOW_DEG) / 10f
            return listOf(if (light.isMoon) 1 else 0, step.roundToInt(), (light.strength * 5f).roundToInt())
        }

        private const val BELOW_ALL_DEG = -14f
        private const val LOW_DEG = 14f
    }
}

/** What to do with a widget that is to move. */
internal enum class FilmPlan {
    /** It shows the right film already. */
    DONE,

    /** Its film is ready and only has to be handed over. */
    SHOW,

    /** It goes on with the film it has, although that is of older weather, until the new one is ready. */
    GO_ON,

    /** It shows a still picture meanwhile. Nobody has asked for anything, so nothing is said about it. */
    STILL,

    /** The same with the sign that its film is being made, as the user has just placed or resized it and waits. */
    SIGN;

    companion object {
        fun of(shown: FilmStamp?, wanted: FilmStamp, isReady: Boolean, isAwaited: Boolean): FilmPlan = when {
            shown == wanted -> DONE
            isReady -> SHOW
            shown?.place == wanted.place -> GO_ON
            isAwaited -> SIGN
            else -> STILL
        }

        /**
         * Whether somebody has resized the widget since it was drawn last. Nothing else changes its sizes:
         * not the start of the phone, nor an update of the app. One that was never drawn says nothing.
         */
        fun isResized(before: Int?, now: Int): Boolean = before != null && before != now
    }
}
