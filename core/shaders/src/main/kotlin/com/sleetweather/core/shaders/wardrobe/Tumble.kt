package com.sleetweather.core.shaders.wardrobe

import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A thing that keeps its form and lies loose in the wardrobe. Where it can touch something it is made of
 * balls: [balls] has x, y, z and radius of each, in meters around the center of mass.
 */
internal class Loose(
    val solid: Solid,
    val balls: FloatArray,
    val kg: Float,
    /** Its length, height and width, for how hard it is to turn. */
    size: FloatArray,
    /** How much of its speed it keeps when it hits something: rubber some, wool nothing. */
    val bounce: Float,
    val grip: Float,
    /** Where it hangs from a peg, x, y and z from its center of mass, or null if it stands or lies free. */
    val hold: FloatArray? = null,
    /** What of it meets the shelf above the pole, as [balls]: a hat that swings up is wider there than where it touches the wall. */
    private val high: FloatArray = balls,
    /** How far below its middle the weight of its sole is, m: like a toy that rolls and always stands up again. */
    val sole: Float = 0f,
    /** It reaches down in front of all the clothes to the shoes, and has to stay out of them. */
    val isLong: Boolean = false,
    /** 1/s²: how fast the loop it hangs by turns it back for each radian. */
    val loop: Float = LOOP
) {
    /** The peg. */
    var pegX = 0f
    var pegY = 0f
    var pegZ = 0f

    /** Something else moves it now: it has no weight of its own. */
    var isCarried = false
    var x = 0f
    var y = 0f
    var z = 0f
    var vx = 0f
    var vy = 0f
    var vz = 0f

    /** How fast it turns, rad/s around the axes of the picture. */
    var wx = 0f
    var wy = 0f
    var wz = 0f

    /** Its rotation, row by row. */
    val turn = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    val lightness = 1f / kg

    /** Puts what is drawn where it is now. */
    fun follow() = solid.turn(turn, x, y, z)
    val ix = 12f / (kg * (size[1] * size[1] + size[2] * size[2]))
    val iy = 12f / (kg * (size[0] * size[0] + size[2] * size[2]))
    val iz = 12f / (kg * (size[0] * size[0] + size[1] * size[1]))

    /** The inverse of its inertia in the picture, xx xy xz yy yz zz. */
    val inertia = FloatArray(6)
    val at = FloatArray(balls.size)
    val highAt = if (high === balls) at else FloatArray(high.size)

    fun settle() {
        val m = turn
        inertia[0] = m[0] * m[0] * ix + m[1] * m[1] * iy + m[2] * m[2] * iz
        inertia[1] = m[0] * m[3] * ix + m[1] * m[4] * iy + m[2] * m[5] * iz
        inertia[2] = m[0] * m[6] * ix + m[1] * m[7] * iy + m[2] * m[8] * iz
        inertia[3] = m[3] * m[3] * ix + m[4] * m[4] * iy + m[5] * m[5] * iz
        inertia[4] = m[3] * m[6] * ix + m[4] * m[7] * iy + m[5] * m[8] * iz
        inertia[5] = m[6] * m[6] * ix + m[7] * m[7] * iy + m[8] * m[8] * iz
        put(balls, at)
        if (highAt !== at) put(high, highAt)
    }

    private fun put(balls: FloatArray, at: FloatArray) {
        val m = turn
        var k = 0
        while (k < balls.size) {
            val a = balls[k]
            val b = balls[k + 1]
            val c = balls[k + 2]
            at[k] = m[0] * a + m[1] * b + m[2] * c
            at[k + 1] = m[3] * a + m[4] * b + m[5] * c
            at[k + 2] = m[6] * a + m[7] * b + m[8] * c
            at[k + 3] = balls[k + 3]
            k += 4
        }
    }

    fun place(x: Float, y: Float, z: Float, how: FloatArray) {
        this.x = x
        this.y = y
        this.z = z
        how.copyInto(turn)
        settle()
    }

    /** From its peg to its middle, m. */
    val reach = hold?.let { sqrt(it[0] * it[0] + it[1] * it[1] + it[2] * it[2]) } ?: 0f

    val isFree get() = hold == null && !isCarried

    private var markX = 0f
    private var markY = 0f
    private var markZ = 0f
    private val markTurn = FloatArray(9)

    /** How fast it gets anywhere, turns included, m/s, as with [Cloth.liveliness]: what only trembles in place stands still. */
    var pace = 0f
        private set

    fun mark() {
        markX = x
        markY = y
        markZ = z
        turn.copyInto(markTurn)
    }

    fun measure(seconds: Float) {
        val dx = x - markX
        val dy = y - markY
        val dz = z - markZ
        var turned = 0f
        for (i in turn.indices) turned += square(turn[i] - markTurn[i])
        pace = (sqrt(dx * dx + dy * dy + dz * dz) + TURNS_M * sqrt(turned * 0.5f)) / seconds
    }

    val energy get() = 0.5f * kg * (vx * vx + vy * vy + vz * vz)

    companion object {
        /** A turn is seen by what is this far from the middle, m. */
        private const val TURNS_M = 0.1f

        /** The [loop] of something small. Its weight does some seventy. */
        const val LOOP = 9f
    }
}

