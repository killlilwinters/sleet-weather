package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/**
 * Shoes, in meters: the toe looks along x, y goes down with 0 at the ground, z is their width. [side] is
 * 1 for a right shoe and -1 for a left one, whose inner side is the other one.
 */
internal object Shoes {
    private const val HALF = 0.148f

    /** The outline of a foot at [a], around from the heel over the outer side to the toe and back. */
    private fun outline(a: Float, side: Int, wider: Float, to: Place) {
        val t = a * 2f * PI.toFloat()
        val x = -cos(t) * HALF
        val round = abs(sin(t)).pow(0.62f)
        val s = (x + HALF) / (2f * HALF)
        // Narrow at the heel and in the middle, wide at the ball
        val half = mixed(0.037f, 0.050f, ramp(0.38f, 0.70f, s)) - 0.004f * ridge(s - 0.40f, 0.2f)
        // The toe leans to the inner side
        val lean = side * 0.010f * ramp(0.55f, 1f, s) - side * 0.004f * ridge(s - 0.45f, 0.3f)
        to.x = x * (1f + wider / HALF)
        to.z = (if (sin(t) >= 0f) 1f else -1f) * (half + wider) * round - lean
        to.y = 0f
    }

    /** How far the sole is off the ground at the toe. */
    private fun spring(x: Float) = 0.016f * ramp(0.07f, HALF, x).pow(1.5f)

