package com.sparkweather.core.shaders

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Water in a tank of glass, seen through its front: a fluid that keeps its volume, after Zhu and
 * Bridson, "Animating Sand as a Fluid" (FLIP). Some thousands of parcels of water carry the motion, and
 * a grid under them makes it such that no water is squeezed or torn. So waves run, grow steep over the
 * sand, fall over and splash by themselves, and nothing here draws a wave.
 *
 * Sizes are dp from the upper left corner of the tank, speeds dp/s, and [GRAVITY] sets the scale. One
 * step is always [STEP_S] long, so the motion is the same at 60 and at 120 pictures a second. Nothing is
 * allocated for a step, and nothing here knows of Android: it runs on any one thread.
 */
class WaterTank(val width: Float, height: Float, private val bed: WaterBed = WaterBed.None, columns: Int = COLUMNS) {
    /** Size of a cell of the grid. */
    val h = width / columns
    val nx = columns
    val ny = ceil(height / h - 0.02f).toInt()

    /** Whole cells, so up to one more than what is seen of it. */
    val height = ny * h

    /**
     * Every grid here has a border one cell wide around it and this many places in a row, so that nobody
     * has to ask whether a neighbor exists. See [at].
     */
    val stride = nx + 2
    private val places = stride * (ny + 2)

    // The parcels
    private val most = nx * PER_SIDE * ny * PER_SIDE
    var count = 0
        private set
    val px = FloatArray(most)
    val py = FloatArray(most)
    private val vx = FloatArray(most)
    private val vy = FloatArray(most)
    private val spare = FloatArray(most)
    private val order = IntArray(most)
    private val starts = IntArray(places + 1)
    private var sinceSorted = 0

    /** Speeds on the faces between cells: across on the left side of each, and down on its upper side. */
    val u = FloatArray(places)
    val v = FloatArray(places)
    private val uOld = FloatArray(places)
    private val vOld = FloatArray(places)
    private val uSum = FloatArray(places)
    private val vSum = FloatArray(places)
    private val uKnown = ByteArray(places)
    private val vKnown = ByteArray(places)

    /** How much of a face is open, 0 in the bed and at the walls. */
    private val uOpen = FloatArray(places)
    private val vOpen = FloatArray(places)

    /** How full each cell is, 1 for full of water. */
    val dense = FloatArray(places)
    private val perFull = FloatArray(places)
    private val solid = BooleanArray(places)

    /** For a cell in the bed the one over it in which its parcels are counted. */
    private val over = IntArray(places)
    val wet = BooleanArray(places)

    /** How fast water has just met water in a cell, dp/s, and 0 where nothing happens. */
    val struck = FloatArray(places)

    /** How much the parcels of a cell disagree about where to go, (dp/s)², summed over them: broken water. */
    val torn = FloatArray(places)

    // The equation of each wet cell, those of one color of a chessboard first, and the answer
    private val cells = IntArray(nx * ny)
    private val terms = FloatArray(nx * ny * TERMS)
    private val push = FloatArray(places)
    private var wetCells = 0
    private var firstRow = 0

    /** What pulls at the water, in units of [GRAVITY]: about (0, 1) for a phone at rest and held upright. */
    var pullX = 0f
    var pullY = 1f

    /** The share of its speed that the water loses in a second. */
    var friction = 0f

    /** Pushes the water in the tank besides gravity. Called once a step, before the water makes room. */
    var stir: ((dt: Float) -> Unit)? = null

    init {
        fun covered(i: Int, j: Int) = ((j + 1) * h - groundAt(i * h)) / h
        for (j in 0 until ny) for (i in 0 until nx) {
            val c = at(i, j)
            solid[c] = groundAt((i + 0.5f) * h) < (j + 0.15f) * h
            over[c] = if (solid[c] && j > 0) over[c - stride] else c
            if (i > 0) uOpen[c] = (1f - covered(i, j)).coerceIn(0f, 1f).let { if (it < 0.04f) 0f else it }
            if (j > 0) vOpen[c] = (0 until 8).count { groundAt((i + (it + 0.5f) / 8f) * h) > j * h } / 8f
        }
        // What a cell holds that is full to the brim, also where the bed takes a part of it
        val fine = PER_SIDE * 3
        for (n in 0 until ny * fine) for (m in 0 until nx * fine) {
            val x = (m + 0.5f) / fine
            val y = (n + 0.5f) / fine
            if (y * h >= groundAt(x * h)) continue
            val i = (x + 0.5f).toInt()
            val j = (y + 0.5f).toInt()
            splat(dense, j * stride + i, x + 0.5f - i, y + 0.5f - j, 1f)
        }
        fold()
        for (c in 0 until places) perFull[c] = 1f / (dense[c] / 9f).coerceAtLeast(0.5f)
    }

