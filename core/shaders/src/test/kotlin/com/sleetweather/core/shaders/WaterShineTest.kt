package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import kotlin.math.abs
import kotlin.math.ceil
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sun or moon behind the water, and what of it may be brighter than white. */
class WaterShineTest {
    private val water = WaveTank(SIZE, SIZE, mostWidth = SIZE, mostHeight = SIZE).also {
        it.meters = 1f
        it.advance(600)
    }
    private val most = ceil(SIZE / CELL).toInt() + 2
    private val painter = WaterPainter(water.tank, water.field, most, most, CELL)
    private val cells = ceil(SIZE / CELL).toInt()

    /** The card before a dark sky with a white disc of [RADIUS] at [x], [y] dp, as bright as [level]. */
    private fun paint(x: Float, y: Float, level: Float, scene: WeatherSceneState = NIGHT): IntArray {
        val colors = IntArray(most * most)
        painter.frame(0f, SIZE, cells, cells)
        painter.prepare(WaterLight(scene), 0.7f, water.seconds)
        painter.behindCell = { column, row ->
            val dx = (column + 0.5f) * CELL - x
            val dy = (row + 0.5f) * CELL - y
            if (level > 0f && dx * dx + dy * dy < RADIUS * RADIUS) DISC else SKY
        }
        painter.shineFrom(x, y, RADIUS, level)
        painter.paint(colors, painter.Lines())
        return colors
    }

    private fun IntArray.around(x: Float, y: Float, shift: Int): Float {
        var sum = 0f
        val c = (x / CELL).toInt()
        val r = (y / CELL).toInt()
        for (row in r - 4..r + 4) for (column in c - 4..c + 4) sum += this[row * most + column] ushr shift and 0xFF
        return sum / 81f
    }

    @Test
    fun `without a light behind it the sea is as it was`() {
        assertArrayEquals(paint(AT, 5000f, 0f), paint(AT, 5000f, 1f))
    }

    @Test
    fun `the deeper a light stands the less of it comes through, and of its red least`() {
        val dark = paint(AT, 5000f, 0f)
        val depths = listOf(265f, 280f, 295f, 310f)
        val gains = depths.map { y ->
            val lit = paint(AT, y, 1f)
            listOf(16, 0).map { lit.around(AT, y, it) - dark.around(AT, y, it) }
        }
        for ((red, blue) in gains) {
            assertTrue("the moon is not seen: $gains", blue > 25f)
            assertTrue("red goes further than blue: $gains", red < blue)
        }
        for ((upper, lower) in gains.zipWithNext()) assertTrue("not less further down: $gains", lower[0] < upper[0] && lower[1] < upper[1] + 1f)
    }

    @Test
    fun `light that has come through deep water is never brighter than the disc`() {
        val lit = paint(AT, 250f, 1f)
        for (row in (230f / CELL).toInt()..(270f / CELL).toInt()) for (column in ((AT - 20f) / CELL).toInt()..((AT + 20f) / CELL).toInt()) {
            val c = lit[row * most + column]
            for (shift in listOf(16, 8, 0)) assertTrue((c ushr shift and 0xFF) < (DISC ushr shift and 0xFF))
        }
    }

    /** As the card is scrolled over it. A step would be a flash. */
    @Test
    fun `a light comes and goes without a step`() {
        val light = (0..160).map { i -> paint(AT, -80f + i * 3f, 1f).sumOf { (it ushr 8 and 0xFF).toLong() } / (cells * cells).toFloat() }
        val largest = light.zipWithNext { a, b -> abs(b - a) }.max()
        val whole = light.max() - light.first()
        assertTrue("$whole", whole > 1.5f)
        assertTrue("$largest of $whole at once", largest < whole * 0.13f)
    }

    @Test
    fun `without HDR nothing is above white`() {
        val behind = LightBehind()
        behind.giveRoom(1f, LightLevel.SUN, 1f)
        assertEquals(1f, behind.most, 0f)
        assertEquals(1f, behind.glint, 0f)
        behind.giveRoom(1f, LightLevel.MOON, 1f)
        assertEquals(1f, behind.glint, 0f)
    }

    @Test
    fun `a glint is less bright than its disc, and that of the moon much less than that of the sun`() {
        fun glint(body: Float, headroom: Float, intensity: Float): Float {
            val shown = LightLevel.shown(body, headroom, intensity)
            val behind = LightBehind().also { it.giveRoom(headroom, body, shown) }
            assertTrue(behind.glint <= behind.most)
            assertTrue(behind.glint <= LightThroughGlass.encoded(shown))
            assertTrue(behind.glint > 1f)
            return behind.glint - 1f
        }
        for (headroom in listOf(1.5f, 2f, 2.5f, 4f)) for (intensity in listOf(0.5f, 1f, 2f)) {
            assertTrue(glint(LightLevel.MOON, headroom, intensity) < 0.6f * glint(LightLevel.SUN, headroom, intensity))
        }
        // Behind closed clouds there is no light above white, and so no glint
        assertEquals(1f, LightBehind().also { it.giveRoom(2.5f, LightLevel.SUN, 0.4f) }.glint, 0f)
    }

    /** Sand is pale by day, and nowhere has more red than white or the brown of wet earth. */
    @Test
    fun `sand is pale and clean at every hour`() {
        for (scene in listOf(DAY, SUNSET, NIGHT, GRAY)) {
            val light = WaterLight(scene)
            for (sand in listOf(light.sand, light.drySand)) {
                val color = sand.last()
                val red = color ushr 16 and 0xFF
                val green = color ushr 8 and 0xFF
                val blue = color and 0xFF
                assertTrue("${scene.condition}: $red $green $blue", if (scene == NIGHT) blue > red && red > 60 else red > (if (scene == GRAY) 120 else 170) && blue > red * 0.4f)
                // Olive has more green than red
                assertTrue("${scene.condition}: $red $green $blue", scene == NIGHT || green <= red)
            }
        }
    }

    private companion object {
        const val SIZE = 350f
        const val CELL = 5 / 2.75f
        const val RADIUS = 30f
        const val AT = 260f
        const val DISC = 0xFFF4F6FF.toInt()
        const val SKY = 0xFF141A2A.toInt()
        val DAY = WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f)
        val SUNSET = WeatherSceneState(WeatherCondition.SUNSET, 4f, 0.25f, 0f, 0.4f)
        val NIGHT = WeatherSceneState(WeatherCondition.CLEAR_NIGHT, -40f, 0.1f, 0f, 0.4f, moonPhase = 0.45f)
        val GRAY = WeatherSceneState(WeatherCondition.HEAVY_RAIN, 30f, 0.95f, 0.5f, 0.4f)
    }
}
