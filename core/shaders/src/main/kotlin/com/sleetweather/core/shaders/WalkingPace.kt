package com.sleetweather.core.shaders

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * How fast whoever holds the phone walks, from what each step does to it. No permission is needed for
 * that, as there would be for Android's step counter.
 *
 * A body rises and falls once with each step, so the phone is pushed up and let down in an even beat.
 * Only that beat counts, and its rate gives the speed: people take quicker steps when they walk
 * faster. The push itself is never added up to a speed, which would drift away within seconds and
 * take every bend of a tram for a walk. So the worst that a false beat can do is a walking pace, and
 * it is gone a second after the beat is.
 *
 * What is not walking: a shaken phone goes sideways or turns more than it goes up and down, or its
 * beat is too fast; a car and a tram shake without any beat; and one step more or less is none.
 */
internal class WalkingPace {
    /** m/s, never below 0. */
    var speed = 0f
        private set

    private var fast = 0f
    private var slow = 0f
    private var crest = 0f
    private var trough = 0f
    private var upEnergy = 0f
    private var sideEnergy = 0f
    private var turning = 0f

    /** Seconds between the latest steps, and how many of them are known. */
    private val beats = FloatArray(BEATS)
    private var count = 0
    private var next = 0
    private var sinceStep = 10f
    private var push = 0f

    /**
     * One word of the sensor, [dt] seconds after the last: how hard the phone is pushed [up] and
     * [side]ways, m/s² without gravity, and how fast it turns, rad/s.
     */
    fun hear(dt: Float, up: Float, side: Float, turn: Float) {
        if (dt <= 0f) return
        if (dt > LONGEST_GAP_S) return reset()
        val before = fast - slow
        fast += (up - fast) * (1f - exp(-dt / FAST_S))
        slow += (up - slow) * (1f - exp(-dt / SLOW_S))
        val lately = 1f - exp(-dt / LATELY_S)
        upEnergy += (up * up - upEnergy) * lately
        sideEnergy += (side * side - sideEnergy) * lately
        turning += (turn - turning) * lately
        sinceStep += dt

        val now = fast - slow
        crest = max(crest, now)
        trough = min(trough, now)
        if (before <= 0f && now > 0f) {
            if (crest > LEAST_PUSH && trough < -LEAST_PUSH) step(crest - trough)
            crest = 0f
            trough = 0f
        }
        if (sinceStep > LONGEST_BEAT_S) count = 0
    }

    private fun step(swing: Float) {
        push = if (count == 0) swing else push + (swing - push) * 0.3f
        if (sinceStep in SHORTEST_BEAT_S..LONGEST_BEAT_S) {
            beats[next] = sinceStep
            next = (next + 1) % BEATS
            count = min(count + 1, BEATS)
        } else {
            count = 0
        }
        sinceStep = 0f
    }

    /** Moves [speed] on by [dt] seconds. Called once a frame, also while no sensor speaks. */
    fun advance(dt: Float) {
        val goal = if (isWalking()) paceOf(beat(), push) else 0f
        speed += (goal - speed) * (1f - exp(-dt / (if (goal > speed) SETS_OFF_S else STOPS_S)))
        if (goal == 0f && speed < 0.01f) speed = 0f
    }

    private fun beat(): Float {
        var sum = 0f
        for (b in beats) sum += b
        return sum / BEATS
    }

    private fun isWalking(): Boolean {
        if (count < BEATS || push > MOST_SWING || turning > MOST_TURN) return false
        if (sideEnergy > upEnergy * MOST_SIDEWAYS) return false
        val mean = beat()
        for (b in beats) if (abs(b - mean) > UNEVEN * mean) return false
        return sinceStep < mean * MISSED
    }

    fun reset() {
        count = 0
        sinceStep = 10f
        fast = 0f
        slow = 0f
        crest = 0f
        trough = 0f
        upEnergy = 0f
        sideEnergy = 0f
        turning = 0f
    }

    companion object {
        /** A stroll has 1.5 steps a second and a walk 1.8 to 2; runners take fewer than 3.1. */
        private const val SHORTEST_BEAT_S = 0.32f
        private const val LONGEST_BEAT_S = 0.95f

        /** So many steps in an even beat are a walk. Lifting the phone or sitting down has one or two. */
        private const val BEATS = 4
        private const val UNEVEN = 0.2f
        private const val MISSED = 1.7f

        /** A step pushes a phone in the hand by more than this, m/s², and from crest to trough by less than that. */
        private const val LEAST_PUSH = 0.35f
        private const val MOST_SWING = 22f

        /** Of the pushes, the share across to that up, squared; and the turning of a hand that shakes, rad/s. */
        private const val MOST_SIDEWAYS = 2f
        private const val MOST_TURN = 1.6f

        private const val FAST_S = 0.05f
        private const val SLOW_S = 0.7f
        private const val LATELY_S = 1f
        private const val LONGEST_GAP_S = 0.5f
        private const val SETS_OFF_S = 0.7f
        private const val STOPS_S = 0.45f

        private const val FASTEST = 3.2f

        /** m/s for steps [beat] seconds apart. Running pushes far harder, and each step carries further. */
        fun paceOf(beat: Float, swing: Float): Float =
            (0.9f / beat - 0.25f + 1.2f * SkyMath.smoothstep(10f, 18f, swing)).coerceIn(0.5f, FASTEST)
    }
}