/** Somebody who wants to know when things bump. [push] is the momentum, kg m/s, [speed] how fast they met, m/s. */
internal fun interface Bumped {
    fun bump(thing: Int, push: Float, speed: Float)
}

/**
 * Moves what lies loose between the walls: bodies with weight and inertia that slide, tip over, roll and
 * bump, solved contact by contact with impulses. In steps as short as those of the [Cloth].
 */
internal class Tumble(val things: List<Loose>) {
    var left = 0f
    var right = 1f
    var top = 0f
    var bottom = 1f
    var back = 0f
    var front = 0.3f

    /** Where the clothes end to the front, and where the part of the card with them ends: what is long goes no further. */
    var beforeClothes = 0f
    var besideWords = 1f

    /** m/s of the walls, for those that a finger moves. */
    var leftSpeed = 0f
    var rightSpeed = 0f
    var bottomSpeed = 0f
    var pullX = 0f
    var pullY = 9.81f
    var pullZ = 0f
    var bumped: Bumped? = null

    /** The clothes, which shoes that are thrown about fall onto. They never get behind them. */
    var relief: Relief? = null
        private set

    /** Looks where they are now, around the shoes. */
    fun look(relief: Relief, cloth: Cloth) {
        this.relief = relief
        relief.askNothing()
        for (b in things) if (b.isFree) relief.ask(b.x, b.y, ONE_THROW)
        relief.lay(cloth, cloth.rests)
    }

    /** 1/s: all of it moves the less for it, as the calm of a [Cloth]. */
    var calm = 0f

    private val standing = Standing(this)

    /** Things have found their place and only have to stay there, see [Standing]. */
    var stands = false
        set(value) {
            if (value && !field) standing.forget()
            field = value
        }

    private var lookedFor = 0

    fun step() {
        repeat(Cloth.SUBSTEPS) { substep(Cloth.SUB_S) }
        if (++lookedFor < Cloth.LOOKS) return
        lookedFor = 0
        for (b in things) {
            b.measure(Cloth.LOOKS * Cloth.STEP_S)
            b.mark()
        }
    }

