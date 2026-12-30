package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * A piece of cloth as cut from its pattern: [columns] x [rows] points, [node] in the cloth for each, and
 * [px], [py] where they lie on the pattern, m. [isBack] is a piece that looks away from the viewer.
 */
internal class Panel(val columns: Int, val rows: Int, val node: IntArray, val px: FloatArray, val py: FloatArray, val isBack: Boolean) {
    operator fun get(c: Int, r: Int) = node[r * columns + c]
}

/** Cuts and sews: points and panels in, a [Cloth] out. */
internal class ClothMaker(private val fabric: Fabric) {
    private var n = 0
    private var startX = FloatArray(4096)
    private var startY = FloatArray(4096)
    private var startZ = FloatArray(4096)
    private var mass = FloatArray(4096)
    val panels = ArrayList<Panel>()
    private val links = LinkedHashMap<Long, FloatArray>()
    private val bends = ArrayList<IntArray>()
    private val bendNumbers = ArrayList<FloatArray>()
    private val pairs = ArrayList<IntArray>()
    private val gaps = ArrayList<Float>()
    private val ties = ArrayList<IntArray>()
    private val tubes = ArrayList<IntArray>()
    private val tubeGaps = ArrayList<Float>()
    private val rings = ArrayList<IntArray>()
    private val ringNumbers = ArrayList<FloatArray>()
    private val ringNeighbors = ArrayList<IntArray>()
    private val layers = ArrayList<Cloth.Layers>()
    private var crossing: Crossing? = null
    private val tieLengths = ArrayList<Float>()

    fun start(i: Int) = floatArrayOf(startX[i], startY[i], startZ[i])

    fun point(x: Float, y: Float, z: Float): Int {
        startX[n] = x
        startY[n] = y
        startZ[n] = z
        return n++
    }

    fun panel(columns: Int, rows: Int, isBack: Boolean, px: FloatArray, py: FloatArray, node: IntArray, fabric: Fabric = this.fabric, weight: (c: Int, r: Int) -> Float = { _, _ -> 1f }, stiff: (c: Int, r: Int) -> Float = { _, _ -> 1f }): Panel {
        val panel = Panel(columns, rows, node, px, py, isBack)
        panels += panel
        for (r in 0 until rows - 1) for (c in 0 until columns - 1) {
            val a = r * columns + c
            val area = quad(px, py, a, a + 1, a + columns + 1, a + columns)
            val each = area * fabric.density * weight(c, r) / 4f
            for (k in intArrayOf(a, a + 1, a + columns, a + columns + 1)) mass[node[k]] += each
        }
        // Down first, from the shoulders to the hem: so one pass carries what holds a thread through all of it
        for (r in 0 until rows - 1) for (c in 0 until columns) link(panel, r * columns + c, (r + 1) * columns + c, fabric.stretch)
        for (first in 0..1) for (r in 0 until rows) for (c in first until columns - 1 step 2) link(panel, r * columns + c, r * columns + c + 1, fabric.stretch)
        for (r in 0 until rows - 1) for (c in 0 until columns - 1) {
            link(panel, r * columns + c, (r + 1) * columns + c + 1, fabric.shear)
            link(panel, r * columns + c + 1, (r + 1) * columns + c, fabric.shear)
        }
        for (r in 0 until rows) for (c in 1 until columns - 1) bend(panel, r * columns + c - 1, r * columns + c, r * columns + c + 1, stiff(c, r) * fabric.bending)
        for (r in 1 until rows - 1) for (c in 0 until columns) bend(panel, (r - 1) * columns + c, r * columns + c, (r + 1) * columns + c, stiff(c, r) * fabric.bending)
        return panel
    }

    private fun quad(x: FloatArray, y: FloatArray, a: Int, b: Int, c: Int, d: Int): Float =
        kotlin.math.abs((x[c] - x[a]) * (y[d] - y[b]) - (x[d] - x[b]) * (y[c] - y[a])) / 2f

    private fun link(p: Panel, i: Int, j: Int, gives: Float) {
        val a = p.node[i]
        val b = p.node[j]
        if (a == b) return
        val key = if (a < b) a.toLong() shl 32 or b.toLong() else b.toLong() shl 32 or a.toLong()
        links.getOrPut(key) { floatArrayOf(hypot(p.px[i] - p.px[j], p.py[i] - p.py[j]), gives) }
    }

