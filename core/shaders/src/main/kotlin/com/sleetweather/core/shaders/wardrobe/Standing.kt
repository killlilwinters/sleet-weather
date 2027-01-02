package com.sleetweather.core.shaders.wardrobe

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Holds what lies loose in the wardrobe once nobody moves the phone any more.
 *
 * [Tumble] works every hit out for itself. That is right for what flies about, but a shoe that stands then glides for
 * ever, as only one ball of its sole feels the floor at a time, and a hat between its peg and the shelf bounces for
 * ever. Here every place where things touch remembers how hard it presses, and begins each step with that. So all of a
 * sole stands at once, what is held by friction stays where it is to the last bit, and it can sleep.
 *
 * It must not begin before things have found their place, or a boot would stay caught halfway down to the floor.
 */
internal class Standing(private val tumble: Tumble) {
    private val things = tumble.things
    private val helds = things.map(::Held)

    /** What [Standing] has to know of a thing. */
    private class Held(val b: Loose) {
        /**
         * How hard each ball presses on each wall, kg m/s: out of the wall, and the three parts of the grip along it.
         * And how fast it may leave it, m/s.
         */
        val felt = FloatArray(max(b.at.size, b.highAt.size) * WALLS)
        val leaves = FloatArray(felt.size / 4)

        /** From its middle to its peg, and the inverse of its inertia around that, as [Loose.inertia]. */
        val arm = FloatArray(3)
        val onPeg = FloatArray(6)

        /** A hit is over at once. */
        fun forget() {
            for (i in leaves.indices) if (leaves[i] > 0f) {
                leaves[i] = 0f
                felt.fill(0f, i * 4, i * 4 + 4)
            }
        }

        fun settle() {
            b.settle()
            if (b.hold != null) settleOnPeg(b.hold)
        }

        private fun settleOnPeg(hold: FloatArray) {
            val m = b.turn
            val kg = b.kg
            val ix = b.ix
            val iy = b.iy
            val iz = b.iz
            for (i in 0..2) arm[i] = m[i * 3] * hold[0] + m[i * 3 + 1] * hold[1] + m[i * 3 + 2] * hold[2]
            val (x, y, z) = arm
            // All of its weight goes around the peg, besides what it takes to turn it
            val xx = m[0] * m[0] / ix + m[1] * m[1] / iy + m[2] * m[2] / iz + kg * (y * y + z * z)
            val xy = m[0] * m[3] / ix + m[1] * m[4] / iy + m[2] * m[5] / iz - kg * x * y
            val xz = m[0] * m[6] / ix + m[1] * m[7] / iy + m[2] * m[8] / iz - kg * x * z
            val yy = m[3] * m[3] / ix + m[4] * m[4] / iy + m[5] * m[5] / iz + kg * (x * x + z * z)
            val yz = m[3] * m[6] / ix + m[4] * m[7] / iy + m[5] * m[8] / iz - kg * y * z
            val zz = m[6] * m[6] / ix + m[7] * m[7] / iy + m[8] * m[8] / iz + kg * (x * x + y * y)
            val a = yy * zz - yz * yz
            val b = xz * yz - xy * zz
            val c = xy * yz - xz * yy
            val d = xx * a + xy * b + xz * c
            onPeg[0] = a / d
            onPeg[1] = b / d
            onPeg[2] = c / d
            onPeg[3] = (xx * zz - xz * xz) / d
            onPeg[4] = (xy * xz - xx * yz) / d
            onPeg[5] = (xx * yy - xy * xy) / d
        }
    }

    /** Nothing is remembered of a time before the phone was moved. */
    fun forget() {
        for (h in helds) {
            h.felt.fill(0f)
            h.settle()
        }
        for (m in meetings) m.felt.fill(0f)
    }

    /** One small step, for things that have the speed already that their weight gives them. */
    fun step(dt: Float) {
        for (h in helds) if (!h.b.isCarried) lean(h)
        for (m in meetings) if (m.isOn) lean(m)
        repeat(PASSES) { pass ->
            for (n in helds.indices) if (!helds[n].b.isCarried) keepIn(helds[n], n, pass)
            for (m in meetings) if (m.isOn) meet(m, pass)
        }
        for (m in meetings) m.forget()
        // Only now, or whatever is held would still go down a slope by a hair in each step
        for (h in helds) {
            h.forget()
            val b = h.b
            if (b.isCarried) continue
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.z += b.vz * dt
            tumble.rotate(b, b.wx * dt, b.wy * dt, b.wz * dt)
            h.settle()
        }
    }

