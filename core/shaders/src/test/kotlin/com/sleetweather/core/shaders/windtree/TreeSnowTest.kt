package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.LightLevel
import com.sleetweather.core.shaders.wardrobe.RoomLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/** The snow on the tree: where it comes from, where it goes, and how it shines. */
class TreeSnowTest {
    private fun tree(snow: SnowFall, wind: TreeWind = TreeWind(5f, 17f, 270f)) = LivingTree(wind, Foliage.WINTER, snow)

    private fun gust(tree: LivingTree, seconds: Float = 5f, share: Float = 1f): Int {
        tree.wind.send(1f, share)
        var most = 0
        repeat((seconds * 30).toInt()) {
            tree.advance(4)
            most = maxOf(most, tree.flurry.flying)
        }
        return most
    }

    @Test
    fun noneIsLostAndNoneIsMade() {
        val tree = tree(SnowFall(3f, -6f, 0.6f, 0.1f))
        repeat(3) {
            gust(tree)
            val lying = tree.lying!!
            val all = lying.lies() + tree.flurry.carried() + tree.flurry.melted
            assertEquals(lying.gathered, all, 1e-3 * lying.gathered)
        }
        assertTrue(tree.lying!!.gone > 0.1 * tree.lying!!.gathered)
    }

    /** What a minute of a wind does to a full tree of dry snow. The ends of the scale are the maintainer's. */
    private class Minute(speed: Float, gust: Float = speed * 1.5f, airC: Float = -7f, seed: Int = 5) {
        val left = FloatArray(61)
        var most = 0
        var fast = 0.0
        var sinks = 0.0

        init {
            val tree = LivingTree(TreeWind(speed, gust, 270f, seed), Foliage.WINTER, SnowFall(0f, airC, 0.9f))
            val flurry = tree.flurry
            var many = 0
            left[0] = 1f
            for (second in 1..60) {
                repeat(4) {
                    tree.advance(30)
                    most = maxOf(most, flurry.flying)
                    for (i in 0 until Flurry.MOST) if (flurry.isThere[i]) {
                        fast += flurry.velX[i]
                        sinks -= flurry.velY[i]
                        many++
                    }
                }
                left[second] = tree.snowLeft
            }
            fast /= maxOf(many, 1)
            sinks /= maxOf(many, 1)
        }
    }

    @Test
    fun theWindDecidesHowMuchGoesAndHowItFlies() {
        val speeds = listOf(3f, 5f, 8f, 12f, 17f, 25f)
        val runs = speeds.flatMap { speed -> listOf(5, 6, 7).map { speed to it } }.parallelStream().map { (speed, seed) -> Minute(speed, seed = seed) }.toList().chunked(3)
        fun left(i: Int, second: Int) = runs[i].map { it.left[second] }.average()
        for (i in speeds.indices) println(
            ">> %.0f m/s: left after 10, 30 and 60 s %.3f %.3f %.3f, at most %d flakes, %.1f m/s fast, %.2f m/s down".format(
                Locale.ROOT, speeds[i], left(i, 10), left(i, 30), left(i, 60), runs[i].maxOf { it.most }, runs[i].map { it.fast }.average(), runs[i].map { it.sinks }.average()
            )
        )
        // For the chart: a line for each wind, second by second
        System.getenv("TREE_SNOW_OUT")?.let { path -> File(path).writeText(speeds.indices.joinToString("\n") { i -> "${speeds[i]}," + (0..60).joinToString(",") { "%.4f".format(Locale.ROOT, left(i, it)) } }) }
        assertEquals(1.0, left(0, 60), 1e-6)
        for (run in runs[1]) assertTrue("${run.left[60]} ${run.most}", run.left[60] in 0.985f..0.9999f && run.most in 1..60)
        for (run in runs[2]) assertTrue("${run.left[60]}", run.left[60] in 0.85f..0.97f)
        for (run in runs[3]) assertTrue("${run.left[60]}", run.left[60] in 0.5f..0.8f)
        for (run in runs[4]) assertTrue("${run.left[60]}", run.left[60] in 0.2f..0.45f)
        for (run in runs[5]) assertTrue("${run.left[60]}", run.left[60] in 0.01f..0.12f)
        for (i in 2 until speeds.size) {
            for (second in listOf(10, 30, 60)) assertTrue(left(i, second) < left(i - 1, second))
            val now = runs[i]
            val before = runs[i - 1]
            assertTrue(now.minOf { it.most } > before.maxOf { it.most })
            assertTrue(now.minOf { it.fast } > 1.2 * before.maxOf { it.fast })
            // How steep the way of a flake is
            assertTrue(now.maxOf { it.sinks / it.fast } < 0.8 * before.minOf { it.sinks / it.fast })
        }
    }