    private fun substep(dt: Float) {
        for (b in things) {
            if (b.isCarried) continue
            b.vx += pullX * dt
            b.vy += pullY * dt
            b.vz += pullZ * dt
            b.wx *= SPIN
            b.wy *= SPIN
            b.wz *= SPIN
            // Wool on a peg is no pendulum of a clock, and a shoe that lies on cloth sinks into it and does not rock on it for ever
            val keeps = 1f - ((if (b.hold != null) HANGING_TIRES else 0f) + calm) * dt
            b.vx *= keeps
            b.vy *= keeps
            b.vz *= keeps
            b.wx *= keeps
            b.wy *= keeps
            b.wz *= keeps
            if (b.hold != null) straighten(b, dt) else if (b.sole != 0f) weigh(b, dt)
            if (stands) {
                if (b.hold != null) repeat(PASSES) { tire(b) }
                continue
            }
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.z += b.vz * dt
            rotate(b, b.wx * dt, b.wy * dt, b.wz * dt)
            b.settle()
        }
        if (stands) return standing.step(dt)
        for (n in things.indices) {
            val b = things[n]
            if (b.isCarried) continue
            val right = if (b.isLong) min(right, besideWords) else right
            val back = if (b.isLong) beforeClothes else back
            repeat(PASSES) { pass ->
                if (b.hold != null) {
                    tire(b)
                    hang(b, b.hold)
                }
                var k = 0
                while (k < b.at.size) {
                    val r = b.at[k + 3]
                    wall(b, n, b.at, k, bottom - (b.y + b.at[k + 1] + r), 0f, -1f, 0f, 0f, bottomSpeed, pass)
                    wall(b, n, b.at, k, b.x + b.at[k] - r - left, 1f, 0f, 0f, leftSpeed, 0f, pass)
                    wall(b, n, b.at, k, right - (b.x + b.at[k] + r), -1f, 0f, 0f, rightSpeed, 0f, pass)
                    wall(b, n, b.at, k, b.z + b.at[k + 2] - r - back, 0f, 0f, 1f, 0f, 0f, pass)
                    if (b.isFree) {
                        val soft = relief?.at(b.x + b.at[k], b.y + b.at[k + 1]) ?: Relief.NOTHING
                        val room = b.z + b.at[k + 2] - r - BEFORE_CLOTHES - soft
                        if (soft > back) wall(b, n, b.at, k, room, 0f, 0f, 1f, 0f, 0f, pass)
                    }
                    wall(b, n, b.at, k, front - (b.z + b.at[k + 2] + r), 0f, 0f, -1f, 0f, 0f, pass)
                    k += 4
                }
                k = 0
                val top = if (b.hold == null) top + BENEATH else top
                while (k < b.highAt.size) {
                    wall(b, n, b.highAt, k, b.y + b.highAt[k + 1] - b.highAt[k + 3] - top, 0f, 1f, 0f, 0f, 0f, pass)
                    k += 4
                }
            }
        }
        for (i in things.indices) for (j in i + 1 until things.size) if (meets(things[i], things[j])) meet(i, j)
    }

    /** Shoes meet each other, and what is long meets everything. */
    private fun meets(a: Loose, b: Loose) = a.isFree && b.isFree || (a.isLong || b.isLong) && !a.isCarried && !b.isCarried

    /** What hangs turns with a little friction, and rather swings than spins. */
    private fun tire(b: Loose) {
        val m = b.turn
        b.wx *= PEG
        b.wz *= PEG
        // The loop is a band and wants to face the viewer
        if (!b.isLong) b.wy = b.wy * PEG_SPIN - m[2] * FACES else {
            // A crook holds on to the pole. Turned around itself, a long one would get caught behind a boot
            val by = -m[2] * CROOK_FACES - (b.wx * m[1] + b.wy * m[4] + b.wz * m[7])
            b.wx += m[1] * by
            b.wy += m[4] * by
            b.wz += m[7] * by
        }
    }

    /** Keeps what hangs on its peg: a joint. */
    fun hang(b: Loose, hold: FloatArray) {
        val m = b.turn
        val rx = m[0] * hold[0] + m[1] * hold[1] + m[2] * hold[2]
        val ry = m[3] * hold[0] + m[4] * hold[1] + m[5] * hold[2]
        val rz = m[6] * hold[0] + m[7] * hold[1] + m[8] * hold[2]
        for (axis in 0..2) {
            val nx = if (axis == 0) 1f else 0f
            val ny = if (axis == 1) 1f else 0f
            val nz = if (axis == 2) 1f else 0f
            val u = when (axis) {
                0 -> b.vx + b.wy * rz - b.wz * ry
                1 -> b.vy + b.wz * rx - b.wx * rz
                else -> b.vz + b.wx * ry - b.wy * rx
            }
            val off = when (axis) { 0 -> b.pegX - b.x - rx; 1 -> b.pegY - b.y - ry; else -> b.pegZ - b.z - rz }
            val j = (off * PEG_PULL - u) / (b.lightness + spin(b, rx, ry, rz, nx, ny, nz))
            push(b, rx, ry, rz, nx * j, ny * j, nz * j)
        }
    }

