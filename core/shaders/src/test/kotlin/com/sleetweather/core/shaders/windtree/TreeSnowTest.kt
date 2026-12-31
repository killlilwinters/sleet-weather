package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.LightLevel
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The snow on the tree: where it comes from, where it goes, and how it shines. */
class TreeSnowTest {
    private fun tree(snow: SnowFall, wind: TreeWind = TreeWind(5f, 17f, 270f)) = LivingTree(wind, Foliage.WINTER, snow)

    private fun gust(tree: LivingTree, seconds: Float = 5f): Int {
        tree.wind.send(1f)
        var most = 0
        repeat((seconds * 30).toInt()) {
            tree.advance(4)
            most = maxOf(most, tree.flurry.flying)
        }
        return most
    }

    @Test
    fun noneIsLostAndNoneIsMade() {
        val tree = tree(SnowFall(3f, -6f, 0.6f, 0.1f))
        repeat(3) {
            gust(tree)
            val lying = tree.lying!!
            val all = lying.lies() + tree.flurry.carried() + tree.flurry.melted
            assertEquals(lying.gathered, all, 1e-3 * lying.gathered)
        }
        assertTrue(tree.lying!!.gone > 0.1 * tree.lying!!.gathered)
    }

    @Test
    fun aGustBaresTheTreeAndABareTreeGivesNothing() {
        val tree = tree(SnowFall(0f, -7f, 0.9f, 0.1f))
        val before = tree.lying!!.lies()
        val first = gust(tree, 10f)
        assertTrue("${tree.lying!!.lies()} of $before", tree.lying!!.lies() < 0.4 * before)
        tree.wind = TreeWind(2f, null, 270f)
        tree.settle(12f)
        assertEquals(0, tree.flurry.flying)
        tree.wind = TreeWind(5f, 17f, 270f)
        val second = gust(tree, 6f)
        println("a gust sends up $first flakes, the next one $second")
        assertTrue("$first $second", first > 1500 && second < first / 4)
        assertEquals(0, gust(tree(SnowFall(0f, -7f, 0f, 0.1f))))
    }

    @Test
    fun onlyAStrongWindTakesIt() {
        val calm = tree(SnowFall(0f, -7f, 0.9f), TreeWind(3f, 5f, 270f))
        val before = calm.lying!!.lies()
        calm.settle(20f)
        assertTrue(calm.lying!!.lies() > 0.98 * before)
    }

    @Test
    fun wetSnowHoldsBetter() {
        fun left(airC: Float) = tree(SnowFall(0f, airC, 0.9f)).let { tree -> tree.lying!!.lies().let { before -> gust(tree); tree.lying!!.lies() / before } }
        val dry = left(-10f)
        val wet = left(-0.2f)
        println("after a gust $dry of dry and $wet of wet snow is left")
        assertTrue("$dry $wet", wet > dry + 0.2)
    }

    @Test
    fun itGathersAsMuchAsFallsAndNoMoreThanABranchHolds() {
        fun high(mm: Float, seconds: Float) = tree(SnowFall(mm, -5f), TreeWind(1f, null, 270f)).let { it.settle(seconds); it.lying!!.lies() }
        val light = high(0.5f, 15f)
        val heavy = high(2f, 15f)
        assertTrue("$light $heavy", light > 0.0 && heavy > 2.5 * light)
        val full = tree(SnowFall(60f, -5f), TreeWind(1f, null, 270f)).also { it.settle(40f) }.lying!!
        for (i in 0 until full.count) assertTrue(full.high[i] <= full.most[i] * 1.0001f)
    }

    @Test
    fun whatLiesAtFirstIsWhatTheLastHoursLeft() {
        val snowed = List(6) { SnowHour(1.2f, true, -5f, 3f, 5f) }
        val still = List(6) { SnowHour(0f, false, -5f, 3f, 5f) }
        val blown = List(6) { SnowHour(0f, false, -5f, 9f, 16f) }
        val rained = List(3) { SnowHour(2f, false, 3f, 3f, 5f) }
        assertEquals(0f, SnowFall.after(emptyList(), 0f, -5f).onTree, 0f)
        assertEquals(0f, SnowFall.after(still, 0f, -5f).onTree, 0f)
        val fresh = SnowFall.after(snowed, 1f, -5f)
        assertTrue("${fresh.onTree} ${fresh.onGround}", fresh.onTree in 0.3f..0.9f && fresh.onGround in 0.05f..0.12f)
        val later = SnowFall.after(snowed + still, 0f, -5f)
        assertTrue(later.onTree < fresh.onTree && later.onTree > 0.4f * fresh.onTree)
        assertTrue(SnowFall.after(snowed + blown, 0f, -5f).onTree < 0.05f)
        assertTrue(SnowFall.after(snowed + rained, 0f, 3f).onTree < 0.01f)
    }

    @Test
    fun underReduceMotionNothingFlies() {
        val tree = tree(SnowFall(0f, -7f, 0.9f)).also { it.isFlurrySeen = false }
        assertEquals(0, gust(tree))
        assertTrue(tree.lying!!.gone > 0.0)
    }

    @Test
    fun itRestsOnceTheSnowHasSettled() {
        val tree = tree(SnowFall(0f, -7f, 0.9f), TreeWind(0f, null, 270f))
        tree.settle(1f)
        assertTrue(tree.isResting)
        assertFalse(tree(SnowFall(1f, -7f, 0.9f), TreeWind(0f, null, 270f)).isResting)
    }

    /** What is above white is a list beside the picture: it never changes a cell of it. */
    @Test
    fun thePictureIsTheSameWithAndWithoutHdr() {
        val tree = tree(SnowFall(0f, -7f, 0.9f, 0.1f))
        gust(tree, 2.5f)
        val without = SnowLight(0xF4F8FF, 0xFFFFFF, 0.9f, 1f, 1f)
        val with = SnowLight(0xF4F8FF, 0xFFFFFF, 0.9f, 1f, 6f)
        val painter = TreePainter(tree)
        val a = paint(painter, without)
        assertEquals(0, painter.glints.count)
        val b = paint(painter, with)
        assertArrayEquals(a, b)
        val glints = painter.glints
        assertTrue("${glints.count}", glints.count in 8..Glints.MOST)
        for (i in 0 until glints.count) {
            assertTrue(glints.level[i] > 1f && glints.level[i] <= 6f)
            // In the picture itself it is as good as white
            val cell = b[glints.cell[i]]
            assertTrue(cell ushr 24 > 200 && (cell ushr 8 and 255) > 200)
        }
        assertTrue(SnowLight.DAY.above < LightLevel.SUN)
    }

    /** Flakes glint one by one: from one picture to the next the light of all of them hardly changes. */
    @Test
    fun theVeilNeverFlashesAsAWhole() {
        val tree = tree(SnowFall(0f, -7f, 0.9f, 0.1f))
        gust(tree, 3f)
        val painter = TreePainter(tree)
        var last = -1L
        repeat(60) {
            tree.advance(2)
            val sum = paint(painter, SnowLight.DAY).sumOf { (it ushr 8 and 255).toLong() }
            if (last > 0) assertTrue("$sum after $last", abs(sum - last) < 0.02 * last)
            last = sum
        }
    }

    private fun paint(painter: TreePainter, light: SnowLight) = IntArray(SIDE * SIDE).also { painter.paint(TreeView(238f, 287f, 11f), SIDE, SIDE, 5 / 2.75f, 2, RoomLight(1f, 1f, 1f, 1f), it, light) }

    private companion object {
        const val SIDE = 194
    }
}
