package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Counts where two surfaces fight for the same cells. For every cell it knows how near each surface of the
 * wardrobe is there, not only the one that is seen, and so it can tell a thing that moves across another
 * from two that lie in the same place:
 *
 * - [flickers]: a cell that showed one surface, then another and within [SOON] pictures the first again, while
 *   both were there all the time. No edge went by, only their order changed back and forth.
 * - [seams]: two cells next to each other that show different surfaces although both are in both of them. The
 *   two cut through each other between these cells.
 */
internal class Layering(private val columns: Int, private val rows: Int, private val perMeter: Float) {
    private val names = ArrayList<String>()
    private val depths = ArrayList<Array<FloatArray>>()
    private val tops = Array(KEPT) { IntArray(columns * rows) { NOBODY } }
    val flickers = HashMap<String, Int>()
    val seams = HashMap<String, Int>()

    /** The most cells of a pair that flickered in one picture. */
    val worst = HashMap<String, Int>()
    var pictures = 0
        private set

    private fun surface(name: String): Int {
        val known = names.indexOf(name)
        if (known >= 0) return known
        names += name
        depths += Array(KEPT) { FloatArray(columns * rows) { NOWHERE } }
        return names.size - 1
    }

    fun forget() {
        for (d in depths) for (a in d) a.fill(NOWHERE)
        for (t in tops) t.fill(NOBODY)
    }

    /** All has been seen. Only the counts are kept, or a few of these fill the memory of the tests. */
    private fun close() {
        depths.clear()
        for (i in tops.indices) tops[i] = IntArray(0)
    }

    /** Looks at [canvas] once everything has been handed in to it. */
    fun look(canvas: LifeCanvas, pitch: Float) {
        val now = pictures % KEPT
        for (d in depths) d[now].fill(NOWHERE)
        val sp = sin(pitch)
        val cp = cos(pitch)
        canvas.forEachDrawn { mesh, isTwoSided, yields, insideYields ->
            val isScarf = mesh.name == Scarf.NAME
            val outside = if (isScarf) IntArray(6) { surface("scarf, " + PARTS[it / 2] + if (it % 2 == 1) "" else ", turned") } else IntArray(2) { if (it == 0) surface(mesh.name) else if (isTwoSided) surface(mesh.name + ", inside") else -1 }
            for (t in 0 until mesh.triangles) {
                val a = mesh.corner[t * 3]
                val b = mesh.corner[t * 3 + 1]
                val c = mesh.corner[t * 3 + 2]
                val x0 = mesh.x[a] * perMeter; val y0 = (mesh.y[a] * cp + mesh.z[a] * sp) * perMeter
                val x1 = mesh.x[b] * perMeter; val y1 = (mesh.y[b] * cp + mesh.z[b] * sp) * perMeter
                val x2 = mesh.x[c] * perMeter; val y2 = (mesh.y[c] * cp + mesh.z[c] * sp) * perMeter
                val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
                if (area > -1e-7f && area < 1e-7f) continue
                val side = if (area < 0f) 1 else 0
                val part = if (isScarf) { val v = mesh.v[a]; if (v < Scarf.ONE_END) 0 else if (v < Scarf.OTHER_END) 1 else 2 } else 0
                val s = outside[part * 2 + side]
                if (s < 0) continue
                val depth = depths[s][now]
                val lies = if (side == 1) -insideYields else -yields
                val z0 = mesh.z[a] * cp - mesh.y[a] * sp
                val z1 = mesh.z[b] * cp - mesh.y[b] * sp
                val z2 = mesh.z[c] * cp - mesh.y[c] * sp
                for (y in max(0, ceil(min(y0, min(y1, y2)) - 0.5f).toInt())..min(rows - 1, (max(y0, max(y1, y2)) - 0.5f).toInt())) {
                    for (x in max(0, ceil(min(x0, min(x1, x2)) - 0.5f).toInt())..min(columns - 1, (max(x0, max(x1, x2)) - 0.5f).toInt())) {
                        val px = x + 0.5f
                        val py = y + 0.5f
                        val wa = ((x1 - px) * (y2 - py) - (x2 - px) * (y1 - py)) / area
                        val wb = ((x2 - px) * (y0 - py) - (x0 - px) * (y2 - py)) / area
                        if (wa < 0f || wb < 0f || wa + wb > 1f) continue
                        val z = wa * z0 + wb * z1 + (1f - wa - wb) * z2 + lies
                        if (z > depth[y * columns + x]) depth[y * columns + x] = z
                    }
                }
            }
        }
        val top = tops[now]
        for (i in top.indices) {
            var best = NOBODY
            var z = NOWHERE
            for (s in depths.indices) if (depths[s][now][i] > z) { z = depths[s][now][i]; best = s }
            top[i] = best
        }
        val before = HashMap(flickers)
        for (i in top.indices) if (top[i] != NOBODY) {
            val a = top[i]
            val last = tops[(now + KEPT - 1) % KEPT][i]
            if (last != a && last != NOBODY && isThere(a, i, now, 1) && isThere(last, i, now, 1)) {
                // It is back: was it here a moment ago?
                for (k in 2..SOON + 1) {
                    if (!isThere(a, i, now, k) || !isThere(last, i, now, k)) break
                    if (tops[(now + KEPT - k) % KEPT][i] == a) { flickers.merge(pair(a, last), 1, Int::plus); break }
                }
            }
            for (j in intArrayOf(i + 1, i + columns)) {
                if (j >= top.size || (j == i + 1 && j % columns == 0)) continue
                val b = top[j]
                if (b != a && b != NOBODY && depths[a][now][j] > NOWHERE && depths[b][now][i] > NOWHERE) seams.merge(pair(a, b), 1, Int::plus)
            }
        }
        for ((k, v) in flickers) worst.merge(k, v - (before[k] ?: 0), ::max)
        pictures++
    }