    /**
     * The loop it hangs by is short and stiff and sewn on straight, so it turns what hangs on it down again,
     * also where the phone lies nearly flat and hardly anything pulls. A little against its weight, but it never tires.
     */
    private fun straighten(b: Loose, dt: Float) {
        val m = b.turn
        var x = m[5] - m[7]
        var y = m[6] - m[2]
        var z = m[1] - m[3]
        val l = sqrt(x * x + y * y + z * z)
        val angle = acos(((m[0] + m[4] + m[8] - 1f) / 2f).coerceIn(-1f, 1f))
        if (l < 1e-3f) {
            if (angle < 1f) return
            // Upside down it could go either way
            x = 0f; y = 0f; z = 1f
        } else {
            x /= l; y /= l; z /= l
        }
        val by = angle * b.loop * dt
        b.wx += x * by
        b.wy += y * by
        b.wz += z * by
    }

    /** What pulls at a heavy sole turns the shoe onto it. */
    private fun weigh(b: Loose, dt: Float) {
        val m = b.turn
        val f = b.kg * b.sole * dt
        val x = m[1] * f
        val y = m[4] * f
        val z = m[7] * f
        val i = b.inertia
        val cx = y * pullZ - z * pullY
        val cy = z * pullX - x * pullZ
        val cz = x * pullY - y * pullX
        b.wx += i[0] * cx + i[1] * cy + i[2] * cz
        b.wy += i[1] * cx + i[3] * cy + i[4] * cz
        b.wz += i[2] * cx + i[4] * cy + i[5] * cz
    }

    /** No shoe is upside down any more. They get up by the weight of their soles, and slowly where they lean on each other. */
    val isUp: Boolean
        get() = things.all { it.sole == 0f || it.isCarried || it.turn[1] * pullX + it.turn[4] * pullY + it.turn[7] * pullZ > -ON_ITS_SIDE * Room.G }

    /** Everything on a peg hangs from it, down the picture or wherever it is pulled, and does not lie across or over it. */
    val hangs: Boolean
        get() = things.all { it.hold == null || it.isCarried || max(it.y - it.pegY, ((it.x - it.pegX) * pullX + (it.y - it.pegY) * pullY + (it.z - it.pegZ) * pullZ) / Room.G) > HANGS * it.reach }

    private fun wall(b: Loose, n: Int, at: FloatArray, k: Int, room: Float, nx: Float, ny: Float, nz: Float, speedX: Float, speedY: Float, pass: Int) {
        if (room > 0f) return
        val r = at[k + 3]
        val rx = at[k] - nx * r
        val ry = at[k + 1] - ny * r
        val rz = at[k + 2] - nz * r
        val ux = b.vx + b.wy * rz - b.wz * ry - speedX
        val uy = b.vy + b.wz * rx - b.wx * rz - speedY
        val uz = b.vz + b.wx * ry - b.wy * rx
        val un = ux * nx + uy * ny + uz * nz
        if (un < 0f) {
            val hits = if (un < -QUIET) b.bounce else 0f
            val j = -(1f + hits) * un / (b.lightness + spin(b, rx, ry, rz, nx, ny, nz))
            push(b, rx, ry, rz, nx * j, ny * j, nz * j)
            if (pass == 0 && un < -QUIET) bumped?.bump(n, j, -un)
            // Along the wall it is held back by no more than its grip times what presses
            var tx = ux - un * nx
            var ty = uy - un * ny
            var tz = uz - un * nz
            val t = sqrt(tx * tx + ty * ty + tz * tz)
            if (t > 1e-5f) {
                tx /= t; ty /= t; tz /= t
                val f = -min(t / (b.lightness + spin(b, rx, ry, rz, tx, ty, tz)), b.grip * j)
                push(b, rx, ry, rz, tx * f, ty * f, tz * f)
            }
        }
        // Out of the wall again, gently
        val by = min(-room, 0.004f) * OUT
        b.x += nx * by
        b.y += ny * by
        b.z += nz * by
    }

