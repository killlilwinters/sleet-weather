package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max
import kotlin.math.sqrt

/**
 * A collar or a hood: too thick and too stiff to be moved by itself, so it is built upon the edge of the
 * neck as that lies at the moment. [profile] says where each part of it is from there.
 */
internal class Trim(private val front: Panel, private val back: Panel, private val finer: Int, dye: Dye, private val inside: Dye, private val profile: Profile, art: Art? = null, private val insideArt: Art? = null) {
    /** From the edge of the neck at [s] of the height: how far up along the cloth, how far out of it. [at] is 0 in the middle of the front and 1 in the middle of the back. */
    interface Profile {
        val steps: Int

        /** Stands straight up around the neck, and not as the cloth below it lies. */
        val stands: Boolean get() = false
        fun up(at: Float, s: Float): Float
        fun out(at: Float, s: Float): Float
    }

    private val loop: IntArray
    private val under: IntArray
    private val points: Int
    private val columns: Int
    private val steps = profile.steps
    private val mesh: LifeMesh
    private val art = art ?: Art(-0.5f, -0.05f, 1f, 0.4f) { _, _ -> this.dye = dye }
    private val px: FloatArray
    private val py: FloatArray
    private val pz: FloatArray
    private val ux: FloatArray
    private val uy: FloatArray
    private val uz: FloatArray

    init {
        val half = front.columns / 2
        val neckAt = (0 until half).first { front[half - it, 0] == back[half - it, 0] }
        // From the middle of the front, over the left shoulder, around the back and to the front again
        val top = ArrayList<Int>()
        val low = ArrayList<Int>()
        for (c in half downTo half - neckAt) { top += front[c, 0]; low += front[c, 1] }
        for (c in half - neckAt + 1 until half + neckAt) { top += back[c, 0]; low += back[c, 1] }
        for (c in half + neckAt downTo half) { top += front[c, 0]; low += front[c, 1] }
        loop = top.toIntArray()
        under = low.toIntArray()
        points = loop.size
        columns = (points - 1) * finer + 1
        px = FloatArray(points)
        py = FloatArray(points)
        pz = FloatArray(points)
        ux = FloatArray(points)
        uy = FloatArray(points)
        uz = FloatArray(points)
        mesh = LifeMesh(columns * (steps + 1), (columns - 1) * steps * 2)
        var k = 0
        for (r in 0 until steps) for (c in 0 until columns - 1) {
            val a = r * columns + c
            mesh.corner[k++] = a; mesh.corner[k++] = a + 1; mesh.corner[k++] = a + columns
            mesh.corner[k++] = a + 1; mesh.corner[k++] = a + columns + 1; mesh.corner[k++] = a + columns
        }
        for (r in 0..steps) for (c in 0 until columns) {
            mesh.u[r * columns + c] = (c / (columns - 1f) - 0.5f) * points * Top3D.SPACING
            mesh.v[r * columns + c] = r / steps.toFloat() * LONG
        }
    }

    init {
        mesh.name = "collar"
    }