    fun sneaker(side: Int): Solid {
        fun soleTop(x: Float) = -(mixed(0.034f, 0.024f, ramp(-0.10f, 0.06f, x)) + spring(x))

        fun upper(a: Float, b: Float, to: Place) {
            outline(a, side, -0.001f, to)
            val bx = to.x
            val bz = to.z
            val by = soleTop(bx) + 0.004f
            val t = a * 2f * PI.toFloat()
            // The opening for the foot, higher at the heel and where the laces end
            val rx = -0.078f - cos(t) * 0.056f
            val rz = sin(t) * 0.031f
            val ry = -(0.098f + 0.012f * cos(t).pow(2) + 0.008f * max(0f, -cos(t)))
            // Up along the side, then over the instep
            val toe = max(0f, -cos(t))
            val c1x = bx + 0.004f * -cos(t)
            val c1y = by - mixed(0.050f, 0.046f, toe)
            val c1z = bz * 1.06f
            val c2x = mixed(rx, bx, 0.30f + 0.12f * toe)
            val c2y = mixed(ry, by, 0.18f * toe) + 0.004f
            val c2z = mixed(rz, bz, 0.35f)
            val s = 1f - b
            val k0 = s * s * s
            val k1 = 3 * s * s * b
            val k2 = 3 * s * b * b
            val k3 = b * b * b
            to.x = bx * k0 + c1x * k1 + c2x * k2 + rx * k3
            to.y = by * k0 + c1y * k1 + c2y * k2 + ry * k3
            to.z = bz * k0 + c1z * k1 + c2z * k2 + rz * k3
        }

        val body = Form(44, 12, 0.62f, 0.16f, Dyes.HOLE, ::upper, isInsideOut = true) { a, b, at ->
            dye = Dyes.LEATHER
            val across = abs(at.z)
            // Toe cap, with a seam behind it
            val toe = at.x - 0.082f - 6f * across * across
            if (abs(toe) < 0.003f) tone -= 0.16f
            if (toe > 0f) height += 0.0015f
            // The part with the eyelets, and the tongue with the laces between
            val lace = at.x in -0.012f..0.080f && at.y < -0.045f
            if (lace && across < 0.030f) {
                height += 0.003f
                if (across > 0.0265f) tone -= 0.12f
            }
            if (lace && across < 0.019f && at.x < 0.072f) {
                height -= 0.003f
                dye = Dyes.SUEDE
                tone -= 0.12f
                val row = ((at.x + 0.02f) / 0.0165f)
                val d = abs(row - kotlin.math.floor(row) - 0.5f)
                if (d < 0.30f) {
                    dye = Dyes.COTTON
                    tone += 0.20f
                    height += 0.004f * (1f - d / 0.3f)
                }
            }
            // A quarter panel of suede at the side and around the heel
            val panel = at.x + 0.25f * (at.y + 0.03f) - 0.020f
            if (across > 0.026f && at.y > -0.080f && at.x > -0.06f) {
                val bar = (at.x - 0.004f - (at.y + 0.05f) * 0.9f)
                if (bar in -0.012f..0.002f) { dye = Dyes.CANVAS; height += 0.0012f }
                if (bar in 0.013f..0.027f) { dye = Dyes.CANVAS; height += 0.0012f }
            }
            if (panel < -0.115f || at.x < -0.115f) {
                dye = Dyes.CANVAS
                height += 0.0012f
            }
            if (b > 0.90f) { height += 0.003f * sin((b - 0.90f) * 31f); tone += 0.03f }
        }
        val wall = Form(44, 3, 0.62f, 0.036f, null, { a, b, to ->
            outline(a, side, 0.0035f - 0.003f * b * b, to)
            to.y = mixed(soleTop(to.x), -spring(to.x), b)
        }) { _, b, _ ->
            dye = if (b > 0.80f) Dyes.GUM else Dyes.SOLE
            if (b in 0.24f..0.36f) { tone -= 0.12f; height -= 0.001f }
        }
        val welt = Form(44, 2, 0.62f, 0.012f, null, { a, b, to ->
            outline(a, side, 0.0035f - 0.010f * b, to)
            to.y = soleTop(to.x) + 0.0005f * b
        }, isInsideOut = true) { _, _, _ -> dye = Dyes.SOLE }
        val tread = Form(44, 5, 0.62f, 0.05f, null, { a, b, to ->
            outline(a, side, 0.0005f, to)
            to.z *= 1f - b
            to.y = -spring(to.x)
        }, isInsideOut = false) { _, _, at ->
            dye = Dyes.GUM
            val row = at.x / 0.013f + abs(at.z) * 40f
            if (row - kotlin.math.floor(row) < 0.35f) { tone -= 0.2f; height -= 0.002f }
        }
        val tongue = Form(6, 5, 0.05f, 0.06f, Dyes.LEATHER, { a, b, to ->
            to.set(-0.012f - 0.034f * b, -0.088f - 0.040f * b - 0.004f * sin(a * PI.toFloat()), (a - 0.5f) * (0.044f + 0.006f * b))
        }, isInsideOut = false) { _, b, _ ->
            dye = Dyes.LEATHER
            if (b > 0.75f) { dye = Dyes.CANVAS; height += 0.001f }
        }
        val insole = Form(24, 4, 0.4f, 0.04f, null, { a, b, to ->
            val t = a * 2f * PI.toFloat()
            to.set(-0.075f - cos(t) * 0.062f * b, -0.042f, sin(t) * 0.034f * b)
        }, isInsideOut = false) { _, _, _ -> dye = Dyes.SUEDE }
        return Solid(listOf(body, wall, welt, tread, tongue, insole).onEach { center(it, -0.045f) })
    }

