package com.sleetweather.core.shaders.windtree

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The [Wood] as it moves: rigid pieces that hang together by joints, each of which resists being bent by
 * what a green branch of its radius resists, which is the fourth power of that. All of them are solved
 * together (the articulated bodies of Featherstone), so a bough that swings pulls its trunk along, and gives
 * its swing away to others, as in a real tree. Since only angles move, nothing is ever stretched.
 *
 * Springs, their damping and the drag of the air are taken at the end of a step, so the stiffest trunk and
 * the lightest twig stand the same step of [STEP] s. Nothing is allocated for one.
 */
internal class Limbs(val wood: Wood, leaves: Float = 1f) {
    val count = wood.pieces

    // Where each piece is now: its lower end, its direction, and how both move
    val x = DoubleArray(count)
    val y = DoubleArray(count)
    val z = DoubleArray(count)
    val dirX = DoubleArray(count)
    val dirY = DoubleArray(count)
    val dirZ = DoubleArray(count)
    val velX = DoubleArray(count)
    val velY = DoubleArray(count)
    val velZ = DoubleArray(count)
    val turnX = DoubleArray(count)
    val turnY = DoubleArray(count)
    val turnZ = DoubleArray(count)

    // How it is turned from how it stood in still air
    private val qw = DoubleArray(count) { 1.0 }
    private val qx = DoubleArray(count)
    private val qy = DoubleArray(count)
    private val qz = DoubleArray(count)

    private val mass = DoubleArray(count)
    private val center = DoubleArray(count)

    /** Its inertia about its lower end is round, less [slender] around its own axis. */
    private val round = DoubleArray(count)
    private val slender = DoubleArray(count)
    val stiffness = DoubleArray(count)

    /** How many times as far everything gives as wood of its size does. 1 is the wood itself. */
    var gives = 1.0
    private val holdX = DoubleArray(count)
    private val holdY = DoubleArray(count)
    private val holdZ = DoubleArray(count)

    /** What the wind takes hold of: m² of drag, how far out, and the air there, m/s. Set [windX] and the others before a step. */
    val sail = DoubleArray(count)
    val sailAt = DoubleArray(count)
    val windX = DoubleArray(count)
    val windY = DoubleArray(count)
    val windZ = DoubleArray(count)

    // The articulated inertia of each piece with all it bears, 6 + 9 + 6 numbers, and its forces
    private val m = DoubleArray(count * 6)
    private val b = DoubleArray(count * 9)
    private val j = DoubleArray(count * 6)
    private val force = DoubleArray(count * 3)
    private val torque = DoubleArray(count * 3)
    private val inverse = DoubleArray(count * 6)
    private val drive = DoubleArray(count * 3)
    private val bias = DoubleArray(count * 3)
    private val gain = DoubleArray(count)
    private val acc = DoubleArray(count * 3)
    private val turnAcc = DoubleArray(count * 3)
    private val v = DoubleArray(9)
    private val w = DoubleArray(9)
    private val rel = DoubleArray(3)

    /** Where the lower end of each piece was an instant ago, and where it pointed. */
    val past = Past(exact = arrayOf(x, y, z, dirX, dirY, dirZ))
    fun remember() = past.keep()
    private val held = DoubleArray(3)

    init {
        val leafMass = DoubleArray(count)
        val leafAt = DoubleArray(count)
        for (t in 0 until wood.twigs) {
            val i = wood.twigOn[t]
            // Twigs weigh something without leaves too
            val kg = wood.twigLength[t] * (TWIG_KG + LEAVES_KG * leaves)
            leafMass[i] += kg.toDouble()
            leafAt[i] += kg.toDouble() * wood.twigAlong[t] * wood.length[i]
            val area = wood.twigLength[t] * (BARE_TWIG_SAIL + LEAFY_TWIG_SAIL * leaves)
            sail[i] += area.toDouble()
            sailAt[i] += area.toDouble() * wood.twigAlong[t] * wood.length[i]
        }
        for (i in 0 until count) {
            val l = wood.length[i].toDouble()
            val r = wood.radius[i].toDouble()
            val own = GREEN_WOOD * PI * r * r * l
            mass[i] = own + leafMass[i]
            val out = if (leafMass[i] > 0) leafAt[i] / leafMass[i] else 0.0
            center[i] = (own * l / 2 + leafMass[i] * out) / mass[i]
            round[i] = own * l * l / 3 + leafMass[i] * (out * out + LEAF_SPREAD * LEAF_SPREAD) + own * r * r / 2
            slender[i] = own * l * l / 3 + leafMass[i] * out * out
            stiffness[i] = YOUNG * SOFTER[wood.order[i]] * PI / 4 * r.pow(4) / l
            val bark = 2 * r * l * BARK_DRAG
            sailAt[i] = (sailAt[i] + bark * l / 2) / (sail[i] + bark)
            sail[i] += bark
        }
        place()
        balance()
    }

