package com.sleetweather.core.shaders.wardrobe

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Cloth as points that are held together, moved with extended position based dynamics (Macklin and others,
 * "XPBD", 2016) in small steps with one pass each ("Small Steps in Physics Simulation", 2019). So how stiff
 * it is follows from the numbers of its [Fabric] and neither from the number of passes nor from the frame rate.
 *
 * Meters, seconds and kilograms; x to the right, y down, z to the viewer. Arrays only, and nothing is
 * allocated once it is made. Built by [ClothMaker].
 */
internal class Cloth(
    val count: Int,
    /** Points of the hanger come after those of the cloth. */
    val all: Int,
    val links: Links,
    val bends: Bends,
    val pairs: Pairs,
    val ties: Ties,
    val tubes: Tubes,
    val layers: List<Layers>,
    /** Two ends of one strip that may lie across each other, or null. */
    val crossing: Crossing?,
    val rings: Rings,
    private val damping: Float,
    private val friction: Float,
    private val thickness: Float,
    /** What lies between the points and a wall: with a filling more than the cloth. */
    val padding: Float = thickness,
    private val tires: Float = 0.35f
) {
    val x = FloatArray(all)
    val y = FloatArray(all)
    val z = FloatArray(all)
    val vx = FloatArray(all)
    val vy = FloatArray(all)
    val vz = FloatArray(all)

    /** Where each point lies while the garment is flat on a table. */
    val flatX = FloatArray(count)
    val flatY = FloatArray(count)
    val flatZ = FloatArray(count)

    /** 1/kg, 0 for what cannot be moved. */
    val lightness = FloatArray(all)
    private val qx = FloatArray(all)
    private val qy = FloatArray(all)
    private val qz = FloatArray(all)

    /** Points kept near each other: from, to, length, and how much they give, m/N. Those that carry all the others, at the shoulders and under the arms, are looked at twice. */
    class Links(val a: IntArray, val b: IntArray, val length: FloatArray, val gives: FloatArray, val carries: IntArray) {
        // What stays the same in every small step, worked out once the weights are known
        val heavy = FloatArray(a.size)
        val heavyPushed = FloatArray(a.size)
        val soothes = FloatArray(a.size)
    }

    /** Three points in a row that want to be straight, the middle one [share] of the way from a to c. */
    class Bends(val a: IntArray, val b: IntArray, val c: IntArray, val share: FloatArray, val gives: FloatArray) {
        val ofA = FloatArray(a.size)
        val ofC = FloatArray(a.size)
        val per = FloatArray(a.size)
    }

    /** The front and the back of a garment: at least [gap] apart, so that they never pass through each other. */
    class Pairs(val front: IntArray, val back: IntArray, val gap: FloatArray, val right: IntArray, val left: IntArray, val down: IntArray, val up: IntArray) {
        val nx = FloatArray(front.size)
        val ny = FloatArray(front.size)
        val nz = FloatArray(front.size)
    }

    /** Opposite points of a sleeve or a leg, never closer than [gap]: so it stays a tube, however it is turned. */
    class Tubes(val a: IntArray, val b: IntArray, val gap: FloatArray)

    /**
     * Rows of points that run once around a body or a sleeve, ring [r] from [from] of r up to that of the next.
     * Each wants to hold as much room as the filling of the garment gives it, [full], m², and presses outwards
     * while it has less: a gas would, and wadding does. [gives] is how softly. What has been pressed for a while
     * takes its time to come back. [above] and [below] are its neighbors: the way from one to the other is
     * the way through it.
     */
    class Rings(val from: IntArray, val node: IntArray, val full: FloatArray, val gives: FloatArray, val above: IntArray, val below: IntArray) {
        val count get() = full.size
        val share = FloatArray(full.size) { 1f }
        val middleX = FloatArray(full.size)
        val middleY = FloatArray(full.size)
        val middleZ = FloatArray(full.size)
        val alongX = FloatArray(full.size)
        val alongY = FloatArray(full.size)
        val alongZ = FloatArray(full.size)

        /** The room of each as it was last looked at, m². */
        val room = FloatArray(full.size)
        private val longest = (0 until full.size).maxOfOrNull { from[it + 1] - from[it] } ?: 0
        val outX = FloatArray(longest)
        val outY = FloatArray(longest)
        val outZ = FloatArray(longest)
    }

    /**
     * Which cloth lies in front of which, once and for all: the points [over] stay [room] before the surface of
     * what is [under] them.
     */
    class Layers(val over: IntArray, val under: Relief, val room: Float)

    /**
     * Points that are never further from another than along the cloth: a long range attachment (Kim,
     * Chentanez and Müller, 2012). Without them a hanging garment would stretch by its own weight.
     */
    class Ties(val point: IntArray, val to: IntArray, val length: FloatArray)

    /**
     * Two legs that hang beside each other, row by row: the points once around each, [wide] for a row. The
     * innermost of both are looked for once a step and stay [gap] apart.
     */
    class Legs(val left: IntArray, val right: IntArray, val wide: Int, val gap: Float) {
        val a = IntArray(left.size / wide)
        val b = IntArray(left.size / wide)
        var nx = 1f
        var ny = 0f
        var nz = 0f
    }

    var legs: Legs? = null

    /** Where the walls are. The floor and the ceiling count for cloth too. */
    var left = -10f
    var right = 10f
    var top = -10f
    var bottom = 10f
    var back = -10f
    var front = 10f

    /** m/s² on everything. */
    var pullX = 0f
    var pullY = 9.81f
    var pullZ = 0f

    /** 1/s: more air for a cloth that is left alone, so that it comes to rest. */
    var calm = 0f

    var hanger: Hanger? = null

    /** The first and last point that a hanger can touch. */
    var nearHanger = IntArray(0)

    /** Points tied softly to places on the hanger. */
    var held: Held? = null

    /** Whether the hanger has it, or it is on its way. */
    var isHeld = true

    /** The fastest point of the last step, m/s. */
    var fastest = 0f
        private set

    /** And the speed of all of it, as the root of the mean square. */
    var liveliness = 0f
        private set

    class Held(val point: IntArray, val arm: IntArray, val along: FloatArray, val slack: FloatArray)

    /** Where the points are drawn to while the garment is being folded, and how strongly, 0 to 1. */
    var goal: Goal? = null
    var folding = 0f

    class Goal(points: Int) {
        val x = FloatArray(points)
        val y = FloatArray(points)
        val z = FloatArray(points)
    }

    private fun fold() {
        val goal = goal ?: return
        if (folding <= 0f) return
        val by = mixed(folding * folding * FOLDS, 0.5f, ramp(LAYS_ITSELF - 0.2f, 1f, folding))
        for (i in 0 until count) {
            x[i] += (goal.x[i] - x[i]) * by
            y[i] += (goal.y[i] - y[i]) * by
            z[i] += (goal.z[i] - z[i]) * by
        }
    }

    private var isWeighed = false

    /** Works out what depends on nothing but the weights and [SUB_S]. */
    private fun weigh() {
        isWeighed = true
        val dt = SUB_S
        val perDt2 = 1f / (dt * dt)
        for (k in links.a.indices) {
            val wi = lightness[links.a[k]]
            val wj = lightness[links.b[k]]
            links.heavy[k] = wi + wj + links.gives[k] * 1f * perDt2
            // Cloth that is pushed together folds between two points long before it resists
            links.heavyPushed[k] = wi + wj + links.gives[k] * PUSHED * perDt2
            links.soothes[k] = if (wi + wj == 0f) 0f else damping * 2f / (wi + wj)
        }
        for (k in bends.a.indices) {
            val t = bends.share[k]
            val s = 1f - t
            val wi = lightness[bends.a[k]] * s
            val wj = lightness[bends.c[k]] * t
            bends.ofA[k] = wi
            bends.ofC[k] = wj
            bends.per[k] = 1f / (wi * s + wj * t + lightness[bends.b[k]] + bends.gives[k] * perDt2)
        }
    }

    private val wasX = FloatArray(count)
    private val wasY = FloatArray(count)
    private val wasZ = FloatArray(count)

    fun step() {
        val goal = goal
        if (goal != null && folding >= 1f) {
            // Held at every point
            System.arraycopy(goal.x, 0, x, 0, count)
            System.arraycopy(goal.y, 0, y, 0, count)
            System.arraycopy(goal.z, 0, z, 0, count)
            rest()
            return
        }
        System.arraycopy(x, 0, wasX, 0, count)
        System.arraycopy(y, 0, wasY, 0, count)
        System.arraycopy(z, 0, wasZ, 0, count)
        if (!isWeighed) weigh()
        turnPairs()
        turnRings()
        for (l in layers) {
            l.under.ask(this, l.over)
            l.under.lay(this)
        }
        crossing?.look(this)
        faceLegs()
        repeat(SUBSTEPS) { substep(SUB_S) }
        // By how far it gets in all of the step: what only trembles in place stands still
        var most = 0f
        var sum = 0f
        for (i in 0 until count) {
            val s = square(x[i] - wasX[i]) + square(y[i] - wasY[i]) + square(z[i] - wasZ[i])
            sum += s
            if (s > most) most = s
        }
        fastest = sqrt(most) / STEP_S
        liveliness = sqrt(sum / count) / STEP_S
    }

    private fun substep(dt: Float) {
        val gx = pullX * dt
        val gy = pullY * dt
        val gz = pullZ * dt
        val x = x; val y = y; val z = z
        val vx = vx; val vy = vy; val vz = vz
        val qx = qx; val qy = qy; val qz = qz
        val lightness = lightness
        val tires = tires
        val calm = calm
        for (i in 0 until all) {
            qx[i] = x[i]
            qy[i] = y[i]
            qz[i] = z[i]
            if (lightness[i] == 0f) continue
            var a = vx[i] + gx
            var b = vy[i] + gy
            var c = vz[i] + gz
            val v2 = a * a + b * b + c * c
            // Air: a thin cloth is held back by it, a heavy one hardly
            var slow = 1f / (1f + (AIR * sqrt(v2) + tires + calm) * dt)
            if (v2 > MOST_SPEED * MOST_SPEED) slow *= MOST_SPEED / sqrt(v2)
            a *= slow
            b *= slow
            c *= slow
            x[i] += a * dt
            y[i] += b * dt
            z[i] += c * dt
        }
        hanger?.hold(this)
        hold()
        link()
        bend()
        fill(1f / (dt * dt))
        // What is drawn into its folded form has its layers from there
        if (folding < LAYS_ITSELF) {
            part()
            tube()
            for (l in layers) cover(l)
            crossing?.keep(this)
            partLegs()
        }
        tie()
        if (isHeld) hanger?.push(this)
        fold()
        wall()
        val per = 1f / dt
        for (i in 0 until all) {
            vx[i] = (x[i] - qx[i]) * per
            vy[i] = (y[i] - qy[i]) * per
            vz[i] = (z[i] - qz[i]) * per
        }
        soothe()
    }

    private fun link() {
        val x = x; val y = y; val z = z
        val lightness = lightness
        val a = links.a
        val b = links.b
        val length = links.length
        val heavy = links.heavy
        val pushed = links.heavyPushed
        val carries = links.carries
        for (n in 0 until a.size + carries.size) {
            val k = if (n < a.size) n else carries[n - a.size]
            val i = a[k]
            val j = b[k]
            val xi = x[i]
            val yi = y[i]
            val zi = z[i]
            val xj = x[j]
            val yj = y[j]
            val zj = z[j]
            val dx = xj - xi
            val dy = yj - yi
            val dz = zj - zi
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            val off = d - length[k]
            val s = off / (d * (if (off < 0f) pushed[k] else heavy[k]) + 1e-9f)
            val wi = lightness[i] * s
            val wj = lightness[j] * s
            x[i] = xi + dx * wi
            y[i] = yi + dy * wi
            z[i] = zi + dz * wi
            x[j] = xj - dx * wj
            y[j] = yj - dy * wj
            z[j] = zj - dz * wj
        }
    }

    private fun bend() {
        val x = x; val y = y; val z = z
        val lightness = lightness
        val a = bends.a
        val b = bends.b
        val c = bends.c
        val share = bends.share
        val ofA = bends.ofA
        val ofC = bends.ofC
        val pers = bends.per
        for (k in a.indices) {
            val i = a[k]
            val m = b[k]
            val j = c[k]
            val t = share[k]
            val s = 1f - t
            val wi = ofA[k]
            val wj = ofC[k]
            val wm = lightness[m]
            val per = pers[k]
            val xi = x[i]
            val yi = y[i]
            val zi = z[i]
            val xj = x[j]
            val yj = y[j]
            val zj = z[j]
            val xm = x[m]
            val ym = y[m]
            val zm = z[m]
            val cx = (xi * s + xj * t - xm) * per
            val cy = (yi * s + yj * t - ym) * per
            val cz = (zi * s + zj * t - zm) * per
            x[i] = xi - cx * wi
            y[i] = yi - cy * wi
            z[i] = zi - cz * wi
            x[j] = xj - cx * wj
            y[j] = yj - cy * wj
            z[j] = zj - cz * wj
            x[m] = xm + cx * wm
            y[m] = ym + cy * wm
            z[m] = zm + cz * wm
        }
    }

    /** Which way the front looks, once a step: it does not turn far in one. */
    private fun turnPairs() {
        val p = pairs
        for (k in p.front.indices) {
            val r = p.right[k]
            val l = p.left[k]
            val d = p.down[k]
            val u = p.up[k]
            val ax = x[r] - x[l]
            val ay = y[r] - y[l]
            val az = z[r] - z[l]
            val bx = x[d] - x[u]
            val by = y[d] - y[u]
            val bz = z[d] - z[u]
            val nx = ay * bz - az * by
            val ny = az * bx - ax * bz
            val nz = ax * by - ay * bx
            val n = sqrt(nx * nx + ny * ny + nz * nz)
            if (n < 1e-9f) continue
            p.nx[k] = nx / n
            p.ny[k] = ny / n
            p.nz[k] = nz / n
        }
    }

    /** Where the way through each ring goes, once a step, and what its filling has made of the time since the last. */
    private fun turnRings() {
        val g = rings
        for (r in 0 until g.count) {
            var sx = 0f
            var sy = 0f
            var sz = 0f
            for (k in g.from[r] until g.from[r + 1]) {
                val i = g.node[k]
                sx += x[i]
                sy += y[i]
                sz += z[i]
            }
            val per = 1f / (g.from[r + 1] - g.from[r])
            g.middleX[r] = sx * per
            g.middleY[r] = sy * per
            g.middleZ[r] = sz * per
        }
        for (r in 0 until g.count) {
            val a = g.above[r]
            val b = g.below[r]
            val dx = g.middleX[b] - g.middleX[a]
            val dy = g.middleY[b] - g.middleY[a]
            val dz = g.middleZ[b] - g.middleZ[a]
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 1e-6f) continue
            g.alongX[r] = dx / d
            g.alongY[r] = dy / d
            g.alongZ[r] = dz / d
            // Most of what it is pressed by stays for a while
            val to = 1f - KEEPS_PRESSED * (1f - g.room[r] / g.full[r]).coerceIn(0f, 1f)
            g.share[r] += (to - g.share[r]) * (if (to < g.share[r]) PRESSED_IN else COMES_BACK)
        }
    }

    /** The filling presses outwards wherever a ring has less room than it wants. */
    private fun fill(perDt2: Float) {
        val g = rings
        // Folded by hands it is pressed flat
        val there = 1f - folding
        if (g.count == 0 || there <= 0f) return
        val node = g.node
        val x = x; val y = y; val z = z
        val qx = qx; val qy = qy; val qz = qz
        val lightness = lightness
        val outX = g.outX; val outY = g.outY; val outZ = g.outZ
        for (r in 0 until g.count) {
            val from = g.from[r]
            val n = g.from[r + 1] - from
            // Twice the room, as a vector across the ring: around its first point, so nothing large is taken from something large
            var nx = 0f
            var ny = 0f
            var nz = 0f
            val first = node[from]
            val x0 = x[first]
            val y0 = y[first]
            val z0 = z[first]
            var ux = 0f
            var uy = 0f
            var uz = 0f
            for (k in 1 until n) {
                val p = node[from + k]
                val vx = x[p] - x0
                val vy = y[p] - y0
                val vz = z[p] - z0
                nx += uy * vz - uz * vy
                ny += uz * vx - ux * vz
                nz += ux * vy - uy * vx
                ux = vx
                uy = vy
                uz = vz
            }
            // The room grows across the ring itself. So it pushes and turns nothing as a whole: along any other way it
            // would, and clothes would swing for ever. Only one that lies flat or inside out has to be told where that is.
            val size = sqrt(nx * nx + ny * ny + nz * nz)
            var ax = g.alongX[r]
            var ay = g.alongY[r]
            var az = g.alongZ[r]
            val same = nx * ax + ny * ay + nz * az
            val area: Float
            if (same > 0.3f * size && size > 0.2f * g.full[r]) {
                ax = nx / size
                ay = ny / size
                az = nz / size
                area = size * 0.5f
            } else area = same * 0.5f
            g.room[r] = area
            val off = g.full[r] * g.share[r] * there - area
            if (off <= 0f) continue
            var sum = 0f
            var h = node[from + n - 1]
            var i = node[from]
            for (k in 0 until n) {
                val j = node[if (k + 1 < n) from + k + 1 else from]
                val dx = x[j] - x[h]
                val dy = y[j] - y[h]
                val dz = z[j] - z[h]
                // The room grows by this much for each meter that the point moves
                val ox = (dy * az - dz * ay) * 0.5f
                val oy = (dz * ax - dx * az) * 0.5f
                val oz = (dx * ay - dy * ax) * 0.5f
                outX[k] = ox
                outY[k] = oy
                outZ[k] = oz
                sum += lightness[i] * (ox * ox + oy * oy + oz * oz)
                h = i
                i = j
            }
            val s = off / (sum + g.gives[r] * perDt2)
            for (k in 0 until n) {
                val p = node[from + k]
                val w = lightness[p] * s
                val ox = outX[k] * w
                val oy = outY[k] * w
                val oz = outZ[k] * w
                x[p] += ox
                y[p] += oy
                z[p] += oz
                // Wadding is no spring: most of what pressed it is lost between its hairs
                qx[p] += ox * SWALLOWS
                qy[p] += oy * SWALLOWS
                qz[p] += oz * SWALLOWS
            }
        }
    }

    private fun part() {
        val p = pairs
        val x = x; val y = y; val z = z
        val qx = qx; val qy = qy; val qz = qz
        val lightness = lightness
        for (k in p.front.indices) {
            val i = p.front[k]
            val j = p.back[k]
            val nx = p.nx[k]
            val ny = p.ny[k]
            val nz = p.nz[k]
            val off = p.gap[k] - ((x[i] - x[j]) * nx + (y[i] - y[j]) * ny + (z[i] - z[j]) * nz)
            if (off <= 0f) continue
            val s = min(off * PARTS, MOST_PART) / (lightness[i] + lightness[j] + 1e-9f)
            val wi = lightness[i] * s
            val wj = lightness[j] * s
            x[i] += nx * wi
            y[i] += ny * wi
            z[i] += nz * wi
            x[j] -= nx * wj
            y[j] -= ny * wj
            z[j] -= nz * wj
            qx[i] += nx * wi * LAID
            qy[i] += ny * wi * LAID
            qz[i] += nz * wi * LAID
            qx[j] -= nx * wj * LAID
            qy[j] -= ny * wj * LAID
            qz[j] -= nz * wj * LAID
        }
    }

    private fun tube() {
        val x = x; val y = y; val z = z
        val qx = qx; val qy = qy; val qz = qz
        val lightness = lightness
        val a = tubes.a
        for (k in a.indices) {
            val i = a[k]
            val j = tubes.b[k]
            val dx = x[j] - x[i]
            val dy = y[j] - y[i]
            val dz = z[j] - z[i]
            val d2 = dx * dx + dy * dy + dz * dz
            val gap = tubes.gap[k]
            if (d2 >= gap * gap) continue
            val d = sqrt(d2) + 1e-6f
            val s = min((gap - d) * TUBES, MOST_PART) / (d * (lightness[i] + lightness[j]))
            val wi = lightness[i] * s
            val wj = lightness[j] * s
            x[i] -= dx * wi
            y[i] -= dy * wi
            z[i] -= dz * wi
            x[j] += dx * wj
            y[j] += dy * wj
            z[j] += dz * wj
            qx[i] -= dx * wi * LAID
            qy[i] -= dy * wi * LAID
            qz[i] -= dz * wi * LAID
            qx[j] += dx * wj * LAID
            qy[j] += dy * wj * LAID
            qz[j] += dz * wj * LAID
        }
    }

    private fun cover(l: Layers) {
        val gridX = l.under.gridX
        val gridY = l.under.gridY
        val nears = l.under.near
        val whos = l.under.who
        for (i in l.over) {
            val fx = x[i] - gridX
            val fy = y[i] - gridY
            if (fx < 0f || fy < 0f) continue
            // Between the middles of four cells, or it would jump from one to the next
            val u = fx * Relief.PER_CELL + 0.5f
            val v = fy * Relief.PER_CELL + 0.5f
            val c = u.toInt()
            val r = v.toInt()
            if (c > Relief.WIDE || r > Relief.HIGH) continue
            val s = u - c
            val t = v - r
            val at = (r - 1) * Relief.WIDE + c - 1
            var sum = 0f
            var share = 1f
            var under = -1
            if (c > 0 && r > 0 && c < Relief.WIDE && r < Relief.HIGH) {
                // Mostly all four are there, or none
                val a = nears[at]
                val b = nears[at + 1]
                val d = nears[at + Relief.WIDE]
                val e = nears[at + Relief.WIDE + 1]
                if (min(min(a, b), min(d, e)) > Relief.NOTHING) {
                    sum = (a * (1f - s) + b * s) * (1f - t) + (d * (1f - s) + e * s) * t
                    under = whos[at + (if (s > 0.5f) 1 else 0) + (if (t > 0.5f) Relief.WIDE else 0)]
                } else if (max(max(a, b), max(d, e)) == Relief.NOTHING) continue
            }
            if (under < 0) {
                share = 0f
                var most = 0f
                for (n in 0..3) {
                    val cc = c - 1 + (n and 1)
                    val rr = r - 1 + (n shr 1)
                    if (cc < 0 || rr < 0 || cc >= Relief.WIDE || rr >= Relief.HIGH) continue
                    val near = nears[rr * Relief.WIDE + cc]
                    if (near == Relief.NOTHING) continue
                    val w = (if (n and 1 == 0) 1f - s else s) * (if (n shr 1 == 0) 1f - t else t)
                    sum += near * w
                    share += w
                    if (w > most) {
                        most = w
                        under = whos[rr * Relief.WIDE + cc]
                    }
                }
            }
            if (share < 0.05f) continue
            val off = sum / share + l.room - z[i]
            if (off <= 0f) continue
            // Each gives way by its share of the weight. They are laid there and not thrown, and stop each other
            val by = min(off * COVERS, MOST_PART) / (lightness[i] + lightness[under] + 1e-9f)
            val up = by * lightness[i]
            val down = by * lightness[under]
            z[i] += up
            qz[i] = min(qz[i] + up, z[i])
            z[under] -= down
            qz[under] = max(qz[under] - down, z[under])
            // The cloth under it holds it back a little
            x[i] -= (x[i] - qx[i]) * CLINGS
            y[i] -= (y[i] - qy[i]) * CLINGS
        }
    }

    /** Moves a point by [by] to the viewer without giving it a speed. */
    fun lay(i: Int, by: Float) {
        z[i] += by
        qz[i] += by
    }

    /** From one leg to the other is along the hanger. */
    private fun faceLegs() {
        val l = legs ?: return
        val h = hanger ?: return
        val dx = x[h.tipR] - x[h.tipL]
        val dy = y[h.tipR] - y[h.tipL]
        val dz = z[h.tipR] - z[h.tipL]
        val per = 1f / sqrt(dx * dx + dy * dy + dz * dz + 1e-12f)
        val nx = dx * per
        val ny = dy * per
        val nz = dz * per
        l.nx = nx
        l.ny = ny
        l.nz = nz
        for (r in l.a.indices) {
            var most = -1e9f
            var least = 1e9f
            for (k in r * l.wide until (r + 1) * l.wide) {
                val i = l.left[k]
                val j = l.right[k]
                val s = x[i] * nx + y[i] * ny + z[i] * nz
                val t = x[j] * nx + y[j] * ny + z[j] * nz
                if (s > most) {
                    most = s
                    l.a[r] = i
                }
                if (t < least) {
                    least = t
                    l.b[r] = j
                }
            }
        }
    }

    private fun partLegs() {
        val l = legs ?: return
        if (folding > 0f) return
        for (r in l.a.indices) {
            val i = l.a[r]
            val j = l.b[r]
            val off = l.gap - ((x[j] - x[i]) * l.nx + (y[j] - y[i]) * l.ny + (z[j] - z[i]) * l.nz)
            if (off <= 0f) continue
            val s = min(off * TUBES, MOST_PART) / (lightness[i] + lightness[j])
            push(i, -s * lightness[i], l)
            push(j, s * lightness[j], l)
        }
    }

    private fun push(i: Int, by: Float, l: Legs) {
        x[i] += l.nx * by
        y[i] += l.ny * by
        z[i] += l.nz * by
        qx[i] += l.nx * by * LAID
        qy[i] += l.ny * by * LAID
        qz[i] += l.nz * by * LAID
    }

    private fun tie() {
        val x = x; val y = y; val z = z
        val ties = ties
        for (k in ties.point.indices) {
            val i = ties.point[k]
            val j = ties.to[k]
            val dx = x[i] - x[j]
            val dy = y[i] - y[j]
            val dz = z[i] - z[j]
            val d2 = dx * dx + dy * dy + dz * dz
            val most = ties.length[k]
            if (d2 <= most * most) continue
            val s = 1f - most / sqrt(d2)
            x[i] -= dx * s
            y[i] -= dy * s
            z[i] -= dz * s
        }
    }

    private fun hold() {
        val held = held ?: return
        if (!isHeld) return
        val hanger = hanger ?: return
        for (k in held.point.indices) hanger.tether(this, held.point[k], held.arm[k], held.along[k], held.slack[k])
    }

    private fun wall() {
        val x = x; val y = y; val z = z
        val t = padding
        val grip = friction
        for (i in 0 until count) {
            var off = left + t - x[i]
            if (off > 0f) { x[i] += off; rub(i, off * grip, 0) } else {
                off = x[i] - (right - t)
                if (off > 0f) { x[i] -= off; rub(i, off * grip, 0) }
            }
            off = back + t - z[i]
            if (off > 0f) { z[i] += off; rub(i, off * grip, 2) } else {
                off = z[i] - (front - t)
                if (off > 0f) { z[i] -= off; rub(i, off * grip, 2) }
            }
            off = y[i] - (bottom - t)
            if (off > 0f) { y[i] -= off; rub(i, off * grip, 1) } else {
                off = top + t - y[i]
                if (off > 0f) { y[i] += off; rub(i, off * grip, 1) }
            }
        }
        if (isHeld) hanger?.stoop(this)
    }

    /** Coulomb: what presses with [most] keeps a point back by no more than that. */
    private fun rub(i: Int, most: Float, axis: Int) {
        val dx = if (axis == 0) 0f else x[i] - qx[i]
        val dy = if (axis == 1) 0f else y[i] - qy[i]
        val dz = if (axis == 2) 0f else z[i] - qz[i]
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d < 1e-9f) return
        val s = min(1f, most / d)
        x[i] -= dx * s
        y[i] -= dy * s
        z[i] -= dz * s
    }

    /** As [rub], against something that has itself moved by [mx], [my], [mz], along the surface with the normal n. */
    fun rubAlong(i: Int, most: Float, nx: Float, ny: Float, nz: Float, mx: Float, my: Float, mz: Float) {
        var dx = x[i] - qx[i] - mx
        var dy = y[i] - qy[i] - my
        var dz = z[i] - qz[i] - mz
        val n = dx * nx + dy * ny + dz * nz
        dx -= n * nx
        dy -= n * ny
        dz -= n * nz
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d < 1e-9f) return
        val s = min(1f, most * friction / d)
        x[i] -= dx * s
        y[i] -= dy * s
        z[i] -= dz * s
    }

    fun movedX(i: Int) = x[i] - qx[i]
    fun movedY(i: Int) = y[i] - qy[i]
    fun movedZ(i: Int) = z[i] - qz[i]

    val thick get() = thickness

    /** Friction inside the cloth: neighbors share their speed. It slows ripples and leaves the swing alone. */
    private fun soothe() {
        val vx = vx; val vy = vy; val vz = vz
        val lightness = lightness
        val a = links.a
        val b = links.b
        val soothes = links.soothes
        for (k in a.indices) {
            val s = soothes[k]
            if (s == 0f) continue
            val i = a[k]
            val j = b[k]
            val wi = lightness[i]
            val wj = lightness[j]
            val ax = vx[i]
            val ay = vy[i]
            val az = vz[i]
            val bx = vx[j]
            val by = vy[j]
            val bz = vz[j]
            val dx = (bx - ax) * s
            val dy = (by - ay) * s
            val dz = (bz - az) * s
            vx[i] = ax + dx * wi
            vy[i] = ay + dy * wi
            vz[i] = az + dz * wi
            vx[j] = bx - dx * wj
            vy[j] = by - dy * wj
            vz[j] = bz - dz * wj
        }
    }

    /**
     * How much longer than they are the threads are, as a share: of all but the [worst] in a thousand. The
     * shortest, where a pattern narrows under an arm, count as if they were [USUAL] long: there a few
     * millimeters are half of the thread, and still a few millimeters. For tests.
     */
    fun stretched(worst: Int): Float {
        val all = ArrayList<Float>()
        for (k in links.a.indices) if (links.length[k] > SHORTEST) {
            val i = links.a[k]
            val j = links.b[k]
            all += sqrt(square(x[i] - x[j]) + square(y[i] - y[j]) + square(z[i] - z[j])).let { (it - links.length[k]) / max(links.length[k], USUAL) }
        }
        all.sort()
        return all[(all.size - 1) * (1000 - worst) / 1000]
    }

    /** The most any thread is longer than it is, as a share: for tests. */
    fun mostStretched(): Float {
        var most = 0f
        for (k in links.a.indices) {
            val i = links.a[k]
            val j = links.b[k]
            val d = sqrt((x[i] - x[j]) * (x[i] - x[j]) + (y[i] - y[j]) * (y[i] - y[j]) + (z[i] - z[j]) * (z[i] - z[j]))
            if (links.length[k] > SHORTEST) most = max(most, d / links.length[k] - 1f)
        }
        return most
    }

    /** Moves all of it, with its hanger. */
    fun carry(dx: Float, dy: Float, dz: Float) {
        for (i in 0 until all) {
            x[i] += dx
            y[i] += dy
            z[i] += dz
        }
    }

    fun rest() {
        vx.fill(0f)
        vy.fill(0f)
        vz.fill(0f)
    }

    companion object {
        const val STEP_S = 1f / 120f
        const val SUBSTEPS = 4
        const val SUB_S = STEP_S / SUBSTEPS

        /** Less than a shoulder of the hanger is thick in one small step, so nothing jumps through it. */
        const val MOST_SPEED = 5f
        private const val AIR = 0.9f

        /** What a filling that is pressed gives up at first, and the shares of the way in one step: pressed within a tenth of a second, back within one. */
        private const val KEEPS_PRESSED = 0.6f
        private const val SWALLOWS = 0.7f
        private const val PRESSED_IN = STEP_S / 0.12f
        private const val COMES_BACK = STEP_S / 0.9f
        private const val PUSHED = 6f

        /** Points that meet in a corner of a pattern are closer than this, and say nothing about how far cloth is stretched. */
        private const val SHORTEST = 0.008f
        private const val USUAL = 0.02f
        private const val PARTS = 0.6f

        /** Layers that are kept apart are laid where they belong and not thrown: this much of it gives no speed. */
        private const val LAID = 0.7f
        private const val FOLDS = 0.12f
        private const val LAYS_ITSELF = 0.85f
        private const val TUBES = 0.25f
        private const val COVERS = 0.3f
        private const val CLINGS = 0.03f

        /** What is on the wrong side comes back slowly and is not thrown out, m in one small step. */
        private const val MOST_PART = 0.0015f
    }
}