    /** Energy of a bend: half the rigidity times the curvature squared, over the area of a point (Discrete Shells, in rows). */
    private fun bend(p: Panel, i: Int, m: Int, j: Int, rigidity: Float) {
        val a = hypot(p.px[i] - p.px[m], p.py[i] - p.py[m])
        val b = hypot(p.px[j] - p.px[m], p.py[j] - p.py[m])
        if (a < 1e-5f || b < 1e-5f) return
        val share = a / (a + b)
        val h = (a + b) / 2f
        bends += intArrayOf(p.node[i], p.node[m], p.node[j])
        // The points are off the line by c = curvature h²/2, on a patch of h²
        bendNumbers += floatArrayOf(share, h * h / (4f * rigidity))
    }

    /** Two panels of the same points lie on each other, [gap] apart, or anyhow where that is less than nothing. */
    fun face(front: Panel, back: Panel, isMirrored: Boolean = false, gap: (c: Int, r: Int) -> Float) {
        for (r in 0 until front.rows) for (c in 0 until front.columns) {
            val i = front[c, r]
            val j = back[c, r]
            val apart = gap(c, r)
            if (i == j || apart < 0f) continue
            val e = minOf(c + 1, front.columns - 1)
            val l = maxOf(c - 1, 0)
            val d = minOf(r + 1, front.rows - 1)
            val u = maxOf(r - 1, 0)
            pairs += intArrayOf(i, j, front[if (isMirrored) l else e, r], front[if (isMirrored) e else l, r], front[c, d], front[c, u])
            gaps += apart
        }
    }

    /** The same for a sleeve or a leg, which may turn. */
    fun tube(front: Panel, back: Panel, gap: (c: Int, r: Int) -> Float) {
        for (r in 0 until front.rows) for (c in 0 until front.columns) if (front[c, r] != back[c, r]) {
            tubes += intArrayOf(front[c, r], back[c, r])
            tubeGaps += gap(c, r)
        }
    }

    /**
     * The filling between two panels that are sewn together at both sides, in the rows [rows]: with it they are
     * [depth] deep there, or as round as the cloth around it allows.
     */
    fun fill(front: Panel, back: Panel, rows: IntRange, depth: (r: Int) -> Float) {
        if (fabric.fill <= 0f) return
        val first = rings.size
        for (r in rows) {
            val ring = ArrayList<Int>()
            for (c in 0 until front.columns) ring += front[c, r]
            for (c in front.columns - 1 downTo 0) if (back[c, r] !in ring) ring += back[c, r]
            var around = 0f
            for (c in 1 until front.columns) {
                val i = r * front.columns + c
                around += hypot(front.px[i] - front.px[i - 1], front.py[i] - front.py[i - 1]) + hypot(back.px[i] - back.px[i - 1], back.py[i] - back.py[i - 1])
            }
            val a = r * front.columns
            val b = a + front.columns - 1
            val high = listOf(a, b).map { hypot(front.px[it] - front.px[it - front.columns], front.py[it] - front.py[it - front.columns]) }.average().toFloat()
            val full = roomOf(around, depth(r))
            rings += ring.toIntArray()
            ringNumbers += floatArrayOf(full, full / (fabric.fill * high))
            val at = rings.size - 1
            ringNeighbors += intArrayOf(maxOf(first, at - 1), minOf(first + rows.last - rows.first, at + 1))
        }
        // All the same way around, so that room is more than nothing
        for (r in first until rings.size) if (roomAt(r) < 0f) rings[r].reverse()
    }

    /** What an oval has room for that is [around] long all the way around and [depth] deep. */
    private fun roomOf(around: Float, depth: Float): Float {
        val b = minOf(depth / 2f, around / (2f * PI.toFloat()))
        var low = b
        var high = around / 4f
        repeat(24) {
            val a = (low + high) / 2f
            // Ramanujan
            if (PI.toFloat() * (3f * (a + b) - sqrt((3f * a + b) * (a + 3f * b))) < around) low = a else high = a
        }
        return PI.toFloat() * low * b
    }

    private fun roomAt(r: Int): Float {
        fun middle(ring: IntArray) = floatArrayOf(ring.map { startX[it] }.average().toFloat(), ring.map { startY[it] }.average().toFloat(), ring.map { startZ[it] }.average().toFloat())
        val a = middle(rings[ringNeighbors[r][0]])
        val b = middle(rings[ringNeighbors[r][1]])
        val ring = rings[r]
        var sum = 0f
        for (k in ring.indices) {
            val i = ring[k]
            val j = ring[(k + 1) % ring.size]
            sum += (b[0] - a[0]) * (startY[i] * startZ[j] - startZ[i] * startY[j]) + (b[1] - a[1]) * (startZ[i] * startX[j] - startX[i] * startZ[j]) + (b[2] - a[2]) * (startX[i] * startY[j] - startY[i] * startX[j])
        }
        return sum
    }