    /** Boots: a foot like a shoe's and a shaft of [high] meters. */
    private fun boot(side: Int, high: Float, isSnow: Boolean): Solid {
        val sole = if (isSnow) 0.036f else 0.026f
        fun soleTop(x: Float) = -(mixed(sole + 0.006f, sole, ramp(-0.10f, 0.06f, x)) + spring(x) * 0.6f)
        val wide = if (isSnow) 0.056f else 0.053f

        fun upper(a: Float, b: Float, to: Place) {
            val t = a * 2f * PI.toFloat()
            val c = -cos(t)
            val z = sin(t)
            // The ankle, and the end of the shaft
            val ax = -0.080f + c * 0.055f
            val az = z * 0.043f
            val ay = -0.125f
            if (b < FOOT) {
                val k = b / FOOT
                outline(a, side, 0.001f, to)
                val bx = to.x
                val bz = to.z
                val by = soleTop(bx) + 0.004f
                val toe = max(0f, c)
                val s = 1f - k
                val c1y = by - mixed(0.045f, 0.058f, toe)
                val c2x = mixed(ax, bx, 0.30f * toe)
                val c2y = ay + 0.045f * toe + 0.02f * (1f - toe)
                val k0 = s * s * s
                val k1 = 3 * s * s * k
                val k2 = 3 * s * k * k
                val k3 = k * k * k
                to.x = bx * k0 + (bx + 0.003f * c) * k1 + c2x * k2 + ax * k3
                to.y = by * k0 + c1y * k1 + c2y * k2 + ay * k3
                to.z = bz * k0 + bz * 1.05f * k1 + mixed(az, bz, 0.35f) * k2 + az * k3
            } else {
                val k = (b - FOOT) / (1f - FOOT)
                val r = mixed(1f, wide / 0.050f, ramp(0f, 0.7f, k))
                to.x = -0.080f - 0.004f * k + c * 0.055f * mixed(1f, 1.12f, k)
                to.z = z * 0.043f * r * 1.05f
                to.y = mixed(ay, -high, k)
            }
        }

        val body = Form(40, 18, 0.62f, 0.36f, if (isSnow) Dyes.FUR else Dyes.HOLE, ::upper, isInsideOut = true) { _, b, at ->
            val across = abs(at.z)
            if (isSnow) {
                dye = Dyes.TAN
                // A rubber foot with a seam, laces up the front and a rim of fleece
                val duck = at.y + 0.075f - 0.25f * max(0f, at.x)
                if (duck > 0f) { dye = Dyes.GUM; height += 0.002f }
                if (abs(duck) < 0.003f) tone -= 0.2f
                val front = at.x > -0.052f && at.y < -0.085f && across < 0.034f
                if (front) {
                    height -= 0.002f
                    tone -= 0.08f
                    val row = -at.y / 0.024f
                    if (abs(row - kotlin.math.floor(row) - 0.5f) < 0.17f) { dye = Dyes.WOOL_LIGHT; tone += 0.1f; height += 0.005f }
                }
                if (at.y < -high + 0.045f) {
                    dye = Dyes.FUR
                    val n = sin(at.x * 420f) * sin(at.z * 390f + at.y * 260f)
                    tone += 0.09f * n
                    height += 0.007f + 0.004f * n
                }
            } else {
                dye = Dyes.RUBBER
                if (b > 0.955f) { dye = Dyes.RUBBER_PALE; height += 0.003f }
                if (at.y in -0.072f..-0.066f && at.x > -0.02f) tone -= 0.05f
                // A small strap at the side
                if (at.y in -high + 0.030f..-high + 0.045f && at.x > -0.09f) { height += 0.003f; tone += 0.05f }
            }
        }
        val wall = Form(40, 3, 0.62f, sole, null, { a, b, to ->
            outline(a, side, 0.005f - 0.003f * b * b, to)
            to.y = mixed(soleTop(to.x), -spring(to.x) * 0.6f, b)
        }) { a, b, _ ->
            dye = if (isSnow) Dyes.SOLE else Dyes.RUBBER_PALE
            if (b > 0.55f) {
                if (isSnow) dye = Dyes.HOLE
                val k = a * 34f
                if (k - kotlin.math.floor(k) < 0.4f) tone -= 0.2f
            }
        }
        val welt = Form(40, 2, 0.62f, 0.012f, null, { a, b, to ->
            outline(a, side, 0.005f - 0.012f * b, to)
            to.y = soleTop(to.x) + 0.0005f * b
        }, isInsideOut = true) { _, _, _ -> dye = if (isSnow) Dyes.SOLE else Dyes.RUBBER_PALE }
        val tread = Form(40, 5, 0.62f, 0.05f, null, { a, b, to ->
            outline(a, side, 0.001f, to)
            to.z *= 1f - b
            to.y = -spring(to.x) * 0.6f
        }, isInsideOut = false) { _, _, at ->
            dye = if (isSnow) Dyes.HOLE else Dyes.RUBBER_PALE
            val row = at.x / 0.018f
            if (row - kotlin.math.floor(row) < 0.4f) { tone -= 0.2f; height -= 0.003f }
        }
        return Solid(listOf(body, wall, welt, tread).onEach { center(it, -high * 0.38f) })
    }

