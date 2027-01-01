package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/** A light behind the card: where there is none the tree is the approved one, and it comes and goes without a step. */
class BacklightTest {
    private val sun = BackLightSource().sun(1f, 0f, 0f)
    private val columns = 194
    private val cell = 5 / 2.75f
    private val radius = 41f / cell
    private fun tree() = LivingTree(TreeWind(4f, 7f, 270f)).apply { settle(3f) }
    private fun paint(painter: TreePainter) = IntArray(columns * columns).also { painter.paint(TreeView(238f, 287f, 11f), columns, columns, cell, 2, RoomLight(1f, 1f, 1f, 1f), it) }

    private val painter = TreePainter(tree()).apply { seeThrough() }
    private val cells = paint(painter)
    private val through = checkNotNull(painter.behind)
    private val light = Backlight()

    /** What a cell looks like over a glass of one color, 0..255. */
    private fun shown(x: Float, y: Float): IntArray? {
        if (!light.light(cells, through, sun, x, y, radius, cell, IntArray(0))) return null
        return IntArray(columns * columns * 3) { i -> (GLASS * (1f - light.over[i / 3 * 4 + 3]) + light.over[i / 3 * 4 + i % 3] * 255f + 0.5f).toInt() }
    }

    private val unlit = IntArray(columns * columns * 3) { i ->
        val a = (cells[i / 3] ushr 24) / 255f
        (GLASS * (1f - a) + (cells[i / 3] ushr (16 - i % 3 * 8) and 255) * a + 0.5f).toInt()
    }

    @Test
    fun whatIsSeenThroughItChangesNoCellOfTheTree() = assertArrayEquals(paint(TreePainter(tree())), cells)

    @Test
    fun farAwayItDoesNothing() {
        assertFalse(light.light(cells, through, sun, 100f, -radius * (Backlight.REACH + 0.1f), radius, cell, IntArray(0)))
        assertFalse(light.light(cells, through, null, 130f, 90f, radius, cell, IntArray(0)))
    }

    /** Just within its reach the picture is still the old one, and from there on it changes cell by cell. */
    @Test
    fun itComesWithoutAStep() {
        val first = checkNotNull(shown(130f, -radius * (Backlight.REACH - 0.05f)))
        assertTrue("first ${most(first, unlit)}", most(first, unlit) <= 1)
        var last = first
        var worst = 0.0
        for (k in 1..60) {
            val next = checkNotNull(shown(130f, -radius * (Backlight.REACH - 0.05f) + k * 3f))
            worst = max(worst, last.indices.sumOf { abs(last[it] - next[it]).toDouble() } / last.size)
            last = next
        }
        println("the picture changes by $worst of 255 at the most for a scroll of 3 cells")
        assertTrue(worst < 2.5)
    }

    /** With the disc behind the crown a thin place shines and a thick one is darker than it was. */
    @Test
    fun thinLeavesShineAndThickOnesGetDark() {
        val lit = checkNotNull(shown(130f, 95f))
        fun mean(of: IntArray, which: (Int) -> Boolean) = (0 until columns * columns).filter { i ->
            val c = i % columns
            val r = i / columns
            val near = (c - 130f) * (c - 130f) + (r - 95f) * (r - 95f) < radius * radius
            near && cells[i] ushr 24 == 255 && through.gap[i] < 0.1f && through.solid[i] < 0.1f && which(i)
        }.map { of[it * 3 + 1] }.average()
        val thin = { i: Int -> through.green[i] > 0.6f }
        val thick = { i: Int -> through.green[i] < 0.1f }
        println("thin: ${mean(unlit, thin)} to ${mean(lit, thin)}, thick: ${mean(unlit, thick)} to ${mean(lit, thick)}")
        assertTrue(mean(lit, thin) > mean(unlit, thin) * 1.3)
        assertTrue(mean(lit, thick) < mean(unlit, thick))
    }

    @Test
    fun gapsAndLeavesAndWoodNeverMakeMoreThanACell() {
        for (i in 0 until columns * columns) assertTrue(through.gap[i] + through.solid[i] + max(through.red[i], max(through.green[i], through.blue[i])) <= 1.003f)
    }

    /** Gaps come and go with every picture as leaves flap, which would be a flicker. A sparkle takes its time, and none stands beside another. */
    @Test
    fun sparklesComeAndGoInTheirOwnTime() {
        val tree = tree()
        val painter = TreePainter(tree).apply { seeThrough() }
        paint(painter)
        var last = checkNotNull(painter.behind).pin.copyOf(columns * columns)
        assertTrue(last.count { it > 0f } > 20)
        val apart = (ThroughCrown.APART_DP / cell + 0.5f).toInt()
        repeat(12) {
            tree.advance(2)
            paint(painter)
            val now = checkNotNull(painter.behind).pin
            val up = 2 * Limbs.STEP / ThroughCrown.COMES_S
            for (i in last.indices) if (now[i] > 0f && last[i] > 0f) assertTrue("${last[i]} to ${now[i]}", now[i] - last[i] <= up + 0.001f)
            // One that fades where its gap was may be near the one that comes, but two bright ones never are
            for (i in last.indices) if (now[i] > 0.9f) for (k in 1..apart) if (i % columns + k < columns) assertTrue(now[i + k] <= 0.9f)
            last = now.copyOf(columns * columns)
        }
    }

    /** As soon as a veil of light is too faint for a whole tone it goes on in finer ones, so its edge is no ring of single dots. */
    @Test
    fun aFaintVeilHasManyCellsOfAFaintTone() {
        // High above the card, over bare glass
        checkNotNull(shown(30f, -radius * 1.2f))
        val veils = (0 until columns * 60).filter { cells[it] == 0 && through.gap[it] == 1f }.map { light.over[it * 4 + 3] }.filter { it > 0f }
        assertTrue("${veils.size}", veils.size > 500)
        assertTrue("${veils.min()}", veils.min() < 1.1f / (Backlight.VEIL_TONES * Backlight.FAINT))
    }

    private fun most(a: IntArray, b: IntArray) = a.indices.maxOf { abs(a[it] - b[it]) }

    private companion object {
        const val GLASS = 90f
    }
}