    /** The place of a cell in the grids. */
    fun at(i: Int, j: Int): Int = (j + 1) * stride + i + 1

    /** Where the ground begins at a place across, dp from the top. */
    fun groundAt(x: Float): Float = height - bed.height(x)

    fun isSolid(place: Int): Boolean = solid[place]

    /** A cell in the bed with water on it, also where no parcel happens to lie right on the ground. */
    fun isUnderWater(place: Int): Boolean = solid[place] && (wet[over[place]] || wet[over[place] - stride])

    /** The place of the cell around a point. */
    fun cellOf(x: Float, y: Float): Int = at((x / h).toInt().coerceIn(0, nx - 1), (y / h).toInt().coerceIn(0, ny - 1))

    /** Fills it with still water up to [level] from its top. */
    fun fill(level: Float) {
        count = 0
        val s = h / PER_SIDE
        val random = SeaRandom(11)
        var y = height - s / 2f
        while (y > level) {
            var x = s / 2f
            while (x < width && count < most) {
                if (y < groundAt(x) - s * 0.2f) {
                    px[count] = x + (random.next() - 0.5f) * s * 0.5f
                    py[count] = y + (random.next() - 0.5f) * s * 0.5f
                    vx[count] = 0f
                    vy[count] = 0f
                    count++
                }
                x += s
            }
            y -= s
        }
        push.fill(0f)
        sinceSorted = SORT_EVERY
    }

    fun step() {
        if (++sinceSorted >= SORT_EVERY) sort()
        toGrid()
        force(STEP_S)
        stir?.invoke(STEP_S)
        close()
        setUp(STEP_S)
        solve()
        apply()
        spread()
        move(STEP_S)
    }

    /** Parcels that lie side by side in memory are read many times faster. */
    private fun sort() {
        sinceSorted = 0
        starts.fill(0)
        for (p in 0 until count) starts[cellOf(px[p], py[p]) + 1]++
        for (c in 0 until places) starts[c + 1] += starts[c]
        for (p in 0 until count) order[starts[cellOf(px[p], py[p])]++] = p
        sort(px)
        sort(py)
        sort(vx)
        sort(vy)
    }

    private fun sort(list: FloatArray) {
        for (p in 0 until count) spare[p] = list[order[p]]
        spare.copyInto(list, 0, 0, count)
    }

    /** Speed across at a place in the tank, between the four nearest faces. */
    fun across(x: Float, y: Float): Float {
        val gx = (x / h).coerceIn(0f, nx - 0.001f) + 1f
        val gy = (y / h).coerceIn(0f, ny - 0.001f) + 0.5f
        val i = gx.toInt()
        val j = gy.toInt()
        return between(u, j * stride + i, gx - i, gy - j)
    }

    /** Speed down. */
    fun along(x: Float, y: Float): Float {
        val gx = (x / h).coerceIn(0f, nx - 0.001f) + 0.5f
        val gy = (y / h).coerceIn(0f, ny - 0.001f) + 1f
        val i = gx.toInt()
        val j = gy.toInt()
        return between(v, j * stride + i, gx - i, gy - j)
    }

    private fun between(of: FloatArray, at: Int, tx: Float, ty: Float): Float {
        val a = of[at] + (of[at + 1] - of[at]) * tx
        val b = of[at + stride] + (of[at + stride + 1] - of[at + stride]) * tx
        return a + (b - a) * ty
    }

    private fun splat(to: FloatArray, at: Int, tx: Float, ty: Float, value: Float) {
        val low = value * ty
        val high = value - low
        to[at] += high * (1f - tx)
        to[at + 1] += high * tx
        to[at + stride] += low * (1f - tx)
        to[at + stride + 1] += low * tx
    }