    private fun isThere(s: Int, i: Int, now: Int, back: Int) = depths[s][(now + KEPT - back) % KEPT][i] > NOWHERE && depths[s][now][i] > NOWHERE

    private fun pair(a: Int, b: Int) = if (names[a] < names[b]) names[a] + " | " + names[b] else names[b] + " | " + names[a]

    companion object {
        /** Within so many pictures the first one is back. */
        const val SOON = 3
        private const val KEPT = SOON + 2
        private const val NOBODY = -1
        private const val NOWHERE = -1e6f
        private val PARTS = listOf("left end", "loop", "right end")

        class Hand(val name: String, val frames: Int, val at: (Float, FloatArray) -> Unit)

        private fun smooth(from: Float, to: Float, t: Float) = ramp(from, to, t)
        private fun turn(t: Float, vararg turns: Pair<Float, Float>): Float {
            var angle = 0f
            for ((from, degrees) in turns) angle += (degrees - angle) * smooth(from, from + 0.35f, t)
            return angle * PI.toFloat() / 180f
        }

        /** What a phone feels in g while it leans, swerves, is shaken upright and shaken as it lies nearly flat, each with some rest after it. */
        val HANDS = listOf(
            Hand("lean", 420) { t, to -> val a = turn(t, 0.2f to 32f, 1.6f to -32f, 3.0f to 0f); to[0] = sin(a); to[1] = cos(a); to[2] = 0f },
            Hand("swerve", 300) { t, to -> val a = 1.2f * (ramp(0.1f, 0.2f, t) - ramp(0.4f, 0.5f, t)) - 1.2f * (ramp(0.5f, 0.6f, t) - ramp(0.8f, 0.9f, t)); to[0] = a; to[1] = 1f; to[2] = 0.3f * a },
            Hand("shake", 480) { t, to ->
                val hard = ramp(0.1f, 0.25f, t) * (1f - ramp(1.4f, 1.6f, t))
                to[0] = 2.3f * hard * sin(t * 2f * PI.toFloat() * 3.4f)
                to[1] = 1f - 1.3f * hard * (0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 3.4f + 1.1f))
                to[2] = 0.7f * hard * sin(t * 2f * PI.toFloat() * 2.3f)
            },
            Hand("shaken flat", 480) { t, to ->
                val hard = ramp(0.6f, 0.75f, t) * (1f - ramp(1.9f, 2.1f, t))
                val flat = ramp(0f, 0.4f, t) * (1f - ramp(5.5f, 6f, t))
                to[0] = 2.2f * hard * sin(t * 2f * PI.toFloat() * 3.1f)
                to[1] = mixed(1f, 0.13f, flat) + 2f * hard * sin(t * 2f * PI.toFloat() * 2.6f)
                to[2] = -0.99f * flat + 1.2f * hard * sin(t * 2f * PI.toFloat() * 2.3f)
            }
        )

