package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Sunglasses that hang in the neck of a shirt by one of their sides: that temple is inside, the rest hangs
 * down in front, one lens above the other. They are a weight on a short way from the edge of the collar, so
 * they swing about it as it moves, lie on the cloth below and rub on it. The temple inside lies between the
 * shirt and whatever wears it and points down with the cloth, so they never turn up and never slip out.
 */
internal class Glasses(private val shirt: Top3D) {
    private val solid = Extras.hungSunglasses().named("glasses")
    private val cloth = shirt.cloth
    private val hook = shirt.front(0, 0)
    private val below = shirt.front(0, ROWS)
    private val left = shirt.front(-2, 3)
    private val right = shirt.front(2, 3)
    private val under = IntArray(ROWS * 3) { shirt.front(it % 3 - 1, 1 + it / 3) }

    // The weight, m and m/s
    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set
    private var vx = 0f
    private var vy = 0f
    private var vz = 0f
    private var isHung = false

    /** Down along the cloth, across it and out of it. */
    private val along = FloatArray(3)
    private val out = FloatArray(3)

    /** How steeply they stand off from the cloth: it is not flat, and they lie on what comes out the most. */
    private var slope = 0f
    private val turn = FloatArray(9)

    /** How fast they get anywhere, m/s, as with [Cloth.liveliness]. */
    var pace = 0f
        private set
    private var lookedFor = 0
    private var markX = 0f
    private var markY = 0f
    private var markZ = 0f

