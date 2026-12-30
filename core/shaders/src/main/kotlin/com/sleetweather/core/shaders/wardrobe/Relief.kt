package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max

/**
 * How near to the viewer the surface of some [panels] is, looked up on a coarse grid of the picture: for
 * whatever lies on them.
 */
internal class Relief(private val panels: List<Panel>) {
    /** For each point of each panel: how far what is drawn stands off from it, m. A filled coat does. */
    val stands = panels.map { FloatArray(it.node.size) }
    val near = FloatArray(WIDE * HIGH)

    /** Which point of the panels that is, or is next to. */
    val who = IntArray(WIDE * HIGH)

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

    /** Writes down where it is now, as far as somebody asks. */
    fun lay(cloth: Cloth) {
        val x = cloth.x
        val y = cloth.y
        val z = cloth.z
        near.fill(NOTHING)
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
                put((ax + x[b] + x[d] + x[e]) * 0.25f, (ay + y[b] + y[d] + y[e]) * 0.25f, max(max(za, z[b] + stands[k + 1]), max(z[d] + stands[k + w], z[e] + stands[k + w + 1])), a)
                put(ax, ay, za, a)
            }
        }
    }

    private fun put(px: Float, py: Float, pz: Float, point: Int) {
        val c = ((px - gridX) * PER_CELL).toInt()
        val r = ((py - gridY) * PER_CELL).toInt()
        if (c < 0 || r < 0 || c >= WIDE || r >= HIGH) return
        val i = r * WIDE + c
        if (pz > near[i]) {
            near[i] = pz
            who[i] = point
        }
    }

    /** How near it is at a place, between the middles of the four cells around it, or [NOTHING]. */
    fun at(x: Float, y: Float): Float {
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

        /** So much deeper it is where it ends, m. */
        private const val EDGE = 0.12f
    }
}
