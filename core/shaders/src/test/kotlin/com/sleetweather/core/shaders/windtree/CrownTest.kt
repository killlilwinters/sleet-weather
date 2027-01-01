package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** A fuller crown is the first one with more leaves in it, and nothing else of the tree knows of them. */
class CrownTest {
    private val light = RoomLight(1f, 1f, 1f, 1f)

    private fun TreePainter.picture(): IntArray = IntArray(SIDE * SIDE).also { paint(TreeView(238f, 287f, 11f), SIDE, SIDE, 5 / 2.75f, 2, light, it) }

    @Test
    fun theFirstLeavesAreAllThere() {
        val wood = Wood()
        val first = Twigs(wood, Limbs(wood), Wood.SEED, Crown.FIRST)
        val full = Twigs(wood, Limbs(wood), Wood.SEED, Crown.FULL)
        for (t in 0 until wood.twigs) for (n in 0 until Crown.FIRST_LEAVES) {
            val a = t * first.each + n
            val b = t * full.each + n
            assertEquals(first.lot[a], full.lot[b])
            for ((one, other) in listOf(first.at to full.at, first.besideX to full.besideX, first.besideY to full.besideY, first.besideZ to full.besideZ, first.lookX to full.lookX, first.steady to full.steady)) {
                assertEquals(one[a], other[b], 0f)
            }
        }
        assertEquals("every leaf draws lots of its own", full.leaves, full.lot.toSet().size)
    }

    @Test
    fun theWoodMovesAsBefore() {
        val trees = listOf(Crown.FIRST, Crown.FULL).map { LivingTree(TreeWind(14f, 21f, 270f), crown = it).apply { settle(2f) } }
        assertArrayEquals(trees[0].limbs.x, trees[1].limbs.x, 0.0)
        assertArrayEquals(trees[0].twigs.dirX, trees[1].twigs.dirX, 0f)
    }

    /** Leaves that are not drawn because others hide them: nobody can tell, neither in a calm nor as a gust tears at the crown. */
    @Test
    fun nobodyMissesTheHiddenLeaves() {
        for (wind in listOf(TreeWind(0f, null, 270f), TreeWind(20f, 45f, 270f))) {
            val tree = LivingTree(wind)
            val crew = Crew(4)
            try {
                val some = TreePainter(tree, crew)
                val all = TreePainter(tree, crew, showAll = true)
                assertTrue("${some.drawn} of ${all.drawn}", some.drawn < all.drawn * 0.75f)
                tree.settle(3f)
                tree.wind.send(1f, 1.2f)
                repeat(4) {
                    tree.settle(0.5f)
                    val a = some.picture()
                    val b = all.picture()
                    val crown = b.count { it ushr 24 == 255 }
                    val others = a.indices.count { i -> intArrayOf(16, 8, 0).any { abs((a[i] ushr it and 255) - (b[i] ushr it and 255)) > 40 } }
                    assertTrue("$others of $crown cells", others < crown * 0.02f)
                }
            } finally {
                crew.close()
            }
        }
    }

    @Test
    fun theBareTreeIsTheSame() {
        val (first, more) = listOf(Crown.FIRST, Crown(Crown.FULL.each, Crown.FULL.long)).map { TreePainter(LivingTree(TreeWind(0f, null, 270f), Foliage.WINTER, crown = it)).picture() }
        assertArrayEquals(first, more)
    }

    private companion object {
        const val SIDE = 194
    }
}
