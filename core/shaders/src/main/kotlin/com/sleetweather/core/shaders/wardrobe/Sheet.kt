package com.sleetweather.core.shaders.wardrobe

import kotlin.math.sqrt

/**
 * The surface that is drawn for a [Panel]: [finer] times as fine as the points that are moved, and as
 * smooth as cloth is between them (a cubic B-spline). So few points can carry a garment.
 */
internal class Sheet(
    private val panel: Panel,
    private val finer: Int,
    val art: Art,
    val inside: Dye?,
    /** Drawn this much nearer than it is: what is sewn on. */
    val lift: Float = 0f,
    /** Meters the cloth stands off from its points at each place, along its normal: a filled coat, say. */
    private val swell: ((u: Float, v: Float) -> Float)? = null
) {
    val columns = (panel.columns - 1) * finer + 1
    val rows = (panel.rows - 1) * finer + 1
    val mesh = LifeMesh(columns * rows, (columns - 1) * (rows - 1) * 2)
    private val acrossX = FloatArray(columns * panel.rows)
    private val acrossY = FloatArray(columns * panel.rows)
    private val acrossZ = FloatArray(columns * panel.rows)
    private val weights = FloatArray(finer * 4)
    private val swells: FloatArray?

    init {
        for (k in 0 until finer) {
            val t = k / finer.toFloat()
            weights[k * 4] = (1 - t) * (1 - t) * (1 - t) / 6f
            weights[k * 4 + 1] = (3 * t * t * t - 6 * t * t + 4) / 6f
            weights[k * 4 + 2] = (-3 * t * t * t + 3 * t * t + 3 * t + 1) / 6f
            weights[k * 4 + 3] = t * t * t / 6f
        }
        for (r in 0 until rows) for (c in 0 until columns) {
            val c0 = minOf(c / finer, panel.columns - 2)
            val r0 = minOf(r / finer, panel.rows - 2)
            val s = c / finer.toFloat() - c0
            val t = r / finer.toFloat() - r0
            val i = r0 * panel.columns + c0
            mesh.u[r * columns + c] = mixed(mixed(panel.px[i], panel.px[i + 1], s), mixed(panel.px[i + panel.columns], panel.px[i + panel.columns + 1], s), t)
            mesh.v[r * columns + c] = mixed(mixed(panel.py[i], panel.py[i + 1], s), mixed(panel.py[i + panel.columns], panel.py[i + panel.columns + 1], s), t)
        }
        swells = swell?.let { s -> FloatArray(columns * rows) { s(mesh.u[it], mesh.v[it]) } }
        var k = 0
        for (r in 0 until rows - 1) for (c in 0 until columns - 1) {
            val a = r * columns + c
            // The side that looks out is the front of every triangle
            if (panel.isBack) {
                mesh.corner[k++] = a; mesh.corner[k++] = a + columns; mesh.corner[k++] = a + 1
                mesh.corner[k++] = a + 1; mesh.corner[k++] = a + columns; mesh.corner[k++] = a + columns + 1
            } else {
                mesh.corner[k++] = a; mesh.corner[k++] = a + 1; mesh.corner[k++] = a + columns
                mesh.corner[k++] = a + 1; mesh.corner[k++] = a + columns + 1; mesh.corner[k++] = a + columns
            }
        }
    }

    /** Takes the places of the points of [cloth]. */
    fun follow(x: FloatArray, y: FloatArray, z: FloatArray) {
        spread(x, acrossX, mesh.x)
        spread(y, acrossY, mesh.y)
        spread(z, acrossZ, mesh.z)
        normals()
        val swells = swells ?: return
        for (i in swells.indices) {
            val s = swells[i]
            mesh.x[i] += mesh.nx[i] * s
            mesh.y[i] += mesh.ny[i] * s
            mesh.z[i] += mesh.nz[i] * s
        }
        normals()
    }

    private fun spread(from: FloatArray, across: FloatArray, to: FloatArray) {
        val pc = panel.columns
        val pr = panel.rows
        val node = panel.node
        for (r in 0 until pr) {
            val row = r * pc
            for (c in 0 until pc) {
                val p1 = from[node[row + c]]
                // A thread goes on straight beyond the edge, so the edge itself stays where it is
                val p2 = if (c + 1 < pc) from[node[row + c + 1]] else 2f * p1 - from[node[row + c - 1]]
                val p0 = if (c > 0) from[node[row + c - 1]] else 2f * p1 - p2
                val p3 = if (c + 2 < pc) from[node[row + c + 2]] else 2f * p2 - p1
                val at = r * columns + c * finer
                if (c == pc - 1) {
                    across[at] = p1
                    break
                }
                for (k in 0 until finer) across[at + k] = p0 * weights[k * 4] + p1 * weights[k * 4 + 1] + p2 * weights[k * 4 + 2] + p3 * weights[k * 4 + 3]
            }
        }
        for (r in 0 until pr) {
            val last = r == pr - 1
            for (k in 0 until if (last) 1 else finer) {
                val to0 = (r * finer + k) * columns
                val a = weights[k * 4]
                val b = weights[k * 4 + 1]
                val c = weights[k * 4 + 2]
                val d = weights[k * 4 + 3]
                for (i in 0 until columns) {
                    val p1 = across[r * columns + i]
                    if (last) {
                        to[to0 + i] = p1
                        continue
                    }
                    val p2 = across[(r + 1) * columns + i]
                    val p0 = if (r > 0) across[(r - 1) * columns + i] else 2f * p1 - p2
                    val p3 = if (r + 2 < pr) across[(r + 2) * columns + i] else 2f * p2 - p1
                    to[to0 + i] = p0 * a + p1 * b + p2 * c + p3 * d
                }
            }
        }
    }

    private fun normals() {
        val m = mesh
        val sign = if (panel.isBack) -1f else 1f
        for (r in 0 until rows) {
            val up = if (r > 0) -columns else 0
            val down = if (r < rows - 1) columns else 0
            for (c in 0 until columns) {
                val i = r * columns + c
                val l = if (c > 0) i - 1 else i
                val e = if (c < columns - 1) i + 1 else i
                val ax = m.x[e] - m.x[l]
                val ay = m.y[e] - m.y[l]
                val az = m.z[e] - m.z[l]
                val bx = m.x[i + down] - m.x[i + up]
                val by = m.y[i + down] - m.y[i + up]
                val bz = m.z[i + down] - m.z[i + up]
                val nx = ay * bz - az * by
                val ny = az * bx - ax * bz
                val nz = ax * by - ay * bx
                val per = sign / sqrt(nx * nx + ny * ny + nz * nz + 1e-20f)
                m.nx[i] = nx * per
                m.ny[i] = ny * per
                m.nz[i] = nz * per
            }
        }
    }

    fun draw(on: LifeCanvas) = on.draw(mesh, art, inside, lift, isSame = inside == null)
}