/**
 * A hanger on a peg: four points that keep their distances, so it swings and turns as one piece, and
 * whatever hangs on it pulls at it. Its two arms are round bars from the neck to the tips.
 */
internal class Hanger(private val first: Int, val radius: Float, private val halfWidth: Float, private val drop: Float, private val neck: Float) {
    val hook = first
    val stem = first + 1
    val tipL = first + 2
    val tipR = first + 3
    private val side = sqrt(halfWidth * halfWidth + drop * drop)
    private val far = sqrt(halfWidth * halfWidth + (drop + neck) * (drop + neck))

    fun place(cloth: Cloth, x: Float, y: Float, z: Float) {
        set(cloth, hook, x, y, z, 0f)
        set(cloth, stem, x, y + neck, z, 1f / STEM_KG)
        set(cloth, tipL, x - halfWidth, y + neck + drop, z, 1f / TIP_KG)
        set(cloth, tipR, x + halfWidth, y + neck + drop, z, 1f / TIP_KG)
    }

    private fun set(c: Cloth, i: Int, x: Float, y: Float, z: Float, lightness: Float) {
        c.x[i] = x
        c.y[i] = y
        c.z[i] = z
        c.lightness[i] = lightness
    }

    /** Keeps its form. */
    fun hold(c: Cloth) {
        repeat(3) {
            keep(c, hook, stem, neck)
            keep(c, hook, tipL, far)
            keep(c, hook, tipR, far)
            keep(c, stem, tipL, side)
            keep(c, stem, tipR, side)
            keep(c, tipL, tipR, 2f * halfWidth)
            stoop(c)
        }
        // The hook sits on its peg and does not like to turn: the shoulders face the viewer
        val turn = (c.z[tipL] - c.z[tipR]) * TURNS_BACK
        c.z[tipL] -= turn
        c.z[tipR] += turn
        // And it rubs there: by a part of how far it has turned in this step
        val spin = (c.movedZ(tipL) - c.movedZ(tipR)) * PEG_RUBS
        c.z[tipL] -= spin
        c.z[tipR] += spin
    }

