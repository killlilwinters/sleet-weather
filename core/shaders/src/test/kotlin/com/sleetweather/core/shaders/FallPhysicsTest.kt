package com.sleetweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/** The numbers of [FallPhysics] against what is measured outdoors. */
class FallPhysicsTest {
    private fun assertNear(expected: Float, actual: Float, share: Float, what: String = "") =
        assertEquals(what, expected, actual, abs(expected) * share)

    @Test
    fun dropsFallAsFastAsMeasured() {
        for ((mm, speed) in listOf(0.2f to 0.72f, 0.5f to 2.06f, 1f to 4.03f, 2f to 6.49f, 3f to 8.06f, 4f to 8.83f, 5f to 9.09f)) {
            assertNear(speed, FallPhysics.rainFallSpeed(mm), 0.06f, "$mm mm")
        }
        // Without a jump where one formula takes over from the other
        assertEquals(FallPhysics.rainFallSpeed(0.599f), FallPhysics.rainFallSpeed(0.601f), 0.07f)
        // And flakes far slower, wet ones faster than dry
        assertNear(1f, FallPhysics.snowFallSpeed(5f, 0f), 0.1f)
        assertTrue(FallPhysics.snowFallSpeed(5f, 1f) in 1.3f..2.2f)
    }

    /** mm of water an hour in all drops of a rain, and their mean size by mass. */
    private fun waterOf(mmPerHour: Float, n0: Float, slope: Float, speedOf: (Float) -> Float): Pair<Float, Float> {
        var water = 0.0
        var mass = 0.0
        var sized = 0.0
        var d = 0.05f
        while (d < 8f) {
            val n = n0 * exp(-slope * d) * 0.05f
            val volume = PI / 6 * d * d * d
            water += n * volume * speedOf(d)
            mass += n * volume
            sized += n * volume * d
            d += 0.05f
        }
        // mm³ through a m² each second, to mm an hour
        return (water * 3600 / 1e6).toFloat() to (sized / mass).toFloat()
    }

    @Test
    fun aRainOfSoManyMillimetersBringsSoManyMillimeters() {
        var before = 0f
        for (rate in listOf(0.1f, 0.3f, 1f, 3f, 10f, 20f, 35f, 50f)) {
            val (water, size) = waterOf(rate, FallPhysics.rainN0(rate), FallPhysics.rainSlope(rate), FallPhysics::rainFallSpeed)
            assertTrue("$rate mm/h brings $water", water / rate in 0.6f..1.65f)
            assertTrue("at $rate mm/h drops have $size mm", size > before)
            before = size
        }
        // Drizzle has drops of half a millimeter, a cloudburst of two to three
        assertTrue(waterOf(0.2f, FallPhysics.rainN0(0.2f), FallPhysics.rainSlope(0.2f), FallPhysics::rainFallSpeed).second < 0.75f)
        assertTrue(before > 1.9f)
    }

    @Test
    fun snowBringsItsWaterToo() {
        for (rate in listOf(0.2f, 1f, 3f, 10f)) {
            // By the size of the drop a flake melts to: it is that which the counts are for
            val (water, _) = waterOf(rate, FallPhysics.snowN0(rate), FallPhysics.snowSlope(rate)) { 1f }
            assertTrue("$rate mm/h brings $water", water / rate in 0.5f..2f)
        }
    }

    @Test
    fun aPaneCatchesWhatTheFluxThroughItIs() {
        fun rain(mm: Float, kmh: Float, tilt: Float, azimuth: Float) =
            FallPhysics.catchRatio(FallPhysics.rainFallSpeed(mm), kmh / 3.6f, 0f, tilt, azimuth)
        // Level and facing the sky it is the rain gauge's millimeters, whatever the wind
        for (kmh in listOf(0f, 20f, 60f)) assertEquals(1f, rain(1.5f, kmh, 0f, 0f), 1e-4f)
        // Upright into the wind, across it and with the back to it
        assertNear(1.54f, rain(1.5f, 30f, 90f, 0f), 0.06f)
        assertEquals(0f, rain(1.5f, 30f, 90f, 90f), 1e-4f)
        assertEquals(0f, rain(1.5f, 30f, 90f, 180f), 1e-4f)
        // Leaned back by half into the wind
        assertNear(1.80f, rain(1.5f, 30f, 45f, 0f), 0.06f)
        // Leaned away from a light wind: small drops miss it, large ones still arrive
        assertEquals(0f, rain(0.3f, 15f, 45f, 180f), 1e-4f)
        assertEquals(0f, rain(1f, 15f, 45f, 180f), 1e-4f)
        assertNear(0.30f, rain(2.5f, 15f, 45f, 180f), 0.12f)
        // Straight against its way it catches the most, and a flake of 1 m/s eight times what falls
        assertNear(1.84f, hypot(1f, 30f / 3.6f / FallPhysics.rainFallSpeed(1.5f)), 0.03f)
        assertNear(8.33f, FallPhysics.catchRatio(1f, 30f / 3.6f, 0f, 90f, 0f), 0.01f)
        // Named by where it comes from: a wind from the west goes east
        assertEquals(5f, FallPhysics.airEast(5f, 270f), 1e-3f)
        assertEquals(0f, FallPhysics.airNorth(5f, 270f), 1e-3f)
        assertEquals(-5f, FallPhysics.airNorth(5f, 0f), 1e-3f)
    }

