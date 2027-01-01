package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** The light in the crown: where it is dark, that it belongs to the tree, and that a closed sky keeps it soft. */
class CrownShadeTest {
    private val noon = RoomLight(1f, 1f, 1f, 1f)
    private val closed = RoomLight(0.8f, 0.85f, 0.9f, 0f)

    private fun TreePainter.picture(light: RoomLight, low: Float = 0f) = IntArray(SIDE * SIDE).also { paint(TreeView(238f, 287f, 11f), SIDE, SIDE, 5 / 2.75f, 2, light, it, low = low) }

    private fun bright(argb: Int) = 0.3f * (argb ushr 16 and 255) + 0.59f * (argb ushr 8 and 255) + 0.11f * (argb and 255)

    /** The cells of the crown alone. */
    private fun crown(picture: IntArray) = picture.indices.filter { it / SIDE < CROWN_ROWS && picture[it] ushr 24 == 255 }

    private fun spread(picture: IntArray): Float {
        val all = crown(picture).map { bright(picture[it]) }
        val mean = all.average()
        return sqrt(all.sumOf { (it - mean) * (it - mean) } / all.size).toFloat()
    }

    @Test
    fun theSideOfTheSunIsLitAndTheInsideIsDark() {
        val tree = LivingTree(TreeWind(0f, null, 270f))
        val layers = CrownLayers(tree)
        val shade = CrownShade(tree, layers).apply { light(LifeCanvas.LIGHT_X, -LifeCanvas.LIGHT_Y, LifeCanvas.LIGHT_Z) }
        fun mean(of: FloatArray, isIt: (Int) -> Boolean) = layers.hung.filter(isIt).map { of[it] }.average()
        fun far(i: Int) = sqrt(layers.x[i] * layers.x[i] + (layers.y[i] - 9.5f) * (layers.y[i] - 9.5f) + layers.z[i] * layers.z[i])
        assertTrue(mean(shade.sun) { layers.x[it] < -3f } > mean(shade.sun) { layers.x[it] > 3f } + 0.1)
        assertTrue(mean(shade.sky) { far(it) > 6f } > mean(shade.sky) { far(it) < 3f } + 0.1)
        assertTrue(mean(shade.sky) { layers.y[it] > 13f } > mean(shade.sky) { layers.y[it] < 6f } + 0.1)
        for (i in layers.hung) assertTrue(shade.sun[i] in 0f..1.0001f && shade.sky[i] in 0f..1.0001f)
    }

    /** A leaf that the wind moves keeps its light. So from one picture to the next hardly more changes than in the first crown. */
    @Test
    fun nothingFlickersAsTheCrownMoves() {
        fun restless(shading: Set<Shading>): Float {
            val tree = LivingTree(TreeWind(20f, 45f, 270f), crown = Crown(Crown.FULL.each, Crown.FULL.long, shading))
            val painter = TreePainter(tree)
            tree.settle(4f)
            var before = painter.picture(noon)
            var changed = 0f
            var cells = 0
            repeat(12) {
                tree.advance(4)
                val now = painter.picture(noon)
                for (i in crown(now)) if (before[i] ushr 24 == 255) {
                    changed += abs(bright(now[i]) - bright(before[i]))
                    cells++
                }
                before = now
            }
            // What differs more from its neighbors also changes more as it moves
            return changed / cells / spread(before)
        }
        val plain = restless(emptySet())
        val shaded = restless(Crown.FULL.shading)
        assertTrue("$shaded after $plain", shaded < plain * 1.1f)
    }

    @Test
    fun aClosedSkyIsSoft() {
        val painter = TreePainter(LivingTree(TreeWind(0f, null, 270f)))
        val sun = spread(painter.picture(noon))
        val clouds = spread(painter.picture(closed))
        assertTrue("$clouds under clouds, $sun in the sun", clouds < sun * 0.75f)
    }

    @Test
    fun theSunGoesDownInStepsThatHardlyShow() {
        val painter = TreePainter(LivingTree(TreeWind(0f, null, 270f)))
        val pictures = (0..4).map { painter.picture(noon, it / 4f) }
        for ((a, b) in pictures.zipWithNext()) {
            val mean = crown(a).map { abs(bright(a[it]) - bright(b[it])) }.average()
            assertTrue("$mean", mean in 0.1..12.0)
        }
        assertArrayEquals("and back it is as it was", pictures[0], painter.picture(noon, 0f))
    }

    /** Without leaves nothing is in the shade: only its bark has got ridges. */
    @Test
    fun aBareTreeHasOnlyOtherBark() {
        fun bare(shading: Set<Shading>) = TreePainter(LivingTree(TreeWind(0f, null, 270f), Foliage.WINTER, crown = Crown(Crown.FULL.each, Crown.FULL.long, shading))).picture(noon)
        val first = bare(emptySet())
        assertArrayEquals(first, bare(Shading.entries.toSet() - Shading.BARK))
        val ridged = bare(Shading.entries.toSet())
        assertEquals("its outline is the same", first.count { it != 0 }, ridged.count { it != 0 })
    }

    private companion object {
        const val SIDE = 194

        /** Rows above the lowest boughs. */
        const val CROWN_ROWS = 110
    }
}
