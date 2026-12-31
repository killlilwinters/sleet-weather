package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One umbrella: long on the rail, short in the pile, and everything between while a card is pulled. */
class UmbrellaTest {
    private val outfits = listOf(
        Outfit(WornTop.TSHIRT, hasUmbrella = true),
        Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true)
    ) + WardrobeTest.MORE.filter { it.hasUmbrella }

    private fun room(outfit: Outfit, high: Float) = Room(outfit).apply { pull(high) }

    private fun Room.pull(high: Float) = shape(WIDE * Clothes.M_PER_DP, WIDE * Clothes.M_PER_DP, high * Clothes.M_PER_DP, Clothes.PILE_DP * Clothes.M_PER_DP)

    private val Room.umbrella get() = tumble.things.first { it.isLong }

    /** The places of all its points as they are drawn. */
    private fun Loose.drawn(): List<FloatArray> {
        follow()
        val at = ArrayList<FloatArray>()
        val canvas = LifeCanvas()
        canvas.size(4, 4, 1)
        canvas.begin(1f, 0f, 0f, 0f)
        solid.draw(canvas)
        canvas.forEachDrawn { mesh, _, _, _ -> for (i in mesh.x.indices) at += floatArrayOf(mesh.x[i], mesh.y[i], mesh.z[i]) }
        return at
    }

    private fun apart(a: FloatArray, b: FloatArray) = sqrt(square(a[0] - b[0]) + square(a[1] - b[1]) + square(a[2] - b[2]))

    /** From one of its ends to the other. */
    private fun long(points: List<FloatArray>): Float {
        val end = points.maxBy { apart(it, points[0]) }
        return points.maxOf { apart(it, end) }
    }

    @Test
    fun itIsAsLongAsARealOneAndShortInThePile() {
        val hung = room(outfits[0], TALL).umbrella.drawn()
        assertEquals("Hanging it is", 0.88f, hung.maxOf { it[1] } - hung.minOf { it[1] }, 0.02f)
        val lying = long(room(outfits[0], WIDE).umbrella.drawn())
        assertTrue("In the pile it is $lying m", lying in 0.30f..0.38f)
    }

    /** Half a dp at a time, there and back: no point of it ever leaps, and it only gets longer as the card does. */
    @Test
    fun itFollowsTheFingerWithoutAJump() {
        val room = room(outfits[1], WIDE)
        var last = room.umbrella.drawn()
        var most = 0f
        val lengths = ArrayList<Float>()
        for (i in 1..720) {
            room.pull(if (i <= 360) WIDE + i / 2f else TALL + 0.5f - (i - 360) / 2f)
            val now = room.umbrella.drawn()
            most = max(most, now.indices.maxOf { apart(now[it], last[it]) })
            last = now
            if (i <= 360) lengths += long(now)
        }
        assertTrue("$most m at once", most < 0.012f)
        for (i in 1 until lengths.size) assertTrue("Shorter at $i", lengths[i] > lengths[i - 1] - 0.002f)
    }

    @Test
    fun aLongOneSwingsSlowerThanAHat() {
        fun period(thing: Loose): Float {
            val tumble = Tumble(listOf(thing))
            tumble.left = -9f; tumble.right = 9f; tumble.besideWords = 9f; tumble.top = -9f; tumble.bottom = 9f; tumble.back = -9f; tumble.front = 9f; tumble.beforeClothes = -9f
            val hold = thing.hold!!
            thing.place(-hold[0], -hold[1], -hold[2], floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f))
            tumble.pullX = 3f
            repeat(120) { tumble.step() }
            tumble.pullX = 0f
            // The time between two turns of it to the same side
            val turns = ArrayList<Int>()
            var before = 0f
            for (i in 0 until 600) {
                tumble.step()
                if (before < 0f && thing.wz >= 0f) turns += i
                before = thing.wz
            }
            return (turns[1] - turns[0]) * Cloth.STEP_S
        }
        val umbrella = period(Extras.umbrella())
        val hat = period(Extras.hanging("hat", Extras.warmHat(), 0.12f, floatArrayOf(0f, 0.15f, 0f), floatArrayOf(0.20f, 0.20f, 0.16f), floatArrayOf(0f, 0.19f, 0f, 0.05f), floatArrayOf(0f, 0.19f, 0f, 0.05f), 0f))
        println("umbrella $umbrella s, hat $hat s")
        assertTrue("umbrella $umbrella s", umbrella in 1.25f..1.6f)
        assertTrue("hat $hat s", umbrella > 1.5f * hat)
    }

    /** Leaned to every side and shaken it stays before the clothes, in its part of the card, and out of shoes and gloves. */
    @Test
    fun itGoesIntoNothing() {
        outfits.parallelStream().forEach { outfit ->
            for (seed in 0..2) {
                val room = room(outfit, TALL)
                val b = room.umbrella
                var deepest = 0f
                var least = 1f
                var right = 0f
                for (f in 0 until 420) {
                    val t = f / 60f
                    val lean = when { t < 1.2f -> 40f; t < 2.4f -> -40f; else -> 0f } * (if (seed == 1) -1f else 1f) * PI.toFloat() / 180f
                    val back = if (t in 2.4f..3.6f) 0.9f else 0f
                    val hard = if (t in 3.8f..5f) 2.2f else 0f
                    room.advance(2, sin(lean) + hard * sin(t * (19f + seed)), 1f - back + 0.6f * hard * sin(t * 15f), -back + 0.4f * hard * sin(t * 13f))
                    for (k in b.at.indices step 4) {
                        least = minOf(least, b.z + b.at[k + 2] - b.at[k + 3])
                        right = max(right, b.x + b.at[k] + b.at[k + 3])
                        for (o in room.tumble.things) if (o !== b) for (l in o.at.indices step 4) {
                            val d = sqrt(square(b.x + b.at[k] - o.x - o.at[l]) + square(b.y + b.at[k + 1] - o.y - o.at[l + 1]) + square(b.z + b.at[k + 2] - o.z - o.at[l + 2]))
                            deepest = max(deepest, b.at[k + 3] + o.at[l + 3] - d)
                        }
                    }
                }
                var frames = 0
                while (!room.isAsleep && frames < 900) { room.advance(2, 0f, 1f, 0f); frames++ }
                println("${outfit.top} $seed: $deepest into others, $least to the front, $right to the right, ${b.turn[1]} aside at rest after ${frames / 60f} s")
                assertTrue("${outfit.top}: $deepest m into something", deepest < 0.03f)
                assertTrue("${outfit.top}: $least m, into the clothes", least > 0.25f)
                assertTrue("${outfit.top}: $right m, into the words", right < WIDE * Clothes.M_PER_DP)
                assertTrue("${outfit.top}: asleep", room.isAsleep)
                assertTrue("${outfit.top}: hangs aside by ${b.turn[1]}", abs(b.turn[1]) < 0.4f)
                assertTrue("${outfit.top}: faces the viewer, ${b.turn[8]}", b.turn[8] > 0.9f)
            }
        }
    }

    private companion object {
        const val WIDE = 171.35f
        const val TALL = 352.7f
    }
}
