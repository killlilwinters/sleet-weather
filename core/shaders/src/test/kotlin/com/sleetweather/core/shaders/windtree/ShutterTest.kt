package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.wardrobe.Smear
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** What is quick is blurred as on a real picture, and nothing else is. */
class ShutterTest {
    private val day = RoomLight(1f, 1f, 1f, 1f)

    private fun picture(tree: LivingTree, isOpen: Boolean, crew: Crew? = null, side: Int = SIDE, px: Int = 5): IntArray {
        val painter = TreePainter(tree, crew)
        painter.isShutterOpen = isOpen
        return IntArray(side * side).also { painter.paint(VIEW, side, side, px / 2.75f, if (px < 4) 1 else 2, day, it) }
    }

    private fun stormy(foliage: Foliage = Foliage.SUMMER) = LivingTree(TreeWind(20f, 45f, 270f), foliage).apply {
        settle(6f)
        wind.send(0.2f, 1.2f)
        settle(1.6f)
    }

    @Test
    fun aStillTreeIsAsSharpAsWithoutAShutter() {
        for (foliage in listOf(Foliage.SUMMER, Foliage.WINTER)) {
            val calm = LivingTree(TreeWind(0f, null, 0f), foliage).apply { settle(3f) }
            assertArrayEquals(picture(calm, false), picture(calm, true))
        }
    }

    /** It must look like all the pictures of that time laid over each other. Torn leaves do not: an eye goes with them. */
    @Test
    fun itIsNearTheMeanOfManyPictures() {
        val tree = stormy()
        val sum = Array(3) { FloatArray(SIDE * SIDE) }
        repeat(Past.STEPS) {
            tree.advance(1)
            tree.adrift.isThere.fill(false)
            add(sum, picture(tree, false))
        }
        for (one in sum) for (i in one.indices) one[i] /= Past.STEPS.toFloat()
        fun off(cells: IntArray): Float = differs(sum, Array(3) { FloatArray(SIDE * SIDE) }.also { add(it, cells) })
        val sharp = off(picture(tree, false))
        val blurred = off(picture(tree, true))
        println("without a shutter a picture is $sharp from the mean of ${Past.STEPS}, with it $blurred")
        assertTrue("$blurred $sharp", blurred < 0.8f * sharp)
    }

    /** The shade of a tree on the glass has the same time as the tree. */
    @Test
    fun theShadeOnTheGlassIsBlurredToo() {
        // The coarsest cells that are blurred
        val px = 3
        val side = SIDE * 5 / px
        val tree = stormy()
        val mean = FloatArray(side * side)
        val isGlass = BooleanArray(side * side) { true }
        fun shade(cells: IntArray, i: Int) = if (cells[i] and 0xFFFFFF == SHADE) (cells[i] ushr 24) / 255f else 0f
        repeat(Past.STEPS) {
            tree.advance(1)
            // Torn leaves throw none, and would only hide some of it
            tree.adrift.isThere.fill(false)
            val one = picture(tree, false, side = side, px = px)
            for (i in one.indices) {
                if (one[i] != 0 && one[i] and 0xFFFFFF != SHADE) isGlass[i] = false
                mean[i] += shade(one, i) / Past.STEPS
            }
        }
        val sharp = picture(tree, false, side = side, px = px)
        val blurred = picture(tree, true, side = side, px = px)
        fun isBare(cell: Int) = cell == 0 || cell and 0xFFFFFF == SHADE
        fun off(cells: IntArray): Double {
            var sum = 0.0
            for (r in 1 until side - 1) for (c in 1 until side - 1) {
                val around = (0..8).map { (r - 1 + it / 3) * side + c - 1 + it % 3 }
                // Only where neither the tree nor a leaf has come by
                if (around.all { isGlass[it] && isBare(sharp[it]) && isBare(blurred[it]) }) sum += abs(around.sumOf { (mean[it] - shade(cells, it)).toDouble() }) / 9
            }
            return sum
        }
        println("the shade is ${off(sharp)} from the mean of its time without a shutter and ${off(blurred)} with it")
        // What lies behind the crown cannot be spread, so it is softer but hardly nearer to the truth
        assertTrue("${off(blurred)} ${off(sharp)}", off(blurred) < 1.1 * off(sharp))
        fun hard(cells: IntArray): Double {
            var sum = 0.0
            for (i in 3 until side * side - 3) if ((i - 3..i + 3).all { isGlass[it] && isBare(sharp[it]) && isBare(blurred[it]) }) {
                sum += abs(shade(cells, i + 1) + shade(cells, i + 2) + shade(cells, i + 3) - shade(cells, i - 1) - shade(cells, i - 2) - shade(cells, i - 3))
            }
            return sum
        }
        println("its edges are ${hard(sharp)} hard without a shutter and ${hard(blurred)} with it")
        assertTrue("${hard(blurred)} ${hard(sharp)}", hard(blurred) < hard(sharp))
    }

