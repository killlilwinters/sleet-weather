package com.sleetweather.core.shaders.wardrobe

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * How near to the viewer the surface of some [panels] is, looked up on a coarse grid of the picture: for
 * whatever lies on them.
 */
internal class Relief(private val panels: List<Panel>) {
    /** For each point of each panel: how far what is drawn stands off from it, m. A filled coat does. */
    val stands = panels.map { FloatArray(it.node.size) }

    /** How near something is in each cell, and which point of the panels that is, or is next to. */
    class Heights {
        val near = FloatArray(WIDE * HIGH)
        val who = IntArray(WIDE * HIGH)
    }

    /** By the nearest of all that is around each place: for clothes that are swung about. */
    val rough = Heights()

    /** As it is, and so without a jump as it trembles or creeps over the grid: for clothes at rest. */
    val fine = Heights()
    private var rests = 0f

    /** Where each point was when it was written down, and how near. */
    var wasX = FloatArray(0)
        private set
    var wasY = FloatArray(0)
        private set
    var was = FloatArray(0)
        private set

    /** Where the corner of the grid is now. */
    var gridX = 0f
        private set
    var gridY = 0f
        private set

    // Only this part of the picture is asked for
    private var fromX = -1e9f
    private var toX = 1e9f
    private var fromY = -1e9f
    private var toY = 1e9f

    fun askNothing() {
        fromX = 1e9f
        toX = -1e9f
        fromY = 1e9f
        toY = -1e9f
    }

    /** Somebody will ask [around] a place. */
    fun ask(x: Float, y: Float, around: Float) {
        if (x - around < fromX) fromX = x - around
        if (x + around > toX) toX = x + around
        if (y - around < fromY) fromY = y - around
        if (y + around > toY) toY = y + around
    }

    /** Asks around all of [points]. */
    fun ask(cloth: Cloth, points: IntArray) {
        askNothing()
        for (i in points) ask(cloth.x[i], cloth.y[i], REACH)
    }

    /** Writes down where it is now, as far as somebody asks. [rests] as in the [Cloth]: what is not needed is not made. */
    fun lay(cloth: Cloth, rests: Float) {
        val x = cloth.x
        val y = cloth.y
        val z = cloth.z
        this.rests = rests
        val isMoved = rests < 1f
        val isLeft = rests > 0f
        if (isMoved) rough.near.fill(NOTHING)
        if (isLeft) fine.near.fill(NOTHING)
        if (was.size < cloth.all) {
            wasX = FloatArray(cloth.all)
            wasY = FloatArray(cloth.all)
            was = FloatArray(cloth.all)
        }
        System.arraycopy(x, 0, wasX, 0, cloth.all)
        System.arraycopy(y, 0, wasY, 0, cloth.all)
        System.arraycopy(z, 0, was, 0, cloth.all)
        if (fromX > toX) return
        var minX = 1e9f
        var minY = 1e9f
        for (n in panels.indices) for (i in panels[n].node) {
            if (x[i] < minX) minX = x[i]
            if (y[i] < minY) minY = y[i]
        }
        gridX = minX
        gridY = minY
        for (n in panels.indices) {
            val node = panels[n].node
            val stands = stands[n]
            val w = panels[n].columns
            if (isLeft) {
                val last = (panels[n].rows - 1) * w
                for (c in 0 until w) {
                    slope(x[node[c]], y[node[c]], z[node[c]] + stands[c], node[c])
                    slope(x[node[last + c]], y[node[last + c]], z[node[last + c]] + stands[last + c], node[last + c])
                }
                for (k in w until last step w) {
                    slope(x[node[k]], y[node[k]], z[node[k]] + stands[k], node[k])
                    slope(x[node[k + w - 1]], y[node[k + w - 1]], z[node[k + w - 1]] + stands[k + w - 1], node[k + w - 1])
                }
            }
            for (r in 0 until panels[n].rows - 1) for (c in 0 until w - 1) {
                val k = r * w + c
                val a = node[k]
                val ax = x[a]
                val ay = y[a]
                if (ax < fromX || ax > toX || ay < fromY || ay > toY) continue
                val b = node[k + 1]
                val d = node[k + w]
                val e = node[k + w + 1]
                val za = z[a] + stands[k]
                val zb = z[b] + stands[k + 1]
                val zd = z[d] + stands[k + w]
                val ze = z[e] + stands[k + w + 1]
                if (isMoved) {
                    put((ax + x[b] + x[d] + x[e]) * 0.25f, (ay + y[b] + y[d] + y[e]) * 0.25f, max(max(za, zb), max(zd, ze)), a)
                    put(ax, ay, za, a)
                }
                if (!isLeft) continue
                span(ax, ay, za, a, x[b], y[b], zb, b, x[d], y[d], zd, d)
                span(x[b], y[b], zb, b, x[e], y[e], ze, e, x[d], y[d], zd, d)
            }
        }
    }