    @Test
    fun oneGustTakesAQuarterAndSeveralMore() {
        val tree = tree(SnowFall(0f, -7f, 0.9f))
        val left = List(4) { gust(tree, 9f, 1.2f); tree.snowLeft }
        println(">> left after one gust of 17 m/s and after more of them: $left")
        assertTrue("$left", left[0] in 0.65f..0.85f)
        left.zipWithNext { a, b -> assertTrue("$left", b < a - 0.005f) }
        // What has stood them all needs a stronger one
        assertTrue("$left", left[2] - left[3] < 0.5f * (1f - left[0]))
        tree.wind = TreeWind(17f, 26f, 270f)
        gust(tree, 9f)
        assertTrue(tree.snowLeft < left[3] - 0.15f)
    }

    /** Tips and the side towards the wind are bare before the forks. */
    @Test
    fun tipsGoBeforeForks() {
        val tree = tree(SnowFall(0f, -7f, 0.9f), TreeWind(12f, 18f, 270f))
        val lying = tree.lying!!
        val first = FloatArray(lying.count) { lying.share(it) }
        tree.settle(30f)
        fun left(isTip: Boolean) = (0 until lying.count).filter { first[it] > 0.1f && (hypot(tree.wood.x[it], tree.wood.z[it]) > 3f) == isTip }.map { lying.share(it) / first[it] }.average()
        println(">> left at the tips ${left(true)}, near the trunk ${left(false)}")
        assertTrue(left(true) < left(false) - 0.1)
    }

    @Test
    fun aBareTreeGivesNothing() = assertEquals(0, gust(tree(SnowFall(0f, -7f, 0f, 0.1f))))

    @Test
    fun wetSnowHoldsBetter() {
        val dry = Minute(12f, airC = -10f).left[60]
        val wet = Minute(12f, airC = -0.2f).left[60]
        println(">> after a minute of 12 m/s $dry of dry and $wet of wet snow is left")
        assertTrue("$dry $wet", wet > dry + 0.12f)
    }

    /** The forecast's gust is the strongest mean of three seconds at 10 m (WMO), and that is what the card says. */
    @Test
    fun noGustIsStrongerThanTheCardSays() {
        listOf(5f to 7.5f, 5f to 17f, 12f to 18f, 17f to 25.5f, 25f to 37.5f).parallelStream().forEach { (speed, gust) ->
            var most = 0f
            for (seed in 1..4) {
                val wind = TreeWind(speed, gust, 270f, seed)
                val last = FloatArray(30)
                var sum = 0f
                for (k in 0 until 3000) {
                    repeat(12) { wind.advance(Limbs.STEP) }
                    val now = wind.now()
                    sum += now - last[k % 30]
                    last[k % 30] = now
                    if (k > 30) most = maxOf(most, sum / 30)
                }
            }
            println(">> $speed m/s with gusts of $gust: at most $most in 5 minutes")
            assertTrue("$most of $gust", most <= gust && most > speed + 0.4f * (gust - speed))
        }
    }

    /** What the stored hours say is left is what stands there, and it does not go all at once. */
    @Test
    fun hoursOfGustsLeaveWhatTheyLeaveBeforeOnesEyes() {
        for (ms in 5..45 step 4) {
            val all = tree(SnowFall(0f, -7f, 0.6f)).lying!!
            val stood = LivingTree(TreeWind(5f, 17f, 270f), Foliage.WINTER, SnowFall(0f, -7f, 0.6f * SnowHold.stays(ms.toFloat()), stood = ms.toFloat())).lying!!
            assertEquals("$ms m/s", stood.stays, SnowHold.stays(ms.toFloat()).toDouble(), 0.03)
            assertEquals(all.lies() * SnowHold.stays(ms.toFloat()), stood.lies(), 0.02 * all.lies())
        }
        val snowed = List(8) { SnowHour(1.5f, true, -7f, 3f, 4.5f) }
        for ((speed, gust) in listOf(8f to 12f, 12f to 18f)) {
            val before = SnowFall.after(snowed, 0f, -7f)
            val after = SnowFall.after(snowed + SnowHour(0f, false, -7f, speed, gust), 0f, -7f)
            fun live(fall: SnowFall, seconds: Float) = LivingTree(TreeWind(speed, gust, 270f), Foliage.WINTER, fall).let { it.settle(seconds); it.snowLeft }
            val seen = live(before, 240f)
            val told = after.onTree / before.onTree
            val more = live(after, 30f)
            println(">> $speed m/s: four minutes leave $seen, an hour of the forecast $told, and of that half a minute $more")
            assertEquals(seen, told, 0.12f)
            assertTrue("$more", more > 0.97f)
        }
        // What falls after a storm is loose again
        val stormed = snowed + SnowHour(0f, false, -7f, 25f, 38f)
        assertTrue(SnowFall.after(stormed, 0f, -7f).onTree < 0.05f)
        val anew = SnowFall.after(stormed + List(8) { SnowHour(1.5f, true, -7f, 2f, 3f) }, 0f, -7f)
        assertTrue("${anew.onTree} ${anew.stood}", anew.onTree > 0.5f && anew.stood < 4f)
    }

