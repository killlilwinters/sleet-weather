package com.sparkweather.core.shaders

import com.sparkweather.core.model.WeatherCondition
import com.sparkweather.core.model.WeatherSceneState
import com.sparkweather.core.shaders.WaterOptics.EYE_AWAY
import com.sparkweather.core.shaders.WaterOptics.LOOKS
import com.sparkweather.core.shaders.WaterOptics.SKEW
import com.sparkweather.core.shaders.WaterOptics.THICK
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is seen of the water against where the water is. */
class WaterSightTest {
    private class Case(val name: String, val degrees: Float, val width: (Float) -> Float, val height: (Float) -> Float)

    /**
     * Wherever a cell has a color of water some of it must lie on the way of the look, over the sand. A
     * strip of still water once stood behind the bank of a tank that leaned over and was dry there.
     */
    @Test
    fun `no water is seen where there is none`() {
        val poses = floatArrayOf(-90f, -60f, -35f, -20f, 0f, 20f, 35f, 60f, 90f, 180f)
        val still = SIZES.flatMap { (w, h) -> poses.map { Case("$w x $h, $it degrees", it, { w }, { h }) } }
        val pulled = floatArrayOf(-50f, 0f, 50f).flatMap { a ->
            listOf(
                Case("narrower, $a degrees", a, { FULL + (HALF - FULL) * it }, { HALF }),
                Case("wider, $a degrees", a, { HALF + (FULL - HALF) * it }, { HALF }),
                Case("lower, $a degrees", a, { FULL }, { FULL + (HALF - FULL) * it }),
                Case("higher, $a degrees", a, { FULL }, { HALF + (FULL - HALF) * it })
            )
        }
        (still + pulled).parallelStream().forEach(::check)
    }

    private fun check(case: Case) {
        val water = WaveTank(case.width(0f), case.height(0f), mostWidth = FULL, mostHeight = FULL).also { it.meters = 2.5f }
        val most = ceil(FULL / CELL).toInt() + 4
        val painter = WaterPainter(water.tank, water.field, most, most, CELL)
        val colors = IntArray(most * most)
        val ofWater = (LIGHT.deep + LIGHT.mirror).toSet() - (LIGHT.sand + LIGHT.drySand).toSet()
        val place = WaterPlace()
        water.advance(240)
        for (frame in 0 until 180) {
            val t = frame / 60f
            val a = case.degrees * PI.toFloat() / 180f * min(t / 0.4f, 1f)
            val share = min(t / 0.5f, 1f)
            place.follow(0f, 0f, case.width(share), case.height(share))
            water.walls.aim(place, 2)
            water.advance(2, sin(a), cos(a))
            if (frame % 12 != 11) continue
            val tank = water.tank
            val columns = ceil(tank.width / CELL).toInt()
            val rows = ceil(tank.height / CELL).toInt()
            painter.frame(0f, tank.height, columns, rows)
            painter.prepare(LIGHT, 0.3f, water.seconds)
            painter.paint(colors, painter.Lines())
            val near = near(tank)
            for (y in 0 until rows) for (x in 0 until columns) {
                if (colors[y * most + x] !in ofWater) continue
                val px = (x + 0.5f) * CELL
                val py = tank.floor - tank.height + (y + 0.5f) * CELL
                assertTrue("${case.name}, after $t s: water in column $x, row $y", meets(water, near, px, py))
            }
        }
    }

    /** Cells of the tank with water in them or beside them. */
    private fun near(tank: WaterTank) = BooleanArray(tank.nx * tank.ny).also { near ->
        for (p in 0 until tank.count) {
            val i = (tank.px[p] / tank.h).toInt()
            val j = (tank.py[p] / tank.h).toInt()
            for (b in max(0, j - NEAR - 1)..min(tank.ny - 1, j + NEAR)) for (a in max(0, i - NEAR - TONGUE)..min(tank.nx - 1, i + NEAR + TONGUE)) near[b * tank.nx + a] = true
        }
    }

    private fun meets(water: WaveTank, near: BooleanArray, x: Float, y: Float): Boolean {
        val tank = water.tank
        val field = water.field
        for (k in 0..LOOKS * PARTS) {
            val z = k / (LOOKS * PARTS).toFloat()
            val px = field.mirrored(field.eyeX + (x - field.eyeX) * (1f + z * THICK / EYE_AWAY) + z * SKEW)
            val py = field.eyeY + (y - field.eyeY) * (1f + z * THICK / EYE_AWAY)
            // A look can run along the bank and just not go into it
            if (py > field.sandAt(px) + 2f * tank.h) return false
            if (near[min((py / tank.h).toInt(), tank.ny - 1) * tank.nx + min((px / tank.h).toInt(), tank.nx - 1)]) return true
        }
        return false
    }

    /** What is thrown onto the bank stays on it: the sand of a leaning tank is dry and has no foam in it. */
    @Test
    fun `nothing falls through the sand`() {
        for ((w, h) in SIZES) {
            val water = WaveTank(w, h, mostWidth = FULL, mostHeight = FULL).also { it.meters = 5f }
            repeat(120 * 6) {
                val a = -0.9f * sin(it / 60f)
                water.advance(1, sin(a), cos(a))
                val froth = water.froth
                val deepest = (0 until froth.count).maxOfOrNull { n -> froth.y[n] - water.tank.groundAt(froth.x[n]) } ?: 0f
                assertEquals("$w x $h", 0f, max(deepest, 0f), 0f)
            }
        }
    }

    private companion object {
        const val FULL = 350f
        const val HALF = 169f
        const val CELL = 5f / 2.75f
        const val PARTS = 4

        /** The surface reaches so many cells beyond the last parcel, with the small waves on it. */
        const val NEAR = 2

        /** Further back the edge of a wave can be ahead of the parcels, which know of no depth: so many cells more. And a sheet lies on the sand, one cell over the bed. */
        const val TONGUE = 4
        val SIZES = listOf(HALF to HALF, FULL to HALF, FULL to FULL)
        val LIGHT = WaterLight(WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f))
    }
}
