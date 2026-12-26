package com.sparkweather.core.shaders

import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterBrushesTest {
    private fun brushes(helpers: Int) = WaterBrushes(helpers) { name, work -> Thread(work, name).apply { isDaemon = true }.start() }

    private class Counted(val bands: Int) : WaterBrushes.Picture {
        val painted = AtomicIntegerArray(bands)
        val finished = AtomicInteger()
        val hands = AtomicIntegerArray(8)

        override fun paint(band: Int, hand: Int) {
            assertEquals("one hand is on two bands at once", 1, hands.incrementAndGet(hand))
            painted.incrementAndGet(band)
            hands.decrementAndGet(hand)
        }

        override fun finish() {
            for (band in 0 until bands) assertEquals(1, painted.get(band))
            finished.incrementAndGet()
        }
    }

    @Test
    fun `every band of every picture is painted once`() {
        for (helpers in 0..3) {
            val brushes = brushes(helpers)
            val pictures = List(4000) { Counted(1 + it * 7 % 31) }
            for ((i, picture) in pictures.withIndex()) {
                // The one before is done when the next one is begun
                brushes.begin(picture, picture.bands)
                if (i > 0) assertEquals(1, pictures[i - 1].finished.get())
                if (i % 3 == 0) brushes.lendHand()
            }
            brushes.finish()
            for (picture in pictures) {
                assertEquals(1, picture.finished.get())
                for (band in 0 until picture.bands) assertEquals(1, picture.painted.get(band))
            }
            assertTrue("there is nothing left to do", !brushes.lendHand())
        }
    }

    @Test
    fun `helpers finish a picture by themselves`() {
        val brushes = brushes(2)
        val picture = Counted(20)
        brushes.begin(picture, picture.bands)
        val until = System.nanoTime() + 5_000_000_000L
        while (picture.finished.get() == 0 && System.nanoTime() < until) Thread.sleep(1)
        assertEquals(1, picture.finished.get())
    }
}
