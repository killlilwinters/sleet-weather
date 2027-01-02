package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max
import kotlin.math.sqrt

/**
 * The surface that is drawn for a [Panel]: [finer] times as fine as the points that are moved, and as
 * smooth as cloth is between them (a cubic B-spline). So few points can carry a garment.
 */
internal class Sheet(
    val panel: Panel,
    val finer: Int,
    val art: Art,
    val inside: Dye?,
    /** Drawn this much nearer than it is: what is sewn on. */
    val lift: Float = 0f,
    /** Meters the cloth stands off from its points at each place, along its normal: a filled coat, say. */
    private val swell: ((u: Float, v: Float) -> Float)? = null
) : MeshRule {
    /** What it is sewn to at both sides from the row [closedFrom] of the panel on: they go on into each other as one round thing. */
    var other: Sheet? = null
        private set
    private var closedFrom = Int.MAX_VALUE

    /** The first row of the [mesh] in which it is sewn to the [other]. */
    val closedRow: Int get() = if (closedFrom == Int.MAX_VALUE) Int.MAX_VALUE else closedFrom * finer

    /** Whose points it lies over. */
    private var cloth: Cloth? = null

    /**
     * Where it touches another sheet of the same garment they are sewn together, and no distance says which of
     * them is seen. Then it is the one that gives way less, m.
     */
    var yields = 0f

    val columns = (panel.columns - 1) * finer + 1
    val rows = (panel.rows - 1) * finer + 1
    val mesh = LifeMesh(columns * rows, (columns - 1) * (rows - 1) * 2)
    private val acrossX = FloatArray(columns * panel.rows)
    private val acrossY = FloatArray(columns * panel.rows)
    private val acrossZ = FloatArray(columns * panel.rows)
    private val weights = FloatArray(finer * 4)

    /** How far each corner stands off, m, or null if none does. */
    val swells: FloatArray?

    init {
        mesh.rule = this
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

    /** Sews it to [with], the other side of the same body or sleeve. Without this the two meet in a sharp edge, as on a shirt. */
    fun sew(with: Sheet, from: Int) {
        other = with
        with.other = this
        closedFrom = from
        with.closedFrom = from
    }

    /** How far it stands off around each point of its panel, to [to]: a quilt is highest between two of them. */
    fun standsOff(to: FloatArray) {
        val swell = swell ?: return
        for (i in to.indices) {
            var most = 0f
            for (r in -1..1) for (c in -1..1) most = max(most, swell(panel.px[i] + c * AROUND_M, panel.py[i] + r * AROUND_M))
            to[i] = most
        }
    }

    private fun spread(from: Cloth) {
        spread(from.x, acrossX, mesh.x)
        spread(from.y, acrossY, mesh.y)
        spread(from.z, acrossZ, mesh.z)
    }

    /** So many numbers [tell] writes down, [ONE_POINT] for each. */
    val pointNumbers: Int get() = (panel.columns + 2) * (panel.rows + 2) * ONE_POINT

    /**
     * The points that [spread] mixes, for whoever does that elsewhere: those of the panel and a row of others around them,
     * where a thread goes on straight beyond the edge or around it to the other side. From [at] on, row by row.
     */
    fun tell(to: FloatArray, at: Int) {
        val cloth = checkNotNull(cloth)
        tell(cloth.x, to, at)
        tell(cloth.y, to, at + 1)
        tell(cloth.z, to, at + 2)
    }

    private fun tell(from: FloatArray, to: FloatArray, at: Int) {
        val pc = panel.columns
        val pr = panel.rows
        val node = panel.node
        val around = other?.panel?.node
        val stride = (pc + 2) * ONE_POINT
        for (r in 0 until pr) {
            val row = r * pc
            val first = at + (r + 1) * stride + ONE_POINT
            val last = first + (pc - 1) * ONE_POINT
            for (c in 0 until pc) to[first + c * ONE_POINT] = from[node[row + c]]
            val isClosed = around != null && r >= closedFrom
            to[first - ONE_POINT] = if (isClosed) from[around[row + 1]] else 2f * to[first] - to[first + ONE_POINT]
            to[last + ONE_POINT] = if (isClosed) from[around[row + pc - 2]] else 2f * to[last] - to[last - ONE_POINT]
        }
        val top = at + stride
        val bottom = at + pr * stride
        for (i in 0 until stride step ONE_POINT) {
            to[top - stride + i] = 2f * to[top + i] - to[top + stride + i]
            to[bottom + stride + i] = 2f * to[bottom + i] - to[bottom - stride + i]
        }
    }

    private fun swell() {
        val swells = swells ?: return
        for (i in swells.indices) {
            val s = swells[i]
            mesh.x[i] += mesh.nx[i] * s
            mesh.y[i] += mesh.ny[i] * s
            mesh.z[i] += mesh.nz[i] * s
        }
    }

    private fun spread(from: FloatArray, across: FloatArray, to: FloatArray) {
        val pc = panel.columns
        val pr = panel.rows
        val node = panel.node
        val around = other?.panel?.node
        for (r in 0 until pr) {
            val row = r * pc
            val isClosed = around != null && r >= closedFrom
            for (c in 0 until pc) {
                val p1 = from[node[row + c]]
                // A thread goes on straight beyond the edge, so the edge itself stays where it is, or around it to the other side
                val p2 = if (c + 1 < pc) from[node[row + c + 1]] else if (isClosed) from[around[row + c - 1]] else 2f * p1 - from[node[row + c - 1]]
                val p0 = if (c > 0) from[node[row + c - 1]] else if (isClosed) from[around[row + 1]] else 2f * p1 - p2
                val at = r * columns + c * finer
                if (c == pc - 1) {
                    across[at] = if (isClosed) (p0 + 4f * p1 + p2) / 6f else p1
                    break
                }
                val p3 = if (c + 2 < pc) from[node[row + c + 2]] else if (isClosed) from[around[row + pc - 2]] else 2f * p2 - p1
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
        val o = other?.mesh
        for (r in 0 until rows) {
            val isClosed = o != null && r >= closedFrom.toLong() * finer
            val up = if (r > 0) -columns else 0
            val down = if (r < rows - 1) columns else 0
            for (c in 0 until columns) {
                val i = r * columns + c
                val l = if (c > 0) i - 1 else i
                val e = if (c < columns - 1) i + 1 else i
                var ax = m.x[e] - m.x[l]
                var ay = m.y[e] - m.y[l]
                var az = m.z[e] - m.z[l]
                if (isClosed && l == i) {
                    ax = m.x[e] - o!!.x[i + 1]
                    ay = m.y[e] - o.y[i + 1]
                    az = m.z[e] - o.z[i + 1]
                } else if (isClosed && e == i) {
                    ax = o!!.x[i - 1] - m.x[l]
                    ay = o.y[i - 1] - m.y[l]
                    az = o.z[i - 1] - m.z[l]
                }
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

    fun draw(on: LifeTarget) = on.draw(mesh, art, inside, lift, isSame = inside == null, yields = yields, insideYields = if (inside == null) yields else yields + INSIDE_M)

    companion object {
        const val ONE_POINT = 4

        /**
         * Through its outside nobody sees the inside of a cloth, however close the two lie: so much further away the
         * inside counts where only one of them can be seen, m.
         */
        private const val INSIDE_M = 0.015f

        /** Half the way from a point to the next one, m. */
        private const val AROUND_M = 0.013f

        /**
         * Lays [sheets] over the points that are moved, in jobs that can be done at the same time. Two that are
         * sewn together look at each other, so none may be ahead of the other and both are one job.
         */
        fun follow(sheets: List<Sheet>, cloth: Cloth): List<() -> Unit> {
            val jobs = ArrayList<() -> Unit>()
            for (sheet in sheets) sheet.cloth = cloth
            for ((i, sheet) in sheets.withIndex()) {
                val with = sheet.other
                if (with != null && sheets.indexOf(with) < i) continue
                jobs += {
                    sheet.spread(cloth)
                    with?.spread(cloth)
                    sheet.normals()
                    with?.normals()
                    if (sheet.swells != null || with?.swells != null) {
                        sheet.swell()
                        with?.swell()
                        sheet.normals()
                        with?.normals()
                    }
                }
            }
            return jobs
        }
    }
}