    /** Coarse cells are not blurred: there a torn leaf is as solid as the crown, and the glass has no more shade for it. */
    @Test
    fun withoutAShutterATornLeafIsSharp() {
        val tree = stormy()
        val some = picture(tree, false)
        tree.adrift.isThere.fill(false)
        val none = picture(tree, false)
        val leaves = some.indices.filter { some[it] != none[it] }
        assertTrue("${leaves.size}", leaves.size > 40)
        assertTrue(leaves.all { some[it] ushr 24 == 255 })
    }

    @Test
    fun onlyFineCellsAreBlurred() {
        assertEquals(listOf(true, true, false, false, false), listOf(2f, 3f, 4f, 5f, 8f).map { TreePainter.isBlurred(it) })
    }

    @Test
    fun shadeThatIsSpreadIsNeitherMoreNorLess() {
        val n = 192
        for (dx in listOf(0f, 2.3f, 7f)) {
            val smear = Smear()
            smear.begin(n, n, 20f)
            val cells = IntArray(n * n)
            for (r in 40 until 72) for (c in 40 until 72) smear.shade(r * n + c, 0.4f, floatArrayOf(dx, 1f, dx, 1f), 0)
            smear.finishShade(null, cells, SHADE, 1f, 7)
            assertEquals("$dx", 32 * 32 * 0.4, cells.sumOf { (it ushr 24) / 255.0 }, 25.0)
            assertTrue(cells.all { it == 0 || it and 0xFFFFFF == SHADE })
        }
    }

    private fun add(sum: Array<FloatArray>, cells: IntArray) {
        for (i in cells.indices) {
            val a = (cells[i] ushr 24) / 255f
            for (c in 0..2) sum[c][i] += a * (cells[i] ushr 16 - 8 * c and 255).let { it / 255f * it / 255f }
        }
    }

    /** As the eye sees it from some way off, which takes the dither for what it stands for. */
    private fun differs(a: Array<FloatArray>, b: Array<FloatArray>): Float {
        fun blurred(x: FloatArray, i: Int): Float {
            var s = 0f
            for (r in -1..1) for (c in -1..1) s += x[i + r * SIDE + c]
            return sqrt(s / 9f)
        }
        var sum = 0f
        for (c in 0..2) for (r in 1 until SIDE - 1) for (q in 1 until SIDE - 1) sum += abs(blurred(a[c], r * SIDE + q) - blurred(b[c], r * SIDE + q))
        return sum
    }

    /** One cell that goes ten cells far is ten times as faint, and has as much light as before. */
    @Test
    fun whatIsSpreadIsNeitherMoreNorLess() {
        val n = 192
        for ((dx, dy) in listOf(0f to 0f, 2.3f to 0f, -3f to 1.7f, 1.2f to -3.1f)) {
            val smear = Smear()
            smear.begin(n, n, 20f)
            val cells = IntArray(n * n)
            // A large one, so that the few tones of a faint cell even out
            for (r in 40 until 56) for (c in 40 until 56) {
                val at = r * n + c
                cells[at] = WHITE
                val way = floatArrayOf(dx, dy, dx, dy)
                val long = smear.long(way)
                if (long == 0f) smear.still(at, 1f) else smear.quick(at, 1f, way, long, 1f, 1f, 1f, 1f, WHITE, 0)
            }
            smear.finish(null, cells)
            val covered = cells.sumOf { (it ushr 24) / 255.0 }
            assertEquals("$dx $dy", 256.0, covered, 20.0)
            assertTrue("$dx $dy", cells.all { it == 0 || it and 255 > 250 })
        }
    }