    /** It meets nothing but the shelf above it, and that it does with its arms. */
    fun stoop(c: Cloth) {
        val most = c.top + c.padding + 2f * radius
        if (c.y[stem] < most) {
            // It turns about its peg and does not get shorter
            val dx = c.x[stem] - c.x[hook]
            val dz = c.z[stem] - c.z[hook]
            val down = most - c.y[hook]
            val aside = sqrt(max(0f, neck * neck - down * down) / (dx * dx + dz * dz + 1e-9f))
            c.x[stem] = c.x[hook] + dx * aside
            c.y[stem] = most
            c.z[stem] = c.z[hook] + dz * aside
        }
        if (c.y[tipL] < most) c.y[tipL] = most
        if (c.y[tipR] < most) c.y[tipR] = most
    }

    private fun keep(c: Cloth, i: Int, j: Int, length: Float) {
        val dx = c.x[j] - c.x[i]
        val dy = c.y[j] - c.y[i]
        val dz = c.z[j] - c.z[i]
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val s = (d - length) / (d * (c.lightness[i] + c.lightness[j]) + 1e-9f)
        val wi = c.lightness[i] * s
        val wj = c.lightness[j] * s
        c.x[i] += dx * wi
        c.y[i] += dy * wi
        c.z[i] += dz * wi
        c.x[j] -= dx * wj
        c.y[j] -= dy * wj
        c.z[j] -= dz * wj
    }

