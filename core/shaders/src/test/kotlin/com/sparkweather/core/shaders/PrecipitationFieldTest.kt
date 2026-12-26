package com.sparkweather.core.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.tan

/** The rain and snow in the air around the viewer, as the screen shows them. */
class PrecipitationFieldTest {
    @Test
    fun uprightInCalmWeatherItLooksAsItAlwaysDid() {
        for (isSnow in listOf(false, true)) for (px in listOf(5f, 8f)) {
            val mm = if (isSnow) 1f else 2.5f
            val picture = FieldBench(px = px, isAround = false).weather(mm, isSnow = isSnow).run(6f).lightOver(8f)
            val around = FieldBench(px = px).weather(mm, isSnow = isSnow).run(6f).lightOver(8f)
            assertTrue("snow $isSnow, $px px: $around for $picture", around / picture in 0.75f..1.55f)
        }
    }

    @Test
    fun harderRainAndSnowAreMoreWithoutAStep() {
        for (isSnow in listOf(false, true)) {
            var before = 0f
            for (mm in if (isSnow) listOf(0.1f, 0.3f, 1f, 3f, 10f) else listOf(0.1f, 0.5f, 2.5f, 10f, 50f)) {
                val now = FieldBench().weather(mm, isSnow = isSnow).run(5f).lightOver(8f)
                assertTrue("$mm mm/h: $now after $before", now > before * 1.2f)
                before = now
            }
            // Readable in the heaviest there is: the sum of all of it covers one part in thirty
            assertTrue("$before", before < 0.035f)
        }
    }

    @Test
    fun rainFromTheSideLeansByItsWindAndFall() {
        // 30 km/h from the left: a drop of 1.5 mm falls at 5.5 m/s and drifts at 8.3
        val bench = FieldBench().weather(5f, 30f, 270f).run(3f)
        val before = bench.field().places()
        bench.frame()
        val after = bench.field().places()
        // The same drop one frame on is as deep, further down and by that wind further right, and never further left
        val meters = WindowView.focalPx(bench.h) / 60f
        fun isOneOn(a: Triple<Float, Float, Float>, b: Triple<Float, Float, Float>, side: Float): Boolean {
            val across = (b.first - a.first) * side * a.third / meters
            val down = (b.second - a.second) * a.third / meters
            return abs(b.third - a.third) < 0.04f && across in 5f..12f && down in 2f..9f
        }
        val right = before.count { a -> after.any { isOneOn(a, it, 1f) } }
        val left = before.count { a -> after.any { isOneOn(a, it, -1f) } }
        assertTrue("$right against $left of ${before.size}", right > before.size * 0.6f && right > left * 2)
    }

    @Test
    fun aTurnCarriesTheWorldPastTheWindowTheOtherWay() {
        // Snow that hardly moves by itself. A turn of one degree to the right moves everything left by as much
        val bench = FieldBench().weather(1f, isSnow = true).hold(heading = 359f).run(3f)
        val focal = WindowView.focalPx(bench.h)
        val expected = focal * tan(Math.toRadians(1.0)).toFloat()
        for (heading in listOf(359.5f, 0f, 1f, 2f)) {
            val from = bench.heading
            val turned = if (heading < from) heading + 360f - from else heading - from
            val before = bench.field().places().toList()
            bench.hold(heading = heading)
            bench.frame()
            val after = bench.field().places()
            var seen = 0
            for ((x, y, _) in before) {
                if (abs(x - bench.w / 2) > bench.w * 0.3f || abs(y - bench.h / 2) > bench.h * 0.3f) continue
                val goal = x - expected * turned
                if (after.any { abs(it.first - goal) < 14f && abs(it.second - y) < 14f }) seen++ else seen--
            }
            assertTrue("$from to $heading: $seen", seen > 10)
        }
    }

