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
        /** All of them and then those that carry once more: their numbers in the order in which they pull, and so many of them in pairs. */
        val pulls: IntArray
        val paired: Int

        init {
            val all = a.indices.toList().toIntArray() + carries
            val pairing = Pairing.of(IntArray(all.size) { a[all[it]] }, IntArray(all.size) { b[all[it]] })
            pulls = IntArray(all.size) { all[pairing.order[it]] }
            paired = pairing.paired
        }

        val pullA = IntArray(pulls.size) { a[pulls[it]] }
        val pullB = IntArray(pulls.size) { b[pulls[it]] }
        val pullLength = FloatArray(pulls.size) { length[pulls[it]] }

        // What stays the same in every small step, worked out once the weights are known. The first two in that order
        val heavy = FloatArray(pulls.size)
        val heavyPushed = FloatArray(pulls.size)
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

    /** 1/s: more air for a cloth that is left alone, so that it comes to rest, up to [CALM]. */
    var calm = 0f

    /**
     * From 0 while it is moved to 1 once it has been left alone. What keeps cloth apart as it swings is rough and gives
     * it a little push in every step. Nobody sees that in a swing, but what should lie still would tremble for ever.
     * So at rest nothing takes more than it gives.
     */
    var rests = 0f

    /** From 0 to 1, later still: its threads hold on to each other. An end that is folded over has to fall open before. */
    var sticks = 0f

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
            links.soothes[k] = if (wi + wj == 0f) 0f else damping * 2f / (wi + wj)
        }
        for (n in links.pulls.indices) {
            val both = lightness[links.pullA[n]] + lightness[links.pullB[n]]
            val gives = links.gives[links.pulls[n]]
            links.heavy[n] = both + gives * 1f * perDt2
            // Cloth that is pushed together folds between two points long before it resists
            links.heavyPushed[n] = both + gives * PUSHED * perDt2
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
    private var lookedFor = 0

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
        if (!isWeighed) weigh()
        turnPairs()
        turnRings()
        for (l in layers) {
            l.under.ask(this, l.over)
            l.under.lay(this, rests)
        }
        crossing?.look(this)
        faceLegs()
        repeat(SUBSTEPS) { substep(SUB_S) }
        if (++lookedFor >= LOOKS) look()
    }

    /** By how far it has got since it was looked at last: what only trembles in place stands still, however fast it does. */
    private fun look() {
        lookedFor = 0
        var most = 0f
        var sum = 0f
        for (i in 0 until count) {
            val s = square(x[i] - wasX[i]) + square(y[i] - wasY[i]) + square(z[i] - wasZ[i])
            sum += s
            if (s > most) most = s
        }
        fastest = sqrt(most) / (LOOKS * STEP_S)
        liveliness = sqrt(sum / count) / (LOOKS * STEP_S)
        System.arraycopy(x, 0, wasX, 0, count)
        System.arraycopy(y, 0, wasY, 0, count)
        System.arraycopy(z, 0, wasZ, 0, count)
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
        if (sticks > 0f) stick(sticks * THREADS_RUB * dt * dt)
        wall()
        val per = 1f / dt
        for (i in 0 until all) {
            vx[i] = (x[i] - qx[i]) * per
            vy[i] = (y[i] - qy[i]) * per
            vz[i] = (z[i] - qz[i]) * per
        }
        soothe()
    }

    /**
     * Two threads at a time, which have no point in common ([Pairing]): most of the time goes into roots and quotients, and
     * a processor works at those of both at once.
     */
    private fun link() {
        val x = x; val y = y; val z = z
        val lightness = lightness
        val a = links.pullA
        val b = links.pullB
        val length = links.pullLength
        val heavy = links.heavy
        val pushed = links.heavyPushed
        val paired = links.paired
        var n = 0
        while (n < paired) {
            val i = a[n]
            val j = b[n]
            val k = a[n + 1]
            val l = b[n + 1]
            val xi = x[i]
            val yi = y[i]
            val zi = z[i]
            val dx = x[j] - xi
            val dy = y[j] - yi
            val dz = z[j] - zi
            val xk = x[k]
            val yk = y[k]
            val zk = z[k]
            val ex = x[l] - xk
            val ey = y[l] - yk
            val ez = z[l] - zk
            val d2 = dx * dx + dy * dy + dz * dz
            val e2 = ex * ex + ey * ey + ez * ez
            val d = sqrt(d2)
            val e = sqrt(e2)
            val offD = d - length[n]
            val offE = e - length[n + 1]
            // Both are read before one is taken: nobody can foresee which, and a wrong guess of the processor costs more
            val drawnD = heavy[n]
            val squeezedD = pushed[n]
            val drawnE = heavy[n + 1]
            val squeezedE = pushed[n + 1]
            val s = offD / (d * (if (offD < 0f) squeezedD else drawnD) + 1e-9f)
            val t = offE / (e * (if (offE < 0f) squeezedE else drawnE) + 1e-9f)
            val wi = lightness[i] * s
            val wj = lightness[j] * s
            val wk = lightness[k] * t
            val wl = lightness[l] * t
            x[i] = xi + dx * wi
            y[i] = yi + dy * wi
            z[i] = zi + dz * wi
            x[j] -= dx * wj
            y[j] -= dy * wj
            z[j] -= dz * wj
            x[k] = xk + ex * wk
            y[k] = yk + ey * wk
            z[k] = zk + ez * wk
            x[l] -= ex * wl
            y[l] -= ey * wl
            z[l] -= ez * wl
            n += 2
        }
        for (k in paired until a.size) link(a[k], b[k], length[k], heavy[k], pushed[k])
    }

    private fun link(i: Int, j: Int, length: Float, drawn: Float, squeezed: Float) {
        val dx = x[j] - x[i]
        val dy = y[j] - y[i]
        val dz = z[j] - z[i]
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val off = d - length
        val s = off / (d * (if (off < 0f) squeezed else drawn) + 1e-9f)
        val wi = lightness[i] * s
        val wj = lightness[j] * s
        x[i] += dx * wi
        y[i] += dy * wi
        z[i] += dz * wi
        x[j] -= dx * wj
        y[j] -= dy * wj
        z[j] -= dz * wj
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
            if (rests == 0f) {
                p.nx[k] = nx / n
                p.ny[k] = ny / n
                p.nz[k] = nz / n
                continue
            }
            val tx = nx / n - p.nx[k]
            val ty = ny / n - p.ny[k]
            val tz = nz / n - p.nz[k]
            val away = sqrt(tx * tx + ty * ty + tz * tz)
            // What pushes along a way that trembles with the cloth keeps it trembling for ever. So at rest it hardly follows by less than this
            val share = mixed(1f, max(TURNS_BY, 1f - TREMBLES / (away + 1e-9f)), rests)
            val mx = p.nx[k] + tx * share
            val my = p.ny[k] + ty * share
            val mz = p.nz[k] + tz * share
            val ml = sqrt(mx * mx + my * my + mz * mz)
            if (ml < 1e-3f) continue
            p.nx[k] = mx / ml
            p.ny[k] = my / ml
            p.nz[k] = mz / ml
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
            var grows = 0f
            if (rests > 0f) for (k in 0 until n) {
                val p = node[from + k]
                grows += outX[k] * (x[p] - qx[p]) + outY[k] * (y[p] - qy[p]) + outZ[k] * (z[p] - qz[p])
            }
            // Wadding is no spring: most of what it would throw back is lost between its hairs. What only holds its own has nothing to lose
            val more = s * sum
            val lost = (if (rests > 0f) mixed(1f, ((grows + more) / more).coerceIn(0f, 1f), rests) else 1f) * SWALLOWS
            for (k in 0 until n) {
                val p = node[from + k]
                val w = lightness[p] * s
                val ox = outX[k] * w
                val oy = outY[k] * w
                val oz = outZ[k] * w
                x[p] += ox
                y[p] += oy
                z[p] += oz
                qx[p] += ox * lost
                qy[p] += oy * lost
                qz[p] += oz * lost
            }
        }
    }

    /** The most that two layers are moved apart in one small step, m. */
    private val mostApart get() = mixed(MOST_PART, CARRIES, rests)

    private fun part() {
        val most = mostApart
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
            // Once one is through the other it is brought back by more, the deeper the more
            val through = off - p.gap[k]
            val s = min(off * PARTS, if (through > 0f) min(MOST_PART, most + through * BRINGS_BACK) else most) / (lightness[i] + lightness[j] + 1e-9f)
            val wi = lightness[i] * s
            val wj = lightness[j] * s
            x[i] += nx * wi
            y[i] += ny * wi
            z[i] += nz * wi
            x[j] -= nx * wj
            y[j] -= ny * wj
            z[j] -= nz * wj
            // It stops what goes on into the other side, and throws nothing out again
            val apart = (x[i] - qx[i] - x[j] + qx[j]) * nx + (y[i] - qy[i] - y[j] + qy[j]) * ny + (z[i] - qz[i] - z[j] + qz[j]) * nz
            // Two points that are held move nowhere
            if (wi + wj == 0f) continue
            val laid = mixed(LAID, (min(apart, wi + wj) / (wi + wj)).coerceAtLeast(0f), rests)
            qx[i] += nx * wi * laid
            qy[i] += ny * wi * laid
            qz[i] += nz * wi * laid
            qx[j] -= nx * wj * laid
            qy[j] -= ny * wj * laid
            qz[j] -= nz * wj * laid
        }
    }

    private fun tube() {
        val most = mostApart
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
            val s = min((gap - d) * TUBES, most) / (d * (lightness[i] + lightness[j]))
            val wi = lightness[i] * s
            val wj = lightness[j] * s
            x[i] -= dx * wi
            y[i] -= dy * wi
            z[i] -= dz * wi
            x[j] += dx * wj
            y[j] += dy * wj
            z[j] += dz * wj
            val apart = ((x[j] - qx[j] - x[i] + qx[i]) * dx + (y[j] - qy[j] - y[i] + qy[i]) * dy + (z[j] - qz[j] - z[i] + qz[i]) * dz) / (d * d)
            // Two points that are held move nowhere
            if (wi + wj == 0f) continue
            val laid = mixed(LAID, (min(apart, wi + wj) / (wi + wj)).coerceAtLeast(0f), rests)
            qx[i] -= dx * wi * laid
            qy[i] -= dy * wi * laid
            qz[i] -= dz * wi * laid
            qx[j] += dx * wj * laid
            qy[j] += dy * wj * laid
            qz[j] += dz * wj * laid
        }
    }

    /** Keeps what lies on another cloth before it, and the other gives way by its share of the weight. */
    private fun cover(l: Layers) {
        if (rests < 1f) coverRoughly(l, 1f - rests)
        if (rests > 0f) coverFinely(l, rests)
    }

    /** For clothes that are swung about: straight to the viewer, and by the nearest of all that is around, so nothing gets into the other. */
    private fun coverRoughly(l: Layers, strong: Float) {
        val gridX = l.under.gridX
        val gridY = l.under.gridY
        val nears = l.under.rough.near
        val whos = l.under.rough.who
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
            val by = min(off * COVERS * strong, MOST_PART) / (lightness[i] + lightness[under] + 1e-9f)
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

    /**
     * The same for clothes at rest: on the surface as it is, and along its slope, as anything lies that lies on
     * something. Straight to the viewer a sleeve would be lifted for nothing and glide down again, round and round.
     * It takes the speed into the cloth and gives none.
     */
    private fun coverFinely(l: Layers, strong: Float) {
        val most = mostApart
        val x = x; val y = y; val z = z
        val qx = qx; val qy = qy; val qz = qz
        val gridX = l.under.gridX
        val gridY = l.under.gridY
        val nears = l.under.fine.near
        val whos = l.under.fine.who
        for (i in l.over) {
            val u = (x[i] - gridX) * Relief.PER_CELL + 0.5f
            val v = (y[i] - gridY) * Relief.PER_CELL + 0.5f
            if (u < 1f || v < 1f || u >= Relief.WIDE || v >= Relief.HIGH) continue
            val c = u.toInt()
            val r = v.toInt()
            val s = u - c
            val t = v - r
            val at = (r - 1) * Relief.WIDE + c - 1
            var a = nears[at]
            var b = nears[at + 1]
            var d = nears[at + Relief.WIDE]
            var e = nears[at + Relief.WIDE + 1]
            if (a == Relief.NOTHING || b == Relief.NOTHING || d == Relief.NOTHING || e == Relief.NOTHING) {
                // Beyond its edge the surface falls away: whatever lies on it there slides off and is not held up by nothing
                var sum = 0f
                var all = 0
                if (a != Relief.NOTHING) { sum += a; all++ }
                if (b != Relief.NOTHING) { sum += b; all++ }
                if (d != Relief.NOTHING) { sum += d; all++ }
                if (e != Relief.NOTHING) { sum += e; all++ }
                if (all == 0) continue
                val deep = sum / all - ENDS_DEEP
                if (a == Relief.NOTHING) a = deep
                if (b == Relief.NOTHING) b = deep
                if (d == Relief.NOTHING) d = deep
                if (e == Relief.NOTHING) e = deep
            }
            val above = a + (b - a) * s
            val below = d + (e - d) * s
            var off = above + (below - above) * t + l.room - z[i]
            var nx = -((b - a) * (1f - t) + (e - d) * t) * Relief.PER_CELL
            var ny = -(below - above) * Relief.PER_CELL
            val steep = nx * nx + ny * ny
            if (steep > STEEPEST * STEEPEST) {
                val less = STEEPEST / sqrt(steep)
                nx *= less
                ny *= less
            }
            val long = 1f + nx * nx + ny * ny
            val wa = (1f - s) * (1f - t)
            val wb = s * (1f - t)
            val wd = (1f - s) * t
            val we = s * t
            val ia = whos[at]
            val ib = whos[at + 1]
            val id = whos[at + Relief.WIDE]
            val ie = whos[at + Relief.WIDE + 1]
            val under = l.under
            // It has moved since it was written down
            if (nears[at] != Relief.NOTHING) off += wa * ((x[ia] - under.wasX[ia]) * nx + (y[ia] - under.wasY[ia]) * ny + z[ia] - under.was[ia])
            if (nears[at + 1] != Relief.NOTHING) off += wb * ((x[ib] - under.wasX[ib]) * nx + (y[ib] - under.wasY[ib]) * ny + z[ib] - under.was[ib])
            if (nears[at + Relief.WIDE] != Relief.NOTHING) off += wd * ((x[id] - under.wasX[id]) * nx + (y[id] - under.wasY[id]) * ny + z[id] - under.was[id])
            if (nears[at + Relief.WIDE + 1] != Relief.NOTHING) off += we * ((x[ie] - under.wasX[ie]) * nx + (y[ie] - under.wasY[ie]) * ny + z[ie] - under.was[ie])
            if (off <= 0f) continue
            val la = if (nears[at] == Relief.NOTHING) 0f else wa * lightness[ia]
            val lb = if (nears[at + 1] == Relief.NOTHING) 0f else wb * lightness[ib]
            val ld = if (nears[at + Relief.WIDE] == Relief.NOTHING) 0f else wd * lightness[id]
            val le = if (nears[at + Relief.WIDE + 1] == Relief.NOTHING) 0f else we * lightness[ie]
            val w = lightness[i]
            val all = (w + la * wa + lb * wb + ld * wd + le * we) * long
            val by = min(off * COVERS * strong, most) / all
            // How fast the two part after that, of which nothing may come from here
            var parts = (x[i] - qx[i]) * nx + (y[i] - qy[i]) * ny + z[i] - qz[i]
            if (la > 0f) parts -= wa * ((x[ia] - qx[ia]) * nx + (y[ia] - qy[ia]) * ny + z[ia] - qz[ia])
            if (lb > 0f) parts -= wb * ((x[ib] - qx[ib]) * nx + (y[ib] - qy[ib]) * ny + z[ib] - qz[ib])
            if (ld > 0f) parts -= wd * ((x[id] - qx[id]) * nx + (y[id] - qy[id]) * ny + z[id] - qz[id])
            if (le > 0f) parts -= we * ((x[ie] - qx[ie]) * nx + (y[ie] - qy[ie]) * ny + z[ie] - qz[ie])
            val laid = min(by, by + parts / all)
            lay(i, nx, ny, by * w, laid * w)
            if (la > 0f) lay(ia, nx, ny, -by * la, -laid * la)
            if (lb > 0f) lay(ib, nx, ny, -by * lb, -laid * lb)
            if (ld > 0f) lay(id, nx, ny, -by * ld, -laid * ld)
            if (le > 0f) lay(ie, nx, ny, -by * le, -laid * le)
            // The cloth under it holds it back a little
            x[i] -= (x[i] - qx[i]) * CLINGS
            y[i] -= (y[i] - qy[i]) * CLINGS
        }
    }

    private fun lay(i: Int, nx: Float, ny: Float, by: Float, laid: Float) {
        x[i] += nx * by
        y[i] += ny * by
        z[i] += by
        qx[i] += nx * laid
        qy[i] += ny * laid
        qz[i] += laid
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

    /**
     * In each row the innermost points of both legs keep their distance. At rest so does every other point that touches
     * the other leg: with the innermost alone, two neighbors took turns at being it, and were pushed to and fro for ever.
     */
    private fun partLegs() {
        val l = legs ?: return
        if (folding > 0f) return
        for (r in l.a.indices) {
            val i = l.a[r]
            val j = l.b[r]
            if (rests < 1f) part(l, i, j, 1f - rests)
            if (rests == 0f || !part(l, i, j, rests)) continue
            for (k in r * l.wide until (r + 1) * l.wide) {
                if (l.left[k] != i) part(l, l.left[k], j, rests)
                if (l.right[k] != j) part(l, i, l.right[k], rests)
            }
        }
    }

    /** True if they touch. */
    private fun part(l: Legs, i: Int, j: Int, strong: Float): Boolean {
        val off = l.gap - ((x[j] - x[i]) * l.nx + (y[j] - y[i]) * l.ny + (z[j] - z[i]) * l.nz)
        if (off <= 0f) return false
        val s = min(off * TUBES, mostApart) / (lightness[i] + lightness[j]) * strong
        val parts = (x[j] - qx[j] - x[i] + qx[i]) * l.nx + (y[j] - qy[j] - y[i] + qy[i]) * l.ny + (z[j] - qz[j] - z[i] + qz[i]) * l.nz
        val by = s * (lightness[i] + lightness[j])
        val laid = mixed(LAID, ((parts + by) / by).coerceIn(0f, 1f), rests)
        push(i, -s * lightness[i], laid, l)
        push(j, s * lightness[j], laid, l)
        return true
    }

    /** Moves one leg along the way between both, [laid] of it without speed. */
    private fun push(i: Int, by: Float, laid: Float, l: Legs) {
        x[i] += l.nx * by
        y[i] += l.ny * by
        z[i] += l.nz * by
        qx[i] += l.nx * by * laid
        qy[i] += l.ny * by * laid
        qz[i] += l.nz * by * laid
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

    /**
     * Keeps it between the walls. At rest they throw nothing back: what was laid out of another layer has no speed from
     * that, but if it was laid into a wall, it would get one by being taken out of it again, and a sleeve would go to
     * and fro there for ever.
     */
    private fun wall() {
        val x = x; val y = y; val z = z
        val qx = qx; val qy = qy; val qz = qz
        val rests = rests
        val t = padding
        val grip = friction
        for (i in 0 until count) {
            var off = left + t - x[i]
            if (off > 0f) { x[i] += off; if (rests > 0f) qx[i] += max(0f, left + t - qx[i]) * rests; rub(i, off * grip, 0) } else {
                off = x[i] - (right - t)
                if (off > 0f) { x[i] -= off; if (rests > 0f) qx[i] -= max(0f, qx[i] - (right - t)) * rests; rub(i, off * grip, 0) }
            }
            off = back + t - z[i]
            if (off > 0f) { z[i] += off; if (rests > 0f) qz[i] += max(0f, back + t - qz[i]) * rests; rub(i, off * grip, 2) } else {
                off = z[i] - (front - t)
                if (off > 0f) { z[i] -= off; if (rests > 0f) qz[i] -= max(0f, qz[i] - (front - t)) * rests; rub(i, off * grip, 2) }
            }
            off = y[i] - (bottom - t)
            if (off > 0f) { y[i] -= off; if (rests > 0f) qy[i] -= max(0f, qy[i] - (bottom - t)) * rests; rub(i, off * grip, 1) } else {
                off = top + t - y[i]
                if (off > 0f) { y[i] += off; if (rests > 0f) qy[i] += max(0f, top + t - qy[i]) * rests; rub(i, off * grip, 1) }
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
    val grip get() = friction

    /** The threads rub on each other: what is drawn by next to nothing stays where it is, and the rest gets as much less far. */
    private fun stick(least: Float) {
        for (i in 0 until all) {
            val dx = x[i] - qx[i]
            val dy = y[i] - qy[i]
            val dz = z[i] - qz[i]
            val d2 = dx * dx + dy * dy + dz * dz
            val keeps = if (d2 <= least * least) 0f else 1f - least / sqrt(d2)
            x[i] = qx[i] + dx * keeps
            y[i] = qy[i] + dy * keeps
            z[i] = qz[i] + dz * keeps
        }
    }

    /** Friction inside the cloth: neighbors share their speed. It slows ripples and leaves the swing alone. At rest it is stronger, and ripples die at once. */
    private fun soothe() {
        val vx = vx; val vy = vy; val vz = vz
        val lightness = lightness
        val a = links.a
        val b = links.b
        val soothes = links.soothes
        val more = mixed(1f, max(1f, SOOTHED / (2f * damping)), rests)
        for (k in a.indices) {
            val s = soothes[k] * more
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

        /** Every so many steps it is asked how far it has got: a quarter of a second, in which no tremble gets anywhere. */
        const val LOOKS = 30

        /** Less than a shoulder of the hanger is thick in one small step, so nothing jumps through it. */
        const val MOST_SPEED = 5f
        const val CALM = 12f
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

        /** At rest neighbors give up this much of the difference in their speeds, in one small step. */
        private const val SOOTHED = 0.4f

        /** In each step the way out of a layer follows what it lies on by this much. */
        private const val TURNS_BY = 0.01f

        /** And at once by all that is more than this, as the sine of an angle. */
        private const val TREMBLES = 0.3f
        private const val FOLDS = 0.12f
        private const val LAYS_ITSELF = 0.85f
        private const val TUBES = 0.25f
        private const val COVERS = 0.3f
        private const val CLINGS = 0.03f

        /**
         * m/s², a quarter of its weight, as of wool on wool: threads rub on each other, and what pulls at them by less does not move them.
         * Air only makes cloth slower and never stops it, real cloth is stopped by this.
         */
        private const val THREADS_RUB = 2.5f

        /** Beyond its last thread what something lies on is so much deeper, m, and it never counts as steeper than this. */
        private const val ENDS_DEEP = 0.04f
        private const val STEEPEST = 1.5f

        /** What is on the wrong side comes back slowly and is not thrown out, m in one small step. */
        private const val MOST_PART = 0.0015f

        /**
         * The same at rest: a push of some three times the weight, which carries whatever lies there. What is squeezed
         * so that it finds no room would be thrown about by more, for as long as it lies there.
         */
        private const val CARRIES = 0.00015f
        private const val BRINGS_BACK = 0.2f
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
            if (c.rests < 1f) c.rubAlong(
                i, (most - d) * (1f - c.rests), nx, ny, nz,
                c.movedX(stem) * s + c.movedX(tip) * t, c.movedY(stem) * s + c.movedY(tip) * t, c.movedZ(stem) * s + c.movedZ(tip) * t
            )
            if (c.rests > 0f) rub(c, i, tip, t, nx, ny, nz, (most - d) * c.rests)
        }
    }

    /**
     * For a hanger at rest. Cloth and bar hold each other back along their surface, by no more than what presses them
     * together allows. Where only the cloth is held back, a bar that rocks takes it along for nothing and rocks for ever.
     */
    private fun rub(c: Cloth, i: Int, tip: Int, t: Float, nx: Float, ny: Float, nz: Float, deep: Float) {
        val s = 1f - t
        var dx = c.movedX(i) - c.movedX(stem) * s - c.movedX(tip) * t
        var dy = c.movedY(i) - c.movedY(stem) * s - c.movedY(tip) * t
        var dz = c.movedZ(i) - c.movedZ(stem) * s - c.movedZ(tip) * t
        val n = dx * nx + dy * ny + dz * nz
        dx -= n * nx
        dy -= n * ny
        dz -= n * nz
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (d < 1e-9f) return
        shift(c, i, tip, t, dx / d, dy / d, dz / d, -min(d, deep * c.grip))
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
