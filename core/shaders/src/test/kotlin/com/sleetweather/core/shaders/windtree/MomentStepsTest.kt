package com.sleetweather.core.shaders.windtree

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class MomentStepsTest {
    /** Goes on by [strides] over and over, as the app does, and counts what has to be painted for each picture. */
    private fun painted(vararg strides: Int): List<Int> {
        val kept = MomentSteps(Past.STEPS / 2 + 1)
        val at = HashMap<Int, Long>()
        var now = 1000L
        return (0 until 60).map { n ->
            now += strides[n % strides.size]
            val used = ArrayList<Int>()
            (0 until ThroughCrown.MOMENTS).count { m ->
                val step = now - m * Past.STEPS / 2
                val old = if (m > 0) kept.at(step) else -1
                val place = if (old >= 0) old else kept.roomFor(step, now) { it in used }.also { at[it] = step }
                assertTrue("one place for two moments", place !in used)
                assertTrue("$n: ${at[place]} for $step", abs(at.getValue(place) - step) <= MomentSteps.NEARLY)
                used += place
                old < 0
            }
        }
    }

    @Test
    fun onceItRunsEachPictureOnlyPaintsTheNewMoment() {
        for (strides in listOf(intArrayOf(2), intArrayOf(1), intArrayOf(1, 2), intArrayOf(3, 1, 2), intArrayOf(4))) {
            val all = painted(*strides)
            assertEquals(3, all.first())
            assertEquals("by ${strides.toList()}", 1, all.drop(8).max())
        }
    }

    @Test
    fun afterAPauseNothingOldIsUsed() {
        val kept = MomentSteps(3)
        kept.roomFor(10, 10) { false }
        assertEquals(-1, kept.at(1000))
        assertTrue(kept.at(11) >= 0)
        kept.forget()
        assertEquals(-1, kept.at(11))
    }

    @Test
    fun ofTwoEquallyNearItIsAlwaysTheLaterOne() {
        val kept = MomentSteps(3)
        kept.roomFor(4, 10) { false }
        val later = kept.roomFor(6, 10) { false }
        kept.roomFor(10, 10) { false }
        assertEquals(later, kept.at(5))
    }
}
