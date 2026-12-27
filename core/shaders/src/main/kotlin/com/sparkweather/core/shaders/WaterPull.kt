package com.sparkweather.core.shaders

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * What pulls at the water of a [WaterTank], from how the phone is held and moved, in units of
 * [WaterTank.GRAVITY]: [x] to the right of the picture and [y] down it.
 *
 * The tank is flat, so there is no way for its water to run towards the viewer. On a table, where all
 * of the pull goes through the glass, it lies as in a phone held upright, and it changes to the upper
 * edge only when the phone really is upside down. Being moved counts the other way round: pushed to
 * the right, the phone leaves its water behind, to the left.
 */
class WaterPull {
    var x = 0f
        private set
    var y = 1f
        private set

    private var lean = 0f
    private var joltX = 0f
    private var joltY = 0f

    /** 1 with the lower edge down, -1 upside down, and all between on the way. */
    private var side = 1f
    private var isOver = false

    fun advance(dt: Float, down: ScreenGravity.Down?, push: ScreenGravity.Push?) {
        val toLean = (down?.x ?: 0f).coerceIn(-1f, 1f)
        val toDown = down?.y ?: 1f
        isOver = if (isOver) toDown < BACK_AT else toDown < OVER_AT
        lean += (toLean - lean) * (1f - exp(-dt / LEANS_S))
        val turn = dt / TURNS_S * 2f
        side += ((if (isOver) -1f else 1f) - side).coerceIn(-turn, turn)
        val near = 1f - exp(-dt / JOLTS_S)
        joltX += (soft(push?.x ?: 0f, MOST_ACROSS) - joltX) * near
        joltY += (soft(push?.y ?: 0f, MOST_ALONG) - joltY) * near
        x = lean - joltX
        y = side * sqrt(1f - min(lean * lean, 1f)) - joltY
    }

    /** Nothing for a hand that trembles, nearly all of a swerve, and never more than [most]. */
    private fun soft(push: Float, most: Float): Float {
        val felt = (abs(push) - TREMBLES).coerceAtLeast(0f) * SHARE
        return sign(push) * most * tanh(felt / most)
    }

    private companion object {
        /** The phone is upside down once this much of the pull goes to its upper edge, and no longer below the other. */
        const val OVER_AT = -0.45f
        const val BACK_AT = -0.2f
        const val TURNS_S = 0.4f
        const val LEANS_S = 0.05f

        /** Seconds: shorter than any swerve, longer than the steps of the sensor. */
        const val JOLTS_S = 0.03f

        /** In g. A tank as large as this one seems is not swung as far as a phone is, so less than all of it counts. */
        const val TREMBLES = 0.04f
        const val SHARE = 0.75f
        const val MOST_ACROSS = 0.9f
        const val MOST_ALONG = 0.6f
    }
}