    @Test
    fun nothingComesOrGoesInFullView() {
        // Whatever is close and well inside the picture was there a frame ago, also as the phone turns fast
        for (isSnow in listOf(false, true)) {
            val bench = FieldBench().weather(3f, 20f, 40f, isSnow = isSnow).run(4f)
            var heading = 0f
            var before = bench.field().places()
            repeat(240) {
                heading += 3f
                bench.hold(heading = heading, pitch = 30f)
                if (it > 30) {
                    bench.frame()
                    val after = bench.field().places()
                    for ((x, y, z) in after) {
                        if (z > 2f || z < 0.6f || x < 500f || x > 580f || y < 900f || y > 1260f) continue
                        assertTrue("$x $y $z", before.any { b -> abs(b.third - z) < 0.4f && abs(b.first - x) < 700f && abs(b.second - y) < 700f })
                    }
                    before = after
                } else {
                    bench.frame()
                    before = bench.field().places()
                }
            }
        }
    }

    @Test
    fun overheadItComesOutOfOnePointAndGrows() {
        val bench = FieldBench().weather(10f).hold(pitch = 90f).run(3f)
        val before = bench.field().places()
        bench.frame()
        val after = bench.field().places()
        var outward = 0
        var inward = 0
        for ((x, y, z) in before) {
            val dx = x - bench.w / 2
            val dy = y - bench.h / 2
            val now = after.filter { it.third < z && z - it.third < 0.17f }
                .firstOrNull { abs(dx * (it.second - bench.h / 2) - dy * (it.first - bench.w / 2)) < 900f } ?: continue
            if (abs(now.first - bench.w / 2) >= abs(dx) - 0.5f) outward++ else inward++
        }
        assertTrue("$outward outward, $inward inward", outward > 8 && outward > inward * 3)
    }

    @Test
    fun whatLandsIsWhatThePhysicsSends() {
        val bench = FieldBench().weather(3f).hold(pitch = 85f).run(3f)
        bench.drops.clear()
        var expected = 0f
        repeat(60 * 60) {
            bench.frame()
            expected += FallAround.kept(bench.around!!.arrivals(bench.area(), bench.halfWidth()), FallScales.MOST_DROPS_PER_S) / 60f
        }
        assertEquals(expected, bench.drops.size.toFloat(), expected * 0.15f)
        // Straight at the glass, as fast as they fall
        for ((mm, speed) in bench.drops) assertEquals(FallPhysics.rainFallSpeed(mm), speed, 0.5f)
    }

    @Test
    fun facingTheWindItLandsAndWithTheBackToItItStops() {
        val bench = FieldBench().weather(5f, 50f, 0f).run(3f)
        bench.drops.clear()
        bench.run(10f)
        assertTrue("${bench.drops.size}", bench.drops.size > 100)
        assertTrue(bench.grazes > 50)
        bench.hold(heading = 180f).run(1f)
        bench.drops.clear()
        bench.run(20f)
        assertTrue("${bench.drops.size}", bench.drops.size < 6)
        // It is still seen, on its way from here
        assertTrue(bench.field().places().size > 20)
    }

    @Test
    fun dryFlakesBounceOffAndWetOnesStay() {
        fun stay(tempC: Float): Int = FieldBench().weather(3f, 25f, 0f, isSnow = true, tempC = tempC).run(3f).also { it.flakes.clear() }.run(60f).flakes.size
        val dry = stay(-8f)
        val wet = stay(1.5f)
        assertTrue("$dry dry, $wet wet", wet > 20 && dry < wet / 3)
    }

    @Test
    fun aWalkBringsTheSnowToTheGlass() {
        val still = FieldBench().weather(2f, isSnow = true, tempC = 1f).run(4f)
        still.flakes.clear()
        still.run(40f)
        assertEquals(0, still.flakes.size)
        still.hold(walk = 1.4f).run(4f)
        still.flakes.clear()
        still.run(40f)
        assertTrue("${still.flakes.size}", still.flakes.size > 8)
    }

    @Test
    fun aFullGlassTakesNoMoreAndADrySkyEnds() {
        val bench = FieldBench().weather(20f).hold(pitch = 85f)
        bench.room = 0f
        bench.run(5f)
        assertTrue(bench.drops.isEmpty())
        bench.sky.precip = 0f
        bench.run(6f)
        assertEquals(0, bench.field().places().size)
        assertTrue(!bench.field().isBusy && !bench.simulation.isActive)
    }
}
