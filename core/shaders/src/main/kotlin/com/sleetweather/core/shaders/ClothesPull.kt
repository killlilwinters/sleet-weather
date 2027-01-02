package com.sleetweather.core.shaders

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.tanh

/**
 * What pulls at the clothes in a card, in g, from how the phone is held and moved: [x] to the right of the
 * picture, [y] down it and [z] out of the glass. A phone that is pushed to the right leaves its clothes
 * behind, to the left.
 *
 * A hand is never quite still. Once the pull has settled it stays as it is until the phone is really held
 * another way, so that the clothes come to rest in a hand too.
 */
internal class ClothesPull {
    var x = 0f
        private set
    var y = 1f
        private set
    var z = 0f
        private set

    private var joltX = 0f
    private var joltY = 0f
    private var leanX = 0f
    private var leanY = 1f
    private var leanZ = 0f
    private var isTurning = false
    private var nearFor = 0f
    private var silentFor = 0f

    /** Whether it goes on changing, or would if it were asked. */
    val isBusy: Boolean get() = isTurning || joltX != 0f || joltY != 0f

    fun advance(dt: Float, down: ScreenGravity.Down?, push: ScreenGravity.Push?) {
        // A sensor that has just been turned on says nothing for a moment. Nobody has put the phone upright for that
        silentFor = if (down != null) 0f else silentFor + (if (dt > 0f) dt else SPEAKS_S / 2f)
        if (down == null && silentFor < SPEAKS_S) advance(dt, leanX, leanY, leanZ, push?.x ?: 0f, push?.y ?: 0f)
        else advance(dt, down?.x ?: 0f, down?.y ?: 1f, down?.z ?: 0f, push?.x ?: 0f, push?.y ?: 0f)
    }

    fun advance(dt: Float, downX: Float, downY: Float, downZ: Float, pushX: Float, pushY: Float) {
        val away = abs(downX - leanX) + abs(downY - leanY) + abs(downZ - leanZ)
        // It has arrived once it has been near for a while: a sensor never says the same twice
        nearFor = if (away < TREMBLES / 2f) nearFor + dt else 0f
        isTurning = away > TREMBLES || isTurning && nearFor < ARRIVES_S
        if (isTurning) {
            val near = 1f - exp(-dt / LEANS_S)
            leanX += (downX - leanX) * near
            leanY += (downY - leanY) * near
            leanZ += (downZ - leanZ) * near
        }
        val near = 1f - exp(-dt / JOLTS_S)
        joltX = eased(joltX, soft(pushX), near)
        joltY = eased(joltY, soft(pushY), near)
        x = leanX - joltX
        y = leanY - joltY
        z = leanZ
    }

    private fun eased(from: Float, to: Float, near: Float): Float = (from + (to - from) * near).let { if (to == 0f && abs(it) < NOTHING) 0f else it }

    /** Nothing for a hand that trembles, all of a swerve, and never more than [MOST]. */
    private fun soft(push: Float): Float = sign(push) * MOST * tanh((abs(push) - STILL_PUSH).coerceAtLeast(0f) / MOST)

    private companion object {
        /** All three axes together: about two degrees. */
        const val TREMBLES = 0.04f
        const val ARRIVES_S = 0.25f
        const val LEANS_S = 0.05f

        /** Silent for longer, nobody knows how the phone is held. */
        const val SPEAKS_S = 0.4f

        /** Seconds: shorter than any shake, longer than the steps of the sensor. */
        const val JOLTS_S = 0.02f
        const val STILL_PUSH = 0.05f
        const val NOTHING = 0.004f

        /** The hardest shake counts as so many g. What is on a hanger would be thrown off by more. */
        const val MOST = 2.4f
    }
}

/**
 * Decides which bumps of loose things are felt. Two shoes that come down give a dozen of them within a
 * moment: after a hard one the hand feels a softer one only a while later, as with real ones.
 */
internal class BumpGate {
    private var lastMs = Long.MIN_VALUE / 2
    private var last = 0f

    /** True if a bump of [strength], 0..1, at [nowMs] is to be felt. */
    fun allows(nowMs: Long, strength: Float): Boolean {
        if (strength < LEAST) return false
        val since = nowMs - lastMs
        if (since < GAP_MS || strength < last * exp(-since / FADES_MS)) return false
        lastMs = nowMs
        last = strength
        return true
    }

    companion object {
        /** Below this a shoe only shifts its weight. */
        const val LEAST = 0.04f
        const val GAP_MS = 80L
        private const val FADES_MS = 220f

        /** kg m/s: a shoe that falls from the height of a hand onto its floor. */
        const val HARDEST = 0.55f

        fun strengthOf(push: Float): Float = (push / HARDEST).coerceIn(0f, 1f)
    }
}