    /** Keeps the cloth out of the arms, and is pushed by it as much. */
    fun push(c: Cloth) {
        val near = c.nearHanger
        val most = radius + c.thick
        for (k in near.indices) {
            val i = near[k]
            val tip = if (c.x[i] < c.x[stem]) tipL else tipR
            val ax = c.x[stem]
            val ay = c.y[stem]
            val az = c.z[stem]
            val dx = c.x[tip] - ax
            val dy = c.y[tip] - ay
            val dz = c.z[tip] - az
            val px = c.x[i] - ax
            val py = c.y[i] - ay
            val pz = c.z[i] - az
            var t = (px * dx + py * dy + pz * dz) / (side * side)
            if (t < 0f) t = 0f else if (t > 1f) t = 1f
            val ex = px - dx * t
            val ey = py - dy * t
            val ez = pz - dz * t
            val d2 = ex * ex + ey * ey + ez * ez
            if (d2 >= most * most || d2 < 1e-12f) continue
            val d = sqrt(d2)
            val nx = ex / d
            val ny = ey / d
            val nz = ez / d
            shift(c, i, tip, t, nx, ny, nz, most - d)
            val s = 1f - t
            c.rubAlong(
                i, most - d, nx, ny, nz,
                c.movedX(stem) * s + c.movedX(tip) * t, c.movedY(stem) * s + c.movedY(tip) * t, c.movedZ(stem) * s + c.movedZ(tip) * t
            )
        }
    }

