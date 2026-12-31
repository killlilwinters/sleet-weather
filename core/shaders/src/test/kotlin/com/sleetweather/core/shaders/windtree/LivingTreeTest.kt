package com.sleetweather.core.shaders.windtree

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** The tree stands, bends and swings as one of wood does. */
class LivingTreeTest {
    /** How far the twigs are carried off, m on average: to the east, up and to the viewer. */
    private fun carried(tree: LivingTree): FloatArray {
        val out = FloatArray(3)
        val still = LivingTree(TreeWind(0f, null, 0f), tree.foliage)
        for (t in 0 until tree.twigs.count) {
            val l = tree.wood.twigLength[t]
            out[0] += tree.twigs.x[t] + tree.twigs.dirX[t] * l - still.twigs.x[t] - still.twigs.dirX[t] * l
            out[1] += tree.twigs.y[t] + tree.twigs.dirY[t] * l - still.twigs.y[t] - still.twigs.dirY[t] * l
            out[2] += tree.twigs.z[t] + tree.twigs.dirZ[t] * l - still.twigs.z[t] - still.twigs.dirZ[t] * l
        }
        for (i in 0..2) out[i] /= tree.twigs.count.toFloat()
        return out
    }

    private fun after(speed: Float, from: Float, foliage: Foliage = Foliage.SUMMER, seconds: Float = 12f) =
        LivingTree(TreeWind(speed, null, from), foliage).apply { settle(seconds) }

    @Test
    fun aCalmTreeIsStillAndStaysSo() {
        val tree = after(0f, 270f)
        assertTrue(tree.isResting)
        assertTrue("${tree.limbs.energy()}", abs(tree.limbs.energy()) < 0.01)
        assertTrue(carried(tree).all { abs(it) < 1e-4f })
    }

    @Test
    fun itComesToRestAfterAStorm() {
        val tree = after(22f, 250f)
        assertFalse(tree.isResting)
        tree.wind = TreeWind(0f, 0f, 250f)
        tree.settle(75f)
        assertTrue("${tree.limbs.fastest()} ${tree.twigs.fastest()}", tree.isResting)
        assertTrue(carried(tree).all { abs(it) < 0.02f })
    }

    @Test
    fun strongerWindBendsItFurther() {
        val bent = listOf(3f, 8f, 14f, 25f).map { carried(after(it, 270f))[0] }
        println("twigs are carried $bent m")
        bent.zipWithNext { less, more -> assertTrue("$bent", more > less * 1.4f) }
        assertTrue("$bent", bent[0] < 0.15f && bent[3] > 1.2f)
    }

    @Test
    fun itLeansWithTheWind() {
        for ((from, axis, sign) in listOf(Triple(270f, 0, 1), Triple(90f, 0, -1), Triple(0f, 2, 1), Triple(180f, 2, -1))) {
            val by = carried(after(14f, from))
            assertTrue("from $from: ${by.toList()}", by[axis] * sign > 0.4f && abs(by[2 - axis]) < 0.35f * abs(by[axis]))
        }
    }

    /** Pushed and let go in still air, it never has more in it than a moment ago, and soon has little. */
    @Test
    fun energyOnlyGoesDown() {
        val limbs = Limbs(Wood())
        limbs.windX.fill(20.0)
        repeat(600) { limbs.step() }
        limbs.windX.fill(0.0)
        val first = limbs.energy()
        var last = first
        repeat(2400) {
            limbs.step()
            val now = limbs.energy()
            assertTrue("$now after $last of $first", now <= last + 1e-3 * first)
            last = now
        }
        assertTrue("$last of $first", first > 100 && last < 0.02 * first)
    }

