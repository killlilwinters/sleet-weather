package com.sleetweather.core.shaders.wardrobe

import kotlin.math.hypot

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
    private var over = IntArray(0)
    private var under: Panel? = null
    private var rooms = FloatArray(0)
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

    /** Two panels of the same points lie on each other, [gap] apart. */
    fun face(front: Panel, back: Panel, gap: (c: Int, r: Int) -> Float) {
        for (r in 0 until front.rows) for (c in 0 until front.columns) {
            val i = front[c, r]
            val j = back[c, r]
            if (i == j) continue
            val e = minOf(c + 1, front.columns - 1)
            val l = maxOf(c - 1, 0)
            val d = minOf(r + 1, front.rows - 1)
            val u = maxOf(r - 1, 0)
            pairs += intArrayOf(i, j, front[e, r], front[l, r], front[c, d], front[c, u])
            gaps += gap(c, r)
        }
    }

    /** The same for a sleeve or a leg, which may turn. */
    fun tube(front: Panel, back: Panel, gap: (c: Int, r: Int) -> Float) {
        for (r in 0 until front.rows) for (c in 0 until front.columns) if (front[c, r] != back[c, r]) {
            tubes += intArrayOf(front[c, r], back[c, r])
            tubeGaps += gap(c, r)
        }
    }

    /** [points] stay [room] before [under], and [more], which lies over all, [moreRoom]. */
    fun cover(points: Iterable<Int>, under: Panel, room: Float, more: List<Int>, moreRoom: Float) {
        val first = points.toSet()
        over = first.toIntArray() + more
        this.under = under
        rooms = FloatArray(over.size) { if (it < first.size) room else moreRoom }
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
                FloatArray(linkKeys.size) { links.getValue(linkKeys[it])[0] }, FloatArray(linkKeys.size) { links.getValue(linkKeys[it])[1] }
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
            Cloth.Layers(over, under?.node ?: IntArray(0), under?.columns ?: 1, rooms),
            fabric.damping, fabric.friction, fabric.thickness
        )
        startX.copyInto(cloth.x, 0, 0, n)
        startY.copyInto(cloth.y, 0, 0, n)
        startZ.copyInto(cloth.z, 0, 0, n)
        startX.copyInto(cloth.flatX, 0, 0, n)
        startY.copyInto(cloth.flatY, 0, 0, n)
        startZ.copyInto(cloth.flatZ, 0, 0, n)
        for (i in 0 until n) cloth.lightness[i] = 1f / mass[i]
        return cloth
    }

    private companion object {
        const val TIE_SLACK = 1.015f
    }
}