        private const val WIDE = 171.35f
        private const val HIGH = 352.7f

        /** Cells to a dp at the usual Pixel Size of a phone 1080 pixels wide. */
        const val CELLS = 2.75f / 5f

        /** One [Layering] for each of [HANDS], for the clothes of a day that hang on their rail. */
        fun of(outfit: Outfit, hands: List<Hand> = HANDS): Map<String, Layering> {
            val columns = ceil(WIDE * CELLS).toInt()
            val rows = ceil(HIGH * CELLS).toInt()
            val perMeter = CELLS / Clothes.M_PER_DP
            // Each in a wardrobe of its own, so all of them at the same time
            return hands.parallelStream().map { hand ->
                val room = Room(outfit)
                room.shape(WIDE * Clothes.M_PER_DP, WIDE * Clothes.M_PER_DP, HIGH * Clothes.M_PER_DP, Clothes.PILE_DP * Clothes.M_PER_DP)
                repeat(120) { room.advance(4, 0f, 1f, 0f) }
                val canvas = LifeCanvas()
                canvas.size(columns, rows, 1)
                val pull = FloatArray(3)
                val seen = Layering(columns, rows, perMeter)
                for (f in 0 until hand.frames) {
                    hand.at(f / 60f, pull)
                    room.advance(2, pull[0], pull[1], pull[2])
                    canvas.begin(perMeter, 0f, 0f, Room.PITCH)
                    room.follow()
                    room.draw(canvas)
                    seen.look(canvas, Room.PITCH)
                }
                seen.close()
                hand.name to seen
            }.toList().toMap()
        }

        val DAYS = mapOf(
            "hard frost" to Outfit(WornTop.COAT, shoes = WornShoes.SNOW_BOOTS, hasWarmHat = true, hasGloves = true, hasScarf = true),
            "jacket" to Outfit(WornTop.JACKET),
            "rain" to Outfit(WornTop.RAIN_JACKET, shoes = WornShoes.RAIN_BOOTS, hasUmbrella = true),
            "hot" to Outfit(WornTop.TSHIRT, legs = WornLegs.SHORTS, hasSunHat = true, hasSunglasses = true),
            "sweater" to Outfit(WornTop.SWEATER, hasUmbrella = true),
            "jacket, later a shirt" to Outfit(WornTop.JACKET, later = WornTop.TSHIRT),
            "hottest" to WardrobeTest.MORE[0],
            "long sleeves" to WardrobeTest.MORE[1],
            "hoodie" to WardrobeTest.MORE[2],
            "light jacket over a sweater" to WardrobeTest.MORE[3],
            "jacket over a sweater" to WardrobeTest.MORE[4],
            "polar" to WardrobeTest.MORE[5],
            "cold rain" to WardrobeTest.MORE[6],
            "wet snow" to WardrobeTest.MORE[7],
            "warm rain" to WardrobeTest.MORE[8]
        )

        /** Prints the table of all pairs: name of a day or nothing for all of them. */
        @JvmStatic
        fun main(args: Array<String>) {
            val days = DAYS.filterKeys { args.isEmpty() || it in args }
            val lines = days.entries.toList().parallelStream().map { (day, outfit) ->
                val seen = of(outfit)
                val pairs = seen.values.flatMap { it.flickers.keys + it.seams.keys }.toSet()
                buildString {
                    appendLine("== $day: cells that flicker while it ${seen.entries.joinToString(" / ") { it.key }}, worst picture, cells per picture where they cut")
                    for (p in pairs.sortedByDescending { p -> seen.values.sumOf { it.flickers[p] ?: 0 } }) {
                        val cuts = seen.values.sumOf { it.seams[p] ?: 0 } / seen.values.sumOf { it.pictures }.toDouble()
                        val sum = seen.values.sumOf { it.flickers[p] ?: 0 }
                        if (sum >= 20 || cuts > 2.0) appendLine("%-46s %6d = %s   worst %d   cuts %.1f".format(java.util.Locale.ROOT, p, sum, seen.values.joinToString(" / ") { (it.flickers[p] ?: 0).toString() }, seen.values.maxOf { it.worst[p] ?: 0 }, cuts))
                    }
                    append("all: ${seen.values.sumOf { it.flickers.values.sum() }}")
                }
            }.toList()
            lines.forEach(::println)
            System.exit(0)
        }
    }
}