    /** It goes behind what stands before it, and before what stands behind. */
    @Test
    fun whatStandsBeforeItHidesIt() {
        val n = 192
        fun passes(near: Float): Int {
            val smear = Smear()
            smear.begin(n, n, 20f)
            val cells = IntArray(n * n)
            for (r in 40 until 56) {
                cells[r * n + 46] = DARK
                smear.still(r * n + 46, near)
                cells[r * n + 50] = WHITE
                smear.quick(r * n + 50, 1f, floatArrayOf(4f, 0f, 4f, 0f), 8f, 1f, 1f, 1f, 1f, WHITE, 0)
            }
            smear.finish(null, cells)
            return (40 until 56).count { cells[it * n + 46] != DARK }
        }
        assertEquals(0, passes(2f))
        assertEquals(16, passes(0f))
    }

    @Test
    fun helpersChangeNothingInAStorm() {
        val tree = stormy(Foliage.AUTUMN)
        val crew = Crew(4)
        assertArrayEquals(picture(tree, true), picture(tree, true, crew))
        crew.close()
    }

    /** In a storm whole boughs whip, each by itself, and in a fresh wind nothing throws them about. */
    @Test
    fun aStormThrowsTheCrownAbout() {
        fun speeds(speed: Float, gust: Float): Pair<Float, Float> {
            val tree = LivingTree(TreeWind(speed, gust, 270f))
            tree.settle(6f)
            tree.wind.send(0.2f, 1.2f)
            tree.settle(1f)
            val all = ArrayList<Float>()
            val past = tree.twigs.past
            repeat(8) {
                tree.advance(12)
                for (t in 0 until tree.twigs.count) all += hypot(tree.twigs.x[t] - past.all[past.oldest + t], tree.twigs.y[t] - past.all[past.oldest + past.stride + t]) / Past.SECONDS
            }
            all.sort()
            return all[all.size / 2] to all[all.size * 9 / 10]
        }
        val fresh = speeds(8f, 13f)
        val storm = speeds(20f, 45f)
        println("where twigs grow the crown goes at $fresh m/s in a fresh wind and $storm in a storm")
        assertTrue("$storm", storm.first > 1.5f && storm.second > 4f)
        assertTrue("$fresh", fresh.second < 1.5f)
        for (speed in listOf(0f, 8f, 14f)) assertEquals(0f, Buffets.strength(speed), 0f)
    }

    /** A gust tears off far more than the wind before it, and still only a few of all that hang there. */
    @Test
    fun aGustTearsOffLeavesInBursts() {
        val tree = LivingTree(TreeWind(20f, 45f, 270f))
        tree.settle(8f)
        fun most(seconds: Float): Int = (0 until (seconds * 10).toInt()).maxOf { tree.advance(12); tree.adrift.flying }
        val before = most(0.5f)
        tree.wind.send(0.1f, 1.2f)
        val after = most(2.5f)
        println("$before leaves in the air before a gust of 45 m/s and $after in it")
        assertTrue("$before $after", after > 60 && after > 3 * before)
        assertTrue("$after", after < tree.twigs.leaves / 50)
        val bare = LivingTree(TreeWind(20f, 45f, 270f), Foliage.WINTER)
        bare.wind.send(0.1f, 1.2f)
        repeat(30) {
            bare.advance(12)
            assertEquals(0, bare.adrift.flying)
        }
    }

    /** One can see a torn leaf turn: in a storm too, no more than a fifth of the way round from one picture to the next. Eddies carry some of them up. */
    @Test
    fun aTornLeafCanBeSeenTumbling() {
        val adrift = stormy().also { it.settle(0.8f) }.adrift
        var faces = 0
        var edges = 0
        var backs = 0
        var up = 0
        var back = 0
        for (i in 0 until Adrift.MOST) if (adrift.isThere[i]) {
            adrift.pose(i, 0f)
            assertEquals("square to it", 1f, adrift.normX * adrift.normX + adrift.normY * adrift.normY + adrift.face * adrift.face, 1e-3f)
            if (abs(adrift.face) < 0.3f) edges++ else if (adrift.face > 0f) faces++ else backs++
            if (adrift.velY[i] > 1f) up++
            if (adrift.velX[i] < 0f) back++
        }
        println("$faces faces, $edges edges, $backs undersides, $up go up and $back back of ${adrift.flying}")
        assertTrue(listOf(faces, edges, backs).all { it > adrift.flying / 8 })
        assertTrue("$up", up > adrift.flying / 20)
    }

    private companion object {
        const val SIDE = 194
        const val WHITE = 0xFFFFFFFF.toInt()
        const val SHADE = 0x0A1220
        const val DARK = 0xFF204020.toInt()
        val VIEW = TreeView(238f, 287f, 11.0f)
    }
}
