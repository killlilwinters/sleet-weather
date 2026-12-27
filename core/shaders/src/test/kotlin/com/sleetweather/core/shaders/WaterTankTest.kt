package com.sleetweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterTankTest {
    private fun sea(meters: Float, width: Float = WIDTH, height: Float = HEIGHT) =
        WaveTank(width, height, mostWidth = WIDTH, mostHeight = WIDTH).also { it.meters = meters }

    /** dp² of water, as the grid counts it. */
    private fun volume(tank: WaterTank): Float = tank.dense.sum() * tank.h * tank.h

    /** How high the water stands in each column, dp from the top of the tank. */
    private fun levels(tank: WaterTank): List<Float> = (0 until tank.columns).map { i ->
        (tank.topRow until tank.ny).first { tank.dense[tank.at(i, it)] > 0.5f || tank.isSolid(tank.at(i, it)) } * tank.h - tank.top
    }

    /** Each has a tank of its own, so they need not wait for each other. */
    private fun <T> inEach(cases: List<T>, check: (T) -> Unit) = cases.parallelStream().forEach(check)

    private fun assertSound(tank: WaterTank) {
        for (p in 0 until tank.count) {
            assertTrue("a parcel is nowhere", tank.px[p].isFinite() && tank.py[p].isFinite())
            assertTrue("a parcel is outside: ${tank.px[p]} of ${tank.width}", tank.px[p] in 0f..tank.width)
            assertTrue("a parcel is outside: ${tank.py[p]} of ${tank.top} to ${tank.floor}", tank.py[p] in tank.top..tank.floor)
        }
        assertTrue("too fast: ${tank.fastest()}", tank.fastest() <= 1700f)
    }

    @Test
    fun `no water is lost or squeezed in a rough sea`() {
        inEach(SIZES) { size ->
            val sea = sea(4f, size.first, size.second)
            sea.advance(60)
            val before = volume(sea.tank)
            val parcels = sea.tank.count
            sea.advance(120 * 8)
            assertEquals("$size", parcels, sea.tank.count)
            assertEquals("$size", before, volume(sea.tank), before * 0.04f)
            // It fills as much of the tank as it did: water that is piled up in too few cells would not
            val filled = sea.tank.wet.count { it }
            val calm = sea(0f, size.first, size.second).also { it.advance(120) }.tank.wet.count { it }
            assertEquals("$size", calm.toFloat(), filled.toFloat(), calm * 0.08f)
        }
    }

    @Test
    fun `nothing a hand can do breaks it`() {
        inEach(SIZES) { size ->
            val sea = sea(6f, size.first, size.second)
            val random = SeaRandom(2)
            repeat(200) {
                // Far more than WaterPull ever lets through
                sea.advance(4, (random.next() - 0.5f) * 6f, (random.next() - 0.5f) * 6f)
                if (it % 20 == 0) assertSound(sea.tank)
            }
            sea.meters = 0f
            sea.advance(120 * 12)
            assertSound(sea.tank)
            assertTrue("$size still moves at ${sea.tank.motion()}", sea.tank.motion() < 400f)
        }
    }

    @Test
    fun `left alone it comes to rest and is level`() {
        inEach(SIZES) { size ->
            val sea = sea(4f, size.first, size.second)
            sea.advance(120 * 5)
            val rough = sea.tank.motion()
            sea.meters = 0f
            sea.advance(120 * 15)
            assertTrue("$size: ${sea.tank.motion()} after $rough", sea.tank.motion() < rough * 0.03f)
            val levels = levels(sea.tank)
            assertTrue("$size: $levels", levels.max() - levels.min() <= 2.1f * sea.tank.h)
            assertEquals("$size", size.second * WaveTank.LEVEL, levels.average().toFloat(), 2f * sea.tank.h)
        }
    }

    @Test
    fun `at rest its surface stands at right angles to the pull`() {
        val tank = WaterTank(WIDTH, HEIGHT)
        tank.fill(tank.top + tank.height * 0.5f)
        tank.friction = 0.8f
        val lean = 12f * PI.toFloat() / 180f
        tank.pullX = sin(lean)
        tank.pullY = cos(lean)
        repeat(120 * 15) { tank.step() }
        val levels = levels(tank)
        val slope = (levels[tank.columns * 9 / 10] - levels[tank.columns / 10]) / (tank.columns * 8 / 10 * tank.h)
        // Tilted to the right it stands higher there, which is nearer to the top
        assertEquals(-sin(lean) / cos(lean), slope, 0.035f)
    }

    @Test
    fun `more meters are always more sea`() {
        inEach(SIZES) { size ->
            val heights = listOf(0.2f, 1f, 2.5f, 5f).map { meters ->
                val sea = sea(meters, size.first, size.second)
                sea.advance(120 * 6)
                var sum = 0f
                repeat(48) {
                    sea.advance(15)
                    sum += sea.measured
                }
                sum / 48
            }
            for ((less, more) in heights.zipWithNext()) assertTrue("$size: $heights", more > less * 1.25f)
            assertTrue("nearly calm at 0.2 m, but $heights", heights.first() < 7f)
        }
        val targets = (0..100).map { WaterWaves.heightOf(it * 0.2f) }
        for ((less, more) in targets.zipWithNext()) assertTrue(more > less)
        assertTrue("any sea fits into the tank", targets.last() < HEIGHT / 3f)
    }

    /** Waves run in from the right, no two alike. A tank that rocks instead shows the same few pictures over and over. */
    @Test
    fun `waves travel and do not repeat`() {
        inEach(SIZES.flatMap { size -> listOf(1f, 3f, 5f, 8f).map { size to it } }) { (size, meters) ->
            val sea = sea(meters, size.first, size.second).also { it.advance(120 * 6) }
            val pattern = WavePattern(sea, 30f)
            val name = "$size, $meters m"
            assertTrue("$name rocks: ${pattern.rocking}", pattern.rocking < 0.45f)
            assertTrue("$name stands: ${pattern.running}", pattern.running > 0.4f)
            assertTrue("$name repeats after ${pattern.repeatsAfter} s: ${pattern.repeats}", pattern.repeats < 0.7f)
        }
    }

    @Test
    fun `it moves the same on a screen of 60 and of 120 Hz`() {
        val slow = sea(2f)
        val fast = sea(2f)
        repeat(300) { slow.advance(2) }
        repeat(600) { fast.advance(1) }
        assertSame(slow, fast)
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

    @Test
    fun `waves keep coming after the phone was swerved`() {
        val sea = sea(1f)
        sea.advance(120 * 4)
        repeat(26) { sea.advance(1, 0.95f, 1f) }
        repeat(26) { sea.advance(1, -0.95f, 1f) }
        // Once it has settled, half a second in which nothing moves is a lull, and there is never a long one
        sea.advance(120 * 3)
        val surges = (1..20).map {
            var low = Float.MAX_VALUE
            var high = 0f
            repeat(15) {
                sea.advance(4)
                val levels = levels(sea.tank)
                val middle = levels.subList(levels.size / 4, levels.size * 3 / 4).average().toFloat()
                low = minOf(low, middle)
                high = max(high, middle)
            }
            high - low
        }
        for (two in surges.windowed(4)) assertTrue("$surges", two.max() > 0.8f)
        assertTrue("$surges", surges.average() > 1.0)
    }

    // --- A card that is resized -------------------------------------------------------------------

    private data class Pull(val seconds: Float, val from: Pair<Float, Float>, val to: Pair<Float, Float>, val isFromRight: Boolean)

    private class Card(var left: Float = 0f, var top: Float = 0f, var width: Float = WIDTH, var height: Float = HEIGHT) {
        val place = WaterPlace()
    }

    /** [seconds] in which the card goes from as it is to as [to] leaves it. */
    private fun WaveTank.pull(card: Card, seconds: Float, stepsPerFrame: Int = 2, check: () -> Unit = {}, to: Card.() -> Unit) {
        val goal = Card(card.left, card.top, card.width, card.height).apply(to)
        val from = Card(card.left, card.top, card.width, card.height)
        val steps = (seconds * 120f).toInt()
        var done = 0
        while (done < steps) {
            done += stepsPerFrame
            val t = (done / steps.toFloat()).coerceAtMost(1f)
            fun between(a: Float, b: Float) = a + (b - a) * t
            card.left = between(from.left, goal.left)
            card.top = between(from.top, goal.top)
            card.width = between(from.width, goal.width)
            card.height = between(from.height, goal.height)
            card.place.follow(card.left, card.top, card.width, card.height)
            walls.aim(card.place, stepsPerFrame)
            advance(stepsPerFrame)
            check()
        }
    }

    private fun assertSame(one: WaveTank, other: WaveTank) {
        assertEquals(one.tank.count, other.tank.count)
        assertArrayEquals(one.tank.px, other.tank.px, 0f)
        assertArrayEquals(one.tank.py, other.tank.py, 0f)
        assertEquals(one.seconds, other.seconds, 1e-3f)
    }

    /** Every parcel there is was there at first or was let in, and none has gone but those that were let out. */
    private fun assertAccounted(sea: WaveTank, start: Int) {
        assertEquals(start + sea.walls.poured - sea.walls.drained, sea.tank.count)
    }

    /** The share of the water that has no room where it is. */
    private fun squeezed(tank: WaterTank): Float {
        var over = 0f
        var all = 0f
        // The last column can be cut by the wall
        for (j in tank.topRow until tank.ny) for (i in 0 until tank.columns - 1) {
            val dense = tank.dense[tank.at(i, j)]
            all += dense
            over += max(0f, dense - 1.4f)
        }
        return over / all
    }

    @Test
    fun `a card can be pulled to every other size and keeps account of its water`() {
        val pulls = listOf(0.12f, 0.5f, 1.6f).flatMap { seconds ->
            SIZES.flatMap { from -> (SIZES - from).flatMap { to -> listOf(false, true).map { Pull(seconds, from, to, it) } } }
        }
        inEach(pulls) { (seconds, from, to, isFromRight) ->
            val sea = sea(2f, from.first, from.second)
            val card = Card(WIDTH - from.first, 0f, from.first, from.second)
            sea.pull(card, 0.5f) {}
            val start = sea.tank.count
            sea.pull(card, seconds, check = { assertSound(sea.tank) }) {
                left = if (isFromRight) WIDTH - to.first else left
                width = to.first
                height = to.second
            }
            assertAccounted(sea, start)
            sea.pull(card, 0.5f) {}
            assertTrue("$from to $to in $seconds s: ${squeezed(sea.tank)} is squeezed", squeezed(sea.tank) < 0.02f)
            sea.pull(card, 3.5f) {}
            assertSound(sea.tank)
            assertAccounted(sea, start)
            assertEquals("the walls are where the card is", to.first, sea.tank.width, 0.01f)
            assertEquals(to.second, sea.tank.height, 0.01f)
            assertEquals(0f, sea.walls.cardLeft, 0.01f)
            // The water stands as high in it as it does in a new one
            val usual = sea(2f, to.first, to.second).tank.count
            assertEquals("$from to $to in $seconds s", usual.toFloat(), sea.tank.count.toFloat(), usual * 0.02f)
        }
    }

    @Test
    fun `a grip that is pulled back and forth does not break it`() {
        inEach(listOf(0.05f, 0.1f, 0.3f)) { seconds ->
            val sea = sea(4f)
            val card = Card()
            sea.pull(card, 1f) {}
            val start = sea.tank.count
            repeat(12) { round ->
                sea.pull(card, seconds, check = { assertSound(sea.tank) }) {
                    width = if (round % 2 == 0) SMALL else WIDTH
                    height = if (round % 3 == 0) WIDTH else HEIGHT
                }
                assertAccounted(sea, start)
            }
            // A wall that comes in faster than any hand squeezes the deep water before it, but not for long
            sea.pull(card, 1f) {}
            assertTrue("${squeezed(sea.tank)} is squeezed", squeezed(sea.tank) < 0.01f)
            sea.meters = 0f
            sea.pull(card, 14f) {}
            assertTrue("still moves at ${sea.tank.motion()} after $seconds", sea.tank.motion() < 400f)
        }
    }

    @Test
    fun `a resized card moves the same at 60 and at 120 Hz`() {
        // The hand moves in frames of 60 Hz here for both, since that is not what the water decides
        val slow = sea(2f, SMALL, SMALL)
        val fast = sea(2f, SMALL, SMALL)
        val a = Card(width = SMALL, height = SMALL)
        val b = Card(width = SMALL, height = SMALL)
        slow.pull(a, 1f, stepsPerFrame = 2) {}
        fast.pull(b, 1f, stepsPerFrame = 1) {}
        slow.pull(a, 0.5f, stepsPerFrame = 2) { width = WIDTH; height = WIDTH }
        fast.pull(b, 0.5f, stepsPerFrame = 1) { width = WIDTH; height = WIDTH }
        slow.pull(a, 2f, stepsPerFrame = 2) {}
        fast.pull(b, 2f, stepsPerFrame = 1) {}
        // Half steps of the walls are not to the last bit the same as whole ones
        assertEquals(slow.tank.count.toFloat(), fast.tank.count.toFloat(), slow.tank.count * 0.01f)
        assertEquals(slow.measured, fast.measured, 4f)
        val levels = levels(slow.tank).zip(levels(fast.tank))
        assertEquals(levels.map { it.first }.average(), levels.map { it.second }.average(), 1.5)
    }

    /** Dp² of water between two places across. */
    private fun volume(tank: WaterTank, from: Float, to: Float): Float {
        var sum = 0f
        for (j in tank.topRow until tank.ny) for (i in (from / tank.h).toInt() until (to / tank.h).toInt()) sum += tank.dense[tank.at(i, j)]
        return sum * tank.h * tank.h
    }

    @Test
    fun `more room lets the water run into it and less room piles it up`() {
        val sea = sea(0f, SMALL)
        val card = Card(width = SMALL)
        sea.pull(card, 3f) {}
        val calm = levels(sea.tank).average()
        sea.pull(card, 0.1f) { width = WIDTH }
        // At first there is next to nothing beyond the old wall, and then all of a wave
        fun beyond() = volume(sea.tank, SMALL + 20f, WIDTH)
        val first = beyond()
        var most = 0f
        repeat(20) {
            sea.pull(card, 0.1f) {}
            most = max(most, beyond())
        }
        sea.pull(card, 6f) {}
        val settled = beyond()
        assertTrue("$first and at most $most against $settled", first < settled * 0.25f && most > settled * 1.02f)
        sea.pull(card, 0.2f) { width = SMALL }
        assertTrue("it stands higher than before", levels(sea.tank).average() < calm - 2)
    }

    @Test
    fun `a card that is carried keeps its walls`() {
        val place = WaterPlace()
        place.follow(10f, 20f, 100f, 80f)
        place.follow(40f, 90f, 100f, 80f)
        assertEquals(30f, place.carriedX, 0f)
        assertEquals(70f, place.carriedY, 0f)
        assertEquals(0f, place.left, 0f)
        // Its left side goes out alone
        place.follow(20f, 90f, 120f, 80f)
        assertEquals(30f, place.carriedX, 0f)
        assertEquals(-20f, place.left, 0f)
        // Its right side goes further than the left one
        place.follow(30f, 90f, 130f, 80f)
        assertEquals(40f, place.carriedX, 0f)
        assertEquals(-20f, place.left, 0f)
        // More height is no carrying: the floor stays
        place.follow(30f, 50f, 130f, 120f)
        assertEquals(70f, place.carriedY, 0f)

        val sea = sea(1f, SMALL)
        val card = Card(width = SMALL)
        sea.pull(card, 1f) {}
        val start = sea.tank.count
        var most = 0f
        sea.pull(card, 0.25f, check = { most = max(most, abs(sea.walls.pushX)) }) { left = WIDTH - SMALL }
        assertEquals(SMALL, sea.tank.width, 0.01f)
        assertEquals(start.toFloat(), sea.tank.count.toFloat(), start * 0.01f)
        assertTrue("it feels $most g of it", most in 0.05f..0.45f)
    }

    @Test
    fun `a card that rested has not been carried to the place it tells first`() {
        val place = WaterPlace()
        fun assertCarried(x: Float, y: Float) {
            assertEquals(x, place.carriedX, 0f)
            assertEquals(y, place.carriedY, 0f)
            assertEquals(0f, place.left, 0f)
        }
        // Lying on the page it knows of no place, and the board tells it when the cards begin to be arranged
        place.follow(0f, 0f, 100f, 80f, isOnBoard = false)
        place.follow(116f, 500f, 100f, 80f)
        assertCarried(0f, 0f)
        place.follow(126f, 480f, 100f, 80f)
        assertCarried(10f, -20f)
        // Back at rest it stands where it was put, and other cards may have moved it before the next time
        place.follow(126f, 480f, 100f, 80f, isOnBoard = false)
        place.follow(126f, 616f, 100f, 80f)
        assertCarried(10f, -20f)
        place.follow(126f, 626f, 100f, 80f)
        assertCarried(10f, -10f)
    }

    @Test
    fun `a tank finds its card when that has another size than it was made for`() {
        val sea = sea(1f, SMALL, SMALL)
        val card = Card(width = WIDTH, height = HEIGHT)
        sea.pull(card, 2f) {}
        assertEquals(WIDTH, sea.tank.width, 0.01f)
        assertEquals(HEIGHT, sea.tank.height, 0.01f)
    }

    @Test
    fun `where a card will be is foreseen from how its sides go`() {
        val place = WaterPlace()
        val ahead = WaterPlace()
        var width = 100f
        place.follow(50f, 60f, width, 80f)
        place.advance(1f / 60f)
        ahead.foresee(place, 0.03f)
        assertEquals("a card that has just come does not move", width, ahead.width, 0f)
        repeat(30) {
            place.follow(0f, 0f, width, 80f)
            place.advance(1f / 60f)
            width += 5f
        }
        ahead.foresee(place, 0.03f)
        assertTrue(place.isResizing)
        assertEquals(place.width + 5f * 60f * 0.03f, ahead.width, 0.5f)
        repeat(30) {
            place.follow(it * 9f, 0f, width, 80f)
            place.advance(1f / 60f)
        }
        ahead.foresee(place, 0.03f)
        assertTrue("it is only carried", !place.isResizing)
        assertEquals(width, ahead.width, 0f)
    }

    private companion object {
        const val WIDTH = 348f
        const val HEIGHT = 167f
        const val SMALL = 167f

        /** Small, wide and large, as cards are. */
        val SIZES = listOf(SMALL to SMALL, WIDTH to HEIGHT, WIDTH to WIDTH)
    }
}