    /** One pass for what a thing hangs by and lies on. */
    private fun keepIn(h: Held, n: Int, pass: Int) {
        val b = h.b
        val t = tumble
        val right = if (b.isLong) min(t.right, t.besideWords) else t.right
        val back = if (b.isLong) t.beforeClothes else t.back
        if (b.hold != null) t.hang(b, b.hold)
        var k = 0
        while (k < b.at.size) {
            val r = b.at[k + 3]
            wall(h, n, b.at, k, BOTTOM, t.bottom - (b.y + b.at[k + 1] + r), 0f, -1f, 0f, 0f, t.bottomSpeed, pass)
            wall(h, n, b.at, k, LEFT, b.x + b.at[k] - r - t.left, 1f, 0f, 0f, t.leftSpeed, 0f, pass)
            wall(h, n, b.at, k, RIGHT, right - (b.x + b.at[k] + r), -1f, 0f, 0f, t.rightSpeed, 0f, pass)
            wall(h, n, b.at, k, BACK, b.z + b.at[k + 2] - r - back, 0f, 0f, 1f, 0f, 0f, pass)
            if (b.isFree) {
                val soft = t.relief?.at(b.x + b.at[k], b.y + b.at[k + 1]) ?: Relief.NOTHING
                val room = b.z + b.at[k + 2] - r - Tumble.BEFORE_CLOTHES - soft
                if (soft > back || h.felt[(k / 4 * WALLS + CLOTHES) * 4] > 0f) wall(h, n, b.at, k, CLOTHES, room, 0f, 0f, 1f, 0f, 0f, pass)
            }
            wall(h, n, b.at, k, FRONT, t.front - (b.z + b.at[k + 2] + r), 0f, 0f, -1f, 0f, 0f, pass)
            k += 4
        }
        k = 0
        val top = if (b.hold == null) t.top + Tumble.BENEATH else t.top
        while (k < b.highAt.size) {
            wall(h, n, b.highAt, k, TOP, b.y + b.highAt[k + 1] - b.highAt[k + 3] - top, 0f, 1f, 0f, 0f, 0f, pass)
            k += 4
        }
    }

    /** Every wall presses again as it did last. What lies still is then held at once, by all that it lies on. */
    private fun lean(h: Held) {
        val b = h.b
        val felt = h.felt
        for (wall in 0 until WALLS) {
            val at = if (wall == TOP) b.highAt else b.at
            val nx = if (wall == LEFT) 1f else if (wall == RIGHT) -1f else 0f
            val ny = if (wall == TOP) 1f else if (wall == BOTTOM) -1f else 0f
            val nz = if (wall == BACK || wall == CLOTHES) 1f else if (wall == FRONT) -1f else 0f
            var k = 0
            while (k < at.size) {
                val c = (k / 4 * WALLS + wall) * 4
                if (felt[c] > 0f) {
                    val r = at[k + 3]
                    val j = felt[c]
                    hit(h, at[k] - nx * r, at[k + 1] - ny * r, at[k + 2] - nz * r, nx * j + felt[c + 1], ny * j + felt[c + 2], nz * j + felt[c + 3])
                }
                k += 4
            }
        }
    }

