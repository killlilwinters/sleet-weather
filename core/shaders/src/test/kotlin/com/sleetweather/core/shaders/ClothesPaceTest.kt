package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClothesPaceTest {
    /** The frames each picture gets where a frame of motion and a picture take so long, now and then a half more. */
    private fun paces(frameMs: Float, motionMs: Float, paintMs: Float, pictures: Int = 400): List<Int> {
        val pace = ClothesPace()
        return List(pictures) { n ->
            repeat(pace.each) { pace.frame(if (it == 0 && n % 9 == 4) 2 * frameMs else frameMs) }
            val slow = if (n % 11 == 7) 1.5f else 1f
            val steps = Math.round(pace.each * frameMs * 0.12f)
            pace.worked(steps, motionMs * steps / 2f * slow, paintMs * slow)
            pace.each
        }
    }

    @Test
    fun whoeverHasTheTimeGetsAPictureInEveryFrame() {
        assertEquals(1, paces(16.67f, 1.5f, 2.5f).last())
        assertEquals(1, paces(8.33f, 1.5f, 2.5f).last())
    }

    @Test
    fun aPictureThatNearlyFillsAFrameGetsTwo() {
        assertTrue(paces(16.67f, 6.5f, 8.5f).drop(20).all { it == 2 })
    }

    @Test
    fun aSlowPhoneTakesMoreAndKeepsToIt() {
        assertTrue(paces(16.67f, 8.5f, 13f).drop(60).distinct().size == 1)
        assertEquals(3, paces(16.67f, 9f, 16f).last())
    }

    @Test
    fun itNeverChangesToAndFro() {
        for (paint in 4..30) for (motion in 2..8) {
            val all = paces(16.67f, motion.toFloat(), paint.toFloat()).drop(60)
            assertTrue("$motion $paint", all.zipWithNext().count { (a, b) -> a != b } <= 1)
        }
    }
}