    /** What each joint has to hold up in still air. The tree has grown with it, so that bends nothing. */
    private fun balance() {
        val sumMass = DoubleArray(count)
        val at = DoubleArray(count * 3)
        for (i in count - 1 downTo 0) {
            sumMass[i] += mass[i]
            at[i * 3] += mass[i] * (x[i] + dirX[i] * center[i])
            at[i * 3 + 2] += mass[i] * (z[i] + dirZ[i] * center[i])
            // r × (0, -m g, 0) = (m g rz, 0, -m g rx), and the joint pushes against it
            holdX[i] = -GRAVITY * (at[i * 3 + 2] - sumMass[i] * z[i])
            holdZ[i] = GRAVITY * (at[i * 3] - sumMass[i] * x[i])
            val p = wood.parent[i]
            if (p >= 0) {
                sumMass[p] += sumMass[i]
                at[p * 3] += at[i * 3]
                at[p * 3 + 2] += at[i * 3 + 2]
            }
        }
    }

    /** Everything from the angles outwards. */
    private fun place() {
        for (i in 0 until count) {
            turned(i, wood.dirX[i].toDouble(), wood.dirY[i].toDouble(), wood.dirZ[i].toDouble(), rel)
            dirX[i] = rel[0]
            dirY[i] = rel[1]
            dirZ[i] = rel[2]
            val p = wood.parent[i]
            if (p < 0) continue
            val r = wood.along[i] * wood.length[p].toDouble()
            val rx = dirX[p] * r
            val ry = dirY[p] * r
            val rz = dirZ[p] * r
            x[i] = x[p] + rx
            y[i] = y[p] + ry
            z[i] = z[p] + rz
            val ox = turnX[p]
            val oy = turnY[p]
            val oz = turnZ[p]
            val cx = oy * rz - oz * ry
            val cy = oz * rx - ox * rz
            val cz = ox * ry - oy * rx
            velX[i] = velX[p] + cx
            velY[i] = velY[p] + cy
            velZ[i] = velZ[p] + cz
            bias[i * 3] = oy * cz - oz * cy
            bias[i * 3 + 1] = oz * cx - ox * cz
            bias[i * 3 + 2] = ox * cy - oy * cx
        }
    }

    /** A direction of the grown tree as it is now on piece [i]. */
    fun turned(i: Int, vx: Double, vy: Double, vz: Double, out: DoubleArray) {
        val tx = 2 * (qy[i] * vz - qz[i] * vy)
        val ty = 2 * (qz[i] * vx - qx[i] * vz)
        val tz = 2 * (qx[i] * vy - qy[i] * vx)
        out[0] = vx + qw[i] * tx + qy[i] * tz - qz[i] * ty
        out[1] = vy + qw[i] * ty + qz[i] * tx - qx[i] * tz
        out[2] = vz + qw[i] * tz + qx[i] * ty - qy[i] * tx
    }

    /** How piece [i] is turned against the one that bears it, as a vector in the world, into [out]. */
    private fun bent(i: Int, out: DoubleArray) {
        val p = wood.parent[i]
        var w = qw[i]
        var bx = qx[i]
        var by = qy[i]
        var bz = qz[i]
        if (p >= 0) {
            // conj(q of p) q of i
            val pw = qw[p]
            val px = -qx[p]
            val py = -qy[p]
            val pz = -qz[p]
            val nw = pw * qw[i] - px * qx[i] - py * qy[i] - pz * qz[i]
            bx = pw * qx[i] + px * qw[i] + py * qz[i] - pz * qy[i]
            by = pw * qy[i] - px * qz[i] + py * qw[i] + pz * qx[i]
            bz = pw * qz[i] + px * qy[i] - py * qx[i] + pz * qw[i]
            w = nw
        }
        if (w < 0) {
            w = -w
            bx = -bx
            by = -by
            bz = -bz
        }
        val s = sqrt(bx * bx + by * by + bz * bz)
        val scale = if (s < 1e-7) 2.0 else 2 * atan2(s, w) / s
        if (p >= 0) turned(p, bx * scale, by * scale, bz * scale, out) else {
            out[0] = bx * scale
            out[1] = by * scale
            out[2] = bz * scale
        }
    }

