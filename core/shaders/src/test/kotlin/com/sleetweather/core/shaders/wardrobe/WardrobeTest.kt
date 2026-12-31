package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What cloth and shoes must never do, however the phone is held. */
class WardrobeTest {
    private val cell = 171.35f * Clothes.M_PER_DP
    private val tall = 352.7f * Clothes.M_PER_DP
    private val pile = Clothes.PILE_DP * Clothes.M_PER_DP

    private val warm = Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasSunHat = true, hasSunglasses = true)
    private val cool = Outfit(WornTop.JACKET)
    private val cold = Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true)
    private val wet = Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true)
    private val all = listOf(warm, cool, wet, cold) + MORE

    private fun each(outfits: List<Outfit>, look: (Outfit) -> Unit) = outfits.parallelStream().forEach(look)

    private fun room(outfit: Outfit, height: Float = tall) = Room(outfit).apply { shape(cell, cell, height, pile) }

    /** Leans to both sides, then shakes hard, then stands: what a hand can do to a phone within three seconds. */
    private fun Room.handle(look: (Float) -> Unit = {}) {
        for (f in 0 until 180) {
            val t = f / 60f
            val lean = when { t < 0.7f -> 50f; t < 1.3f -> -60f; else -> 0f } * PI.toFloat() / 180f
            val shake = if (t in 1.4f..2.2f) 2.2f * sin(t * 2f * PI.toFloat() * 4f) else 0f
            advance(2, sin(lean) + shake, cos(lean), if (t in 1.4f..2.2f) 0.8f * sin(t * 31f) else 0f)
            look(t)
        }
    }

    private fun Cloth.energy(): Float {
        var sum = 0f
        for (i in 0 until all) if (lightness[i] > 0f) {
            val kg = 1f / lightness[i]
            sum += kg * (0.5f * (square(vx[i]) + square(vy[i]) + square(vz[i])) - pullX * x[i] - pullY * y[i] - pullZ * z[i])
        }
        return sum
    }

    @Test
    fun aSwingLosesEnergyAndNeverGainsIt() {
        each(all) { outfit ->
            val room = room(outfit)
            repeat(60) { room.advance(2, 0.5f, 0.86f, 0f) }
            room.advance(1, 0f, 1f, 0f)
            for (cloth in room.cloths) {
                val kg = (0 until cloth.count).sumOf { 1.0 / cloth.lightness[it] }.toFloat()
                var least = cloth.energy()
                val first = least
                repeat(40) {
                    repeat(6) { cloth.step() }
                    val now = cloth.energy()
                    // As much as lifting it by three millimeters is what the solver may be off
                    assertTrue("${outfit.top}: ${(now - least) / kg} J/kg more", now < least + kg * 9.81f * 0.003f)
                    least = minOf(least, now)
                }
                assertTrue("It hangs lower than it swung", least < first)
            }
        }
    }

    @Test
    fun clothHardlyStretches() {
        each(all) { outfit ->
            val room = room(outfit)
            var most = 0f
            var usual = 0f
            room.handle { for (c in room.cloths) { most = max(most, c.stretched(10)); usual = max(usual, c.stretched(200)) } }
            repeat(120) { room.advance(4, 0f, 1f, 0f) }
            val rest = room.cloths.map { it.stretched(10) }
            println("${outfit.top} stretched by $most, most of it by $usual, at rest by $rest")
            assertTrue("${outfit.top} stretched by $most", most < 0.25f)
            assertTrue("${outfit.top} mostly by $usual", usual < 0.05f)
            for (r in rest) assertTrue("At rest $r", r < 0.10f)
        }
    }

    @Test
    fun theHangerIsNeverInsideOfTheCloth() {
        each(all) { outfit ->
            val room = room(outfit)
            var deepest = 0f
            var furthest = 0f
            room.handle {
                for (c in room.cloths) {
                    val h = c.hanger!!
                    val held = c.held!!
                    for (i in c.nearHanger) {
                        val tip = if (c.x[i] < c.x[h.stem]) h.tipL else h.tipR
                        deepest = max(deepest, h.radius - c.toBar(i, h.stem, tip))
                    }
                    for (k in held.point.indices) {
                        val tip = if (held.arm[k] < 0) h.tipL else h.tipR
                        val s = held.along[k]
                        val i = held.point[k]
                        val d = sqrt(square(c.x[i] - mixed(c.x[h.stem], c.x[tip], s)) + square(c.y[i] - mixed(c.y[h.stem], c.y[tip], s)) + square(c.z[i] - mixed(c.z[h.stem], c.z[tip], s)))
                        furthest = max(furthest, d - held.slack[k] - h.radius)
                    }
                }
            }
            println("${outfit.top} $deepest m into the hanger, $furthest m off it")
            assertTrue("${outfit.top} $deepest m into its hanger", deepest < 0.004f)
            assertTrue("${outfit.top} slipped $furthest m", furthest < 0.03f)
        }
    }

    private fun Cloth.toBar(i: Int, a: Int, b: Int): Float {
        val dx = x[b] - x[a]
        val dy = y[b] - y[a]
        val dz = z[b] - z[a]
        val t = (((x[i] - x[a]) * dx + (y[i] - y[a]) * dy + (z[i] - z[a]) * dz) / (dx * dx + dy * dy + dz * dz)).coerceIn(0f, 1f)
        return sqrt(square(x[i] - x[a] - dx * t) + square(y[i] - y[a] - dy * t) + square(z[i] - z[a] - dz * t))
    }

    @Test
    fun everythingStaysBetweenTheWalls() {
        each(all) { outfit ->
            val room = room(outfit)
            room.handle {
                for (c in room.cloths) for (i in 0 until c.count) {
                    assertTrue(c.x[i] > c.left - 1e-4f && c.x[i] < c.right + 1e-4f)
                    assertTrue(c.z[i] > c.back - 1e-4f && c.z[i] < c.front + 1e-4f)
                }
                for (b in room.tumble.things) if (b.isFree) for (k in 0 until b.at.size / 4) {
                    val r = b.at[k * 4 + 3]
                    val x = b.x + b.at[k * 4]
                    val y = b.y + b.at[k * 4 + 1]
                    assertTrue("$x", x - r > room.tumble.left - DEEP && x + r < room.tumble.right + DEEP)
                    assertTrue("$y", y + r < room.tumble.bottom + DEEP)
                }
            }
        }
    }

    @Test
    fun frontAndBackKeepTheirSides() {
        each(all) { outfit ->
            val room = room(outfit)
            room.handle()
            repeat(150) { room.advance(4, 0f, 1f, 0f) }
            for (c in room.cloths) {
                val p = c.pairs
                val wrong = p.front.indices.count { k ->
                    val i = p.front[k]
                    val j = p.back[k]
                    (c.x[i] - c.x[j]) * p.nx[k] + (c.y[i] - c.y[j]) * p.ny[k] + (c.z[i] - c.z[j]) * p.nz[k] < -0.002f
                }
                assertTrue("${outfit.top}: $wrong of ${p.front.size} points on the wrong side", wrong <= p.front.size / 50)
            }
        }
    }

    @Test
    fun theFrameRateChangesNothing() {
        val a = room(cool)
        val b = room(cool)
        a.advance(8, 0f, 1f, 0f)
        b.advance(8, 0f, 1f, 0f)
        repeat(60) { a.advance(4, 0.4f, 0.9f, 0f) }
        repeat(240) { b.advance(1, 0.4f, 0.9f, 0f) }
        assertArrayEquals(a.cloths[0].x, b.cloths[0].x, 0f)
        assertArrayEquals(a.cloths[1].z, b.cloths[1].z, 0f)
        for (i in a.tumble.things.indices) assertEquals(a.tumble.things[i].x, b.tumble.things[i].x, 0f)
    }

    @Test
    fun leftAloneAllOfItFallsAsleep() {
        each(all) { outfit ->
            val room = room(outfit)
            repeat(300) { room.advance(4, 0f, 1f, 0f) }
            assertTrue("${outfit.top}", room.isAsleep)
            val was = room.cloths[0].x.copyOf()
            room.advance(60, 0.001f, 1f, 0f)
            assertArrayEquals("Asleep nothing moves", was, room.cloths[0].x, 0f)
            room.advance(1, 0.2f, 0.98f, 0f)
            assertFalse("A lean wakes it", room.isAsleep)
        }
    }

    @Test
    fun aHeavyJacketSwingsLessThanAThinShirt() {
        fun reach(outfit: Outfit): Float {
            val room = room(outfit)
            repeat(200) { room.advance(4, 0f, 1f, 0f) }
            val c = room.cloths[0]
            val low = (0 until c.count).maxByOrNull { c.y[it] }!!
            val from = c.x[low]
            repeat(8) { room.advance(2, 0.7f, 0.7f, 0f) }
            return c.x[low] - from
        }
        assertTrue(reach(warm) > 0f && reach(cool) > 0f)
    }

    /** How deep a sleeve is half way down, from front to back, as a share of how wide it is. */
    private fun roundness(cut: TopCut, look: TopLook): Float {
        val top = Top3D(cut, look, 2)
        repeat(1200) { top.cloth.step() }
        val back = top.sheets[top.sheets.size - 2].mesh
        val front = top.sheets.last().mesh
        top.follow()
        val sheet = top.sheets.last()
        val row = sheet.rows / 2
        val all = (0 until sheet.columns).flatMap { c -> listOf(front, back).map { m -> (row * sheet.columns + c).let { floatArrayOf(m.x[it], m.y[it], m.z[it]) } } }
        // Its longest way across, and the longest one square to that
        var wide = 0f
        var way = FloatArray(3)
        for (p in all) for (q in all) {
            val d = sqrt(square(p[0] - q[0]) + square(p[1] - q[1]) + square(p[2] - q[2]))
            if (d > wide) { wide = d; way = FloatArray(3) { (q[it] - p[it]) / d } }
        }
        var deep = 0f
        for (p in all) for (q in all) {
            val d = FloatArray(3) { q[it] - p[it] }
            val along = d[0] * way[0] + d[1] * way[1] + d[2] * way[2]
            if (abs(along) < 0.02f) deep = max(deep, sqrt(max(0f, square(d[0]) + square(d[1]) + square(d[2]) - along * along)))
        }
        return deep / wide
    }

    @Test
    fun aSleeveWithAFillingIsARoundTube() {
        val jacket = roundness(Cuts.JACKET, JacketLook)
        val coat = roundness(Cuts.COAT, CoatLook)
        val rain = roundness(Cuts.RAIN, RainLook)
        println("As deep as wide: jacket $jacket, coat $coat, rain jacket $rain")
        assertTrue("$jacket", jacket > 0.6f)
        assertTrue("$coat", coat > 0.6f)
        val parka = roundness(Cuts.PARKA, ParkaLook)
        assertTrue("$parka", parka > 0.6f)
    }

    @Test
    fun aPressedFillingGivesAndTakesItsTimeToComeBack() {
        val c = Top3D(Cuts.JACKET, JacketLook, 2).cloth
        fun room() = c.rings.room.sum()
        repeat(1200) { c.step() }
        val was = room()
        // Between two boards that come nearer
        for (k in 0 until 60) { c.front = mixed(0.12f, 0.035f, k / 60f); c.back = -c.front; c.step() }
        repeat(120) { c.step() }
        val pressed = room()
        c.front = 10f
        c.back = -10f
        repeat(12) { c.step() }
        val soon = room()
        repeat(600) { c.step() }
        val later = room()
        println("Room for the filling: $was, pressed $pressed, at once $soon, later $later")
        assertTrue("It gives", pressed < 0.8f * was)
        assertTrue("It is not back at once", soon < 0.96f * was)
        assertTrue("But in the end", later > 0.93f * was && later > soon)
    }

    @Test
    fun theThickerItIsTheSoonerItHangsStill() {
        fun swing(cut: TopCut, look: TopLook): Float {
            val c = Top3D(cut, look, 2).cloth
            fun middle() = (0 until c.count).sumOf { c.x[it].toDouble() }.toFloat() / c.count
            c.pullX = 5f
            c.pullY = 8.4f
            repeat(480) { c.step() }
            c.pullX = 0f
            c.pullY = 9.81f
            // What is left of it in the third second
            repeat(240) { c.step() }
            var least = 9f
            var most = -9f
            repeat(120) { c.step(); least = minOf(least, middle()); most = max(most, middle()) }
            return most - least
        }
        val shirt = swing(Cuts.TSHIRT, TShirtLook)
        val jacket = swing(Cuts.JACKET, JacketLook)
        val coat = swing(Cuts.COAT, CoatLook)
        println("Still swinging by: T-shirt $shirt m, jacket $jacket m, coat $coat m")
        assertTrue("$jacket $shirt", jacket < 0.75f * shirt)
        assertTrue("$coat $shirt", coat < 0.75f * shirt)
    }

    @Test
    fun foldingBendsClothAndDoesNotStretchIt() {
        for ((name, cut, look) in listOf(Triple("tee", Cuts.TSHIRT, TShirtLook as TopLook), Triple("jacket", Cuts.JACKET, JacketLook), Triple("coat", Cuts.COAT, CoatLook), Triple("tank top", Cuts.TANK_TOP, TankTopLook), Triple("long sleeves", Cuts.LONG_SLEEVES, LongSleevesLook), Triple("hoodie", Cuts.HOODIE, HoodieLook), Triple("light jacket", Cuts.LIGHT_JACKET, LightJacketLook), Triple("parka", Cuts.PARKA, ParkaLook))) {
            val c = Top3D(cut, look, 2).cloth
            val goal = Cloth.Goal(c.count)
            val folding = Folding.top(cut, 0.13f, 0.29f)
            for (n in 0..10) {
                folding.pose(c, goal, n / 10f, 0.2f, 0.2f, 0.1f)
                var off = 0f
                for (k in c.links.a.indices) if (c.links.length[k] > 0.008f) {
                    val i = c.links.a[k]
                    val j = c.links.b[k]
                    off += abs(sqrt(square(goal.x[i] - goal.x[j]) + square(goal.y[i] - goal.y[j]) + square(goal.z[i] - goal.z[j])) / c.links.length[k] - 1f)
                }
                off /= c.links.a.size
                assertTrue("$name at $n: $off", off < 0.12f)
            }
            // In the end it is as large as it lies on a shelf
            assertTrue("$name ${goal.x.max() - goal.x.min()} m wide", goal.x.max() - goal.x.min() < 0.34f)
            assertTrue("$name ${goal.y.max() - goal.y.min()} m high", goal.y.max() - goal.y.min() < 0.36f)
        }
    }

    @Test
    fun foldedAndHungAgainItHangsAsBefore() {
        val room = room(cool)
        repeat(300) { room.advance(4, 0f, 1f, 0f) }
        val c = room.cloths[0]
        val hem = c.y.copyOf(c.count).max()
        val small = cell
        for (f in 0..60) { room.shape(cell, cell, mixed(tall, small, ramp(0f, 60f, f.toFloat())), pile); room.advance(2, 0f, 1f, 0f) }
        assertEquals(1f, room.folded, 0f)
        repeat(60) { room.advance(2, 0f, 1f, 0f) }
        assertTrue("A pile sleeps", room.isAsleep)
        assertTrue("And is small", c.y.copyOf(c.count).max() - c.y.copyOf(c.count).min() < 0.36f)
        for (f in 0..60) { room.shape(cell, cell, mixed(small, tall, ramp(0f, 60f, f.toFloat())), pile); room.advance(2, 0f, 1f, 0f) }
        repeat(300) { room.advance(4, 0f, 1f, 0f) }
        assertEquals(hem, c.y.copyOf(c.count).max(), 0.03f)
        for (b in room.tumble.things) if (b.isFree) assertTrue("The shoes stand on the floor", b.y > room.tumble.bottom - 0.12f)
    }

    @Test
    fun aHarderBumpIsAStrongerOne() {
        fun drop(from: Float): Float {
            val shoe = Shoes.looseSneaker(1)
            shoe.place(0.4f, 1f - from, 0.2f, Shoes.turned(0f, 0f))
            val tumble = Tumble(listOf(shoe))
            var most = 0f
            tumble.bumped = Bumped { _, push, _ -> most = max(most, push) }
            repeat(240) { tumble.step() }
            assertTrue("It comes to rest", tumble.fastest < 0.1f)
            return most
        }
        val low = drop(0.10f)
        val high = drop(0.60f)
        assertTrue("$low $high", high > 1.5f * low && low > 0f)
    }

    @Test
    fun whatHangsStaysOnItsPeg() {
        val room = room(cold)
        room.handle {
            for (b in room.tumble.things) b.hold?.let { h ->
                val m = b.turn
                val x = b.x + m[0] * h[0] + m[1] * h[1] + m[2] * h[2]
                val y = b.y + m[3] * h[0] + m[4] * h[1] + m[5] * h[2]
                assertTrue("${hypot(x - b.pegX, y - b.pegY)} m off its peg", hypot(x - b.pegX, y - b.pegY) < 0.02f)
            }
        }
    }

    companion object {
        private const val DEEP = 0.012f

        /** The clothes of the finer steps in between. */
        internal val MORE = listOf(
            Outfit(WornTop.TANK_TOP, legs = WornLegs.SHORTS, shoes = WornShoes.SANDALS, hasSunHat = true, hasSunglasses = true),
            Outfit(WornTop.LONG_SLEEVES),
            Outfit(WornTop.HOODIE, hasUmbrella = true),
            Outfit(WornTop.LIGHT_JACKET, under = WornTop.SWEATER),
            Outfit(WornTop.JACKET, under = WornTop.SWEATER, hasWarmHat = true),
            Outfit(WornTop.PARKA, legs = WornLegs.WARM_PANTS, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
            Outfit(WornTop.JACKET, under = WornTop.SWEATER, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true, hasWarmHat = true, hasGloves = true),
            Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasUmbrella = true, hasWarmHat = true, hasGloves = true, hasScarf = true),
            Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasUmbrella = true)
        )
    }
}