    private fun toGrid() {
        val u = u
        val v = v
        val uSum = uSum
        val vSum = vSum
        u.fill(0f)
        v.fill(0f)
        uSum.fill(0f)
        vSum.fill(0f)
        dense.fill(0f)
        val per = 1f / h
        val s = stride
        for (p in 0 until count) {
            val gx = px[p] * per + 0.5f
            val gy = py[p] * per + 0.5f
            // The nearest corner of four middles of cells, and the same for faces, half a cell further
            val i = gx.toInt()
            val j = gy.toInt()
            val tx = gx - i
            val ty = gy - j
            splat(dense, j * s + i, tx, ty, 1f)

            val fi = (gx + 0.5f).toInt()
            val fx = gx + 0.5f - fi
            var at = j * s + fi
            var a = (1f - fx) * (1f - ty)
            var b = fx * (1f - ty)
            var c = (1f - fx) * ty
            var d = fx * ty
            val x = vx[p]
            u[at] += x * a
            u[at + 1] += x * b
            u[at + s] += x * c
            u[at + s + 1] += x * d
            uSum[at] += a
            uSum[at + 1] += b
            uSum[at + s] += c
            uSum[at + s + 1] += d

            val fj = (gy + 0.5f).toInt()
            val fy = gy + 0.5f - fj
            at = fj * s + i
            a = (1f - tx) * (1f - fy)
            b = tx * (1f - fy)
            c = (1f - tx) * fy
            d = tx * fy
            val y = vy[p]
            v[at] += y * a
            v[at + 1] += y * b
            v[at + s] += y * c
            v[at + s + 1] += y * d
            vSum[at] += a
            vSum[at + 1] += b
            vSum[at + s] += c
            vSum[at + s + 1] += d
        }
        fold()
        for (c in 0 until places) {
            if (uSum[c] > 1e-5f) u[c] /= uSum[c]
            if (vSum[c] > 1e-5f) v[c] /= vSum[c]
            dense[c] *= perFull[c]
        }
        border()
        u.copyInto(uOld)
        v.copyInto(vOld)
    }

    /** What was counted in a wall or in the bed belongs to the cell beside it. */
    private fun fold() {
        for (j in 0..ny + 1) {
            val row = j * stride
            dense[row + 1] += dense[row]
            dense[row + nx] += dense[row + nx + 1]
        }
        for (i in 1..nx) {
            dense[stride + i] += dense[i]
            dense[ny * stride + i] += dense[(ny + 1) * stride + i]
        }
        for (c in 0 until places) if (solid[c]) {
            dense[over[c]] += dense[c]
            dense[c] = 0f
        }
    }

    /** Along the walls water slides: beyond them it is as fast as beside them. */
    private fun border() {
        val below = (ny + 1) * stride
        for (i in 0 until stride) {
            u[i] = u[stride + i]
            u[below + i] = u[below - stride + i]
        }
        for (j in 0..ny + 1) {
            v[j * stride] = v[j * stride + 1]
            v[j * stride + nx + 1] = v[j * stride + nx]
        }
    }

    private fun force(dt: Float) {
        val ax = pullX * GRAVITY * dt
        val ay = pullY * GRAVITY * dt
        val keeps = 1f - friction * dt
        for (c in 0 until places) {
            u[c] = u[c] * keeps + ax
            v[c] = v[c] * keeps + ay
        }
    }

    /** Nothing goes through the walls. */
    private fun close() {
        for (c in 0 until places) {
            if (uOpen[c] == 0f) u[c] = 0f
            if (vOpen[c] == 0f) v[c] = 0f
        }
    }

    /** From the middle of a cell to the surface, less than 0 in the water: read off how full the cell is. */
    private fun depth(c: Int): Float = HALF_FULL - dense[c]

    /** How far the push of a wet cell reaches into the air beside it (Gibou and others), 0 to 1. */
    private fun share(inside: Int, outside: Int): Float {
        val here = depth(inside)
        return (here / (here - max(depth(outside), 0.01f))).coerceIn(0.15f, 1f)
    }

    /** One equation for each wet cell: as much water has to leave it as comes in. */
    private fun setUp(dt: Float) {
        struck.fill(0f)
        firstRow = ny
        for (c in 0 until places) wet[c] = dense[c] > HALF_FULL && !solid[c]
        val s = stride
        var n = 0
        for (color in 0..1) {
            for (j in 0 until ny) {
                var i = (j + color) and 1
                while (i < nx) {
                    val c = at(i, j)
                    if (wet[c]) {
                        firstRow = min(firstRow, j)
                        cells[n] = c
                        equation(n * TERMS, c, i, j, dt)
                        n++
                    }
                    i += 2
                }
            }
        }
        wetCells = n
        // Where there is no water there is no push, also not left over from the step before
        for (c in 0 until places) if (!wet[c]) push[c] = 0f
    }

