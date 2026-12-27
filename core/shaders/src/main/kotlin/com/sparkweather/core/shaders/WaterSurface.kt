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

    /** Points in a row of the grid, and rows, for the largest tank. One is still beyond its wall. */
    val columns = tank.nx * FINER + 2
    val rows = tank.ny * FINER + 1

    /** Of these so many are in the present tank, with one beyond its right wall, and from [top] on. */
    var points = columns
        private set
    var top = 0
        private set
    val distance = FloatArray(columns * rows) { tank.h * REACH }
    private val weight = FloatArray(columns * rows)
    private val sumX = FloatArray(columns * rows)
    private val sumY = FloatArray(columns * rows)

    /** Cells from here to the nearest air, in the places of the tank's own grid. */
    private val away = IntArray(tank.dense.size) { FARTHEST }
    private val soft = FloatArray(columns * rows)

    /** In the rows of cells from this one on there is nothing but water. */
    private var deepFrom = 0

    /** Cells from a cell of the tank to the nearest air, 0 for air. */
    fun awayFromAir(cell: Int): Int = away[cell]

    fun update() {
        measure()
        points = min((tank.width / pitch).toInt() + 2, columns)
        top = tank.topRow * FINER
        val reach = tank.h * REACH
        // Over the highest parcel there is only air, and deep in the water nothing has to be found out
        val py = tank.py
        var highest = tank.floor
        for (p in 0 until tank.count) if (py[p] < highest) highest = py[p]
        val from = clamp(floor((highest - reach) / pitch).toInt() - 1, top, rows - 1)
        // The last points lie on the floor, below all cells, and belong to those over them
        val until = if (deepFrom == tank.ny) rows else deepFrom * FINER
        distance.fill(reach, 0, from * columns)
        if (until < rows) distance.fill(-reach, until * columns, rows * columns)
        weight.fill(0f, from * columns, until * columns)
        sumX.fill(0f, from * columns, until * columns)
        sumY.fill(0f, from * columns, until * columns)
        gather(from, until)
        lay(from, until)
        smooth(from, until)
        spread(from, until)
    }

    /** How far every cell is from the air. */
    private fun measure() {
        val stride = tank.stride
        val away = away
        val wet = tank.wet
        val columns = tank.columns
        val ny = tank.ny
        for (i in -1..columns) away[tank.at(i, tank.topRow - 1)] = FARTHEST
        for (j in tank.topRow until ny) {
            val first = tank.at(0, j)
            away[first - 1] = FARTHEST
            away[first + columns] = FARTHEST
            for (c in first until first + columns) {
                away[c] = if (wet[c] || tank.isUnderWater(c) || isPocket(c)) min(min(away[c - 1], away[c - stride]) + 1, FARTHEST) else 0
            }
        }
        deepFrom = ny
        var isDeep = true
        for (j in ny - 1 downTo tank.topRow) {
            var nearest = FARTHEST
            for (c in tank.at(columns - 1, j) downTo tank.at(0, j)) {
                val a = min(away[c], min(away[c + 1], away[c + stride]) + 1)
                away[c] = a
                if (a < nearest) nearest = a
            }
            isDeep = isDeep && nearest > NEAR + DEEPER
            if (isDeep) deepFrom = j
        }
    }

    private fun gather(from: Int, until: Int) {
        val weight = weight
        val sumX = sumX
        val sumY = sumY
        val columns = columns
        val last = points - 1
        val per = 1f / pitch
        val span = tank.h * REACH * per
        val perSpan = 1f / (span * span)
        val lowest = (deepFrom + 1) * tank.h
        for (p in 0 until tank.count) {
            val y = tank.py[p]
            if (y > lowest) continue
            val x = tank.px[p]
            if (away[tank.cellOf(x, y)] > NEAR + 2) continue
            val gx = x * per
            val gy = y * per
            val i0 = max(0, ceil(gx - span).toInt())
            val i1 = min(last, (gx + span).toInt())
            val j0 = max(from, ceil(gy - span).toInt())
            val j1 = min(until - 1, (gy + span).toInt())
            for (j in j0..j1) {
                val dy = j - gy
                val row = 1f - dy * dy * perSpan
                var at = j * columns + i0
                for (i in i0..i1) {
                    val dx = i - gx
                    val d = row - dx * dx * perSpan
                    if (d > 0f) {
                        val w = d * d * d
                        weight[at] += w
                        sumX[at] += w * x
                        sumY[at] += w * y
                    }
                    at++
                }
            }
        }
    }

    private fun lay(from: Int, until: Int) {
        val radius = tank.h * RADIUS
        val reach = tank.h * REACH
        val lastCell = tank.columns - 1
        val lastRow = tank.ny - 1
        for (j in from until until) {
            val cells = tank.at(0, min(j / FINER, lastRow))
            var at = j * columns
            for (i in 0 until points) {
                val w = weight[at]
                val cell = cells + min(i / FINER, lastCell)
                val a = away[cell]
                distance[at] = if (a > NEAR) {
                    -reach
                } else if (a > 0 && !tank.wet[cell]) {
                    -pitch
                } else if (w > 1e-4f) {
                    val dx = sumX[at] / w - i * pitch
                    val dy = sumY[at] / w - j * pitch
                    // Few parcels far away do not make a surface half way to them
                    val off = sqrt(dx * dx + dy * dy)
                    min(off - radius * min(1f, 0.35f + w * 1.2f), reach)
                } else {
                    reach
                }
                at++
            }
            mirror(j)
        }
    }

    /** Beyond the wall the water is as it is before it. */
    private fun mirror(row: Int) {
        val last = points - 1
        val inside = clamp(2f * tank.width / pitch - last, 0f, last - 1f)
        val i = min(inside.toInt(), last - 2)
        val at = row * columns
        distance[at + last] = distance[at + i] + (distance[at + i + 1] - distance[at + i]) * (inside - i)
    }

    private fun smooth(from: Int, until: Int) {
        val last = points - 1
        val columns = columns
        for (j in from until until) {
            val row = j * columns
            soft[row] = (3f * distance[row] + distance[row + 1]) * 0.25f
            for (at in row + 1 until row + last) soft[at] = (distance[at - 1] + 2f * distance[at] + distance[at + 1]) * 0.25f
            soft[row + last] = (distance[row + last - 1] + 3f * distance[row + last]) * 0.25f
        }
        for (j in from until until) {
            val row = j * columns
            val a = if (j > from) -columns else 0
            val b = if (j < until - 1) columns else 0
            for (at in row..row + last) distance[at] = (soft[at + a] + 2f * soft[at] + soft[at + b]) * 0.25f
        }
    }

    /** Further away than parcels reach, the distance grows from point to point. */
    private fun spread(from: Int, until: Int) {
        val step = pitch
        val last = points - 1
        val columns = columns
        for (j in from until until) {
            var before = distance[j * columns]
            for (at in j * columns..j * columns + last) {
                val d = distance[at]
                val above = if (j > from) distance[at - columns] else d
                before = if (d > 0f) min(d, min(before, above) + step) else max(d, max(before, above) - step)
                distance[at] = before
            }
        }
        for (j in until - 1 downTo from) {
            var before = distance[j * columns + last]
            for (at in j * columns + last downTo j * columns) {
                val d = distance[at]
                val below = if (j < until - 1) distance[at + columns] else d
                before = if (d > 0f) min(d, min(before, below) + step) else max(d, max(before, below) - step)
                distance[at] = before
            }
        }
    }

    /** A cell on the ground under water that no parcel happens to be in. It is no bubble. */
    private fun isPocket(c: Int): Boolean {
        val stride = tank.stride
        if (tank.wet[c] || !tank.wet[c - stride]) return false
        return c + stride >= stride * (tank.ny + 1) || tank.isSolid(c + stride)
    }

    fun at(x: Float, y: Float): Float {
        val gx = clamp(x / pitch, 0f, points - 1.001f)
        val gy = clamp(y / pitch, 0f, rows - 1.001f)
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

        /** Rows that are so many cells further down than [NEAR] have none of the air's influence. */
        private const val DEEPER = 2
        private const val REACH = 1.6f
        private const val RADIUS = 0.62f
    }
}
