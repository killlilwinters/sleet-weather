package com.sparkweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterTankTest {
    private fun sea(meters: Float) = WaveTank(WIDTH, HEIGHT).also { it.meters = meters }

    /** dp² of water, as the grid counts it. */
    private fun volume(tank: WaterTank): Float = tank.dense.sum() * tank.h * tank.h

    /** How high the water stands in each column, dp from the top. */
    private fun levels(tank: WaterTank): List<Float> = (0 until tank.nx).map { i ->
        (0 until tank.ny).first { tank.dense[tank.at(i, it)] > 0.5f || tank.isSolid(tank.at(i, it)) } * tank.h
    }

    private fun assertSound(tank: WaterTank) {
        for (p in 0 until tank.count) {
            assertTrue("a parcel is nowhere", tank.px[p].isFinite() && tank.py[p].isFinite())
            assertTrue("a parcel is outside", tank.px[p] in 0f..tank.width && tank.py[p] in 0f..tank.height)
        }
        assertTrue("too fast: ${tank.fastest()}", tank.fastest() <= 1700f)
    }

    @Test
    fun `no water is lost or squeezed in a rough sea`() {
        val sea = sea(4f)
        sea.advance(60)
        val before = volume(sea.tank)
        val parcels = sea.tank.count
        sea.advance(120 * 12)
        assertEquals(parcels, sea.tank.count)
        assertEquals(before, volume(sea.tank), before * 0.04f)
        // It fills as much of the tank as it did: water that is piled up in too few cells would not
        val filled = sea.tank.wet.count { it }
        val calm = sea(0f).also { it.advance(120) }.tank.wet.count { it }
        assertEquals(calm.toFloat(), filled.toFloat(), calm * 0.08f)
    }

    @Test
    fun `nothing a hand can do breaks it`() {
        val sea = sea(6f)
        val random = SeaRandom(2)
        repeat(300) {
            // Far more than WaterPull ever lets through
            sea.advance(4, (random.next() - 0.5f) * 6f, (random.next() - 0.5f) * 6f)
            if (it % 20 == 0) assertSound(sea.tank)
        }
        sea.meters = 0f
        sea.advance(120 * 12)
        assertSound(sea.tank)
        assertTrue("still moves at ${sea.tank.motion()}", sea.tank.motion() < 400f)
    }

    @Test
    fun `left alone it comes to rest and is level`() {
        val sea = sea(4f)
        sea.advance(120 * 5)
        val rough = sea.tank.motion()
        sea.meters = 0f
        sea.advance(120 * 15)
        assertTrue("${sea.tank.motion()} after $rough", sea.tank.motion() < rough * 0.03f)
        val levels = levels(sea.tank)
        assertTrue("$levels", levels.max() - levels.min() <= 2.1f * sea.tank.h)
    }

    @Test
    fun `at rest its surface stands at right angles to the pull`() {
        val tank = WaterTank(WIDTH, HEIGHT)
        tank.fill(tank.height * 0.5f)
        tank.friction = 0.8f
        val lean = 12f * PI.toFloat() / 180f
        tank.pullX = sin(lean)
        tank.pullY = cos(lean)
        repeat(120 * 15) { tank.step() }
        val levels = levels(tank)
        val slope = (levels[tank.nx * 9 / 10] - levels[tank.nx / 10]) / (tank.nx * 8 / 10 * tank.h)
        // Tilted to the right it stands higher there, which is nearer to the top
        assertEquals(-sin(lean) / cos(lean), slope, 0.035f)
    }

    @Test
    fun `more meters are always more sea`() {
        val heights = listOf(0.2f, 1f, 2.5f, 5f).map { meters ->
            val sea = sea(meters)
            sea.advance(120 * 6)
            var sum = 0f
            repeat(48) {
                sea.advance(15)
                sum += sea.measured
            }
            sum / 48
        }
        for ((less, more) in heights.zipWithNext()) assertTrue("$heights", more > less * 1.25f)
        assertTrue("nearly calm at 0.2 m, but $heights", heights.first() < 7f)
        val targets = (0..100).map { WaterWaves.heightOf(it * 0.2f) }
        for ((less, more) in targets.zipWithNext()) assertTrue(more > less)
        assertTrue("any sea fits into the tank", targets.last() < HEIGHT / 3f)
    }

    @Test
    fun `it moves the same on a screen of 60 and of 120 Hz`() {
        val slow = sea(2f)
        val fast = sea(2f)
        repeat(300) { slow.advance(2) }
        repeat(600) { fast.advance(1) }
        assertArrayEquals(slow.tank.px, fast.tank.px, 0f)
        assertArrayEquals(slow.tank.py, fast.tank.py, 0f)
        assertEquals(slow.seconds, fast.seconds, 1e-3f)
    }

    @Test
    fun `there is foam in a rough sea and none on a calm one`() {
        // Foam comes with the breakers, so the most of it in some seconds counts
        fun most(sea: WaveTank): Int = (1..80).maxOf {
            sea.advance(12)
            sea.froth.count
        }
        val calm = most(sea(0.3f))
        val rough = sea(5f)
        val foam = most(rough)
        assertTrue("$calm flecks", calm < 60)
        assertTrue("$foam flecks", foam > 800)
        // And it goes when the waves do
        rough.meters = 0f
        rough.advance(120 * 12)
        assertTrue("${rough.froth.count} flecks", rough.froth.count < 60)
    }

    @Test
    fun `waves of two cities are not the same`() {
        val one = WaveTank(WIDTH, HEIGHT, seed = 1).also { it.meters = 2f; it.advance(600) }
        val other = WaveTank(WIDTH, HEIGHT, seed = 2).also { it.meters = 2f; it.advance(600) }
        assertTrue(levels(one.tank).zip(levels(other.tank)).count { (a, b) -> abs(a - b) > one.tank.h } > 10)
    }

    private companion object {
        const val WIDTH = 348f
        const val HEIGHT = 167f
    }
}