    private fun equation(to: Int, c: Int, i: Int, j: Int, dt: Float) {
        val s = stride
        val fl = uOpen[c]
        val fr = uOpen[c + 1]
        val fu = vOpen[c]
        val fd = vOpen[c + s]
        val flow = fr * u[c + 1] - fl * u[c] + fd * v[c + s] - fu * v[c]
        var sum = 0f
        var isOpen = false
        for (side in 0..3) {
            val open = when (side) { 0 -> fl; 1 -> fr; 2 -> fu; else -> fd }
            val next = when (side) { 0 -> c - 1; 1 -> c + 1; 2 -> c - s; else -> c + s }
            var part = 0f
            if (open > 0f && !solid[next]) {
                if (wet[next]) {
                    part = open
                    sum += open
                } else {
                    // The surface lies between the two cells, and there is no push on it
                    isOpen = true
                    sum += open / share(c, next)
                }
            }
            terms[to + side] = part
        }
        struck[c] = max(0f, -flow)
        // Parcels that have come too close are let apart, and in the middle of the water also drawn together
        val crowd = dense[c] - 1f
        val apart = when {
            crowd > 0f -> min(crowd, 0.5f) * SPREAD
            isOpen || i == 0 || i == nx - 1 || j == 0 || j == ny - 1 || solid[c + s] -> 0f
            else -> max(crowd, -0.3f) * SPREAD * 0.5f
        }
        terms[to + 4] = apart * h / dt - flow
        terms[to + 5] = if (sum > 0f) OVER / sum else 0f
        // At a wall water can let go: it does not hang from the glass
        val hangs = (j == 0 && pullY > LETS_GO) || ((j == ny - 1 || solid[c + s]) && pullY < -LETS_GO) ||
            (i == 0 && pullX > LETS_GO) || (i == nx - 1 && pullX < -LETS_GO)
        terms[to + 6] = if (hangs) 0f else -Float.MAX_VALUE
    }

    /** Finds the push that solves all of them, by going over them again and again from what it was before. */
    private fun solve() {
        val q = push
        val t = terms
        val s = stride
        for (sweep in 0 until SWEEPS) {
            var k = 0
            for (n in 0 until wetCells) {
                val c = cells[n]
                val sum = t[k + 4] + t[k] * q[c - 1] + t[k + 1] * q[c + 1] + t[k + 2] * q[c - s] + t[k + 3] * q[c + s]
                q[c] = max(q[c] * (1f - OVER) + sum * t[k + 5], t[k + 6])
                k += TERMS
            }
        }
    }

    /** What the push does to the speeds. */
    private fun apply() {
        for (j in 0 until ny) for (i in 0 until nx) {
            val c = at(i, j)
            if (uOpen[c] > 0f) u[c] -= gap(c - 1, c)
            if (vOpen[c] > 0f) v[c] -= gap(c - stride, c)
        }
        border()
    }

    /** Difference of the push between cell [a] and its neighbor [b] to the right or below. */
    private fun gap(a: Int, b: Int): Float {
        if (wet[a]) return if (wet[b]) push[b] - push[a] else if (solid[b]) 0f else -push[a] / share(a, b)
        return if (!wet[b] || solid[a]) 0f else push[b] / share(b, a)
    }

    /** Hands the speeds of the water on to the air around it, where parcels are on their way to. */
    private fun spread() {
        val s = stride
        for (c in s + 1 until places - 1) {
            uKnown[c] = if (wet[c - 1] || wet[c]) 1 else 0
            vKnown[c] = if (wet[c - s] || wet[c]) 1 else 0
        }
        val top = max(0, firstRow - LAYERS - 1)
        for (layer in 1..LAYERS) {
            for (j in top until ny) for (c in at(0, j)..at(nx, j)) if (uKnown[c].toInt() == 0) spread(u, uKnown, c, layer)
            for (j in top..ny) for (c in at(0, j)..at(nx - 1, j)) if (vKnown[c].toInt() == 0) spread(v, vKnown, c, layer)
        }
        border()
    }

    private fun spread(of: FloatArray, known: ByteArray, c: Int, layer: Int) {
        var sum = 0f
        var n = 0
        val l = known[c - 1].toInt()
        val r = known[c + 1].toInt()
        val a = known[c - stride].toInt()
        val b = if (c + stride < places) known[c + stride].toInt() else 0
        if (l != 0 && l <= layer) { sum += of[c - 1]; n++ }
        if (r != 0 && r <= layer) { sum += of[c + 1]; n++ }
        if (a != 0 && a <= layer) { sum += of[c - stride]; n++ }
        if (b != 0 && b <= layer) { sum += of[c + stride]; n++ }
        if (n == 0) return
        of[c] = sum / n
        known[c] = (layer + 1).toByte()
    }