    private fun meet(i: Int, j: Int) {
        val a = things[i]
        val b = things[j]
        // Two on the pole keep their order, or gloves would swing past an umbrella and get caught on its other side
        val areBeside = a.hold != null && b.hold != null
        val side = if (a.pegX < b.pegX) 1f else -1f
        var k = 0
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
                val d2 = dx * dx + dy * dy + dz * dz
                if (areBeside) {
                    // How far one is into the side of the other, however far before or behind it
                    val deep = if (dy * dy < most * most) sqrt(most * most - dy * dy) - dx * side else 0f
                    if (deep > 0f) contact(a, b, i, k, l, side, 0f, 0f, deep)
                } else if (d2 < most * most && d2 > 1e-10f) {
                    val d = sqrt(d2)
                    contact(a, b, i, k, l, dx / d, dy / d, dz / d, most - d)
                }
                l += 4
            }
            k += 4
        }
    }

    /**
     * A shoe gives nothing to the umbrella, or the two could hold each other up between the walls: the shoe falls
     * as if it were alone, and the umbrella swings out of its way.
     */
    private fun contact(a: Loose, b: Loose, i: Int, k: Int, l: Int, nx: Float, ny: Float, nz: Float, deep: Float) {
        val givesA = if (a.isFree && !b.isFree) 0f else 1f
        val givesB = if (b.isFree && !a.isFree) 0f else 1f
        val la = a.lightness * givesA
        val lb = b.lightness * givesB
        val ra = a.at[k + 3]
        val rb = b.at[l + 3]
        val ax = a.at[k] + nx * ra
        val ay = a.at[k + 1] + ny * ra
        val az = a.at[k + 2] + nz * ra
        val bx = b.at[l] - nx * rb
        val by = b.at[l + 1] - ny * rb
        val bz = b.at[l + 2] - nz * rb
        val ux = b.vx + b.wy * bz - b.wz * by - (a.vx + a.wy * az - a.wz * ay)
        val uy = b.vy + b.wz * bx - b.wx * bz - (a.vy + a.wz * ax - a.wx * az)
        val uz = b.vz + b.wx * by - b.wy * bx - (a.vz + a.wx * ay - a.wy * ax)
        val un = ux * nx + uy * ny + uz * nz
        if (un < 0f) {
            val hits = if (un < -QUIET) (a.bounce + b.bounce) / 2f else 0f
            val j = -(1f + hits) * un / (la + lb + givesA * spin(a, ax, ay, az, nx, ny, nz) + givesB * spin(b, bx, by, bz, nx, ny, nz))
            if (givesB > 0f) push(b, bx, by, bz, nx * j, ny * j, nz * j)
            if (givesA > 0f) push(a, ax, ay, az, -nx * j, -ny * j, -nz * j)
            if (un < -QUIET) bumped?.bump(i, j, -un)
            var tx = ux - un * nx
            var ty = uy - un * ny
            var tz = uz - un * nz
            val t = sqrt(tx * tx + ty * ty + tz * tz)
            if (t > 1e-5f) {
                tx /= t; ty /= t; tz /= t
                val f = -min(t / (la + lb + givesA * spin(a, ax, ay, az, tx, ty, tz) + givesB * spin(b, bx, by, bz, tx, ty, tz)), min(a.grip, b.grip) * j)
                if (givesB > 0f) push(b, bx, by, bz, tx * f, ty * f, tz * f)
                if (givesA > 0f) push(a, ax, ay, az, -tx * f, -ty * f, -tz * f)
            }
        }
        val out = min(deep, 0.004f) * OUT / (la + lb)
        a.x -= nx * out * la
        a.y -= ny * out * la
        a.z -= nz * out * la
        b.x += nx * out * lb
        b.y += ny * out * lb
        b.z += nz * out * lb
    }

    /** How much of a push along n at r goes into turning. */
    fun spin(b: Loose, rx: Float, ry: Float, rz: Float, nx: Float, ny: Float, nz: Float): Float {
        val cx = ry * nz - rz * ny
        val cy = rz * nx - rx * nz
        val cz = rx * ny - ry * nx
        val i = b.inertia
        val dx = i[0] * cx + i[1] * cy + i[2] * cz
        val dy = i[1] * cx + i[3] * cy + i[4] * cz
        val dz = i[2] * cx + i[4] * cy + i[5] * cz
        return dx * cx + dy * cy + dz * cz
    }

    fun push(b: Loose, rx: Float, ry: Float, rz: Float, jx: Float, jy: Float, jz: Float) {
        b.vx += jx * b.lightness
        b.vy += jy * b.lightness
        b.vz += jz * b.lightness
        val cx = ry * jz - rz * jy
        val cy = rz * jx - rx * jz
        val cz = rx * jy - ry * jx
        val i = b.inertia
        b.wx += i[0] * cx + i[1] * cy + i[2] * cz
        b.wy += i[1] * cx + i[3] * cy + i[4] * cz
        b.wz += i[2] * cx + i[4] * cy + i[5] * cz
    }

    fun rotate(b: Loose, x: Float, y: Float, z: Float) {
        val m = b.turn
        for (c in 0..2) {
            val p = m[c]
            val q = m[c + 3]
            val r = m[c + 6]
            m[c] = p + y * r - z * q
            m[c + 3] = q + z * p - x * r
            m[c + 6] = r + x * q - y * p
        }
        // Square again: many small turns bend it a little
        var l = 1f / sqrt(m[0] * m[0] + m[3] * m[3] + m[6] * m[6])
        m[0] *= l; m[3] *= l; m[6] *= l
        val d = m[0] * m[1] + m[3] * m[4] + m[6] * m[7]
        m[1] -= d * m[0]; m[4] -= d * m[3]; m[7] -= d * m[6]
        l = 1f / sqrt(m[1] * m[1] + m[4] * m[4] + m[7] * m[7])
        m[1] *= l; m[4] *= l; m[7] *= l
        m[2] = m[3] * m[7] - m[6] * m[4]
        m[5] = m[6] * m[1] - m[0] * m[7]
        m[8] = m[0] * m[4] - m[3] * m[1]
    }

    /** The speed of the fastest thing, turning included, m/s. */
    val fastest: Float
        get() {
            var most = 0f
            for (b in things) if (!b.isCarried) most = max(most, b.pace)
            return most
        }

    fun rest() {
        for (b in things) {
            b.vx = 0f; b.vy = 0f; b.vz = 0f
            b.wx = 0f; b.wy = 0f; b.wz = 0f
        }
    }

    companion object {
        private const val PASSES = 2
        private const val SPIN = 0.9985f

        /** Of its turning, what hangs keeps this much in each pass. */
        private const val PEG = 0.9985f
        private const val PEG_SPIN = 0.99f
        private const val FACES = 0.010f

        /** 1/s: how fast a crook comes back to where it faces the viewer. */
        private const val CROOK_FACES = 8f

        /** As the sine of an angle: a shoe that lies on its side is turned a little further than that by its laces. */
        private const val ON_ITS_SIDE = 0.05f

        /** So much of the way from its peg is down at least, or it does not hang. */
        private const val HANGS = 0.7f

        /** 1/s: how much of its swing something on a peg loses. */
        private const val HANGING_TIRES = 0.7f

        /** 1/s: how fast it is drawn back to its peg. */
        private const val PEG_PULL = 60f
        const val OUT = 0.3f

        /** Shoes are larger than the balls they are made of, and stay so much lower below the shelf, m. */
        const val BENEATH = 0.02f

        /** Half of a boot and as far as it can fly in one picture, m. */
        private const val ONE_THROW = 0.30f

        /** And so much further before the clothes. */
        const val BEFORE_CLOTHES = 0.010f

        /** m/s: slower than this it is laid down and does not hit. */
        const val QUIET = 0.12f
    }
}