    /** One triangle, at the middles of the cells that are in it. */
    private fun span(ax: Float, ay: Float, az: Float, a: Int, bx: Float, by: Float, bz: Float, b: Int, cx: Float, cy: Float, cz: Float, c: Int) {
        val x0 = (ax - gridX) * PER_CELL - 0.5f
        val y0 = (ay - gridY) * PER_CELL - 0.5f
        val x1 = (bx - gridX) * PER_CELL - 0.5f
        val y1 = (by - gridY) * PER_CELL - 0.5f
        val x2 = (cx - gridX) * PER_CELL - 0.5f
        val y2 = (cy - gridY) * PER_CELL - 0.5f
        val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if (area > -1e-4f && area < 1e-4f) return
        val per = 1f / area
        val fromC = max(0, ceil(min(x0, min(x1, x2))).toInt())
        val toC = min(WIDE - 1, max(x0, max(x1, x2)).toInt())
        val fromR = max(0, ceil(min(y0, min(y1, y2))).toInt())
        val toR = min(HIGH - 1, max(y0, max(y1, y2)).toInt())
        for (r in fromR..toR) for (q in fromC..toC) {
            val wa = ((x1 - q) * (y2 - r) - (x2 - q) * (y1 - r)) * per
            val wb = ((x2 - q) * (y0 - r) - (x0 - q) * (y2 - r)) * per
            val wc = 1f - wa - wb
            if (wa < 0f || wb < 0f || wc < 0f) continue
            val h = wa * az + wb * bz + wc * cz
            val i = r * WIDE + q
            if (h > fine.near[i]) {
                fine.near[i] = h
                fine.who[i] = if (wa >= wb && wa >= wc) a else if (wb >= wc) b else c
            }
        }
    }

    /** Around a point of its edge the surface falls away evenly, so that nothing changes at once as the edge moves over the grid. */
    private fun slope(px: Float, py: Float, pz: Float, point: Int) {
        val u = (px - gridX) * PER_CELL - 0.5f
        val v = (py - gridY) * PER_CELL - 0.5f
        for (r in max(0, ceil(v - AROUND).toInt())..min(HIGH - 1, floor(v + AROUND).toInt())) {
            for (c in max(0, ceil(u - AROUND).toInt())..min(WIDE - 1, floor(u + AROUND).toInt())) {
                val away2 = (c - u) * (c - u) + (r - v) * (r - v)
                if (away2 > AROUND * AROUND) continue
                val h = pz - sqrt(away2) / PER_CELL
                val i = r * WIDE + c
                if (h > fine.near[i]) {
                    fine.near[i] = h
                    fine.who[i] = point
                }
            }
        }
    }

    private fun put(px: Float, py: Float, pz: Float, point: Int) {
        val c = ((px - gridX) * PER_CELL).toInt()
        val r = ((py - gridY) * PER_CELL).toInt()
        if (c < 0 || r < 0 || c >= WIDE || r >= HIGH) return
        val i = r * WIDE + c
        if (pz > rough.near[i]) {
            rough.near[i] = pz
            rough.who[i] = point
        }
    }

    /** How near it is at a place, between the middles of the four cells around it, or [NOTHING]. */
    fun at(x: Float, y: Float): Float {
        if (rests == 0f) return at(rough.near, x, y)
        val near = at(fine.near, x, y)
        if (rests == 1f) return near
        val was = at(rough.near, x, y)
        return if (near == NOTHING) was else if (was == NOTHING) near else mixed(was, near, rests)
    }

    private fun at(near: FloatArray, x: Float, y: Float): Float {
        val u = (x - gridX) * PER_CELL + 0.5f
        val v = (y - gridY) * PER_CELL + 0.5f
        if (u < 0f || v < 0f || u >= WIDE + 1 || v >= HIGH + 1) return NOTHING
        val c = u.toInt()
        val r = v.toInt()
        val s = u - c
        val t = v - r
        var sum = 0f
        var share = 0f
        for (n in 0..3) {
            val cc = c - 1 + (n and 1)
            val rr = r - 1 + (n shr 1)
            if (cc < 0 || rr < 0 || cc >= WIDE || rr >= HIGH) continue
            val z = near[rr * WIDE + cc]
            if (z == NOTHING) continue
            val w = (if (n and 1 == 0) 1f - s else s) * (if (n shr 1 == 0) 1f - t else t)
            sum += z * w
            share += w
        }
        // Round at its edge: a step there would have what lies on it go up and down for ever
        return if (share < 0.05f) NOTHING else sum / share - (1f - share) * (1f - share) * EDGE
    }

    companion object {
        const val NOTHING = -1f

        // Cells of 2.6 cm
        const val PER_CELL = 1f / 0.026f
        const val WIDE = 40
        const val HIGH = 60

        /** What is this far from a place has no say in how near the surface is there: a cell, and a thread to its other end, m. */
        const val REACH = 0.10f

        /** In cells: what lies past an edge is still felt so far. */
        private const val AROUND = 1.5f

        /** So much deeper it is where it ends, m. */
        private const val EDGE = 0.12f
    }
}
