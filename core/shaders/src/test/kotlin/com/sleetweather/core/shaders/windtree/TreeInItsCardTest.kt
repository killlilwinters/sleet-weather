package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** The tree has room in its card in every wind, and what is quick is drawn out. */
class TreeInItsCardTest {
    private val home = TreeView(238f, 287f, 11f)

    @Test
    fun theCrownStaysInsideTheCard() {
        val winds = listOf(8f to 12f, 14f to 21f, 25f to 36f).flatMap { (speed, gust) -> (0 until 8).map { Triple(speed, gust, it * 45f) } }
        // A few at a time, as each needs a canvas of its own
        val tight = winds.chunked(4).flatMap { some -> some.parallelStream().map { (speed, gust, from) ->
            val tree = LivingTree(TreeWind(speed, gust, from))
            val painter = TreePainter(tree)
            val view = home.inWind(tree.wind, CELL)
            val cells = IntArray(SIDE * SIDE)
            var left = SIDE
            var right = 0
            tree.settle(6f)
            repeat(12) { n ->
                if (n == 2) tree.wind.send(0.5f)
                tree.advance(60)
                painter.paint(view, SIDE, SIDE, CELL, 2, RoomLight(1f, 1f, 1f, 1f), cells)
                // A leaf that is torn off may leave it
                val full = (0 until SIDE).filter { c -> (0 until 125).count { cells[it * SIDE + c] ushr 24 == 255 } > 4 }
                left = minOf(left, full.first())
                right = maxOf(right, full.last())
            }
            "$speed from $from: ${(left * CELL).toInt()}..${(right * CELL).toInt()} dp" to (right < SIDE - 2 && left * CELL > 100f)
        }.toList() }
        println("the crown is at " + tight.joinToString { it.first })
        assertTrue(tight.filter { !it.second }.toString(), tight.all { it.second })
    }

    @Test
    fun itStandsWhereItIsUntilTheWindIsStrong() {
        for (from in 0 until 360 step 45) assertEquals(home.footX, home.inWind(TreeWind(3f, 5f, from.toFloat()), CELL).footX, 0f)
        assertEquals(home.footX, home.inWind(TreeWind(null, null, null), CELL).footX, 0f)
        // By whole cells, so that the picture itself is the same
        val moved = (home.inWind(TreeWind(25f, 36f, 270f), CELL).footX - home.footX) / CELL
        assertTrue("$moved", moved < -8f && abs(moved - Math.round(moved)) < 1e-3f)
    }

    private fun trails(tree: LivingTree): Int = (0 until tree.twigs.count).count { t ->
        val x = tree.twigs.goesX[t] + tree.twigs.turnsX[t]
        val y = tree.twigs.goesY[t] + tree.twigs.turnsY[t]
        sqrt(x * x + y * y) * Twigs.EXPOSURE > Twigs.SHARP
    }

    @Test
    fun onlyWhatIsQuickIsDrawnOut() {
        val calm = LivingTree(TreeWind(0f, null, 270f)).also { it.settle(5f) }
        assertEquals(0, trails(calm))
        // One that is held bent by a wind that has gone steady has none either
        val storm = LivingTree(TreeWind(25f, 36f, 270f)).also { it.settle(8f) }
        val quick = trails(storm)
        assertTrue("$quick", quick > storm.twigs.count / 4)
        storm.wind = TreeWind(0f, 0f, 270f)
        storm.settle(60f)
        assertEquals(0, trails(storm))
    }

    /** What it was an instant ago is known from the simulation, so it is no matter how often it is drawn. */
    @Test
    fun trailsAreTheSameAtEveryFrameRate() {
        val a = LivingTree(TreeWind(14f, 21f, 270f))
        val b = LivingTree(TreeWind(14f, 21f, 270f))
        val painter = TreePainter(b)
        val cells = IntArray(SIDE * SIDE)
        repeat(30) { a.advance(8) }
        repeat(120) {
            b.advance(2)
            painter.paint(home, SIDE, SIDE, CELL, 2, RoomLight(1f, 1f, 1f, 1f), cells)
        }
        assertArrayEquals(a.twigs.goesX, b.twigs.goesX, 0f)
        assertArrayEquals(a.twigs.turnsY, b.twigs.turnsY, 0f)
    }

    /** More swing is one number, which changes nothing in a breeze. */
    @Test
    fun swingIsOnlyForStrongWinds() {
        fun carried(speed: Float, swing: Float): Float {
            val tree = LivingTree(TreeWind(speed, null, 270f), swing = swing)
            tree.settle(10f)
            return (0 until tree.twigs.count).map { tree.twigs.x[it] }.average().toFloat()
        }
        assertEquals(carried(7f, 1f), carried(7f, 1.8f), 0f)
        assertTrue(carried(16f, 1.8f) > carried(16f, 1f) + 0.2f)
    }

    private companion object {
        const val SIDE = 194
        const val CELL = 5 / 2.75f
    }
}
