package com.sleetweather.app.widget

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import com.sleetweather.core.shaders.nightClarity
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

        /**
         * A number for all of [what] that is the same in every run of the app. That of a list is not, if there
         * is anything in it that only Android or Java can tell apart, such as an enum.
         */
        fun numberOf(vararg what: Any?): Int = what.contentDeepToString().hashCode()

        /** Changes when the light on the water does visibly: fast while the sun or moon is low, slowly above, and not at night. */
        fun lightStep(light: SeaLight): List<Int> {
            val height = light.elevationDeg.coerceIn(BELOW_ALL_DEG, 90f)
            val step = if (height < LOW_DEG) height / 2f else LOW_DEG / 2f + (height - LOW_DEG) / 10f
            return listOf(if (light.isMoon) 1 else 0, step.roundToInt(), (light.strength * 5f).roundToInt())
        }

        /** Changes when there are visibly more or fewer stars over the sea: with the clouds, and never by day. */
        fun starStep(scene: WeatherSceneState): Int = (nightClarity(scene) * STAR_STEPS).roundToInt()

        private const val STAR_STEPS = 3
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

    /** It shows nothing any more, and gets back the film it had, with the words of now, until the new one is ready. */
    OLD_WATER,

    /** It has nothing that moves, and says that its film is being made. */
    SIGN;

    companion object {
        /**
         * @param isReady the wanted film is there, made just now or kept on disk.
         * @param hasWater there is one of older weather on disk that fits the widget.
         */
        fun of(shown: FilmStamp?, wanted: FilmStamp, isReady: Boolean, hasWater: Boolean): FilmPlan = when {
            shown == wanted -> DONE
            isReady -> SHOW
            shown?.place == wanted.place -> GO_ON
            hasWater -> OLD_WATER
            else -> SIGN
        }
    }
}
