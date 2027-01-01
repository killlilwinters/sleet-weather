package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream

/**
 * The tree is approved as it was first shown, all but its lowest bough on the left. That picture, a summer tree
 * in a calm at the default Pixel Size, is kept in `windtree/first-tree.bin`: no other cell of it may change.
 */
class ApprovedTreeTest {
    private val first: IntArray = checkNotNull(javaClass.getResourceAsStream("/windtree/first-tree.bin")).use { file ->
        val bytes = ByteBuffer.wrap(InflaterInputStream(file).readBytes())
        IntArray(SIDE * SIDE) { bytes.getInt() }
    }

    @Test
    fun onlyTheLowestBoughHasChanged() {
        val now = IntArray(SIDE * SIDE)
        TreePainter(LivingTree(TreeWind(0f, null, 270f), crown = Crown.FIRST)).paint(TreeView(238f, 287f, 11f), SIDE, SIDE, 5 / 2.75f, 2, RoomLight(1f, 1f, 1f, 1f), now)
        val others = now.indices.filter { now[it] != first[it] }
        val columns = others.map { it % SIDE }
        val rows = others.map { it / SIDE }
        println("${others.size} of ${first.count { it != 0 }} cells differ, in columns ${columns.min()}..${columns.max()} and rows ${rows.min()}..${rows.max()}")
        assertTrue(columns.max() < TRUNK_RIGHT && rows.min() >= BOUGH_TOP && rows.max() < BOUGH_BOTTOM)
    }

    /** Every other piece, twig and leaf is where it was, to the last bit. */
    @Test
    fun allOtherWoodIsAsItWas() = assertEquals(OTHERS, fingerprint(Wood()))

    private fun fingerprint(wood: Wood): Long {
        val sum = CRC32()
        fun add(value: Float) = value.toRawBits().let { for (s in intArrayOf(24, 16, 8, 0)) sum.update(it ushr s and 255) }
        for (i in 0 until wood.pieces) {
            if (i in FIRST_PIECE..LAST_PIECE) continue
            for (all in listOf(wood.radius, wood.x, wood.y, wood.z, wood.dirX, wood.dirY, wood.dirZ, wood.length, wood.along)) add(all[i])
        }
        for (t in 0 until wood.twigs) if (wood.twigBough[t] != LOWEST) for (all in listOf(wood.twigX, wood.twigY, wood.twigZ, wood.twigLength, wood.twigAlong)) add(all[t])
        val twigs = Twigs(wood, Limbs(wood), Wood.SEED, Crown.FIRST)
        for (i in 0 until twigs.leaves) {
            for (all in listOf(twigs.at, twigs.besideX, twigs.besideY, twigs.besideZ, twigs.long, twigs.lookX, twigs.lookY, twigs.lookZ, twigs.steady)) add(all[i])
            add(twigs.phase(i / twigs.each, i))
        }
        return sum.value
    }

    private companion object {
        const val SIDE = 194
        const val LOWEST = 1
        const val FIRST_PIECE = 10
        const val LAST_PIECE = 32

        /** The cells that the bough and its shade cover, as it was and as it is. */
        const val TRUNK_RIGHT = 134
        const val BOUGH_TOP = 112
        const val BOUGH_BOTTOM = 152
        const val OTHERS = 3277134153L
    }
}