    fun step(h: Double = STEP) {
        for (i in 0 until count) alone(i, h)
        for (i in count - 1 downTo 0) carry(i, h)
        for (i in 0 until count) move(i, h)
        place()
    }

    /** A piece without what it bears: its inertia, its weight and the air on it. */
    private fun alone(i: Int, h: Double) {
        val sx = dirX[i]
        val sy = dirY[i]
        val sz = dirZ[i]
        val ox = turnX[i]
        val oy = turnY[i]
        val oz = turnZ[i]
        val kg = mass[i]
        val c = center[i]
        val d = sailAt[i]
        // The air at the sail, seen from the sail
        val ax = windX[i] - velX[i] - (oy * sz - oz * sy) * d
        val ay = windY[i] - velY[i] - (oz * sx - ox * sz) * d
        val az = windZ[i] - velZ[i] - (ox * sy - oy * sx) * d
        val speed = sqrt(ax * ax + ay * ay + az * az)
        val drag = 0.5 * AIR * sail[i] * speed * streamlined(speed)
        val added = drag * h
        val fx = drag * ax
        val fy = drag * ay
        val fz = drag * az
        val total = kg + added
        val e = kg * c + added * d
        val outer = round[i] + added * d * d
        val inner = slender[i] + added * d * d
        val k = i * 6
        m[k] = total
        m[k + 1] = 0.0
        m[k + 2] = 0.0
        m[k + 3] = total
        m[k + 4] = 0.0
        m[k + 5] = total
        // -[e s]×
        val n = i * 9
        b[n] = 0.0
        b[n + 1] = e * sz
        b[n + 2] = -e * sy
        b[n + 3] = -e * sz
        b[n + 4] = 0.0
        b[n + 5] = e * sx
        b[n + 6] = e * sy
        b[n + 7] = -e * sx
        b[n + 8] = 0.0
        j[k] = outer - inner * sx * sx
        j[k + 1] = -inner * sx * sy
        j[k + 2] = -inner * sx * sz
        j[k + 3] = outer - inner * sy * sy
        j[k + 4] = -inner * sy * sz
        j[k + 5] = outer - inner * sz * sz
        // Forces that are there anyway: the pull outwards, less weight and wind
        val os = ox * sx + oy * sy + oz * sz
        val oo = ox * ox + oy * oy + oz * oz
        val mc = kg * c
        val f = i * 3
        force[f] = mc * (ox * os - sx * oo) - fx
        force[f + 1] = mc * (oy * os - sy * oo) - fy + kg * GRAVITY
        force[f + 2] = mc * (oz * os - sz * oo) - fz
        val g = -slender[i] * os
        torque[f] = g * (oy * sz - oz * sy) - d * (sy * fz - sz * fy) - mc * GRAVITY * sz
        torque[f + 1] = g * (oz * sx - ox * sz) - d * (sz * fx - sx * fz)
        torque[f + 2] = g * (ox * sy - oy * sx) - d * (sx * fy - sy * fx) + mc * GRAVITY * sx
    }