    fun follow(cloth: Cloth, hanger: Hanger) {
        // Up along the neck of the hanger
        var hx = cloth.x[hanger.hook] - cloth.x[hanger.stem]
        var hy = cloth.y[hanger.hook] - cloth.y[hanger.stem]
        var hz = cloth.z[hanger.hook] - cloth.z[hanger.stem]
        val hl = sqrt(hx * hx + hy * hy + hz * hz)
        hx /= hl
        hy /= hl
        hz /= hl
        for (i in 0 until points) {
            val a = loop[i]
            val b = under[i]
            px[i] = cloth.x[a]
            py[i] = cloth.y[a]
            pz[i] = cloth.z[a]
            var x = cloth.x[a] - cloth.x[b]
            var y = cloth.y[a] - cloth.y[b]
            var z = cloth.z[a] - cloth.z[b]
            val l = sqrt(x * x + y * y + z * z) + 1e-9f
            x /= l
            y /= l
            z /= l
            ux[i] = x
            uy[i] = y
            uz[i] = z
        }
        smooth(ux)
        smooth(uy)
        smooth(uz)
        val m = mesh
        for (c in 0 until columns) {
            val i = minOf(c / finer, points - 2)
            val t = c / finer.toFloat() - i
            val x = curve(px, i, t)
            val y = curve(py, i, t)
            val z = curve(pz, i, t)
            var ax = mixed(ux[i], ux[i + 1], t)
            var ay = mixed(uy[i], uy[i + 1], t)
            var az = mixed(uz[i], uz[i + 1], t)
            // Along the edge, and with it which way is out
            val ex = px[i + 1] - px[i]
            val ey = py[i + 1] - py[i]
            val ez = pz[i + 1] - pz[i]
            var ox = ay * ez - az * ey
            var oy = az * ex - ax * ez
            var oz = ax * ey - ay * ex
            val l = sqrt(ox * ox + oy * oy + oz * oz) + 1e-9f
            ox /= l
            oy /= l
            oz /= l
            val n = sqrt(ax * ax + ay * ay + az * az) + 1e-9f
            ax /= n
            ay /= n
            az /= n
            // In front a collar lies across its edge, at the back it stands on it
            val at = 1f - kotlin.math.abs(c / (columns - 1f) - 0.5f) * 2f
            val el = sqrt(ex * ex + ey * ey + ez * ez) + 1e-9f
            var cx = (oy * ez - oz * ey) / el
            var cy = (oz * ex - ox * ez) / el
            var cz = (ox * ey - oy * ex) / el
            val same = if (cx * ax + cy * ay + cz * az < 0f) -1f else 1f
            val turn = 0.75f * ramp(0.75f, 0.3f, at)
            cx = mixed(ax, cx * same, turn)
            cy = mixed(ay, cy * same, turn)
            cz = mixed(az, cz * same, turn)
            val cl = sqrt(cx * cx + cy * cy + cz * cz) + 1e-9f
            ax = cx / cl
            ay = cy / cl
            az = cz / cl
            if (profile.stands) {
                val erect = ramp(0.1f, 0.4f, at)
                ax = mixed(ax, hx, erect)
                ay = mixed(ay, hy, erect)
                az = mixed(az, hz, erect)
            }
            for (r in 0..steps) {
                val s = r / steps.toFloat()
                val up = profile.up(at, s)
                val out = -profile.out(at, s)
                val k = r * columns + c
                m.x[k] = x + ax * up + ox * out
                // What lies above presses it flat
                m.y[k] = max(cloth.top + cloth.padding, y + ay * up + oy * out)
                m.z[k] = z + az * up + oz * out
            }
        }
        normals()
    }

    private fun smooth(a: FloatArray) {
        repeat(2) {
            var last = a[0]
            for (i in 1 until points - 1) {
                val now = a[i]
                a[i] = (last + 2f * now + a[i + 1]) / 4f
                last = now
            }
        }
    }

    private fun curve(p: FloatArray, i: Int, t: Float): Float {
        val p1 = p[i]
        val p2 = p[i + 1]
        val p0 = if (i > 0) p[i - 1] else 2 * p1 - p2
        val p3 = if (i + 2 < points) p[i + 2] else 2 * p2 - p1
        val s = 1 - t
        return (p0 * s * s * s + p1 * (3 * t * t * t - 6 * t * t + 4) + p2 * (-3 * t * t * t + 3 * t * t + 3 * t + 1) + p3 * t * t * t) / 6f
    }

