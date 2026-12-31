package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.ceil

/** What is seen of the tree. */
class TreePainterTest {
    private fun picture(tree: LivingTree, px: Int = 5, painter: TreePainter = TreePainter(tree)): IntArray {
        val cell = px / 2.75f
        val n = columns(px)
        return IntArray(n * n).also { painter.paint(VIEW, n, n, cell, if (px < 4) 1 else if (px < 7) 2 else 3, DAY, it) }
    }

    private fun columns(px: Int) = ceil(352.7f * 2.75f / px).toInt()

    /** The middle of the crown and how far it spreads, in dp, by its opaque cells above the meadow. */
    private fun crown(cells: IntArray, px: Int): Pair<Float, Int> {
        val n = columns(px)
        var sum = 0f
        var many = 0
        for (r in 0 until (240 * 2.75f / px).toInt()) for (c in 0 until n) if (cells[r * n + c] ushr 24 == 255) {
            sum += c
            many++
        }
        return sum / many * px / 2.75f to many
    }

    private fun blown(speed: Float, from: Float) = LivingTree(TreeWind(speed, null, from)).apply { settle(8f) }

    @Test
    fun thePictureLeansToWhereTheWindGoes() {
        val still = crown(picture(blown(0f, 0f)), 5).first
        val west = listOf(8f, 14f, 25f).map { crown(picture(blown(it, 270f)), 5).first - still }
        val east = crown(picture(blown(14f, 90f)), 5).first - still
        println("the crown is moved by $west dp in a west wind, by $east in an east wind")
        west.zipWithNext { less, more -> assertTrue("$west", more > less + 2f) }
        assertTrue("$west $east", west[0] > 1.5f && east < -4f)
    }

    @Test
    fun aCrownThatComesNearerIsLarger() {
        val north = crown(picture(blown(14f, 0f)), 5).second
        val south = crown(picture(blown(14f, 180f)), 5).second
        assertTrue("$north $south", north > south * 1.05f)
    }

    /** The same tree at the same place, only in other cells. */
    @Test
    fun everyPixelSizeShowsTheSameTree() {
        val tree = blown(14f, 270f)
        val all = listOf(2, 5, 8).map { px -> crown(picture(tree, px), px).let { (x, many) -> x to many * px * px } }
        for ((x, area) in all) {
            assertTrue("$all", abs(x - all[1].first) < 2f)
            assertTrue("$all", abs(area - all[1].second) < 0.12f * all[1].second)
        }
    }

    @Test
    fun helpersChangeNothing() {
        val tree = blown(14f, 270f)
        val crew = Crew(3)
        assertArrayEquals(picture(tree), picture(tree, painter = TreePainter(tree, crew, isSnowy = false)))
        crew.close()
    }

    @Test
    fun aStillTreeIsAlwaysTheSamePicture() {
        val tree = LivingTree(TreeWind(null, null, null))
        val first = picture(tree)
        tree.settle(3f)
        assertArrayEquals(first, picture(tree))
    }

    @Test
    fun nothingIsAllocatedForAFrame() {
        val tree = LivingTree(TreeWind(20f, 30f, 270f), Foliage.AUTUMN)
        val painter = TreePainter(tree)
        val n = columns(5)
        val cells = IntArray(n * n)
        fun frame() {
            tree.advance(2)
            painter.paint(VIEW, n, n, 5 / 2.75f, 2, DAY, cells)
        }
        repeat(60) { frame() }
        val threads = ManagementFactory.getThreadMXBean() as com.sun.management.ThreadMXBean
        val me = Thread.currentThread().threadId()
        val before = threads.getThreadAllocatedBytes(me)
        repeat(60) { frame() }
        val each = (threads.getThreadAllocatedBytes(me) - before) / 60
        // The light of the room is one small object
        assertTrue("$each bytes", each < 512)
    }

    private companion object {
        val DAY = RoomLight(1f, 1f, 1f, 1f)
        val VIEW = TreeView(238f, 287f, 11.0f)
    }
}