    /** [points] stay [room] before [under]. */
    fun cover(points: Iterable<Int>, under: Relief, room: Float) {
        layers += Cloth.Layers(points.toSet().toIntArray(), under, room)
    }

    /** The rows [one] and [other] of [strip] may lie across each other and stay [apart] from each other there. */
    fun cross(strip: Panel, one: IntRange, other: IntRange, apart: Float) {
        crossing = Crossing(strip, one, other, apart)
    }

    fun tie(point: Int, to: Int, length: Float) {
        if (point == to) return
        ties += intArrayOf(point, to)
        tieLengths += length * TIE_SLACK
    }

    fun make(): Cloth {
        val all = n + Hanger.POINTS
        val linkKeys = links.keys.toLongArray()
        val cloth = Cloth(
            n, all,
            Cloth.Links(
                IntArray(linkKeys.size) { (linkKeys[it] shr 32).toInt() }, IntArray(linkKeys.size) { linkKeys[it].toInt() },
                FloatArray(linkKeys.size) { links.getValue(linkKeys[it])[0] }, FloatArray(linkKeys.size) { links.getValue(linkKeys[it])[1] },
                linkKeys.indices.filter { minOf(startY[(linkKeys[it] shr 32).toInt()], startY[linkKeys[it].toInt()]) < CARRIES_TO || links.getValue(linkKeys[it])[0] < NARROW }.toIntArray()
            ),
            Cloth.Bends(
                IntArray(bends.size) { bends[it][0] }, IntArray(bends.size) { bends[it][1] }, IntArray(bends.size) { bends[it][2] },
                FloatArray(bends.size) { bendNumbers[it][0] }, FloatArray(bends.size) { bendNumbers[it][1] }
            ),
            Cloth.Pairs(
                IntArray(pairs.size) { pairs[it][0] }, IntArray(pairs.size) { pairs[it][1] }, FloatArray(pairs.size) { gaps[it] },
                IntArray(pairs.size) { pairs[it][2] }, IntArray(pairs.size) { pairs[it][3] }, IntArray(pairs.size) { pairs[it][4] }, IntArray(pairs.size) { pairs[it][5] }
            ),
            Cloth.Ties(IntArray(ties.size) { ties[it][0] }, IntArray(ties.size) { ties[it][1] }, FloatArray(ties.size) { tieLengths[it] }),
            Cloth.Tubes(IntArray(tubes.size) { tubes[it][0] }, IntArray(tubes.size) { tubes[it][1] }, FloatArray(tubes.size) { tubeGaps[it] }),
            layers, crossing,
            Cloth.Rings(
                rings.runningFold(0) { sum, ring -> sum + ring.size }.toIntArray(), rings.flatMap { it.asList() }.toIntArray(),
                FloatArray(rings.size) { ringNumbers[it][0] }, FloatArray(rings.size) { ringNumbers[it][1] },
                IntArray(rings.size) { ringNeighbors[it][0] }, IntArray(rings.size) { ringNeighbors[it][1] }
            ),
            fabric.damping, fabric.friction, fabric.thickness, fabric.thickness + fabric.loft * PRESSED_AT_WALLS, fabric.tires
        )
        startX.copyInto(cloth.x, 0, 0, n)
        startY.copyInto(cloth.y, 0, 0, n)
        startZ.copyInto(cloth.z, 0, 0, n)
        startX.copyInto(cloth.flatX, 0, 0, n)
        startY.copyInto(cloth.flatY, 0, 0, n)
        startZ.copyInto(cloth.flatZ, 0, 0, n)
        // Where a pattern runs to a point, seams weigh more than the cloth between them. Without them such a point
        // would weigh nothing, and be thrown about by whatever touches it
        var sum = 0f
        for (i in 0 until n) sum += mass[i]
        val seam = sum / n * SEAMS_WEIGH
        for (i in 0 until n) cloth.lightness[i] = 1f / maxOf(mass[i], seam)
        return cloth
    }

    private companion object {
        const val TIE_SLACK = 1.015f

        /** The rows of a garment that all of it hangs from, m below its neck. */
        const val CARRIES_TO = 0.05f

        /** And the short threads where a pattern narrows, as under an arm: whatever pulls there pulls at a few of them. */
        const val NARROW = 0.019f

        /** The least a point weighs, as a share of the usual. */
        const val SEAMS_WEIGH = 0.5f

        /** A filling gives where it leans on something: this much of it is left there. */
        const val PRESSED_AT_WALLS = 0.5f
    }
}