    private fun wall(h: Held, n: Int, at: FloatArray, k: Int, wall: Int, room: Float, nx: Float, ny: Float, nz: Float, speedX: Float, speedY: Float, pass: Int) {
        val b = h.b
        val felt = h.felt
        val c = (k / 4 * WALLS + wall) * 4
        if (room > NEAR && felt[c] == 0f) return
        val r = at[k + 3]
        val rx = at[k] - nx * r
        val ry = at[k + 1] - ny * r
        val rz = at[k + 2] - nz * r
        var ux = b.vx + b.wy * rz - b.wz * ry - speedX
        var uy = b.vy + b.wz * rx - b.wx * rz - speedY
        var uz = b.vz + b.wx * ry - b.wy * rx
        val un = ux * nx + uy * ny + uz * nz
        if (pass == 0 || room <= 0f && un < -Tumble.QUIET) h.leaves[c / 4] = leaves(un, room, b.bounce)
        val had = felt[c]
        val has = max(0f, had + (h.leaves[c / 4] - un) / yields(h, rx, ry, rz, nx, ny, nz))
        val j = has - had
        felt[c] = has
        hit(h, rx, ry, rz, nx * j, ny * j, nz * j)
        if (pass == 0 && un < -Tumble.QUIET && room <= 0f) tumble.bumped?.bump(n, j, -un)
        if (had > 0f || has > 0f) {
            // Along the wall it is held back by no more than its grip times all that presses
            ux = b.vx + b.wy * rz - b.wz * ry - speedX
            uy = b.vy + b.wz * rx - b.wx * rz - speedY
            uz = b.vz + b.wx * ry - b.wy * rx
            val v = ux * nx + uy * ny + uz * nz
            ux -= v * nx
            uy -= v * ny
            uz -= v * nz
            val t = sqrt(ux * ux + uy * uy + uz * uz)
            val by = if (t > 1e-7f) 1f / yields(h, rx, ry, rz, ux / t, uy / t, uz / t) else 0f
            var fx = felt[c + 1] - ux * by
            var fy = felt[c + 2] - uy * by
            var fz = felt[c + 3] - uz * by
            val f = sqrt(fx * fx + fy * fy + fz * fz)
            val most = b.grip * (if (b.hold == null) has else max(0f, j))
            if (f > most) {
                fx *= most / f
                fy *= most / f
                fz *= most / f
            }
            hit(h, rx, ry, rz, fx - felt[c + 1], fy - felt[c + 2], fz - felt[c + 3])
            // What hangs glides along whatever it leans on until it hangs straight, and is held back only as it hits it
            if (b.hold != null) {
                fx = 0f
                fy = 0f
                fz = 0f
            }
            felt[c + 1] = fx
            felt[c + 2] = fy
            felt[c + 3] = fz
        }
        // Out of the wall again, gently, and not all of the way, or the other balls of a sole would lose the floor
        if (room > -SINKS) return
        val out = min(-room - SINKS, 0.004f) * Tumble.OUT / (if (b.hold == null) b.lightness else yields(h, rx, ry, rz, nx, ny, nz))
        free(h, rx, ry, rz, nx * out, ny * out, nz * out)
    }

    /**
     * Two things that can touch: shoes meet each other, and what is long meets everything.
     *
     * A shoe gives nothing to the umbrella, or the two could hold each other up between the walls: the shoe falls
     * as if it were alone, and the umbrella swings out of its way.
     */
    private class Meeting(val i: Int, val heldA: Held, val heldB: Held) {
        val a = heldA.b
        val b = heldB.b
        val givesA = a.isFree == b.isFree || !a.isFree
        val givesB = a.isFree == b.isFree || !b.isFree
        val grip = min(a.grip, b.grip)
        val bounce = (a.bounce + b.bounce) / 2f

        // Two on the pole keep their order, or gloves would swing past an umbrella and get caught on its other side
        val areBeside = a.hold != null && b.hold != null
        val side = if (a.pegX < b.pegX) 1f else -1f

        /** Neither of them hangs: what does, glides, see [wall]. */
        val isStanding = a.hold == null && b.hold == null
        val isOn get() = !a.isCarried && !b.isCarried

        /** As in [Held.felt], for each ball of one with each of the other, and where they met, seen from both. */
        val felt = FloatArray(a.balls.size * b.balls.size / 4)
        val leaves = FloatArray(felt.size / 4)
        val spots = FloatArray(leaves.size * 9)

        fun forget() {
            for (i in leaves.indices) if (leaves[i] > 0f) {
                leaves[i] = 0f
                felt.fill(0f, i * 4, i * 4 + 4)
            }
        }
    }

    private val meetings = ArrayList<Meeting>()

    init {
        for (i in things.indices) for (j in i + 1 until things.size) {
            val a = things[i]
            val b = things[j]
            if (a.hold == null && b.hold == null || a.isLong || b.isLong) meetings += Meeting(i, helds[i], helds[j])
        }
    }

    private fun lean(m: Meeting) {
        for (c in m.leaves.indices) if (m.felt[c * 4] > 0f) {
            val s = c * 9
            val j = m.felt[c * 4]
            part(m, s, m.spots[s] * j + m.felt[c * 4 + 1], m.spots[s + 1] * j + m.felt[c * 4 + 2], m.spots[s + 2] * j + m.felt[c * 4 + 3])
        }
    }

    /** Pushes both away from each other where they meet. */
    private fun part(m: Meeting, s: Int, x: Float, y: Float, z: Float) {
        val at = m.spots
        if (m.givesB) hit(m.heldB, at[s + 6], at[s + 7], at[s + 8], x, y, z)
        if (m.givesA) hit(m.heldA, at[s + 3], at[s + 4], at[s + 5], -x, -y, -z)
    }

    private fun yields(m: Meeting, s: Int, x: Float, y: Float, z: Float): Float {
        val at = m.spots
        return (if (m.givesA) yields(m.heldA, at[s + 3], at[s + 4], at[s + 5], x, y, z) else 0f) + (if (m.givesB) yields(m.heldB, at[s + 6], at[s + 7], at[s + 8], x, y, z) else 0f)
    }