    /** Moves a point and the bar at t apart by [by] along n, each by its share of the weight. */
    private fun shift(c: Cloth, i: Int, tip: Int, t: Float, nx: Float, ny: Float, nz: Float, by: Float) {
        val s = 1f - t
        val wi = c.lightness[i]
        val ws = c.lightness[stem] * s
        val wt = c.lightness[tip] * t
        val f = by / (wi + ws * s + wt * t)
        c.x[i] += nx * wi * f
        c.y[i] += ny * wi * f
        c.z[i] += nz * wi * f
        c.x[stem] -= nx * ws * f
        c.y[stem] -= ny * ws * f
        c.z[stem] -= nz * ws * f
        c.x[tip] -= nx * wt * f
        c.y[tip] -= ny * wt * f
        c.z[tip] -= nz * wt * f
    }

    /** A point of the collar may slide by [slack] from its place on an arm, and no further: nothing ever falls off. */
    fun tether(c: Cloth, i: Int, arm: Int, along: Float, slack: Float) {
        val tip = if (arm < 0) tipL else tipR
        val ax = c.x[stem] + (c.x[tip] - c.x[stem]) * along
        val ay = c.y[stem] + (c.y[tip] - c.y[stem]) * along - radius
        val az = c.z[stem] + (c.z[tip] - c.z[stem]) * along
        val dx = ax - c.x[i]
        val dy = ay - c.y[i]
        val dz = az - c.z[i]
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d <= slack || d < 1e-9f) return
        shift(c, i, tip, along, dx / d, dy / d, dz / d, (d - slack) * TETHER)
    }

    companion object {
        const val POINTS = 4
        private const val STEM_KG = 0.08f
        private const val TIP_KG = 0.05f
        private const val TURNS_BACK = 0.002f
        private const val PEG_RUBS = 0.006f
        private const val TETHER = 0.5f
    }
}

internal fun square(x: Float) = x * x
internal fun mixed(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun ramp(from: Float, to: Float, x: Float): Float = ((x - from) / (to - from)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
internal fun ridge(x: Float, half: Float): Float = max(0f, 1f - abs(x) / half)