    /** Solves the joint of [i] and hands on to the piece that bears it what is left to hold. */
    private fun carry(i: Int, h: Double) {
        val p = wood.parent[i]
        val k = i * 6
        val n = i * 9
        val f = i * 3
        val spring = stiffness[i] / gives
        val damping = spring * GIVES_S
        val s = spring * h * h + damping * h
        gain[i] = s
        bent(i, rel)
        val rx0 = turnX[i] - if (p >= 0) turnX[p] else 0.0
        val ry0 = turnY[i] - if (p >= 0) turnY[p] else 0.0
        val rz0 = turnZ[i] - if (p >= 0) turnZ[p] else 0.0
        var tx = -spring * (rel[0] + h * rx0) - damping * rx0
        var ty = -spring * (rel[1] + h * ry0) - damping * ry0
        var tz = -spring * (rel[2] + h * rz0) - damping * rz0
        if (p >= 0) turned(p, holdX[i], holdY[i], holdZ[i], rel) else {
            rel[0] = holdX[i]
            rel[1] = holdY[i]
            rel[2] = holdZ[i]
        }
        tx += rel[0]
        ty += rel[1]
        tz += rel[2]
        // The inverse of J + s
        val d0 = j[k] + s
        val d1 = j[k + 1]
        val d2 = j[k + 2]
        val d3 = j[k + 3] + s
        val d4 = j[k + 4]
        val d5 = j[k + 5] + s
        val c0 = d3 * d5 - d4 * d4
        val c1 = d2 * d4 - d1 * d5
        val c2 = d1 * d4 - d2 * d3
        val one = 1.0 / (d0 * c0 + d1 * c1 + d2 * c2)
        val i0 = c0 * one
        val i1 = c1 * one
        val i2 = c2 * one
        val i3 = (d0 * d5 - d2 * d2) * one
        val i4 = (d1 * d2 - d0 * d4) * one
        val i5 = (d0 * d3 - d1 * d1) * one
        inverse[k] = i0
        inverse[k + 1] = i1
        inverse[k + 2] = i2
        inverse[k + 3] = i3
        inverse[k + 4] = i4
        inverse[k + 5] = i5
        val yx = tx - torque[f]
        val yy = ty - torque[f + 1]
        val yz = tz - torque[f + 2]
        drive[f] = yx
        drive[f + 1] = yy
        drive[f + 2] = yz
        if (p < 0) return

        // G = B D⁻¹
        for (r in 0..2) {
            val a0 = b[n + r * 3]
            val a1 = b[n + r * 3 + 1]
            val a2 = b[n + r * 3 + 2]
            v[r * 3] = a0 * i0 + a1 * i1 + a2 * i2
            v[r * 3 + 1] = a0 * i1 + a1 * i3 + a2 * i4
            v[r * 3 + 2] = a0 * i2 + a1 * i4 + a2 * i5
        }
        val m0 = m[k] - (v[0] * b[n] + v[1] * b[n + 1] + v[2] * b[n + 2])
        val m1 = m[k + 1] - (v[0] * b[n + 3] + v[1] * b[n + 4] + v[2] * b[n + 5])
        val m2 = m[k + 2] - (v[0] * b[n + 6] + v[1] * b[n + 7] + v[2] * b[n + 8])
        val m3 = m[k + 3] - (v[3] * b[n + 3] + v[4] * b[n + 4] + v[5] * b[n + 5])
        val m4 = m[k + 4] - (v[3] * b[n + 6] + v[4] * b[n + 7] + v[5] * b[n + 8])
        val m5 = m[k + 5] - (v[6] * b[n + 6] + v[7] * b[n + 7] + v[8] * b[n + 8])
        val ax = bias[f]
        val ay = bias[f + 1]
        val az = bias[f + 2]
        val fx = force[f] + v[0] * yx + v[1] * yy + v[2] * yz + m0 * ax + m1 * ay + m2 * az
        val fy = force[f + 1] + v[3] * yx + v[4] * yy + v[5] * yz + m1 * ax + m3 * ay + m4 * az
        val fz = force[f + 2] + v[6] * yx + v[7] * yy + v[8] * yz + m2 * ax + m4 * ay + m5 * az
        val hx = tx - s * (i0 * yx + i1 * yy + i2 * yz) + s * (v[0] * ax + v[3] * ay + v[6] * az)
        val hy = ty - s * (i1 * yx + i3 * yy + i4 * yz) + s * (v[1] * ax + v[4] * ay + v[7] * az)
        val hz = tz - s * (i2 * yx + i4 * yy + i5 * yz) + s * (v[2] * ax + v[5] * ay + v[8] * az)
        val rx = x[i] - x[p]
        val ry = y[i] - y[p]
        val rz = z[i] - z[p]
        // To the lower end of the bearing piece: K = M [r]×, then B' - K
        w[0] = m1 * rz - m2 * ry
        w[1] = m2 * rx - m0 * rz
        w[2] = m0 * ry - m1 * rx
        w[3] = m3 * rz - m4 * ry
        w[4] = m4 * rx - m1 * rz
        w[5] = m1 * ry - m3 * rx
        w[6] = m4 * rz - m5 * ry
        w[7] = m5 * rx - m2 * rz
        w[8] = m2 * ry - m4 * rx
        val pk = p * 6
        val pn = p * 9
        val pf = p * 3
        m[pk] += m0
        m[pk + 1] += m1
        m[pk + 2] += m2
        m[pk + 3] += m3
        m[pk + 4] += m4
        m[pk + 5] += m5
        for (q in 0..8) b[pn + q] += s * v[q] - w[q]
        // [r]× K and [r]× B'
        fun crossed(a: DoubleArray, row: Int, col: Int): Double = when (row) {
            0 -> ry * a[6 + col] - rz * a[3 + col]
            1 -> rz * a[col] - rx * a[6 + col]
            else -> rx * a[3 + col] - ry * a[col]
        }
        j[pk] += s - s * s * i0 - crossed(w, 0, 0) + 2 * s * crossed(v, 0, 0)
        j[pk + 1] += -s * s * i1 - crossed(w, 0, 1) + s * (crossed(v, 0, 1) + crossed(v, 1, 0))
        j[pk + 2] += -s * s * i2 - crossed(w, 0, 2) + s * (crossed(v, 0, 2) + crossed(v, 2, 0))
        j[pk + 3] += s - s * s * i3 - crossed(w, 1, 1) + 2 * s * crossed(v, 1, 1)
        j[pk + 4] += -s * s * i4 - crossed(w, 1, 2) + s * (crossed(v, 1, 2) + crossed(v, 2, 1))
        j[pk + 5] += s - s * s * i5 - crossed(w, 2, 2) + 2 * s * crossed(v, 2, 2)
        force[pf] += fx
        force[pf + 1] += fy
        force[pf + 2] += fz
        torque[pf] += hx + ry * fz - rz * fy
        torque[pf + 1] += hy + rz * fx - rx * fz
        torque[pf + 2] += hz + rx * fy - ry * fx
    }

