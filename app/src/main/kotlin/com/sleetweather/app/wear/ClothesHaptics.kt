package com.sleetweather.app.wear

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.VibratorManager
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.sleetweather.app.HapticMeans
import kotlin.math.roundToInt

/**
 * Off: a card never vibrates by itself, however alive it is, as there may be many of them on a page. The
 * code stays, as the maintainer has not given up on it: true brings the knocks back.
 */
internal const val CLOTHES_ARE_FELT = false

internal fun notFelt(@Suppress("UNUSED_PARAMETER") strength: Float) = Unit

/**
 * What a shoe feels like that hits the floor or a wall of its card: a dull knock, and a light tick if it
 * only touches. The effects are made once, for a few strengths, so nothing is allocated while shoes tumble.
 */
internal class ClothesHaptics(context: Context, private val view: View) {
    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    private val attributes = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
    private val means = HapticMeans.of(vibrator, Composition.PRIMITIVE_TICK)
    private val hasThud = vibrator?.areAllPrimitivesSupported(Composition.PRIMITIVE_THUD) == true

    private val bumps: List<VibrationEffect> = when (means) {
        HapticMeans.NONE -> emptyList()
        HapticMeans.PRIMITIVES -> List(LEVELS) { level ->
            val strength = strengthAt(level)
            VibrationEffect.startComposition().addPrimitive(Composition.PRIMITIVE_TICK, strength).apply {
                // Only a hard one has a body behind its edge
                if (hasThud && strength > HARD) addPrimitive(Composition.PRIMITIVE_THUD, (strength - HARD) * THUD)
            }.compose()
        }
        HapticMeans.AMPLITUDES -> List(LEVELS) { VibrationEffect.createOneShot(PULSE_MS + it, (strengthAt(it) * PULSE_MOST * 255f).roundToInt().coerceIn(1, 255)) }
        // Strength is time where a motor is only on or off, and a light touch is nothing then
        HapticMeans.ON_OFF -> List(LEVELS) { VibrationEffect.createOneShot(SHORTEST_MS + it * LONGER_MS, VibrationEffect.DEFAULT_AMPLITUDE) }
    }

    /** [strength] from 0 to 1. */
    fun bump(strength: Float) {
        // What Vibrations in Settings turns off
        if (bumps.isEmpty() || !view.isHapticFeedbackEnabled) return
        if (means == HapticMeans.ON_OFF && strength < HARD) return
        vibrator?.vibrate(bumps[(strength * LEVELS).toInt().coerceIn(0, LEVELS - 1)], attributes)
    }

    private fun strengthAt(level: Int): Float = LIGHTEST + (1f - LIGHTEST) * level / (LEVELS - 1)

    private companion object {
        const val LEVELS = 8
        const val LIGHTEST = 0.15f
        const val HARD = 0.45f
        const val THUD = 0.9f
        const val PULSE_MS = 9L
        const val PULSE_MOST = 0.8f
        const val SHORTEST_MS = 4L
        const val LONGER_MS = 1L
    }
}

@Composable
internal fun rememberClothesHaptics(): ClothesHaptics {
    val view = LocalView.current
    return remember(view) { ClothesHaptics(view.context, view) }
}
