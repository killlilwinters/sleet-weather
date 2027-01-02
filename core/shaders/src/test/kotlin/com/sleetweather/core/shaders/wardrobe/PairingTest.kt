package com.sleetweather.core.shaders.wardrobe

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val random = Random(7)
    private val a = IntArray(3000) { random.nextInt(400) }
    private val b = IntArray(a.size) { (a[it] + 1 + random.nextInt(398)) % 400 }
    private val pairing = Pairing.of(a, b)

    @Test
    fun eachThreadComesOnce() = assertEquals(a.indices.toList(), pairing.order.sorted())

    @Test
    fun whoeverSharesAPointKeepsItsTurn() {
        val turn = IntArray(a.size)
        pairing.order.forEachIndexed { n, k -> turn[k] = n }
        val last = IntArray(400) { -1 }
        for (k in a.indices) for (p in intArrayOf(a[k], b[k])) {
            if (last[p] >= 0) assertTrue("$k before ${last[p]}", turn[k] > turn[last[p]])
            last[p] = k
        }
    }

    @Test
    fun twoAndTwoHaveNoPointInCommon() {
        for (n in 0 until pairing.paired step 2) {
            val k = pairing.order[n]
            val l = pairing.order[n + 1]
            assertEquals("$k and $l", 4, setOf(a[k], b[k], a[l], b[l]).size)
        }
    }

    @Test
    fun hardlyAnyIsLeftAlone() {
        val coat = Clothes(Outfit(WornTop.COAT, hasScarf = true)).room.cloths
        for (cloth in coat) assertTrue("${cloth.links.paired} of ${cloth.links.pulls.size}", cloth.links.paired > cloth.links.pulls.size * 0.98f)
    }

    /** One long row has no pairs. */
    @Test
    fun aRowGoesOneByOne() {
        val row = Pairing.of(IntArray(50) { it }, IntArray(50) { it + 1 })
        assertEquals((0 until 50).toList(), row.order.toList())
        assertEquals(0, row.paired)
    }
}