    /** Gives the parcels their new speeds, and lets the water carry them for a step. */
    private fun move(dt: Float) {
        val u = u
        val v = v
        val uOld = uOld
        val vOld = vOld
        val torn = torn
        torn.fill(0f)
        val per = 1f / h
        val s = stride
        val margin = h * 0.06f
        val right = width - margin
        val floor = height - margin
        val halfWay = dt * 0.5f * per
        val lastX = nx - 0.01f
        val lastY = ny - 0.01f
        for (p in 0 until count) {
            val gx = px[p] * per
            val gy = py[p] * per
            var i = (gx + 1f).toInt()
            var j = (gy + 0.5f).toInt()
            var tx = gx + 1f - i
            var ty = gy + 0.5f - j
            var at = j * s + i
            val across = between(u, at, tx, ty)
            var x = across + (vx[p] - between(uOld, at, tx, ty)) * LIVELY
            val row = (gy + 1f).toInt()
            i = (gx + 0.5f).toInt()
            tx = gx + 0.5f - i
            ty = gy + 1f - row
            at = row * s + i
            val along = between(v, at, tx, ty)
            var y = along + (vy[p] - between(vOld, at, tx, ty)) * LIVELY
            // Parcels that go other ways than the water around them: it is being torn there
            val dx = x - across
            val dy = y - along
            torn[row * s + (gx + 1f).toInt()] += dx * dx + dy * dy
            val speed = x * x + y * y
            if (speed > FASTEST * FASTEST) {
                val less = FASTEST / sqrt(speed)
                x *= less
                y *= less
            }

            // Through the middle of its way (Runge and Kutta), or whirls grow by themselves
            val mx = min(max(gx + across * halfWay, 0f), lastX)
            val my = min(max(gy + along * halfWay, 0f), lastY)
            i = (mx + 1f).toInt()
            j = (my + 0.5f).toInt()
            var nextX = px[p] + between(u, j * s + i, mx + 1f - i, my + 0.5f - j) * dt
            i = (mx + 0.5f).toInt()
            j = (my + 1f).toInt()
            var nextY = py[p] + between(v, j * s + i, mx + 0.5f - i, my + 1f - j) * dt
            if (nextX < margin) { nextX = margin; x = max(x, 0f) }
            if (nextX > right) { nextX = right; x = min(x, 0f) }
            if (nextY < margin) { nextY = margin; y = max(y, 0f) }
            if (nextY > floor || bed !== WaterBed.None) {
                val ground = floor - bed.height(nextX)
                if (nextY > ground) { nextY = ground; y = min(y, 0f) }
            }
            px[p] = nextX
            py[p] = nextY
            vx[p] = x
            vy[p] = y
        }
    }

    /** Energy of the motion, for tests: the mean square of the speeds. */
    fun motion(): Float {
        var sum = 0.0
        for (p in 0 until count) sum += vx[p] * vx[p] + vy[p] * vy[p]
        return (sum / count.coerceAtLeast(1)).toFloat()
    }

    /** How fast the fastest parcel is, for tests. */
    fun fastest(): Float {
        var most = 0f
        for (p in 0 until count) most = max(most, max(abs(vx[p]), abs(vy[p])))
        return most
    }

    companion object {
        /** Cells across: just fine enough for a crest to fall over. */
        const val COLUMNS = 100
        const val PER_SIDE = 2
        const val STEP_S = 1f / 120f

        /** dp/s²: the tank seems nearly two meters wide, so waves take their time as large ones do. */
        const val GRAVITY = 2000f
        private const val TERMS = 7
        private const val SWEEPS = 16
        private const val OVER = 1.7f
        private const val SPREAD = 0.25f
        private const val LAYERS = 3
        private const val HALF_FULL = 0.5f

        /** How much of its own motion a parcel keeps: all of it is noise, and none of it is honey. */
        private const val LIVELY = 0.975f
        private const val FASTEST = 1600f
        private const val LETS_GO = 0.1f
        private const val SORT_EVERY = 12
    }
}

/** The ground of a tank: how high it is at a place across, dp from the bottom. */
fun interface WaterBed {
    fun height(x: Float): Float

    companion object {
        val None = WaterBed { 0f }

        /** A bank of sand that rises to the right. Over it waves grow steep and break, as at a shore. */
        fun shoal(width: Float, height: Float) = WaterBed { x -> height * SkyMath.smoothstep(width * 0.30f, width * 1.05f, x) }
    }
}
