package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturePaceTest {
    private val pace = PicturePace().apply { isOnGpu = true }
    private var now = 0L

    /** Frames of a screen with 60 a second, in each of which a picture is due that is late with this [share]. */
    private fun run(seconds: Int, share: Float): Int {
        var slow = 0
        for (n in 1..seconds * 60) {
            now += 16_666_667L
            pace.frame(now, 16.67f)
            pace.worked(2, 2f, 3f)
            pace.due(isInTime = (n * share).toInt() == ((n - 1) * share).toInt())
            if (pace.each > 1) slow++
        }
        return slow
    }

    @Test
    fun aPictureForEveryFrameWhereThatCanBeHeld() {
        run(2, 0f)
        assertEquals(1, pace.each)
        assertEquals(0, run(60, 0f))
    }

    @Test
    fun aFewLatePicturesChangeNothing() {
        run(2, 0f)
        assertEquals(0, run(60, 0.25f))
    }

    @Test
    fun aGpuThatIsMostlyLateGetsTwoFramesAndIsAskedAgainEverLessOften() {
        run(2, 0f)
        val first = run(20, 0.9f)
        assertTrue("$first", first in 500..1200)
        // Ten seconds, twenty, forty: after some minutes it is hardly ever asked
        run(120, 0.9f)
        val later = run(60, 0.9f)
        assertTrue("$later", later > 3400)
    }

    /** A phone with little to do is slow on purpose, and would be as fast as it has to be. */
    @Test
    fun howLongTheWorkTakesSaysNothingWhileItComesInTime() {
        for (n in 1..600) {
            now += 16_666_667L
            pace.frame(now, 16.67f)
            pace.worked(2, 6f, 11f)
            pace.due(isInTime = true)
        }
        assertEquals(1, pace.each)
    }

    @Test
    fun withoutAGpuItGoesByTheWork() {
        pace.isOnGpu = false
        for (n in 1..200) {
            now += 16_666_667L
            pace.frame(now, 16.67f)
            pace.worked(2, 3f, 17f)
        }
        assertEquals(2, pace.each)
    }
}
