package com.sleetweather.core.shaders.windtree

import kotlin.math.abs

/**
 * Which moments of the tree are kept, by the step of the simulation at which each was painted. A picture that is blurred
 * needs some of the past, and finds them here instead of painting them again.
 */
internal class MomentSteps(many: Int) {
    private val steps = LongArray(many) { NEVER }

    fun forget() = steps.fill(NEVER)

    /** The place of one that was painted at about this [step], or -1. */
    fun at(step: Long): Int {
        var best = -1
        for (k in steps.indices) if (abs(steps[k] - step) <= NEARLY && (best < 0 || isNearer(steps[k], steps[best], step))) best = k
        return best
    }

    // Of two that are equally near always the later one, or a picture would change with every other step
    private fun isNearer(a: Long, b: Long, step: Long) = abs(a - step) < abs(b - step) || abs(a - step) == abs(b - step) && a > b

    /**
     * The place for the one of this [step]: that of one too old by [now], or else the one without which the others still lie
     * the most evenly in time.
     */
    fun roomFor(step: Long, now: Long, isUsed: (Int) -> Boolean): Int {
        var best = -1
        var least = Long.MAX_VALUE
        for (k in steps.indices) if (!isUsed(k)) {
            val room = when {
                steps[k] == step -> -2
                now - steps[k] !in 0..OLDEST -> -1
                else -> (steps.filter { it > steps[k] && it <= now }.minOrNull() ?: now) - (steps.filter { it < steps[k] && it >= now - OLDEST }.maxOrNull() ?: (now - OLDEST))
            }
            if (room < least) {
                least = room
                best = k
            }
        }
        steps[best] = step
        return best
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 2

        /** A moment may be so many steps beside the right one: in that time hardly anything moves by a cell. */
        const val NEARLY = 2L
        private const val OLDEST = Past.STEPS + NEARLY
    }
}
