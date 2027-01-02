package com.sleetweather.core.shaders.wardrobe

import com.sleetweather.core.shaders.ClothesPull
import com.sleetweather.core.shaders.ScreenGravity
import java.util.Collections
import java.util.Random
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A phone that nobody moves lets everything in the wardrobe come to rest: no collar flaps, no glasses rattle and no
 * shoe glides, however it is held, and although its sensors never say the same twice. Nothing may be stopped for that
 * while it still trembles, so the time it takes is what is judged: what only trembled went on until it was cut off.
 */
class StillnessTest {
    private class Pose(val name: String, leanDegrees: Float, pitchDegrees: Float) {
        private val lean = leanDegrees * PI.toFloat() / 180f
        private val pitch = pitchDegrees * PI.toFloat() / 180f
        val x = sin(lean)
        val y = cos(lean) * cos(pitch)
        val z = cos(lean) * sin(pitch)
    }

    private val upright = Pose("upright", 0f, 0f)
    private val leaning = Pose("leaning", 25f, -15f)
    private val reading = Pose("held to read", 0f, -50f)
    private val onTable = Pose("flat on a table", 0.5f, -89f)
    private val faceDown = Pose("face down", -0.5f, 89f)
    private val steep = Pose("on its side", -60f, 0f)

    /** The clothes of a day in a phone that is brought into a pose and left there. */
    private class Left(private val outfit: Outfit, width: Float, height: Float, private val pose: Pose, seed: Long) {
        private val clothes = Clothes(outfit).apply { shape(COLUMN, width, height); settle() }
        private val chance = Random(seed)
        private val gravity = ScreenGravity(null)
        private val pull = ClothesPull()
        private val columns = ceil(width * Layering.CELLS).toInt()
        private val rows = ceil(height * Layering.CELLS).toInt()
        private var nanos = 1L

        private fun noise() = (chance.nextGaussian() * NOISE_G).toFloat()

        private fun frame() {
            nanos += 1_000_000_000L / 60
            gravity.hear(pose.x + noise(), pose.y + noise(), pose.z + noise())
            val down = gravity.read(nanos)!!
            pull.advance(1f / 60f, down.x, down.y, down.z, noise(), noise())
            clothes.advance(2, pull.x, pull.y, pull.z)
        }

        /** After how many seconds all of it sleeps. From then on not one cell may change. */
        fun sleepsAfter(): Float {
            // They slept as they were made, until the phone was brought into its pose
            repeat(20) { frame() }
            var frames = 20
            while (!clothes.isAsleep && frames < 60 * NEVER_S) { frame(); frames++ }
            if (!clothes.isAsleep) return NEVER_S.toFloat()
            val was = paint()
            repeat(4) {
                repeat(15) { frame() }
                assertTrue("${outfit.top} ${pose.name}: awake again", clothes.isAsleep)
                assertTrue("${outfit.top} ${pose.name}: a cell has changed", was.contentEquals(paint()))
            }
            return frames / 60f
        }

        /** Cloth, shoes and the rest, and the glasses: wherever a point of them is, m. */
        private fun points(): List<FloatArray> = clothes.room.cloths.flatMap { listOf(it.x, it.y, it.z) } +
            clothes.room.glasses.let { g -> if (g == null) listOf() else listOf(floatArrayOf(g.x), floatArrayOf(g.y), floatArrayOf(g.z)) } +
            clothes.room.tumble.things.let { all -> listOf(FloatArray(all.size) { all[it].x }, FloatArray(all.size) { all[it].y }, FloatArray(all.size) { all[it].z }) }

        /**
         * How fast the worst single point goes to and fro in the last moments before they may sleep, mm/s. Where it
         * really gets to does not count: what still slides or sinks down is not finished, and what rattles never is.
         */
        fun rattles(): Pair<Float, String> {
            repeat(FROM) { frame() }
            val first = points().map { it.copyOf() }
            var last = first
            val ways = first.indices.step(3).map { FloatArray(first[it].size) }
            repeat(LONG) {
                frame()
                val now = points().map { it.copyOf() }
                ways.forEachIndexed { k, way -> for (i in way.indices) way[i] += between(last, now, k * 3, i) }
                last = now
            }
            var most = 0f
            var who = ""
            ways.forEachIndexed { k, way ->
                for (i in way.indices) {
                    val speed = (way[i] - between(first, last, k * 3, i)) / LONG * 60f * 1000f
                    if (speed > most) { most = speed; who = "point $i of part $k" }
                }
            }
            return most to who
        }

        private fun between(a: List<FloatArray>, b: List<FloatArray>, k: Int, i: Int) =
            sqrt(square(b[k][i] - a[k][i]) + square(b[k + 1][i] - a[k + 1][i]) + square(b[k + 2][i] - a[k + 2][i]))

        private fun paint(): IntArray {
            val cells = IntArray(columns * rows)
            clothes.picture(columns, rows, Layering.CELLS, 2)
            clothes.paint(RoomLight(1f, 1f, 1f, 1f), cells)
            return cells
        }
    }

    private fun each(days: Collection<String>, poses: List<Pose>, width: Float, height: Float, most: Float) {
        val late = Collections.synchronizedList(ArrayList<String>())
        days.flatMap { day -> poses.map { day to it } }.parallelStream().forEach { (day, pose) ->
            val after = Left(Layering.DAYS.getValue(day), width, height, pose, seed = 7).sleepsAfter()
            if (after > most) late += "$day ${pose.name}: after $after s"
        }
        assertTrue("$width x $height: $late", late.isEmpty())
    }

    /**
     * As the collar of a jacket did, and the sunglasses of a phone on a table with the neckline that they hang from.
     * A few points that swing to and fro are not seen in how fast a garment is as a whole, and sooner or later sleep
     * stops them too. But until then, and in a hand that keeps them awake, a collar flaps and glasses rattle.
     */
    @Test
    fun `not one point rattles`() {
        val loud = Collections.synchronizedList(ArrayList<String>())
        Layering.DAYS.keys.flatMap { day -> listOf(upright, leaning, reading, onTable, faceDown, steep).map { day to it } }.parallelStream().forEach { (day, pose) ->
            val (speed, who) = Left(Layering.DAYS.getValue(day), COLUMN, TALL, pose, seed = 7).rattles()
            if (speed > RATTLES) loud += "$day ${pose.name}: $speed mm/s, $who"
        }
        assertTrue("$loud", loud.isEmpty())
    }

    @Test
    fun `everything on the rail comes to rest in every pose`() =
        each(Layering.DAYS.keys, listOf(upright, leaning, reading, onTable, faceDown, steep), COLUMN, TALL, most = 8f)

    @Test
    fun `and in every size of the card, those of a card that is pulled included`() {
        val days = listOf("hard frost", "jacket", "rain", "hottest")
        for ((width, height) in listOf(COLUMN to COLUMN, WIDE to COLUMN, WIDE to TALL, COLUMN to 260f, 260f to 300f)) each(days, listOf(upright, leaning, onTable), width, height, most = 10f)
    }

    private companion object {
        const val COLUMN = 171.35f
        const val WIDE = 352.7f
        const val TALL = 352.7f

        /** Some times what the sensors of a phone on a table were measured to say too much or too little. */
        const val NOISE_G = 0.002f
        const val NEVER_S = 15

        /** Frames: four seconds after the phone was put down, and for how long is looked. */
        const val FROM = 240
        const val LONG = 60

        /** mm/s, a sixth of a cell in a frame. Before, 63 of these 90 cases were above it, up to 600. */
        const val RATTLES = 80f
    }
}
