package com.sparkweather.core.shaders

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The skin over the parcels of a [WaterTank], as the distance to it at the points of a finer grid:
 * less than 0 in the water. Made of the average place of the parcels around each point (Zhu and
 * Bridson), so a level sea is level and not a row of beads.
 */
class WaterSurface(private val tank: WaterTank) {
    /** Between two points, dp. */
    val pitch = tank.h / FINER
    val columns = tank.nx * FINER + 1
    val rows = tank.ny * FINER + 1
    val distance = FloatArray(columns * rows)
    private val weight = FloatArray(columns * rows)
    private val sumX = FloatArray(columns * rows)
    private val sumY = FloatArray(columns * rows)
    /** Cells from here to the nearest air, in the places of the tank's own grid. */
    private val away = IntArray(tank.dense.size) { FARTHEST }
    private val soft = FloatArray(columns * rows)

    /** Cells from a cell of the tank to the nearest air, 0 for air. */
    fun awayFromAir(cell: Int): Int = away[cell]

    fun update() {
        val nx = tank.nx
        val ny = tank.ny
        val stride = tank.stride
        weight.fill(0f)
        sumX.fill(0f)
        sumY.fill(0f)
        // Deep in the water nothing has to be found out
        for (j in 0 until ny) for (c in tank.at(0, j)..tank.at(nx - 1, j)) {
            away[c] = if (tank.wet[c] || tank.isUnderWater(c) || isPocket(c)) min(min(away[c - 1], away[c - stride]) + 1, FARTHEST) else 0
        }
        for (j in ny - 1 downTo 0) for (c in tank.at(nx - 1, j) downTo tank.at(0, j)) {
            away[c] = min(away[c], min(away[c + 1], away[c + stride]) + 1)
        }
        val reach = tank.h * REACH
        val per = 1f / pitch
        val span = reach * per
        for (p in 0 until tank.count) {
            val x = tank.px[p]
            val y = tank.py[p]
            if (away[tank.cellOf(x, y)] > NEAR + 2) continue
            val gx = x * per
            val gy = y * per
            val i0 = max(0, ceil(gx - span).toInt())
            val i1 = min(columns - 1, floor(gx + span).toInt())
            val j0 = max(0, ceil(gy - span).toInt())
            val j1 = min(rows - 1, floor(gy + span).toInt())
            for (j in j0..j1) {
                val dy = (j - gy) / span
                for (i in i0..i1) {
                    val dx = (i - gx) / span
                    val d = 1f - dx * dx - dy * dy
                    if (d <= 0f) continue
                    val w = d * d * d
                    val at = j * columns + i
                    weight[at] += w
                    sumX[at] += w * x
                    sumY[at] += w * y
                }
            }
        }
        val radius = tank.h * RADIUS
        for (j in 0 until rows) for (i in 0 until columns) {
            val at = j * columns + i
            val w = weight[at]
            val cell = tank.at(min(i / FINER, nx - 1), min(j / FINER, ny - 1))
            distance[at] = if (away[cell] > NEAR) {
                -reach
            } else if (away[cell] > 0 && !tank.wet[cell]) {
                -pitch
            } else if (w > 1e-4f) {
                val dx = sumX[at] / w - i * pitch
                val dy = sumY[at] / w - j * pitch
                // Few parcels far away do not make a surface half way to them
                val off = sqrt(dx * dx + dy * dy)
                (off - radius * min(1f, 0.35f + w * 1.2f)).coerceAtMost(reach)
            } else {
                reach
            }
        }
        smooth()
        spread()
    }

    /** A cell on the ground under water that no parcel happens to be in. It is no bubble. */
    private fun isPocket(c: Int): Boolean {
        val stride = tank.stride
        if (tank.wet[c] || !tank.wet[c - stride]) return false
        return c + stride >= stride * (tank.ny + 1) || tank.isSolid(c + stride)
    }

    private fun smooth() {
        for (j in 0 until rows) for (i in 0 until columns) {
            val at = j * columns + i
            val l = if (i > 0) at - 1 else at
            val r = if (i < columns - 1) at + 1 else at
            soft[at] = (distance[l] + 2f * distance[at] + distance[r]) * 0.25f
        }
        for (j in 0 until rows) for (i in 0 until columns) {
            val at = j * columns + i
            val a = if (j > 0) at - columns else at
            val b = if (j < rows - 1) at + columns else at
            distance[at] = (soft[a] + 2f * soft[at] + soft[b]) * 0.25f
        }
    }

    /** Further away than parcels reach, the distance grows from point to point, as far as [FAR]. */
    private fun spread() {
        val step = pitch
        for (j in 0 until rows) for (i in 0 until columns) {
            val at = j * columns + i
            var d = distance[at]
            if (d > 0f) {
                if (i > 0) d = min(d, distance[at - 1] + step)
                if (j > 0) d = min(d, distance[at - columns] + step)
            } else {
                if (i > 0) d = max(d, distance[at - 1] - step)
                if (j > 0) d = max(d, distance[at - columns] - step)
            }
            distance[at] = d
        }
        for (j in rows - 1 downTo 0) for (i in columns - 1 downTo 0) {
            val at = j * columns + i
            var d = distance[at]
            if (d > 0f) {
                if (i < columns - 1) d = min(d, distance[at + 1] + step)
                if (j < rows - 1) d = min(d, distance[at + columns] + step)
            } else {
                if (i < columns - 1) d = max(d, distance[at + 1] - step)
                if (j < rows - 1) d = max(d, distance[at + columns] - step)
            }
            distance[at] = d
        }
    }

    fun at(x: Float, y: Float): Float {
        val gx = (x / pitch).coerceIn(0f, columns - 1.001f)
        val gy = (y / pitch).coerceIn(0f, rows - 1.001f)
        val i = gx.toInt()
        val j = gy.toInt()
        val tx = gx - i
        val at = j * columns + i
        val a = distance[at] + (distance[at + 1] - distance[at]) * tx
        val b = distance[at + columns] + (distance[at + columns + 1] - distance[at + columns]) * tx
        return a + (b - a) * (gy - j)
    }

    /** Which way it is out of the water, not quite 1 long. */
    fun slopeX(x: Float, y: Float): Float = (at(x + pitch, y) - at(x - pitch, y)) / (2f * pitch)
    fun slopeY(x: Float, y: Float): Float = (at(x, y + pitch) - at(x, y - pitch)) / (2f * pitch)

    companion object {
        const val FINER = 2
        private const val NEAR = 2
        private const val FARTHEST = 1000
        private const val REACH = 1.6f
        private const val RADIUS = 0.62f
    }
}
