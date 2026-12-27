package com.sparkweather.core.shaders

import com.sparkweather.core.model.FallRate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/** One rain, and the phone held into it from every side. */
class FallAroundTest {
    /** What reaches the glass a second, in the wind as it is on average. */
    private fun FieldBench.arrivals(seconds: Int = 40): Float {
        var sum = 0f
        repeat(seconds * 10) {
            repeat(6) { air() }
            sum += around!!.arrivals(AREA, 0.035f)
        }
        return sum / (seconds * 10)
    }

    @Test
    fun aDropsVelocityIsItsFallAndTheWindWithoutTheWalk() {
        // From the west at 36 km/h, looking and walking north
        val bench = FieldBench().weather(5f, windKmh = 36f, windFrom = 270f).hold(walk = 1.4f).run(120f)
        val rain = bench.around!!.rain
        var e = 0f
        val n = 120 * 60
        repeat(n) { bench.air(); e += rain.e[5] }
        assertEquals(10f, e / n, 1.2f)
        assertEquals(-FallPhysics.rainFallSpeed(rain.mm[5]), rain.u[5], 1e-3f)
        // The way of whoever walks comes to meet everything, large and small alike
        bench.hold(walk = 0f)
        var still = 0f
        repeat(n) { bench.air(); still += rain.n[5] }
        bench.hold(walk = 1.4f)
        var walking = 0f
        repeat(n) { bench.air(); walking += rain.n[5] }
        assertEquals(-1.4f, (walking - still) / n, 0.5f)
    }

    @Test
    fun theFourSituationsFallOutOfTheOneVelocity() {
        fun of(pitch: Float, from: Float, kmh: Float = 40f, isSnow: Boolean = false) =
            FieldBench().weather(5f, kmh, from, isSnow = isSnow).hold(pitch).arrivals()

        val facing = of(0f, 0f)
        val side = of(0f, 90f)
        val away = of(0f, 180f)
        val overhead = of(85f, 0f, kmh = 0f)
        val upright = of(0f, 0f, kmh = 0f)
        assertTrue("$facing $side $away", facing > 20f && side < facing * 0.12f && away < 0.6f)
        assertTrue("$overhead", overhead > 10f)
        assertEquals(0f, upright, 1e-3f)
        // On its back nothing reaches the back of the glass, and what falls on the front is not its business
        assertEquals(0f, of(-90f, 0f, kmh = 0f), 1e-3f)
        // Snow, light as it is, comes at the glass far more by the wind, and swirls behind a back
        val snowFacing = of(0f, 0f, isSnow = true)
        val snowAway = of(0f, 180f, isSnow = true)
        assertTrue("$snowFacing $snowAway", snowAway > 0.01f * snowFacing && snowAway < 0.25f * snowFacing)
    }

    @Test
    fun whatArrivesIsTheFluxOfThePhysics() {
        // Upright into a steady wind against level under the open sky, for each size alone
        val bench = FieldBench().weather(5f, 30f, 0f).hold(0f).run(1f)
        val rain = bench.around!!.rain
        for (i in 4 until FallKind.SIZES) {
            val expected = FallPhysics.catchRatio(rain.fall[i], bench.around.wind, 0f, 90f, 0f)
            val straight = -bench.around.view.into(rain.e[i], rain.n[i], rain.u[i]) / rain.fall[i]
            assertEquals("${rain.mm[i]} mm", expected, straight, expected * 0.2f)
        }
    }

    @Test
    fun moreMillimetersAreMoreAndLargerDropsAndNeverALeap() {
        val drops = FieldBench().hold(85f)
        var before = -1f
        var water = 0f
        var share = 0.02f
        while (share <= 1f) {
            drops.weather(FallRate.mmPerHour(share, false))
            drops.run(0.1f)
            val around = drops.around!!
            val now = around.arrivals(AREA, 0.035f)
            if (before >= 0f) assertTrue("at $share: $before to $now", abs(now - before) < max(1.2f, before * 0.12f))
            before = now
            // Their water always grows, also where fewer and larger ones bring it
            var sum = 0f
            for (i in 0 until FallKind.SIZES) sum += around.rain.perM3[i] * around.rain.fall[i] * around.rain.mm[i].let { it * it * it }
            assertTrue("water at $share", sum >= water)
            water = sum
            share += 0.02f
        }
    }

    @Test
    fun turningAndTippingNeverLeaps() {
        // The wind held still, so that only the phone moves
        val bench = FieldBench().weather(8f, 40f, 350f).run(2f)
        val around = bench.around!!
        val view = around.view
        fun at(pitch: Float, heading: Float): Float {
            view.set(ScreenGravity.Pose(0f, pitch), heading)
            return around.arrivals(AREA, 0.035f)
        }
        val most = at(0f, 350f)
        for (pitch in -90..90 step 15) {
            var before = at(pitch.toFloat(), 0f)
            for (heading in 1..720) {
                val now = at(pitch.toFloat(), heading.toFloat())
                assertTrue("pitch $pitch, heading $heading: $before to $now", abs(now - before) < most * 0.03f)
                before = now
            }
        }
        for (heading in 0..345 step 15) {
            var before = at(-90f, heading.toFloat())
            for (pitch in -89..180) {
                val now = at(pitch.toFloat(), heading.toFloat())
                assertTrue("heading $heading, pitch $pitch: $before to $now", abs(now - before) < most * 0.03f)
                before = now
            }
        }
        // 359 and 0 degrees are neighbors like any others
        assertEquals(at(0f, 359.99f), at(0f, 0f), most * 0.001f)
    }

    @Test
    fun theFewAllLandAndTheManyAreHeldBack() {
        assertEquals(1f, FallAround.kept(1f, 30f), 0.01f)
        var before = 0f
        for (n in 1..400) {
            val now = FallAround.kept(n.toFloat(), 30f)
            assertTrue(now > before && now < 30f)
            before = now
        }
    }

    @Test
    fun theGlassCatchesTheMillimetersThatFlyAtIt() {
        fun caught(pitch: Float, kmh: Float, from: Float) =
            FieldBench().weather(6f, kmh, from).hold(pitch).run(0.5f).around!!.also { it.arrivals(AREA, 0.035f) }.caughtMm
        // Face down under a calm sky just what falls, upright nothing, and into a storm far more
        assertEquals(6f, caught(90f, 0f, 0f), 0.5f)
        assertEquals(0f, caught(0f, 0f, 0f), 0.01f)
        assertTrue(caught(0f, 60f, 0f) > 11f)
        assertEquals(0f, caught(0f, 60f, 180f), 0.1f)
    }

    @Test
    fun unknownWindIsNone() {
        val bench = FieldBench()
        bench.sky.set(
            com.sparkweather.core.model.WeatherCondition.HEAVY_RAIN.toSceneState().copy(precipIntensity = 0.7f, windMs = 12f, windFromDeg = null)
        )
        bench.run(5f)
        assertEquals(0f, bench.around!!.wind, 0f)
    }

    private companion object {
        /** A phone, m². */
        const val AREA = 0.0098f
    }
}