    @Test
    fun nothingIsStretchedAndNothingComesOff() {
        val tree = LivingTree(TreeWind(25f, 38f, 200f))
        val wood = tree.wood
        val limbs = tree.limbs
        repeat(300) {
            tree.advance(4)
            for (i in 0 until limbs.count) {
                assertEquals(1.0, sqrt(limbs.dirX[i] * limbs.dirX[i] + limbs.dirY[i] * limbs.dirY[i] + limbs.dirZ[i] * limbs.dirZ[i]), 1e-6)
                val p = wood.parent[i]
                if (p < 0) continue
                val at = wood.along[i] * wood.length[p].toDouble()
                val off = abs(limbs.x[p] + limbs.dirX[p] * at - limbs.x[i]) + abs(limbs.y[p] + limbs.dirY[p] * at - limbs.y[i]) + abs(limbs.z[p] + limbs.dirZ[p] * at - limbs.z[i])
                assertEquals(0.0, off, 1e-6)
            }
        }
    }

    /** Boughs are not all swung at once: of two of them each has a time of its own. */
    @Test
    fun boughsSwingByThemselves() {
        val tree = LivingTree(TreeWind(12f, 19f, 270f))
        tree.settle(5f)
        val ends = tree.wood.let { w -> (0 until w.pieces).filter { i -> w.order[i] == 1 && (0 until w.pieces).none { w.parent[it] == i && w.order[it] == 1 } } }
        val paths = Array(ends.size) { FloatArray(400) }
        for (n in 0 until 400) {
            tree.advance(6)
            ends.forEachIndexed { k, i -> paths[k][n] = tree.limbs.x[i].toFloat() }
        }
        val alike = ends.indices.flatMap { a -> (a + 1 until ends.size).map { b -> correlation(paths[a], paths[b]) } }.average()
        println("boughs move alike by $alike")
        assertTrue("$alike", alike < 0.7)
    }

    private fun correlation(a: FloatArray, b: FloatArray): Double {
        val ma = a.average()
        val mb = b.average()
        var ab = 0.0
        var aa = 0.0
        var bb = 0.0
        for (i in a.indices) {
            ab += (a[i] - ma) * (b[i] - mb)
            aa += (a[i] - ma) * (a[i] - ma)
            bb += (b[i] - mb) * (b[i] - mb)
        }
        return ab / sqrt(aa * bb)
    }

    @Test
    fun theTrunkHardlyMoves() {
        val tree = LivingTree(TreeWind(14f, 21f, 270f))
        var most = 0.0
        repeat(600) {
            tree.advance(4)
            // The upper end of the bare part of the trunk
            most = max(most, abs(tree.limbs.x[2] - tree.wood.x[2]))
        }
        assertTrue("$most", most < 0.1)
    }

    /** However many pictures are made of a second, the tree is where it is. */
    @Test
    fun theFrameRateChangesNothing() {
        val a = LivingTree(TreeWind(12f, 20f, 300f))
        val b = LivingTree(TreeWind(12f, 20f, 300f))
        repeat(300) { a.advance(1) }
        repeat(75) { b.advance(4) }
        assertArrayEquals(a.twigs.dirX, b.twigs.dirX, 0f)
        assertArrayEquals(a.limbs.x, b.limbs.x, 0.0)
        assertArrayEquals(a.meadow.leanX, b.meadow.leanX, 0f)
    }

    @Test
    fun leavesAreTornOffOnlyWhereTheyWouldBe() {
        fun flying(speed: Float, foliage: Foliage): Boolean {
            val tree = LivingTree(TreeWind(speed, speed * 1.5f, 270f), foliage)
            return (0 until 1200).any { tree.advance(1); tree.adrift.any }
        }
        assertFalse(flying(6f, Foliage.SUMMER))
        assertTrue(flying(20f, Foliage.SUMMER))
        assertTrue(flying(8f, Foliage.AUTUMN))
        assertFalse(flying(20f, Foliage.WINTER))
    }

    @Test
    fun seasonsGoByTheHemisphere() {
        assertEquals(Foliage.WINTER, Foliage.of(42f, 20))
        assertEquals(Foliage.SUMMER, Foliage.of(-37f, 20))
        assertEquals(Foliage.AUTUMN, Foliage.of(42f, 300))
        assertEquals(Foliage.SPRING, Foliage.of(-37f, 300))
        assertEquals(Foliage.SUMMER, Foliage.of(1f, 20))
    }
}
