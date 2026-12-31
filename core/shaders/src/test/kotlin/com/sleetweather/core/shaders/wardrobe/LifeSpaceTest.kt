package com.sleetweather.core.shaders.wardrobe

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LifeSpaceTest {
    private fun paint(clothes: Clothes, columns: Int, rows: Int, fine: Int): IntArray {
        clothes.shape(171f, 171f, rows / PER_DP)
        clothes.settle(120)
        clothes.picture(columns, rows, PER_DP, fine)
        return IntArray(columns * rows).also { clothes.paint(RoomLight(1f, 1f, 1f, 1f), it) }
    }

    /** Pages share it, so nothing of one page's clothes may ever be seen in another's. */
    @Test
    fun clothesThatShareTheirSpaceLookAsIfTheyHadTheirOwn() {
        val coat = Outfit(top = WornTop.COAT)
        val shirt = Outfit(top = WornTop.TSHIRT)
        val space = LifeSpace()
        val a = Clothes(coat, 0, space)
        val b = Clothes(shirt, 2, space)
        val aloneA = Clothes(coat)
        val aloneB = Clothes(shirt)
        repeat(2) {
            assertArrayEquals(paint(aloneA, 120, 250, 2), paint(a, 120, 250, 2))
            assertArrayEquals(paint(aloneB, 120, 120, 2), paint(b, 120, 120, 2))
        }
        b.close()
    }

    @Test
    fun itGrowsInStepsAndIsGivenBackWithItsLastUser() {
        val space = LifeSpace()
        space.open()
        space.open()
        space.fit(100_000)
        val first = space.depth
        space.fit(100_001)
        assertSame(first, space.depth)
        space.fit(50)
        assertSame(first, space.depth)
        space.close()
        assertSame(first, space.depth)
        space.close()
        assertEquals(0, space.size)
        assertEquals(0, space.depth.size)
        assertEquals(0, space.cells.size)
    }

    private companion object {
        const val PER_DP = 0.7f
    }
}