    private fun meet(m: Meeting, pass: Int) {
        val a = m.a
        val b = m.b
        var k = 0
        var c = 0
        while (k < a.at.size) {
            val ax = a.x + a.at[k]
            val ay = a.y + a.at[k + 1]
            val az = a.z + a.at[k + 2]
            var l = 0
            while (l < b.at.size) {
                val dx = b.x + b.at[l] - ax
                val dy = b.y + b.at[l + 1] - ay
                val dz = b.z + b.at[l + 2] - az
                val most = a.at[k + 3] + b.at[l + 3]
                if (m.areBeside) {
                    // How far one is into the side of the other, however far before or behind it
                    val room = if (dy * dy < most * most) dx * m.side - sqrt(most * most - dy * dy) else FAR
                    if (room < NEAR || m.felt[c * 4] > 0f) contact(m, c, k, l, m.side, 0f, 0f, room, pass)
                } else {
                    val d2 = dx * dx + dy * dy + dz * dz
                    if ((d2 < (most + NEAR) * (most + NEAR) || m.felt[c * 4] > 0f) && d2 > 1e-10f) {
                        val d = sqrt(d2)
                        contact(m, c, k, l, dx / d, dy / d, dz / d, d - most, pass)
                    }
                }
                l += 4
                c++
            }
            k += 4
        }
    }

    private fun contact(m: Meeting, c: Int, k: Int, l: Int, nx: Float, ny: Float, nz: Float, room: Float, pass: Int) {
        val a = m.a
        val b = m.b
        val felt = m.felt
        val f = c * 4
        val ra = a.at[k + 3]
        val rb = b.at[l + 3]
        val ax = a.at[k] + nx * ra
        val ay = a.at[k + 1] + ny * ra
        val az = a.at[k + 2] + nz * ra
        val bx = b.at[l] - nx * rb
        val by = b.at[l + 1] - ny * rb
        val bz = b.at[l + 2] - nz * rb
        val s = c * 9
        val at = m.spots
        at[s] = nx
        at[s + 1] = ny
        at[s + 2] = nz
        at[s + 3] = ax
        at[s + 4] = ay
        at[s + 5] = az
        at[s + 6] = bx
        at[s + 7] = by
        at[s + 8] = bz
        var ux = b.vx + b.wy * bz - b.wz * by - (a.vx + a.wy * az - a.wz * ay)
        var uy = b.vy + b.wz * bx - b.wx * bz - (a.vy + a.wz * ax - a.wx * az)
        var uz = b.vz + b.wx * by - b.wy * bx - (a.vz + a.wx * ay - a.wy * ax)
        val un = ux * nx + uy * ny + uz * nz
        if (pass == 0 || room <= 0f && un < -Tumble.QUIET) m.leaves[c] = leaves(un, room, m.bounce)
        val had = felt[f]
        val has = max(0f, had + (m.leaves[c] - un) / yields(m, s, nx, ny, nz))
        felt[f] = has
        part(m, s, nx * (has - had), ny * (has - had), nz * (has - had))
        if (pass == 0 && un < -Tumble.QUIET && room <= 0f) tumble.bumped?.bump(m.i, has - had, -un)
        if (had > 0f || has > 0f) {
            ux = b.vx + b.wy * bz - b.wz * by - (a.vx + a.wy * az - a.wz * ay)
            uy = b.vy + b.wz * bx - b.wx * bz - (a.vy + a.wz * ax - a.wx * az)
            uz = b.vz + b.wx * by - b.wy * bx - (a.vz + a.wx * ay - a.wy * ax)
            val v = ux * nx + uy * ny + uz * nz
            ux -= v * nx
            uy -= v * ny
            uz -= v * nz
            val t = sqrt(ux * ux + uy * uy + uz * uz)
            val less = if (t > 1e-7f) 1f / yields(m, s, ux / t, uy / t, uz / t) else 0f
            var fx = felt[f + 1] - ux * less
            var fy = felt[f + 2] - uy * less
            var fz = felt[f + 3] - uz * less
            val g = sqrt(fx * fx + fy * fy + fz * fz)
            val most = m.grip * (if (m.isStanding) has else max(0f, has - had))
            if (g > most) {
                fx *= most / g
                fy *= most / g
                fz *= most / g
            }
            part(m, s, fx - felt[f + 1], fy - felt[f + 2], fz - felt[f + 3])
            if (!m.isStanding) {
                fx = 0f
                fy = 0f
                fz = 0f
            }
            felt[f + 1] = fx
            felt[f + 2] = fy
            felt[f + 3] = fz
        }
        if (room > -SINKS) return
        val out = min(-room - SINKS, 0.004f) * Tumble.OUT / ((if (!m.givesA) 0f else if (a.hold == null) a.lightness else yields(m.heldA, ax, ay, az, nx, ny, nz)) + (if (!m.givesB) 0f else if (b.hold == null) b.lightness else yields(m.heldB, bx, by, bz, nx, ny, nz)))
        if (m.givesA) free(m.heldA, ax, ay, az, -nx * out, -ny * out, -nz * out)
        if (m.givesB) free(m.heldB, bx, by, bz, nx * out, ny * out, nz * out)
    }

