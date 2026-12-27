package com.sleetweather.core.shaders

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.WaterOptics.EYE_AWAY
import com.sleetweather.core.shaders.WaterOptics.KEEPS_DP
import com.sleetweather.core.shaders.WaterOptics.LOOKS
import com.sleetweather.core.shaders.WaterOptics.SKEW
import com.sleetweather.core.shaders.WaterOptics.THICK
import com.sleetweather.core.shaders.WaterOptics.THROWN_TO_DP
import com.sleetweather.core.shaders.WaterOptics.TORN_DP
import com.sleetweather.core.shaders.WaterOptics.TORN_OVER_DP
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

    private class Hand(val name: String, val lean: (Float) -> Float = { 0f }, val pitch: (Float) -> Float = { 0f }, val pushX: (Float) -> Float = { 0f }, val pushY: (Float) -> Float = { 0f })

    /**
     * And where the tank is full of parcels there is water to be seen. A hard lean to one side and at once to
     * the other parts it into two seas, and one of them was once gone for a few pictures: what lay on the
     * sand between them was taken for the end of both.
     */
    @Test
    fun `no water is gone while it is there`() {
        val hands = listOf(
            Hand("to and fro, 50 degrees", lean = { 50f * toAndFro(it, 0.5f) }),
            Hand("to and fro, 70 degrees", lean = { 70f * toAndFro(it, 0.8f) }),
            Hand("to and fro, 90 degrees", lean = { 90f * toAndFro(it, 1.3f) }),
            Hand("swaying", lean = { 60f * sin(it * PI.toFloat() / 0.9f) }),
            Hand("held to the right", lean = { 80f * min(it / 0.3f, 1f) }),
            Hand("held to the left", lean = { -80f * min(it / 0.3f, 1f) }),
            Hand("once around", lean = { 360f * min(it / 3f, 1f) }),
            Hand("upside down", pitch = { 180f * min(it / 0.5f, 1f) }),
            Hand("swerving", pushX = { if (it % 1.1f < 0.22f) 1.4f else if (it % 1.1f < 0.44f) -1.4f else 0f }),
            Hand("shaken", pushX = { 1.4f * sin(it * 2f * PI.toFloat() / 0.4f) }),
            Hand("tossed", pushY = { 1.2f * sin(it * 2f * PI.toFloat() / 0.6f) })
        )
        val cases = SIZES.flatMap { size -> floatArrayOf(0.3f, 0.84f, 2.5f, 5f).flatMap { m -> hands.map { Triple(size, m, it) } } }
        val gone = cases.withIndex().toList().parallelStream().map { (n, case) ->
            val (size, meters, hand) = case
            // Half of them as on a screen with 60 pictures a second, the others with 120
            "${size.first} x ${size.second}, $meters m, ${hand.name}" to gone(size, meters, hand, 1 + n % 2)
        }.toList().filter { it.second > 0 }
        assertTrue("Pictures without water that is there, in ${gone.size} of ${cases.size} cases: $gone", gone.isEmpty())
    }

    /** From one side at once to the other, each held for [seconds], with 0.2 s on the way. */
    private fun toAndFro(t: Float, seconds: Float): Float {
        val turn = (t / seconds).toInt()
        val way = min((t - turn * seconds) / 0.2f, 1f)
        val eased = way * way * (3f - 2f * way)
        return if (turn == 0) eased else (if (turn % 2 == 0) 1f else -1f) * (2f * eased - 1f)
    }

    /** In how many pictures some column lacks more of its water than a thin foot of it. */
    private fun gone(size: Pair<Float, Float>, meters: Float, hand: Hand, steps: Int): Int {
        val water = WaveTank(size.first, size.second, mostWidth = FULL, mostHeight = FULL).also { it.meters = meters }
        val tank = water.tank
        val field = water.field
        val pull = WaterPull()
        val down = ScreenGravity.Down()
        val push = ScreenGravity.Push()
        water.advance(180)
        field.frame()
        val parcels = IntArray(tank.nx * tank.ny)
        val foot = (FOOT_DP / tank.h).toInt()
        var gone = 0
        for (frame in 0 until 480 / steps) {
            val t = frame * steps * WaterTank.STEP_S
            val lean = hand.lean(t) * PI.toFloat() / 180f
            val pitch = hand.pitch(t) * PI.toFloat() / 180f
            down.x = sin(lean)
            down.y = cos(lean) * cos(pitch)
            down.z = cos(lean) * sin(pitch)
            push.x = hand.pushX(t)
            push.y = hand.pushY(t)
            pull.advance(steps * WaterTank.STEP_S, down, push)
            water.advance(steps, pull.x, pull.y)
            field.prepare(LIGHT, 0.3f, water.seconds)
            parcels.fill(0)
            for (p in 0 until tank.count) parcels[(tank.py[p] / tank.h).toInt() * tank.nx + (tank.px[p] / tank.h).toInt()]++
            if ((0 until (tank.width / tank.h).toInt()).any { i -> (0 until tank.ny).count { j -> isFull(tank, parcels, i, j) && !isSeen(water, i, j) } > foot }) gone++
        }
        return gone
    }

    /** Whether there are parcels in a cell of the tank and in all around it. */
    private fun isFull(tank: WaterTank, parcels: IntArray, i: Int, j: Int): Boolean {
        if (parcels[j * tank.nx + i] == 0) return false
        for (b in max(0, j - 2)..min(tank.ny - 1, j + 2)) for (a in max(0, i - 2)..min((tank.width / tank.h).toInt() - 1, i + 2)) {
            val y = (b + 0.5f) * tank.h
            if (parcels[b * tank.nx + a] == 0 && y > tank.top && y < tank.groundAt((a + 0.5f) * tank.h)) return false
        }
        return true
    }

    private fun isSeen(water: WaveTank, i: Int, j: Int): Boolean {
        val x = (i + 0.5f) * water.tank.h
        val y = (j + 0.5f) * water.tank.h
        return y > water.field.sandAt(x) || water.field.sample(water.field.skin, x, y) < 0f
    }

    /**
     * A look that comes to water shows it, also over the height of the eye. There the surface once ended in a
     * straight line, a little below the top of the card.
     */
    @Test
    fun `the surface is seen up to the edge of the glass`() {
        val poses = floatArrayOf(-150f, -120f, -90f, -70f, -50f, -30f, 0f, 30f, 50f, 70f, 90f, 120f, 150f, 180f)
        val cases = SIZES.flatMap { size -> floatArrayOf(0.84f, 5f).flatMap { m -> poses.map { Triple(size, m, it) } } }
        val over = cases.parallelStream().map { (size, meters, degrees) -> bare(size, meters, degrees) }.toList()
        val bare = cases.indices.filter { over[it].first > 0 }.map { "${cases[it]}: ${over[it].first}" }
        assertTrue("Cells without the water behind them, in ${bare.size} of ${cases.size} cases: $bare", bare.isEmpty())
        assertTrue("Hardly any water was over the eye: ${over.sumOf { it.second }}", over.sumOf { it.second } > 1000)
    }

    /** Cells that show nothing although their look comes to water, and how many looks come to some of it over the eye. */
    private fun bare(size: Pair<Float, Float>, meters: Float, degrees: Float): Pair<Int, Int> {
        val water = WaveTank(size.first, size.second, mostWidth = FULL, mostHeight = FULL).also { it.meters = meters }
        val tank = water.tank
        val field = water.field
        val columns = ceil(tank.width / CELL).toInt()
        val rows = ceil(tank.height / CELL).toInt()
        val painter = WaterPainter(tank, field, columns, rows, CELL)
        val colors = IntArray(columns * rows)
        water.advance(180)
        painter.frame(0f, tank.height, columns, rows)
        var bare = 0
        var over = 0
        for (frame in 0 until 150) {
            val a = degrees * PI.toFloat() / 180f * min(frame / 24f, 1f)
            water.advance(2, sin(a), cos(a))
            if (frame % 15 != 14) continue
            painter.prepare(LIGHT, 0.3f, water.seconds)
            painter.paint(colors, painter.Lines())
            for (y in 0 until rows) for (x in 0 until columns) {
                val px = (x + 0.5f) * CELL
                val py = tank.floor - tank.height + (y + 0.5f) * CELL
                if (px >= tank.width || field.sample(field.skin, px, py) < 0f || !comesToWater(water, px, py)) continue
                if (py < field.eyeY) over++
                if (colors[y * columns + x] == 0) bare++
            }
        }
        return bare to over
    }

    /** Whether a look surely goes into water behind the front glass, whatever small waves there are on it. */
    private fun comesToWater(water: WaveTank, x: Float, y: Float): Boolean {
        val tank = water.tank
        val field = water.field
        for (k in 1..LOOKS) {
            val z = k / LOOKS.toFloat()
            val px = field.mirrored(field.eyeX + (x - field.eyeX) * (1f + z * THICK / EYE_AWAY) + z * SKEW)
            val py = field.eyeY + (y - field.eyeY) * (1f + z * THICK / EYE_AWAY)
            if (py < tank.top) return false
            val there = field.sample(field.skin, px, py)
            // Low over the sand it may be a sheet that thins out
            if (py > field.sandAt(px) - (if (there < 0f) THROWN_TO_DP + SLACK_DP else 0f)) return false
            // What has been thrown up is torn into pieces
            val torn = ((field.sea[(px / field.pitch).toInt()] - KEEPS_DP - py) / TORN_OVER_DP).coerceIn(0f, 1f) * TORN_DP * 1.6f
            if (there < -torn - SLACK_DP) return true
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

        /** Water that stands on a thin foot is a sheet there, and that is as thin as its parcels, dp. */
        const val FOOT_DP = 25f

        /** More than the small waves take away, dp. */
        const val SLACK_DP = 4f
        val SIZES = listOf(HALF to HALF, FULL to HALF, FULL to FULL)
        val LIGHT = WaterLight(WeatherSceneState(WeatherCondition.CLEAR_DAY, 48f, 0.25f, 0f, 0.4f))
    }
}