    @Test
    fun itGathersAsMuchAsFallsAndNoMoreThanABranchHolds() {
        fun high(mm: Float, seconds: Float) = tree(SnowFall(mm, -5f), TreeWind(1f, null, 270f)).let { it.settle(seconds); it.lying!!.lies() }
        val light = high(0.5f, 15f)
        val heavy = high(2f, 15f)
        assertTrue("$light $heavy", light > 0.0 && heavy > 2.5 * light)
        val full = tree(SnowFall(60f, -5f), TreeWind(1f, null, 270f)).also { it.settle(40f) }.lying!!
        for (i in 0 until full.count) assertTrue(full.high[i] <= full.most[i] * 1.0001f)
    }

    @Test
    fun whatLiesAtFirstIsWhatTheLastHoursLeft() {
        val snowed = List(6) { SnowHour(1.2f, true, -5f, 3f, 5f) }
        val still = List(6) { SnowHour(0f, false, -5f, 3f, 5f) }
        val blown = List(6) { SnowHour(0f, false, -5f, 20f, 32f) }
        val rained = List(3) { SnowHour(2f, false, 3f, 3f, 5f) }
        assertEquals(0f, SnowFall.after(emptyList(), 0f, -5f).onTree, 0f)
        assertEquals(0f, SnowFall.after(still, 0f, -5f).onTree, 0f)
        val fresh = SnowFall.after(snowed, 1f, -5f)
        assertTrue("${fresh.onTree} ${fresh.onGround}", fresh.onTree in 0.3f..0.9f && fresh.onGround in 0.05f..0.12f)
        val later = SnowFall.after(snowed + still, 0f, -5f)
        assertTrue(later.onTree < fresh.onTree && later.onTree > 0.4f * fresh.onTree)
        assertTrue(SnowFall.after(snowed + blown, 0f, -5f).onTree < 0.05f)
        assertTrue(SnowFall.after(snowed + rained, 0f, 3f).onTree < 0.01f)
    }

    @Test
    fun underReduceMotionNothingFlies() {
        val tree = tree(SnowFall(0f, -7f, 0.9f)).also { it.isFlurrySeen = false }
        assertEquals(0, gust(tree))
        assertTrue(tree.lying!!.gone > 0.0)
    }

    @Test
    fun itRestsOnceTheSnowHasSettled() {
        val tree = tree(SnowFall(0f, -7f, 0.9f), TreeWind(0f, null, 270f))
        tree.settle(1f)
        assertTrue(tree.isResting)
        assertFalse(tree(SnowFall(1f, -7f, 0.9f), TreeWind(0f, null, 270f)).isResting)
    }

    /** What is above white is a list beside the picture: it never changes a cell of it. */
    @Test
    fun thePictureIsTheSameWithAndWithoutHdr() {
        val tree = tree(SnowFall(0f, -7f, 0.9f, 0.1f))
        gust(tree, 2.5f)
        val without = SnowLight(0xF4F8FF, 0xFFFFFF, 0.9f, 1f, 1f)
        val with = SnowLight(0xF4F8FF, 0xFFFFFF, 0.9f, 1f, 6f)
        val painter = TreePainter(tree)
        val a = paint(painter, without)
        assertEquals(0, painter.glints.count)
        val b = paint(painter, with)
        assertArrayEquals(a, b)
        val glints = painter.glints
        assertTrue("${glints.count}", glints.count in 8..Glints.MOST)
        for (i in 0 until glints.count) {
            assertTrue(glints.level[i] > 1f && glints.level[i] <= 6f)
            // In the picture itself it is as good as white
            val cell = b[glints.cell[i]]
            assertTrue(cell ushr 24 > 200 && (cell ushr 8 and 255) > 200)
        }
        assertTrue(SnowLight.DAY.above < LightLevel.SUN)
    }

    /** Flakes glint one by one: from one picture to the next the light of all of them hardly changes. */
    @Test
    fun theVeilNeverFlashesAsAWhole() {
        val tree = tree(SnowFall(0f, -7f, 0.9f, 0.1f))
        gust(tree, 3f)
        val painter = TreePainter(tree)
        var last = -1L
        repeat(60) {
            tree.advance(2)
            val sum = paint(painter, SnowLight.DAY).sumOf { (it ushr 8 and 255).toLong() }
            if (last > 0) assertTrue("$sum after $last", abs(sum - last) < 0.02 * last)
            last = sum
        }
    }

    private fun paint(painter: TreePainter, light: SnowLight) = IntArray(SIDE * SIDE).also { painter.paint(TreeView(238f, 287f, 11f), SIDE, SIDE, 5 / 2.75f, 2, RoomLight(1f, 1f, 1f, 1f), it, light) }

    private companion object {
        const val SIDE = 194
    }
}
