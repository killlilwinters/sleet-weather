package com.sparkweather.core.shaders

import com.sparkweather.core.model.WeatherCondition
import com.sparkweather.core.model.WeatherSceneState
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterAtlasTest {
    private fun full(half: Short): Float {
        val bits = half.toInt() and 0xFFFF
        val sign = if (bits and 0x8000 != 0) -1f else 1f
        val exponent = bits shr 10 and 0x1F
        val rest = (bits and 0x3FF) / 1024f
        return sign * if (exponent == 0) rest * 2f.pow(-14) else (1f + rest) * 2f.pow(exponent - 15)
    }

    private class Sea(meters: Float, width: Float = 350f, height: Float = 169f, steps: Int = 700, pull: Float = 0f) {
        val water = WaveTank(width, height, mostWidth = 350f, mostHeight = 350f).also { it.meters = meters }
        val light = WaterLight(WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f))
        val atlas = WaterAtlas(water.tank, water.field)

        init {
            repeat(steps) { water.advance(1, if (it > steps - 60) pull else 0f, 1f) }
        }

        fun fill() {
            water.field.frame()
            water.field.prepare(light, 0.3f, water.seconds)
            atlas.fill(light)
        }

        fun at(column: Int, row: Int, channel: Int) = atlas.halves[(row * atlas.columns + column) * 4 + channel]
    }

    @Test
    fun `half a float is as exact as it can be`() {
        for (value in floatArrayOf(0f, 1f, -1f, 0.5f, 0.1f, -8.4f, 3.14159f, 24.7f, -31.99f, 348.3f, 0.0003f, 65000f)) {
            assertEquals(value, full(WaterAtlas.half(value)), abs(value) / 2048f + 1e-7f)
        }
        // Every color comes back as it was
        for (level in 0..255) assertEquals(level, (full(WaterAtlas.half(level / 255f)) * 255f + 0.5f).toInt())
    }

    @Test
    fun `the colors, the surface and the light arrive as they are`() {
        val sea = Sea(2.5f).also { it.fill() }
        val field = sea.water.field
        for (i in 0 until WaterLight.DEPTHS) assertEquals(sea.light.deep[i] and 0xFF, (full(sea.at(Tone.DEEP + i, 0, 2)) * 255f + 0.5f).toInt())
        for (i in 0 until WaterLight.SANDS) assertEquals(sea.light.drySand[i] shr 8 and 0xFF, (full(sea.at(Tone.DRY_SAND + i, 0, 1)) * 255f + 0.5f).toInt())
        assertEquals(sea.light.glowSoft shr 16 and 0xFF, (full(sea.at(Tone.GLOW_SOFT, 0, 0)) * 255f + 0.5f).toInt())
        for (j in field.topPoint until field.high step 7) for (i in 0 until field.points step 5) {
            val row = WaterAtlas.HEAD + j - field.topPoint
            assertEquals(field.skin[j * field.wide + i], full(sea.at(i, row, 0)), 0.01f)
            assertEquals(field.lit[j * field.wide + i], full(sea.at(i, row, 1)), 0.002f)
        }
    }

    /** What the shader skips must be empty, near a wall too, where looks come back from the mirror. */
    @Test
    fun `nothing is seen over the height from which the shader looks`() {
        for (sea in listOf(Sea(5f), Sea(1f, pull = -0.9f), Sea(2.5f, width = 169f, pull = 0.8f), Sea(3f, height = 350f), Sea(0.3f))) {
            sea.fill()
            val tank = sea.water.tank
            val field = sea.water.field
            val columns = ceil(tank.width / CELL).toInt()
            val rows = ceil(tank.height / CELL).toInt()
            val painter = WaterPainter(tank, field, columns, rows, CELL)
            painter.frame(0f, tank.height, columns, rows)
            painter.prepare(sea.light, 0.3f, sea.water.seconds)
            val colors = IntArray(columns * rows)
            painter.paint(colors, painter.Lines())
            for (x in 0 until columns) {
                val at = ((x + 0.5f) * CELL / field.pitch).coerceAtMost(field.points - 1.001f)
                val i = at.toInt()
                val a = full(sea.at(i, WaterAtlas.SAND, 3))
                val limit = tank.floor - (a + (full(sea.at(i + 1, WaterAtlas.SAND, 3)) - a) * (at - i))
                for (y in 0 until rows) {
                    val height = tank.top + (y + 0.5f) * CELL
                    if (height >= limit || height > sea.atlas.dropsFrom) break
                    assertEquals("column $x, row $y", 0, colors[y * columns + x])
                }
            }
        }
    }

    @Test
    fun `it stays within what was made for the largest card`() {
        for ((width, height) in listOf(350f to 169f, 169f to 169f, 350f to 350f)) {
            val sea = Sea(4f, width, height, steps = 200).also { it.fill() }
            assertTrue("${sea.atlas.rows}", sea.atlas.rows <= sea.atlas.mostRows)
            assertTrue(sea.atlas.halves.size == sea.atlas.columns * sea.atlas.mostRows * 4)
        }
    }

    @Test
    fun `every uniform of the shader is set and no other`() {
        val sea = Sea(1f, steps = 10).also { it.fill() }
        val moment = WaterMoment()
        moment.take(sea.water.tank, sea.water.field, sea.atlas, sea.light, 0f)
        val given = HashMap<String, Int>()
        moment.show({ name, values -> given[name] = values.size }, 350f, 169f, 0f, CELL, 26f, 176f, 84f)
        val declared = Regex("""uniform float(\d?) (\w+)(?:\[(\d+)])?;""").findAll(WATER_AGSL)
            .associate { it.groupValues[2] to (it.groupValues[1].toIntOrNull() ?: 1) * (it.groupValues[3].toIntOrNull() ?: 1) }
        assertEquals(declared, given)
    }

    private companion object {
        const val CELL = 5f / 2.75f
    }
}