    /**
     * How fast something leaves what it meets with [un], m/s. What falls onto it gets there first and bounces.
     * What is only laid down may come as near as there is room, and no further.
     */
    private fun leaves(un: Float, room: Float, bounce: Float) = when {
        un < -Tumble.QUIET -> if (room <= 0f) -bounce * un else -FAR
        else -> -max(room, 0f) / Cloth.SUB_S
    }

    /**
     * How much speed along n a thing gets at r from a push there. What hangs can only turn around its peg, and that
     * is how it counts: a push and the peg's push back, one after the other, never come to an end where both are near.
     */
    private fun yields(h: Held, rx: Float, ry: Float, rz: Float, nx: Float, ny: Float, nz: Float): Float {
        val b = h.b
        if (b.hold == null) return b.lightness + tumble.spin(b, rx, ry, rz, nx, ny, nz)
        val x = rx - h.arm[0]
        val y = ry - h.arm[1]
        val z = rz - h.arm[2]
        val cx = y * nz - z * ny
        val cy = z * nx - x * nz
        val cz = x * ny - y * nx
        val i = h.onPeg
        // A push straight at the peg moves nothing
        return max(1e-3f * b.lightness, (i[0] * cx + i[1] * cy + i[2] * cz) * cx + (i[1] * cx + i[3] * cy + i[4] * cz) * cy + (i[2] * cx + i[4] * cy + i[5] * cz) * cz)
    }

    private fun hit(h: Held, rx: Float, ry: Float, rz: Float, jx: Float, jy: Float, jz: Float) {
        val b = h.b
        if (b.hold == null) return tumble.push(b, rx, ry, rz, jx, jy, jz)
        turned(h, rx, ry, rz, jx, jy, jz)
        b.wx += by[0]
        b.wy += by[1]
        b.wz += by[2]
        b.vx += h.arm[1] * by[2] - h.arm[2] * by[1]
        b.vy += h.arm[2] * by[0] - h.arm[0] * by[2]
        b.vz += h.arm[0] * by[1] - h.arm[1] * by[0]
    }

    private val by = FloatArray(3)

    /** By how much a push at r turns something around its peg. */
    private fun turned(h: Held, rx: Float, ry: Float, rz: Float, jx: Float, jy: Float, jz: Float) {
        val x = rx - h.arm[0]
        val y = ry - h.arm[1]
        val z = rz - h.arm[2]
        val cx = y * jz - z * jy
        val cy = z * jx - x * jz
        val cz = x * jy - y * jx
        val i = h.onPeg
        by[0] = i[0] * cx + i[1] * cy + i[2] * cz
        by[1] = i[1] * cx + i[3] * cy + i[4] * cz
        by[2] = i[2] * cx + i[4] * cy + i[5] * cz
    }

    /** Takes a thing out of what it has got into: aside, or around its peg. */
    private fun free(h: Held, rx: Float, ry: Float, rz: Float, jx: Float, jy: Float, jz: Float) {
        val b = h.b
        if (b.hold == null) {
            b.x += jx * b.lightness
            b.y += jy * b.lightness
            b.z += jz * b.lightness
            return
        }
        turned(h, rx, ry, rz, jx, jy, jz)
        b.x += h.arm[1] * by[2] - h.arm[2] * by[1]
        b.y += h.arm[2] * by[0] - h.arm[0] * by[2]
        b.z += h.arm[0] * by[1] - h.arm[1] * by[0]
        tumble.rotate(b, by[0], by[1], by[2])
    }

    private companion object {
        const val PASSES = 2

        /** What a thing can lie on or hit. */
        const val WALLS = 7
        const val BOTTOM = 0
        const val LEFT = 1
        const val RIGHT = 2
        const val BACK = 3
        const val CLOTHES = 4
        const val FRONT = 5
        const val TOP = 6
        const val FAR = 1e6f

        /** From this far on a wall is felt, and so far into it nothing is pushed out, m: so a sole stands on all of its balls at once. */
        const val NEAR = 0.0005f
        const val SINKS = 0.0003f
    }
}