    @Test
    fun aBackSheltersFromRainSharplyAndFromSnowHardly() {
        val wind = 30f / 3.6f
        val large = FallPhysics.crispness(FallPhysics.rainFallSpeed(2.5f), wind)
        val flake = FallPhysics.crispness(1f, wind)
        assertTrue("$large $flake", large > 0.85f && flake < 0.3f)
        // No drop that would be seen is carried back to the glass, and most dry flakes can be
        for (kmh in listOf(5f, 10f, 30f, 60f, 100f)) {
            assertEquals("$kmh km/h", 0f, FallPhysics.swirls(FallPhysics.rainFallSpeed(FallScales.LEAST_DROP_MM), kmh / 3.6f), 0.15f)
            assertEquals("$kmh km/h", 0f, FallPhysics.swirls(FallPhysics.rainFallSpeed(1f), kmh / 3.6f), 1e-4f)
        }
        assertTrue(FallPhysics.swirls(1f, wind) > 0.6f)

        // From behind: dry in the middle, wet beside the shoulders and over the head
        fun lee(right: Float, up: Float, ahead: Float = 0.3f) = FallPhysics.inLee(right, up, ahead, 0f, -1f, 8f)
        assertEquals(1f, lee(0f, 0f), 1e-3f)
        assertEquals(0f, lee(0.4f, 0f), 1e-3f)
        assertEquals(0f, lee(0f, 0.4f), 1e-3f)
        // Never from ahead
        assertEquals(0f, FallPhysics.inLee(0f, 0f, 0.3f, 0f, -1f, -8f), 0f)
    }

    @Test
    fun largeDropsSplashSoonerAndFollowGustsLater() {
        assertNear(7.9f, FallPhysics.splashesFrom(1f), 0.01f)
        assertNear(4.57f, FallPhysics.splashesFrom(3f), 0.01f)
        assertTrue(FallPhysics.followsAfter(FallPhysics.rainFallSpeed(4f)) > 0.8f)
        assertTrue(FallPhysics.followsAfter(FallPhysics.snowFallSpeed(4f, 0f)) < 0.12f)
    }

    @Test
    fun snowIsWetWhereAWetThermometerMelts() {
        assertEquals(0f, FallPhysics.wetness(-5f, 90f), 1e-3f)
        assertEquals(1f, FallPhysics.wetness(2f, 95f), 1e-3f)
        // In dry air a flake stays cold at the same temperature
        assertTrue(FallPhysics.wetness(2f, 40f) < 0.3f)
        // Dry snow bounces off a glass in the wind, wet snow stays
        assertTrue(FallPhysics.sticks(8f, 0f) < 0.05f)
        assertTrue(FallPhysics.sticks(1.5f, 1f) > 0.6f)
        var before = FallPhysics.wetness(-3f, 90f)
        var t = -3f
        while (t < 4f) {
            t += 0.1f
            val now = FallPhysics.wetness(t, 90f)
            assertTrue(now >= before && now - before < 0.15f)
            before = now
        }
    }

    @Test
    fun nothingIsAStateOfItsOwn() {
        // From drizzle to cloudburst in steps of 2%: no number leaps
        var rate = 0.05f
        while (rate < 60f) {
            val next = rate * 1.02f
            assertNear(FallPhysics.rainN0(rate), FallPhysics.rainN0(next), 0.06f, "$rate")
            assertNear(FallPhysics.rainSlope(rate), FallPhysics.rainSlope(next), 0.03f, "$rate")
            rate = next
        }
    }
}
