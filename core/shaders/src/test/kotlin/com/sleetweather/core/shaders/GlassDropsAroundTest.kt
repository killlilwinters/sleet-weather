package com.sleetweather.core.shaders

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the rain, snow and fog around the viewer do on the glass, and how it feels. */
class GlassDropsAroundTest {
    private class Glass(val bench: FieldBench) {
        val drops = GlassDrops(null).apply { around = bench.around }
        val water get() = drops.simulation
        var goesOn = true
            private set

        /** The water of all drops that hit, dp³. */
        var landed = 0f
            private set
        private val landing = object : GlassLanding by drops {
            override val room get() = drops.room
            override fun drop(x: Float, y: Float, mm: Float, speed: Float) {
                val r = minOf(mm * FallScales.DROP_DP_PER_MM, FallScales.WIDEST_DROP_DP)
                landed += GlassDropSimulation.CAP_VOLUME * r * r * r
                drops.drop(x, y, mm, speed)
            }
        }

        fun run(seconds: Float, each: () -> Unit = {}) = apply {
            repeat((seconds * 60).toInt()) {
                bench.air()
                val sky = bench.sky
                goesOn = drops.frame(bench.nanos, bench.gravity.read(bench.nanos), IntSize(bench.w.toInt(), bench.h.toInt()), bench.density, sky.precip)
                bench.simulation.step(
                    bench.nanos, sky.precip, sky.isSnowing, 0f, 0f, sky.isSnowing, false, bench.w, bench.h, bench.px, bench.density, 0f, 0f,
                    around = bench.around, landing = landing
                )
                each()
            }
        }
    }

    private fun assertBalance(glass: Glass) {
        val water = glass.water
        val out = water.water() + water.dried + water.ranOff
        assertEquals(glass.landed, out, glass.landed * 0.01f + 1f)
    }

    @Test
    fun rainInTheFaceRunsDownTheGlassAndNoWaterIsMadeOrLost() {
        val glass = Glass(FieldBench().weather(10f, 50f, 0f)).run(20f)
        assertTrue(glass.landed > 0f && glass.water.ranOff > 0f)
        assertBalance(glass)
        // With the back to the wind the glass runs dry
        glass.bench.hold(heading = 180f)
        glass.run(3f)
        val then = glass.landed
        glass.run(10f)
        assertTrue(glass.landed - then < then * 0.02f)
        assertBalance(glass)
    }

    @Test
    fun moreMillimetersAreMoreWaterOnTheGlassOverhead() {
        var before = 0f
        for (mm in listOf(0.3f, 1f, 4f, 15f, 50f)) {
            val glass = Glass(FieldBench().weather(mm).hold(pitch = 80f)).run(6f)
            val from = glass.landed
            var most = 0
            glass.run(12f) { most = maxOf(most, glass.water.fullDrops) }
            val landed = glass.landed - from
            assertTrue("$mm mm/h: $landed after $before", landed > before * 1.15f)
            before = landed
            assertBalance(glass)
            // Never all that there is room for
            assertTrue("$most", most < GlassDropSimulation.MAX_DROPS * 0.9f)
        }
    }

    @Test
    fun fogSettlesInSmallDropletsThatGoAgain() {
        val glass = Glass(FieldBench().weather(0f, 6f, 90f, isFog = true)).run(5f)
        assertTrue(glass.water.hasWater)
        var most = 0f
        var sum = 0
        var n = 0
        glass.run(60f) {
            for (i in 0 until GlassDropSimulation.MAX_DROPS) {
                if (!glass.water.live[i]) continue
                most = maxOf(most, glass.water.radius[i])
                sum++
            }
            n++
        }
        assertTrue("$most dp", most in 1.2f..4.5f)
        assertTrue("${sum / n}", sum / n in 10..60)
        assertTrue(glass.goesOn)
        // The fog lifts, and the glass is dry and asleep half a minute later
        glass.bench.sky.fog = 0f
        glass.run(35f)
        assertTrue(!glass.water.hasWater && !glass.goesOn)
    }

    @Test
    fun aDropIsFeltByItsSizeAndSpeed() {
        val drizzle = GlassDrops.feltOf(0.5f, 2f)
        val rain = GlassDrops.feltOf(1.5f, 5.5f)
        val large = GlassDrops.feltOf(4f, 8.8f)
        val blown = GlassDrops.feltOf(1.5f, 17f)
        assertTrue("$drizzle $rain $blown $large", drizzle < 0.15f && rain in 0.3f..0.6f && blown > rain * 1.2f && large == 1f)
    }

    @Test
    fun hitsComeMoreOftenWithTheMillimetersAndNeverLikeAMotor() {
        fun ticks(mm: Float, isFog: Boolean = false): List<Int> {
            // The frames in which something is felt
            val felt = ArrayList<Int>()
            val glass = Glass(FieldBench().weather(mm, isFog = isFog).hold(pitch = 80f)).run(5f)
            var before = glass.drops.taps
            var frame = 0
            glass.run(30f) {
                frame++
                if (glass.drops.taps > before) felt += frame
                before = glass.drops.taps
            }
            return felt
        }
        assertEquals(0, ticks(0f, isFog = true).size)
        val counts = listOf(0.3f, 3f, 50f).map { ticks(it) }
        val rates = counts.map { it.size / 30f }
        assertTrue("$rates", rates[0] in 0.3f..2.2f && rates[1] > rates[0] && rates[2] > rates[1] * 1.3f && rates[2] < 7f)
        // Irregular: the gaps in a downpour spread by half of what they are on average, and more
        val gaps = counts.last().zipWithNext { a, b -> (b - a).toFloat() }
        val mean = gaps.average()
        val spread = kotlin.math.sqrt(gaps.map { (it - mean) * (it - mean) }.average())
        assertTrue("$mean $spread", spread > mean * 0.4)
    }
}