    private fun normals() {
        val m = mesh
        for (r in 0..steps) for (c in 0 until columns) {
            val i = r * columns + c
            val l = if (c > 0) i - 1 else i
            val e = if (c < columns - 1) i + 1 else i
            val u = if (r > 0) i - columns else i
            val d = if (r < steps) i + columns else i
            val ax = m.x[e] - m.x[l]
            val ay = m.y[e] - m.y[l]
            val az = m.z[e] - m.z[l]
            val bx = m.x[d] - m.x[u]
            val by = m.y[d] - m.y[u]
            val bz = m.z[d] - m.z[u]
            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx
            val per = 1f / sqrt(nx * nx + ny * ny + nz * nz + 1e-20f)
            m.nx[i] = nx * per
            m.ny[i] = ny * per
            m.nz[i] = nz * per
        }
    }

    fun draw(on: LifeTarget) = on.draw(mesh, art, inside, isSame = insideArt != null)

    companion object {
        private const val LONG = 0.1f

        /** On the shoulders out is sideways, and there is no room. */
        private fun side(at: Float) = 1f - 0.72f * ridge(at - 0.5f, 0.3f)

        /** The ribbed neck of a sweater: 2.6 cm, leaning in a little. */
        val BAND = object : Profile {
            override val steps = 4
            override val stands = true
            override fun up(at: Float, s: Float) = 0.028f * s
            override fun out(at: Float, s: Float) = 0.004f * kotlin.math.sin(s * 3.14f) + 0.002f - 0.003f * s
        }

        /** A hood that has fallen back: a wide soft roll around the neck, high at the back. */
        val HOOD = object : Profile {
            override val steps = 10
            override val stands = true
            override fun up(at: Float, s: Float) = (0.045f + 0.060f * ramp(0.3f, 0.95f, at)) * ramp(-0.03f, 0.14f, at) * kotlin.math.sin(s * 1.75f)
            override fun out(at: Float, s: Float) = ((0.020f + 0.024f * ramp(0.1f, 0.7f, at)) * kotlin.math.sin(s * 2.3f) + 0.004f) * side(at)
        }

        /** The same with a rim of fur. */
        val FURRED = object : Profile {
            override val steps = 12
            override val stands = true
            override fun up(at: Float, s: Float) = (0.050f + 0.055f * ramp(0.3f, 0.95f, at)) * ramp(-0.03f, 0.14f, at) * kotlin.math.sin(s * 2.0f)
            override fun out(at: Float, s: Float) = ((0.022f + 0.026f * ramp(0.1f, 0.7f, at)) * kotlin.math.sin(s * 2.0f) + 0.024f * ramp(0.5f, 0.75f, s)) * side(at)
        }

        /** [hood] with a scarf that comes out of it over its front and presses it down there. */
        fun under(hood: Profile) = object : Profile {
            override val steps = hood.steps
            override val stands = hood.stands
            private fun free(at: Float) = mixed(PRESSED, 1f, ramp(0.30f, 0.62f, at))
            override fun up(at: Float, s: Float) = hood.up(at, s) * free(at)
            override fun out(at: Float, s: Float) = hood.out(at, s) * free(at)
        }

        private const val PRESSED = 0.2f

        /** Stands up 3 cm and falls over by 7, with points in front. What is padded is as thick as [loft] says, and round at its edge. */
        fun folded(loft: Float) = object : Profile {
            override val steps = 12
            override fun up(at: Float, s: Float): Float {
                val stand = 0.030f * ramp(0f, 0.3f, at) + 0.004f
                val fall = (0.060f + 0.036f * ramp(0.6f, 0.2f, at)) * ramp(0.02f, 0.2f, at) + 0.004f
                return if (s < 0.4f) stand * kotlin.math.sin(s / 0.4f * 1.5708f) else stand - fall * (s - 0.4f) / 0.6f
            }

            override fun out(at: Float, s: Float): Float =
                0.004f + 0.020f * ramp(0.1f, 0.6f, s) + 0.006f * s + loft * ramp(0.02f, 0.2f, at) * ramp(0.05f, 0.45f, s) * cushion(1f - s, 0.35f)
        }
    }
}