    /** From the root to the ends: how each piece really speeds up, and where that turns it. */
    private fun move(i: Int, h: Double) {
        val p = wood.parent[i]
        val k = i * 6
        val n = i * 9
        val f = i * 3
        var ax = 0.0
        var ay = 0.0
        var az = 0.0
        var px = 0.0
        var py = 0.0
        var pz = 0.0
        if (p >= 0) {
            px = turnAcc[p * 3]
            py = turnAcc[p * 3 + 1]
            pz = turnAcc[p * 3 + 2]
            val rx = x[i] - x[p]
            val ry = y[i] - y[p]
            val rz = z[i] - z[p]
            ax = acc[p * 3] + py * rz - pz * ry + bias[f]
            ay = acc[p * 3 + 1] + pz * rx - px * rz + bias[f + 1]
            az = acc[p * 3 + 2] + px * ry - py * rx + bias[f + 2]
        }
        acc[f] = ax
        acc[f + 1] = ay
        acc[f + 2] = az
        val s = gain[i]
        val ex = drive[f] - (b[n] * ax + b[n + 3] * ay + b[n + 6] * az) + s * px
        val ey = drive[f + 1] - (b[n + 1] * ax + b[n + 4] * ay + b[n + 7] * az) + s * py
        val ez = drive[f + 2] - (b[n + 2] * ax + b[n + 5] * ay + b[n + 8] * az) + s * pz
        val bx = inverse[k] * ex + inverse[k + 1] * ey + inverse[k + 2] * ez
        val by = inverse[k + 1] * ex + inverse[k + 3] * ey + inverse[k + 4] * ez
        val bz = inverse[k + 2] * ex + inverse[k + 4] * ey + inverse[k + 5] * ez
        turnAcc[f] = bx
        turnAcc[f + 1] = by
        turnAcc[f + 2] = bz
        turnX[i] += h * bx
        turnY[i] += h * by
        turnZ[i] += h * bz
        // Turned by the vector of its speed times the step
        val tx = turnX[i] * h
        val ty = turnY[i] * h
        val tz = turnZ[i] * h
        val angle = sqrt(tx * tx + ty * ty + tz * tz)
        val c = cos(angle / 2)
        val g = if (angle < 1e-9) 0.5 else sin(angle / 2) / angle
        val ux = tx * g
        val uy = ty * g
        val uz = tz * g
        val ow = qw[i]
        val ox = qx[i]
        val oy = qy[i]
        val oz = qz[i]
        val nw = c * ow - ux * ox - uy * oy - uz * oz
        val nx = c * ox + ux * ow + uy * oz - uz * oy
        val ny = c * oy - ux * oz + uy * ow + uz * ox
        val nz = c * oz + ux * oy - uy * ox + uz * ow
        val one = 1.0 / sqrt(nw * nw + nx * nx + ny * ny + nz * nz)
        qw[i] = nw * one
        qx[i] = nx * one
        qy[i] = ny * one
        qz[i] = nz * one
    }