    fun looseBoot(side: Int, isSnow: Boolean): Loose {
        val high = if (isSnow) 0.215f else 0.29f
        val up = high * 0.38f
        val out = ArrayList<Float>()
        fun ball(x: Float, y: Float, z: Float, r: Float) { out += listOf(x, y + up, z, r) }
        for (z in floatArrayOf(-1f, 1f)) {
            ball(-0.128f, -0.012f, z * 0.022f, 0.012f)
            ball(-0.03f, -0.012f, z * 0.032f, 0.012f)
            ball(0.065f, -0.012f, z * 0.042f, 0.012f)
            ball(-0.115f, -high + 0.024f, z * 0.026f, 0.024f)
            ball(-0.045f, -high + 0.024f, z * 0.026f, 0.024f)
        }
        ball(0.115f, -0.040f, 0f, 0.034f)
        ball(HEEL + 0.034f, -0.050f, 0f, 0.034f)
        ball(0.035f, -0.066f, 0f, 0.036f)
        ball(-0.03f, -0.13f, 0f, 0.030f)
        ball(-0.12f, -0.13f, 0f, 0.020f)
        return Loose(boot(side, high, isSnow).named(nameOf(side)), out.toFloatArray(), if (isSnow) 0.75f else 0.85f, floatArrayOf(0.29f, high, 0.11f), bounce = if (isSnow) 0.12f else 0.28f, grip = 0.38f, sole = SOLE_BOOT)
    }

    private const val FOOT = 0.45f

    /** The back of a heel, m: two shoes that are pushed together meet there, and no toe gets into it. */
    private const val HEEL = -0.145f

    /** Balls for a shoe [high] at the ankle: the edge of its sole, its toe, the instep and the opening. */
    private fun balls(high: Float): FloatArray {
        val up = 0.045f
        val out = ArrayList<Float>()
        fun ball(x: Float, y: Float, z: Float, r: Float) { out += listOf(x, y + up, z, r) }
        for (z in floatArrayOf(-1f, 1f)) {
            ball(-0.128f, -0.012f, z * 0.020f, 0.012f)
            ball(-0.03f, -0.012f, z * 0.030f, 0.012f)
            ball(0.065f, -0.012f, z * 0.040f, 0.012f)
            ball(-0.115f, -high + 0.022f, z * 0.014f, 0.022f)
            ball(-0.04f, -high + 0.026f, z * 0.014f, 0.022f)
        }
        ball(HEEL + 0.034f, -0.050f, 0f, 0.034f)
        ball(0.118f, -0.034f, -0.012f, 0.028f)
        ball(0.118f, -0.034f, 0.012f, 0.028f)
        ball(0.035f, -0.062f, 0f, 0.034f)
        return out.toFloatArray()
    }

    private fun nameOf(side: Int) = if (side < 0) "shoe L" else "shoe R"

    /** Heavier than any sole is, but so they get up again from their side, slowly. */
    private const val SOLE_BOOT = 0.075f
    private const val SOLE_SNEAKER = 0.045f
    private const val SOLE_SANDAL = 0.060f

    fun looseSneaker(side: Int) = Loose(sneaker(side).named(nameOf(side)), balls(0.11f), 0.38f, floatArrayOf(0.29f, 0.11f, 0.10f), bounce = 0.32f, grip = 0.34f, sole = SOLE_SNEAKER)