    private fun look() {
        val c = cloth
        point(hook, below, along)
        val ax = c.x[right] - c.x[left]
        val ay = c.y[right] - c.y[left]
        val az = c.z[right] - c.z[left]
        out[0] = ay * along[2] - az * along[1]
        out[1] = az * along[0] - ax * along[2]
        out[2] = ax * along[1] - ay * along[0]
        val l = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2]) + 1e-9f
        for (i in 0..2) out[i] /= l
        slope = 0f
        for (i in under) {
            val dx = c.x[i] - c.x[hook]
            val dy = c.y[i] - c.y[hook]
            val dz = c.z[i] - c.z[hook]
            val s = dx * along[0] + dy * along[1] + dz * along[2]
            if (s > NEAR) slope = max(slope, (dx * out[0] + dy * out[1] + dz * out[2]) / s)
        }
        slope = min(slope, STEEPEST)
    }

    private fun point(from: Int, to: Int, way: FloatArray) {
        val dx = cloth.x[to] - cloth.x[from]
        val dy = cloth.y[to] - cloth.y[from]
        val dz = cloth.z[to] - cloth.z[from]
        val l = sqrt(dx * dx + dy * dy + dz * dz) + 1e-9f
        way[0] = dx / l
        way[1] = dy / l
        way[2] = dz / l
    }

    /** At once where they hang when nothing moves. */
    fun put() {
        look()
        isHung = true
        val l = LONG / sqrt(1f + slope * slope)
        x = cloth.x[hook] + (along[0] + out[0] * slope) * l
        y = cloth.y[hook] + (along[1] + out[1] * slope) * l
        z = cloth.z[hook] + (along[2] + out[2] * slope) * l
        vx = 0f
        vy = 0f
        vz = 0f
    }

    /** One step of the cloth later. [folded] clothes are held by hands, and what is on them too. */
    fun step(folded: Float) {
        if (!isHung) put()
        look()
        val dt = Cloth.STEP_S
        val c = cloth
        val wasX = x
        val wasY = y
        val wasZ = z
        // The pull is that of the room, also where hands hold the cloth
        val keeps = max(0f, 1f - (TIRES + c.calm) * dt)
        x += (vx * keeps + c.pullX * dt) * dt
        y += (vy * keeps + c.pullY * dt) * dt
        z += (vz * keeps + c.pullZ * dt) * dt
        val hx = c.x[hook]
        val hy = c.y[hook]
        val hz = c.z[hook]
        val l = LONG / sqrt(1f + slope * slope)
        val by = mixed(TEMPLE * dt * dt, 1f, folded)
        x += (hx + (along[0] + out[0] * slope) * l - x) * by
        y += (hy + (along[1] + out[1] * slope) * l - y) * by
        z += (hz + (along[2] + out[2] * slope) * l - z) * by
        // Down the cloth, across it and out of it, as far from the hook as they are long
        var s = (x - hx) * along[0] + (y - hy) * along[1] + (z - hz) * along[2]
        var w = (x - hx) * out[0] + (y - hy) * out[1] + (z - hz) * out[2]
        var tx = x - hx - along[0] * s - out[0] * w
        var ty = y - hy - along[1] * s - out[1] * w
        var tz = z - hz - along[2] * s - out[2] * w
        val across = sqrt(tx * tx + ty * ty + tz * tz)
        // Not further to a side or away from the cloth than the temple inside lets them
        s = max(s, LONG * LEAST_DOWN)
        val most = s * WIDEST
        if (across > most) {
            tx *= most / across
            ty *= most / across
            tz *= most / across
        }
        w = w.coerceIn(slope * s, max(slope * s, s * FURTHEST))
        val isOn = w <= slope * s + 0.001f
        val far = LONG / sqrt(s * s + w * w + tx * tx + ty * ty + tz * tz)
        x = hx + (along[0] * s + out[0] * w + tx) * far
        y = hy + (along[1] * s + out[1] * w + ty) * far
        z = hz + (along[2] * s + out[2] * w + tz) * far
        // The shelf above the pole is above them too
        val low = hy + min(0f, c.top + c.padding + BESIDE - hy) * LONG / END
        if (y < low) {
            y = low
            val aside = sqrt(max(0f, LONG * LONG - (low - hy) * (low - hy)) / ((x - hx) * (x - hx) + (z - hz) * (z - hz) + 1e-9f))
            x = hx + (x - hx) * aside
            z = hz + (z - hz) * aside
        }
        vx = (x - wasX) / dt
        vy = (y - wasY) / dt
        vz = (z - wasZ) / dt
        if (isOn) {
            // The cloth takes them along with it, by a part of the difference
            val rubs = RUBS * dt
            vx -= (vx - c.vx[below]) * rubs
            vy -= (vy - c.vy[below]) * rubs
            vz -= (vz - c.vz[below]) * rubs
        }
        val v = sqrt(vx * vx + vy * vy + vz * vz)
        if (v > Cloth.MOST_SPEED) {
            vx *= Cloth.MOST_SPEED / v
            vy *= Cloth.MOST_SPEED / v
            vz *= Cloth.MOST_SPEED / v
        }
        if (++lookedFor >= Cloth.LOOKS) {
            lookedFor = 0
            val dx = x - markX
            val dy = y - markY
            val dz = z - markZ
            pace = sqrt(dx * dx + dy * dy + dz * dz) / (Cloth.LOOKS * Cloth.STEP_S)
            markX = x
            markY = y
            markZ = z
        }
    }

    fun rest() {
        vx = 0f
        vy = 0f
        vz = 0f
    }

    fun follow() {
        look()
        val c = cloth
        val m = turn
        var ax = x - c.x[hook]
        var ay = y - c.y[hook]
        var az = z - c.z[hook]
        val l = sqrt(ax * ax + ay * ay + az * az) + 1e-9f
        ax /= l
        ay /= l
        az /= l
        val d = ax * out[0] + ay * out[1] + az * out[2]
        var nx = out[0] - ax * d
        var ny = out[1] - ay * d
        var nz = out[2] - az * d
        val n = sqrt(nx * nx + ny * ny + nz * nz) + 1e-9f
        nx /= n
        ny /= n
        nz /= n
        m[0] = ax; m[3] = ay; m[6] = az
        m[1] = ny * az - nz * ay; m[4] = nz * ax - nx * az; m[7] = nx * ay - ny * ax
        m[2] = nx; m[5] = ny; m[8] = nz
        solid.turn(m, c.x[hook], c.y[hook], c.z[hook])
    }

    fun draw(on: LifeTarget) = solid.draw(on)

    /** How far down the cloth they point, 1 for straight down it: for tests. */
    fun down(): Float {
        look()
        return ((x - cloth.x[hook]) * along[0] + (y - cloth.y[hook]) * along[1] + (z - cloth.z[hook]) * along[2]) / LONG
    }

    private companion object {
        /** From the collar to where all of their weight would swing as they do: two thirds of their length. */
        const val LONG = 0.088f

        /** How long they are, and half of how high the lenses are, m. */
        const val END = 0.137f
        const val BESIDE = 0.026f

        /** They lie on so many rows of the points of a shirt. */
        const val ROWS = 5
        const val NEAR = 0.015f
        const val STEEPEST = 0.6f

        /** 1/s²: how hard the temple inside wants to point down with the shirt. Their weight does some hundred. */
        const val TEMPLE = 45f
        const val WIDEST = 1.1f
        const val FURTHEST = 0.9f
        const val LEAST_DOWN = 0.35f

        /** 1/s: what the collar takes of a swing, and what the cloth they lie on takes besides. */
        const val TIRES = 1.2f
        const val RUBS = 5f
    }
}