    /** How hard the far end of piece [i] is jerked about, m/s². */
    fun shaken(i: Int): Double {
        val f = i * 3
        val l = wood.length[i]
        val ax = acc[f] + (turnAcc[f + 1] * dirZ[i] - turnAcc[f + 2] * dirY[i]) * l
        val ay = acc[f + 1] + (turnAcc[f + 2] * dirX[i] - turnAcc[f] * dirZ[i]) * l
        val az = acc[f + 2] + (turnAcc[f] * dirY[i] - turnAcc[f + 1] * dirX[i]) * l
        return sqrt(ax * ax + ay * ay + az * az)
    }

    /** What is in its motion, its bent wood and its lifted weight, in joules; 0 as it stands in still air. For tests. */
    fun energy(): Double {
        var sum = 0.0
        for (i in 0 until count) {
            val c = center[i]
            val vx = velX[i]
            val vy = velY[i]
            val vz = velZ[i]
            val cx = (turnY[i] * dirZ[i] - turnZ[i] * dirY[i]) * c
            val cy = (turnZ[i] * dirX[i] - turnX[i] * dirZ[i]) * c
            val cz = (turnX[i] * dirY[i] - turnY[i] * dirX[i]) * c
            val o2 = turnX[i] * turnX[i] + turnY[i] * turnY[i] + turnZ[i] * turnZ[i]
            val os = turnX[i] * dirX[i] + turnY[i] * dirY[i] + turnZ[i] * dirZ[i]
            sum += 0.5 * mass[i] * (vx * vx + vy * vy + vz * vz) + mass[i] * (vx * cx + vy * cy + vz * cz) + 0.5 * (round[i] * o2 - slender[i] * os * os)
            bent(i, rel)
            sum += 0.5 * stiffness[i] / gives * (rel[0] * rel[0] + rel[1] * rel[1] + rel[2] * rel[2])
            // Weight that has sunk, less what the joint, grown to hold it, has given with
            sum += mass[i] * GRAVITY * (y[i] + dirY[i] * c - wood.y[i] - wood.dirY[i] * c)
            val p = wood.parent[i]
            if (p >= 0) turned(p, holdX[i], holdY[i], holdZ[i], held) else {
                held[0] = holdX[i]
                held[1] = holdY[i]
                held[2] = holdZ[i]
            }
            sum -= held[0] * rel[0] + held[1] * rel[1] + held[2] * rel[2]
        }
        return sum
    }

    /** The fastest any lower end of a piece goes, m/s. */
    fun fastest(): Double {
        var most = 0.0
        for (i in 0 until count) most = maxOf(most, velX[i] * velX[i] + velY[i] * velY[i] + velZ[i] * velZ[i], turnX[i] * turnX[i] + turnY[i] * turnY[i] + turnZ[i] * turnZ[i])
        return sqrt(most)
    }

    companion object {
        const val STEP = 1.0 / 120
        const val GRAVITY = 9.81
        const val AIR = 1.225

        /** Green hardwood, Pa and kg/m³: USDA Wood Handbook, chapter 5. */
        const val YOUNG = 9.5e9
        const val GREEN_WOOD = 950.0

        /** Young wood towards the ends gives more than that of the trunk. */
        private val SOFTER = doubleArrayOf(0.9, 0.26, 0.17)

        /**
         * What is lost in a swing without the air, as the seconds the wood's force is late: 7% of the critical
         * damping for a swing of 3 s and more for a quick one. It stands for the wood's own loss and for twigs that
         * rub against each other; the air's drag and what boughs take from each other come on top.
         */
        const val GIVES_S = 0.07

        /** kg for a meter of twig, without and with its leaves. */
        private const val TWIG_KG = 0.18f
        private const val LEAVES_KG = 0.24f

        /** m of drag for a meter of twig in a light wind: together some 20 m² for a crown with 55 m² of front. */
        private const val BARE_TWIG_SAIL = 0.008f
        private const val LEAFY_TWIG_SAIL = 0.060f
        private const val BARK_DRAG = 0.35
        private const val LEAF_SPREAD = 0.45

        /** From about 3 m/s on leaves turn into the wind, and the drag of a crown grows by less than the square of its speed (Vogel; -0.45 for a grown broadleaf). */
        fun streamlined(speed: Double): Double = if (speed <= 3.0) 1.0 else (speed / 3.0).pow(-0.45) * if (speed <= FOLDS) 1.0 else (speed / FOLDS).pow(-0.8)

        /** From here on the leaves are rolled up into cones and the twigs lie along the branch, so a storm finds ever less to push at, m/s: crowns whip about then, but lean little further. */
        const val FOLDS = 26.0
    }
}