    /** A sole with a strap to each side of the foot, held between the toes. */
    private fun sandal(side: Int): Solid {
        val thick = 0.024f
        val bed = Form(44, 6, 0.62f, 0.05f, null, { a, b, to ->
            outline(a, side, 0f, to)
            to.x *= b
            to.z *= b
            // A little deeper under the heel and the ball
            to.y = -thick - 0.004f * b * b - spring(to.x)
        }, isInsideOut = false) { _, b, at ->
            dye = Dyes.STRAW
            if (b > 0.90f) { tone -= 0.10f; height += 0.001f }
            if (hypot(at.x + 0.085f, at.z) < 0.028f || hypot(at.x - 0.045f, at.z) < 0.034f) tone -= 0.09f
        }
        val below = Form(44, 4, 0.62f, 0.05f, null, { a, b, to ->
            outline(a, side, 0f, to)
            to.x *= b
            to.z *= b
            to.y = -spring(to.x)
        }, isInsideOut = true) { _, _, _ -> dye = Dyes.TAN }
        val wall = Form(44, 3, 0.62f, thick, null, { a, b, to ->
            outline(a, side, 0.001f, to)
            to.y = mixed(-thick - 0.004f, 0f, b) - spring(to.x)
        }) { _, b, _ -> dye = if (b in 0.35f..0.7f) Dyes.SOLE else Dyes.TAN }
        val straps = listOf(-1f, 1f).map { to ->
            val p = Place()
            val q = Place()
            fun path(t: Float, at: Place) = at.set(
                mixed(0.082f, -0.022f, t), -thick - 0.004f - 0.040f * sin((0.16f + 0.84f * t) * PI.toFloat()).coerceAtLeast(0f) - 0.004f * (1f - t), to * 0.046f * kotlin.math.sqrt(t) - side * 0.008f * (1f - t)
            )
            Form(10, 14, 0.05f, 0.13f, null, { a, b, at ->
                val t = b.coerceIn(0f, 1f)
                path(t, p)
                path((t + 0.02f).coerceAtMost(1.02f), q)
                val w = a * 2f * PI.toFloat()
                // Flat like a ribbon, wider towards the side of the foot
                val wide = mixed(0.006f, 0.0125f, t)
                val l = hypot(q.x - p.x, q.z - p.z) + 1e-9f
                at.set(p.x + cos(w) * wide * (q.z - p.z) / l, p.y + sin(w) * 0.0032f, p.z - cos(w) * wide * (q.x - p.x) / l)
            }, isInsideOut = to < 0f) { _, _, _ -> dye = Dyes.CANOPY }
        }
        return Solid((listOf(bed, below, wall) + straps).onEach { center(it, -0.030f) })
    }

    fun looseSandal(side: Int): Loose {
        val up = 0.030f
        val out = ArrayList<Float>()
        fun ball(x: Float, y: Float, z: Float, r: Float) { out += listOf(x, y + up, z, r) }
        for (z in floatArrayOf(-1f, 1f)) {
            ball(-0.128f, -0.012f, z * 0.020f, 0.012f)
            ball(-0.03f, -0.012f, z * 0.030f, 0.012f)
            ball(0.065f, -0.012f, z * 0.040f, 0.012f)
        }
        ball(0.128f, -0.020f, 0f, 0.016f)
        ball(HEEL + 0.018f, -0.018f, 0f, 0.018f)
        // Higher than its straps are: flat as it is, it would lie well on its head, and none stays like that here
        ball(0.015f, -0.068f, side * 0.014f, 0.020f)
        return Loose(sandal(side).named(nameOf(side)), out.toFloatArray(), 0.22f, floatArrayOf(0.29f, 0.06f, 0.10f), bounce = 0.25f, grip = 0.40f, sole = SOLE_SANDAL)
    }

    /** Moves a form so that the center of mass is at 0, 0, 0. */
    private fun center(form: Form, y: Float) {
        for (i in form.mesh.y.indices) form.mesh.y[i] -= y
    }

    fun turned(yaw: Float, roll: Float, pitch: Float = 0f): FloatArray {
        val cy = cos(yaw); val sy = sin(yaw)
        val cr = cos(roll); val sr = sin(roll)
        val cp = cos(pitch); val sp = sin(pitch)
        // Around y first, then x, then z
        val m = floatArrayOf(cy, 0f, sy, 0f, 1f, 0f, -sy, 0f, cy)
        val p = floatArrayOf(1f, 0f, 0f, 0f, cp, -sp, 0f, sp, cp)
        val r = floatArrayOf(cr, -sr, 0f, sr, cr, 0f, 0f, 0f, 1f)
        return times(r, times(p, m))
    }

    fun times(a: FloatArray, b: FloatArray) = FloatArray(9) { i -> val r = i / 3; val c = i % 3; a[r * 3] * b[c] + a[r * 3 + 1] * b[3 + c] + a[r * 3 + 2] * b[6 + c] }
}
