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
 * Its walls can move while there is water in it, see [push]. The grid is as large as the largest tank it
 * can become and hangs on the left wall and on the floor; the right wall and the ceiling stand anywhere
 * in it, also in the middle of a cell. So a length is the same length in a tank of any size, and
 * whatever moves in the water goes on while the room around it changes.
 *
 * Sizes are dp from the left wall and from the upper edge of the grid, whose lower one is the [floor],
 * speeds dp/s, and [GRAVITY] sets the scale. One step is always [STEP_S] long, so the motion is the same
 * at 60 and at 120 pictures a second. Nothing is allocated for a step, and nothing here knows of
 * Android: it runs on any one thread.
 */
class WaterTank(
    mostWidth: Float,
    mostHeight: Float,
    private val bed: WaterBed = WaterBed.None,
    /** Size of a cell of the grid. */
    val h: Float = mostWidth / COLUMNS,
    width: Float = mostWidth,
    height: Float = mostHeight
) {
    /** Cells of the grid across and down. The tank has only [columns] of them, and those from [topRow] on. */
    val nx = ceil(mostWidth / h - 0.02f).toInt()
    val ny = ceil(mostHeight / h - 0.02f).toInt()
    val floor = ny * h

    /** The room between the walls, and between the ceiling and the [floor]. */
    var width = width
        private set
    var height = height
        private set
    val top: Float get() = floor - height
    var columns = nx
        private set
    var topRow = 0
        private set

    /** Another number for another shape of the tank. */
    var shape = 0
        private set

    /** How far the left wall has gone since the beginning, for a pattern that stays where the water is. */
    var travelled = 0f
        private set

    /** How far it went in the last step: whatever is counted from it has come so much nearer. */
    var shifted = 0f
        private set

    /**
     * Every grid here has a border around it and this many places in a row, so that nobody has to ask
     * whether a neighbor exists. See [at].
     */
    val stride = nx + 4
    private val places = stride * (ny + 2)

    // The parcels
    private val most = nx * PER_SIDE * ny * PER_SIDE

    /** How much water is in a parcel, dp2. */
    val parcel = h * h / (PER_SIDE * PER_SIDE)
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

    // The same for blocks of cells, with a border of empty ones too. Through these a push gets all the way
    // down in one go, for which it would take as many sweeps as there are cells
    private val blockStride = (nx + BLOCK - 1) / BLOCK + 2
    private val blocks = blockStride * ((ny + BLOCK - 1) / BLOCK + 2)
    private val blockOf = IntArray(places) { max(it / stride - 1, 0) / BLOCK * blockStride + blockStride + max(it % stride - 1, 0) / BLOCK + 1 }
    private val blockRight = FloatArray(blocks)
    private val blockDown = FloatArray(blocks)
    private val blockSum = FloatArray(blocks)
    private val blockLacks = FloatArray(blocks)
    private val blockPush = FloatArray(blocks)
    private var firstRow = 0

    /** Where the ground begins, dp from the top of the grid, at every half cell across. */
    private val ground = FloatArray(nx * 2 + 8)
    private var highestGround = 0f

    /** How fast the ground sinks under each column, dp/s, while the bank of sand goes along with a wall. */
    private val sinks = FloatArray(nx)
    private var isSinking = false

    // How fast the walls and the ceiling move
    private var leftSpeed = 0f
    private var rightSpeed = 0f
    private var topSpeed = 0f

    /** So many parcels may be lost at the walls in this step, and so many have been in all. */
    private var maySpill = 0
    var spilled = 0
        private set

    /** How much more water comes into each full cell in this step, as a share of what it holds. */
    private var swell = 0f

    private val random = SeaRandom(17)

    /** What pulls at the water, in units of [GRAVITY]: about (0, 1) for a phone at rest and held upright. */
    var pullX = 0f
    var pullY = 1f

    /** The share of its speed that the water loses in a second. */
    var friction = 0f

    /** Pushes the water in the tank besides gravity. Called once a step, before the water makes room. */
    var stir: ((dt: Float) -> Unit)? = null

    init {
        form()
    }

    /** The place of a cell in the grids. */
    fun at(i: Int, j: Int): Int = (j + 1) * stride + i + 1

    /** Where the ground begins at a place across, dp from the top of the grid. */
    fun groundAt(x: Float): Float {
        val at = clamp(x * 2f / h, 0f, ground.size - 1.001f)
        val i = at.toInt()
        return ground[i] + (ground[i + 1] - ground[i]) * (at - i)
    }

    fun isSolid(place: Int): Boolean = solid[place]

    /** A cell in the bed with water on it, also where no parcel happens to lie right on the ground. */
    fun isUnderWater(place: Int): Boolean = solid[place] && (wet[over[place]] || wet[over[place] - stride])

    /** The place of the cell around a point. */
    fun cellOf(x: Float, y: Float): Int = at(clamp((x / h).toInt(), 0, columns - 1), clamp((y / h).toInt(), topRow, ny - 1))

    // --- Its shape ----------------------------------------------------------------------------------

    /** Gives an empty tank, or one nobody sees, another size at once. */
    fun resize(width: Float, height: Float) {
        this.width = min(width, nx * h)
        this.height = min(height, floor)
        form()
        count = 0
        push.fill(0f)
    }

    /**
     * How fast the walls and the ceiling move in the next step, dp/s to the right and down. The water
     * itself stays where it is, so when the left wall moves all that is counted from it changes.
     *
     * A wall that comes in pushes all of the water before it, unless some of it [maySpill]: then it goes
     * over the most of it, and so many parcels at the most are gone.
     */
    fun push(left: Float, right: Float, top: Float, maySpill: Int = 0) {
        leftSpeed = left
        rightSpeed = right
        topSpeed = top
        this.maySpill = maySpill
        val moves = left != 0f || right != 0f || top != 0f
        if (!moves && !isSinking) return
        isSinking = moves && bed !== WaterBed.None
        if (!isSinking) return sinks.fill(0f)
        val nextWidth = widthAfter(STEP_S)
        val nextHeight = heightAfter(STEP_S)
        for (i in 0 until columns) {
            // The same place in the water, counted from where the left wall will be
            val next = floor - bed.height((i + 0.5f) * h - left * STEP_S, nextWidth, nextHeight)
            sinks[i] = (next - ground[i * 2 + 1]) / STEP_S
        }
    }

    private fun widthAfter(dt: Float): Float = clamp(width + (rightSpeed - leftSpeed) * dt, LEAST_CELLS * h, nx * h)
    private fun heightAfter(dt: Float): Float = clamp(height - topSpeed * dt, LEAST_CELLS * h, floor)

    /** True for what lies on the water that a wall has just gone over, so far beyond the left or right wall. */
    fun isRunOver(x: Float): Boolean = isSpilling && (leftSpeed > 0f && x <= 0f || rightSpeed < 0f && x >= width)
    private var isSpilling = false

    /** How fast the water beside each wall has to go. */
    private val besideLeft: Float get() = if (leftSpeed > 0f && maySpill > 0) leftSpeed * (1f - SPILLS) else leftSpeed
    private val besideRight: Float get() = if (rightSpeed < 0f && maySpill > 0) rightSpeed * (1f - SPILLS) else rightSpeed

    /** The walls have arrived where they were on their way to in this step. */
    private fun arrive(dt: Float) {
        shifted = leftSpeed * dt
        travelled += shifted
        if (leftSpeed == 0f && rightSpeed == 0f && topSpeed == 0f) return
        val next = widthAfter(dt)
        height = heightAfter(dt)
        width = next
        form()
    }

    /** What is open and what is full in a tank of this size. */
    private fun form() {
        shape++
        val s = stride
        // The last column and the uppermost row are from a third of a cell to a cell and a third wide
        val across = width / h
        columns = clamp((across + 0.7f).toInt(), 1, nx)
        val lastShare = across - (columns - 1)
        val ceiling = top / h
        topRow = clamp(ceil(ceiling - 0.7f - 1e-4f).toInt(), 0, ny - 1)
        val firstShare = topRow + 1 - ceiling

        highestGround = floor
        for (i in ground.indices) {
            ground[i] = floor - bed.height(i * h / 2f, width, height)
            if (i <= columns * 2 + 1) highestGround = min(highestGround, ground[i])
        }
        for (i in 0 until columns) {
            val left = ground[i * 2] / h
            val middle = ground[i * 2 + 1] / h
            val right = ground[i * 2 + 2] / h
            val mean = (left + 2f * middle + right) / 4f
            val wide = if (i == columns - 1) lastShare else 1f
            // What the parcels of a full cell count for: those of the narrow one beside it do so less
            val full = when {
                i == columns - 1 -> filled(lastShare)
                i == columns - 2 && lastShare < 0.5f -> 1f - (0.5f - lastShare) * (0.5f - lastShare) / 2f
                else -> 1f
            }
            for (j in topRow until ny) {
                val c = at(i, j)
                val from = if (j == topRow) ceiling else j.toFloat()
                solid[c] = middle < j + 0.15f
                over[c] = if (solid[c] && j > topRow) over[c - s] else c
                uOpen[c] = if (i == 0) 0f else openShare(left, from, j)
                vOpen[c] = when {
                    j == topRow -> 0f
                    min(left, right) > j -> wide
                    else -> wide * share(left, middle, right, j.toFloat())
                }
                val part = full * filled(j, mean, middle < j + 1.15f) * if (j == topRow) filled(firstShare) else 1f
                perFull[c] = 1f / max(0.5f, part * (PER_SIDE * PER_SIDE))
            }
            vOpen[at(i, ny)] = 0f
        }
        // Beyond the walls nothing is open
        for (j in topRow - 1..ny) for (i in columns..min(columns + 1, nx + 1)) {
            val c = at(i, j)
            uOpen[c] = 0f
            vOpen[c] = 0f
            solid[c] = false
            wet[c] = false
        }
        for (i in -1..columns) {
            val c = at(i, topRow - 1)
            uOpen[c] = 0f
            vOpen[c] = 0f
            solid[c] = false
            wet[c] = false
        }
    }

    private fun openShare(ground: Float, from: Float, j: Int): Float {
        val open = min(ground, j + 1f) - from
        return if (open < 0.04f) 0f else open
    }

    /** How much of a level line from [left] to [right] is over the ground. */
    private fun share(left: Float, middle: Float, right: Float, line: Float): Float {
        var n = 0
        for (k in 0 until 8) {
            val t = (k + 0.5f) / 4f
            if ((if (t < 1f) left + (middle - left) * t else middle + (right - middle) * (t - 1f)) > line) n++
        }
        return n / 8f
    }

    /** What is counted in a cell that is open for [share] of its width up to a wall, with what lies beyond it. */
    private fun filled(share: Float): Float = if (share >= 0.5f) share else (share + 0.5f) * (share + 0.5f) / 2f

    /** The same for a cell in row [j] over the ground at [ground], which is all below it if it [isLast]. */
    private fun filled(j: Int, ground: Float, isLast: Boolean): Float {
        if (isLast || j == ny - 1) return filled(ground - j)
        val cut = j + 1.5f - ground
        return if (cut <= 0f) 1f else 1f - cut * cut / 2f
    }

    // --- How much water there is ----------------------------------------------------------------------

    /** Parcels of still water from [level] down to the ground, in a tank of the present shape. */
    fun parcelsBelow(level: Float): Int {
        val s = h / PER_SIDE
        var sum = 0f
        val points = (width * 2f / h).toInt()
        for (i in 0 until points) sum += max(0f, (ground[i] + ground[i + 1]) / 2f - level)
        val rest = width - points * h / 2f
        return min(((sum * h / 2f + rest * max(0f, ground[points] - level)) / (s * s)).toInt(), most)
    }

    /** As much as there is room for, in parcels. */
    val holds: Int get() = parcelsBelow(top)

    /** Fills it with still water up to [level], dp from the top of the grid. */
    fun fill(level: Float) {
        count = 0
        val s = h / PER_SIDE
        val random = SeaRandom(11)
        var y = floor - s / 2f
        while (y > max(level, top)) {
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

    /**
     * Lets [parcels] more in, or out if there are less than 0. They come up everywhere deep in the water,
     * which so rises as with the tide and has no spring in it.
     */
    fun pour(parcels: Int) {
        swell += parcels / max(count, 1).toFloat()
        if (parcels > 0) repeat(min(parcels, most - count)) {
            val p = deepOne()
            if (p < 0) return
            val x = px[p] + (random.next() - 0.5f) * h
            val y = py[p] + (random.next() - 0.5f) * h
            px[count] = clamp(x, h * MARGIN, width - h * MARGIN)
            py[count] = clamp(y, top + h * MARGIN, groundAt(px[count]) - h * MARGIN)
            vx[count] = vx[p]
            vy[count] = vy[p]
            count++
        } else repeat(-parcels) {
            val p = deepOne()
            if (p < 0) return
            count--
            px[p] = px[count]
            py[p] = py[count]
            vx[p] = vx[count]
            vy[p] = vy[count]
        }
    }

    /** Any parcel that is not at the surface, or simply any if there are hardly others. */
    private fun deepOne(): Int {
        if (count == 0) return -1
        var p = 0
        for (attempt in 0 until 6) {
            p = min((random.next() * count).toInt(), count - 1)
            val c = cellOf(px[p], py[p])
            if (wet[c] && wet[c - stride] && (c < 2 * stride || wet[c - 2 * stride])) return p
        }
        return p
    }

    // --- One step ---------------------------------------------------------------------------------------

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
        arrive(STEP_S)
        swell = 0f
    }

    /** Parcels that lie side by side in memory are read many times faster. */
    private fun sort() {
        sinceSorted = 0
        starts.fill(0)
        for (p in 0 until count) {
            val c = cellOf(px[p], py[p])
            order[p] = c
            starts[c + 1]++
        }
        for (c in 0 until places) starts[c + 1] += starts[c]
        // From here on it is where each of them goes
        for (p in 0 until count) order[p] = starts[order[p]]++
        sort(px)
        sort(py)
        sort(vx)
        sort(vy)
    }

    private fun sort(list: FloatArray) {
        for (p in 0 until count) spare[order[p]] = list[p]
        spare.copyInto(list, 0, 0, count)
    }

    /** Speed across at a place in the tank, between the four nearest faces. */
    fun across(x: Float, y: Float): Float {
        val gx = clamp(x / h, 0f, columns + 0.3f) + 1f
        val gy = clamp(y / h, topRow.toFloat(), ny - 0.001f) + 0.5f
        val i = gx.toInt()
        val j = gy.toInt()
        return between(u, j * stride + i, gx - i, gy - j)
    }

    /** Speed down. */
    fun along(x: Float, y: Float): Float {
        val gx = clamp(x / h, 0f, columns + 0.3f) + 0.5f
        val gy = clamp(y / h, topRow.toFloat(), ny - 0.001f) + 1f
        val i = gx.toInt()
        val j = gy.toInt()
        return between(v, j * stride + i, gx - i, gy - j)
    }

    @Suppress("NOTHING_TO_INLINE")
    private inline fun between(of: FloatArray, at: Int, tx: Float, ty: Float): Float {
        val below = at + stride
        val a = of[at] + (of[at + 1] - of[at]) * tx
        val b = of[below] + (of[below + 1] - of[below]) * tx
        return a + (b - a) * ty
    }

    private fun toGrid() {
        val u = u
        val v = v
        val uSum = uSum
        val vSum = vSum
        val dense = dense
        val px = px
        val py = py
        val vx = vx
        val vy = vy
        val from = topRow * stride
        u.fill(0f, from)
        v.fill(0f, from)
        uSum.fill(0f, from)
        vSum.fill(0f, from)
        dense.fill(0f, from)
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
            val ox = 1f - tx
            val oy = 1f - ty
            var at = j * s + i
            dense[at] += ox * oy
            dense[at + 1] += tx * oy
            dense[at + s] += ox * ty
            dense[at + s + 1] += tx * ty

            val fi = (gx + 0.5f).toInt()
            val fx = gx + 0.5f - fi
            at = j * s + fi
            var a = (1f - fx) * oy
            var b = fx * oy
            var c = (1f - fx) * ty
            var d = fx * ty
            val x = vx[p]
            u[at] += x * a
            u[at + 1] += x * b
            uSum[at] += a
            uSum[at + 1] += b
            at += s
            u[at] += x * c
            u[at + 1] += x * d
            uSum[at] += c
            uSum[at + 1] += d

            val fj = (gy + 0.5f).toInt()
            val fy = gy + 0.5f - fj
            at = fj * s + i
            a = ox * (1f - fy)
            b = tx * (1f - fy)
            c = ox * fy
            d = tx * fy
            val y = vy[p]
            v[at] += y * a
            v[at + 1] += y * b
            vSum[at] += a
            vSum[at + 1] += b
            at += s
            v[at] += y * c
            v[at + 1] += y * d
            vSum[at] += c
            vSum[at + 1] += d
        }
        fold()
        for (c in from until places) {
            val a = uSum[c]
            if (a > 1e-5f) u[c] /= a
            val b = vSum[c]
            if (b > 1e-5f) v[c] /= b
            dense[c] *= perFull[c]
        }
        border()
        u.copyInto(uOld, from, from, places)
        v.copyInto(vOld, from, from, places)
    }

    /** What was counted in a wall or in the bed belongs to the cell beside it. */
    private fun fold() {
        for (j in topRow..ny + 1) {
            val row = j * stride
            dense[row + 1] += dense[row]
            dense[row + columns] += dense[row + columns + 1] + dense[row + columns + 2]
            dense[row + columns + 1] = 0f
            dense[row + columns + 2] = 0f
        }
        val upper = (topRow + 1) * stride
        for (i in 1..columns) {
            dense[upper + i] += dense[upper - stride + i]
            dense[upper - stride + i] = 0f
            dense[ny * stride + i] += dense[(ny + 1) * stride + i]
        }
        if (bed === WaterBed.None) return
        val firstSolid = clamp((highestGround / h).toInt(), topRow, ny - 1)
        for (c in at(0, firstSolid) until at(0, ny)) if (solid[c]) {
            dense[over[c]] += dense[c]
            dense[c] = 0f
        }
    }

    /** Along the walls water slides: beyond them it is as fast as beside them. */
    private fun border() {
        val upper = topRow * stride
        val below = (ny + 1) * stride
        for (i in 0..columns + 2) {
            u[upper + i] = u[upper + stride + i]
            u[below + i] = u[below - stride + i]
        }
        for (j in topRow..ny + 1) {
            val row = j * stride
            v[row] = v[row + 1]
            v[row + columns + 1] = v[row + columns]
            v[row + columns + 2] = v[row + columns]
        }
    }

    private fun force(dt: Float) {
        val ax = pullX * GRAVITY * dt
        val ay = pullY * GRAVITY * dt
        val keeps = 1f - friction * dt
        for (c in topRow * stride until places) {
            u[c] = u[c] * keeps + ax
            v[c] = v[c] * keeps + ay
        }
    }

    /** Nothing goes through the walls, and whoever is beside one goes with it. */
    private fun close() {
        val besideLeft = besideLeft
        val besideRight = besideRight
        for (c in topRow * stride until places) {
            if (uOpen[c] == 0f) u[c] = 0f
            if (vOpen[c] == 0f) v[c] = 0f
        }
        for (j in topRow - 1..ny) {
            u[at(0, j)] = besideLeft
            u[at(columns, j)] = besideRight
            u[at(columns + 1, j)] = besideRight
        }
        for (i in 0 until columns) v[at(i, topRow)] = topSpeed
    }

    /** One equation for each wet cell: as much water has to leave it as comes in. */
    private fun setUp(dt: Float) {
        val s = stride
        struck.fill(0f, topRow * s)
        firstRow = ny
        val columns = columns
        for (j in topRow until ny) for (c in at(0, j) until at(columns, j)) wet[c] = dense[c] > HALF_FULL && !solid[c]
        var n = 0
        isFull = true
        for (color in 0..1) {
            for (j in topRow until ny) {
                var i = (j + color) and 1
                while (i < columns) {
                    val c = at(i, j)
                    if (wet[c]) {
                        if (j < firstRow) firstRow = j
                        cells[n] = c
                        equation(n * TERMS, c, i, j, dt)
                        n++
                    }
                    i += 2
                }
            }
        }
        wetCells = n
        blockRight.fill(0f)
        blockDown.fill(0f)
        blockSum.fill(0f)
        for (k in 0 until n) block(k * TERMS, cells[k])
        // Where there is no water there is no push, also not left over from the step before
        for (c in topRow * s until places) if (!wet[c]) push[c] = 0f
        if (isFull) loosen()
    }

    /** Adds what a cell has to do with the blocks around its own. */
    private fun block(from: Int, c: Int) {
        val t = terms
        val b = blockOf[c]
        // From one middle to the next it is as many cells as a block has
        if (blockOf[c + 1] != b) blockRight[b] += t[from + 1] / BLOCK
        if (blockOf[c + stride] != b) blockDown[b] += t[from + 3] / BLOCK
        val toAir = t[from + 7] - t[from] - t[from + 1] - t[from + 2] - t[from + 3]
        // And to the air half a block more than from the cell
        if (toAir > 1e-4f) blockSum[b] += toAir / (1f + toAir * (BLOCK - 1) / 2f)
    }

    /** True while no water is anywhere at the air. */
    private var isFull = false

    /** Then nothing says how hard all of it is pressed, and the push would grow without end. */
    private fun loosen() {
        for (n in 0 until wetCells) {
            terms[n * TERMS + 7] *= 1.05f
            terms[n * TERMS + 5] /= 1.05f
        }
    }

    /** From a wet cell to the air at [next]: the surface lies between the two, and there is no push on it (Gibou and others). */
    @Suppress("NOTHING_TO_INLINE")
    private inline fun share(here: Float, next: Int): Float {
        val there = HALF_FULL - dense[next]
        return clamp(here / (here - max(there, 0.01f)), 0.15f, 1f)
    }

    private fun equation(to: Int, c: Int, i: Int, j: Int, dt: Float) {
        val s = stride
        val fl = uOpen[c]
        val fr = uOpen[c + 1]
        val fu = vOpen[c]
        val fd = vOpen[c + s]
        var flow = fr * u[c + 1] - fl * u[c] + fd * v[c + s] - fu * v[c]
        // Walls and the ground are closed, but they move
        if (i == 0) flow -= besideLeft
        if (i == columns - 1) flow += besideRight
        if (j == topRow) flow -= topSpeed
        if (solid[c + s] || j == ny - 1) flow += sinks[i]
        val here = HALF_FULL - dense[c]
        var sum = 0f
        var isOpen = false
        val t = terms
        t[to] = 0f
        t[to + 1] = 0f
        t[to + 2] = 0f
        t[to + 3] = 0f
        if (fl > 0f && !solid[c - 1]) {
            if (wet[c - 1]) { t[to] = fl; sum += fl } else { isOpen = true; sum += fl / share(here, c - 1) }
        }
        if (fr > 0f && !solid[c + 1]) {
            if (wet[c + 1]) { t[to + 1] = fr; sum += fr } else { isOpen = true; sum += fr / share(here, c + 1) }
        }
        if (fu > 0f && !solid[c - s]) {
            if (wet[c - s]) { t[to + 2] = fu; sum += fu } else { isOpen = true; sum += fu / share(here, c - s) }
        }
        if (fd > 0f && !solid[c + s]) {
            if (wet[c + s]) { t[to + 3] = fd; sum += fd } else { isOpen = true; sum += fd / share(here, c + s) }
        }
        if (isOpen) isFull = false
        struck[c] = max(0f, -flow)
        // Parcels that have come too close are let apart, and in the middle of the water also drawn together
        val crowd = dense[c] - 1f
        val isLast = i == columns - 1
        val apart = when {
            crowd > 0f -> min(crowd, 0.5f) * SPREAD
            isOpen || i == 0 || isLast || j == topRow || j == ny - 1 || solid[c + s] -> 0f
            else -> max(crowd, -0.3f) * SPREAD * 0.5f
        }
        t[to + 4] = (apart + swell) * h / dt - flow
        t[to + 5] = if (sum > 0f) 1f / sum else 0f
        t[to + 7] = sum
        // At a wall water can let go: it does not hang from the glass
        val hangs = (j == topRow && pullY > LETS_GO) || ((j == ny - 1 || solid[c + s]) && pullY < -LETS_GO) ||
            (i == 0 && (pullX > LETS_GO || leftSpeed < -PULLS_AWAY)) || (isLast && (pullX < -LETS_GO || rightSpeed > PULLS_AWAY))
        t[to + 6] = if (hangs) 0f else -Float.MAX_VALUE
    }

    /** Finds the push that solves all of them, from what it was before. */
    private fun solve() {
        sweep(BEFORE, OVER)
        for (round in 1..ROUNDS) {
            carryDown()
            sweep(AFTER, OVER)
        }
    }

    /** Makes each cell agree with its neighbors, one after the other and again and again. */
    private fun sweep(times: Int, over: Float) {
        val q = push
        val t = terms
        val s = stride
        val cells = cells
        for (sweep in 0 until times) {
            var k = 0
            for (n in 0 until wetCells) {
                val c = cells[n]
                val sum = t[k + 4] + t[k] * q[c - 1] + t[k + 1] * q[c + 1] + t[k + 2] * q[c - s] + t[k + 3] * q[c + s]
                q[c] = max(q[c] + (sum * t[k + 5] - q[c]) * over, t[k + 6])
                k += TERMS
            }
        }
    }

    /** What is still wrong in whole blocks is solved for the blocks, and each cell takes on what lies around it. */
    private fun carryDown() {
        val q = push
        val t = terms
        val s = stride
        val lacks = blockLacks
        val e = blockPush
        lacks.fill(0f)
        e.fill(0f)
        var k = 0
        for (n in 0 until wetCells) {
            val c = cells[n]
            // Where water lets go of a wall nothing is wrong
            if (q[c] > t[k + 6]) {
                lacks[blockOf[c]] += t[k + 4] + t[k] * q[c - 1] + t[k + 1] * q[c + 1] + t[k + 2] * q[c - s] + t[k + 3] * q[c + s] - t[k + 7] * q[c]
            }
            k += TERMS
        }
        val bs = blockStride
        val last = (columns + BLOCK - 1) / BLOCK
        val first = topRow / BLOCK + 1
        val lowest = (ny + BLOCK - 1) / BLOCK
        for (sweep in 0 until BLOCK_SWEEPS) for (color in 0..1) for (j in first..lowest) {
            var i = 1 + (j + color and 1)
            while (i <= last) {
                val b = j * bs + i
                val l = blockRight[b - 1]
                val r = blockRight[b]
                val a = blockDown[b - bs]
                val d = blockDown[b]
                val sum = blockSum[b] + l + r + a + d
                if (sum > 1e-4f) e[b] += ((lacks[b] + l * e[b - 1] + r * e[b + 1] + a * e[b - bs] + d * e[b + bs]) / sum - e[b]) * BLOCK_OVER
                i += 2
            }
        }
        // Between the middles of blocks it changes evenly, but not towards one without water
        for (n in 0 until wetCells) {
            val c = cells[n]
            val b = blockOf[c]
            val gx = ((c % s - 1) % BLOCK - (BLOCK - 1) / 2f) / BLOCK
            val gy = ((c / s - 1) % BLOCK - (BLOCK - 1) / 2f) / BLOCK
            val own = e[b]
            val across = if (gx < 0f) (if (blockRight[b - 1] > 0f) e[b - 1] - own else 0f) * -gx else (if (blockRight[b] > 0f) e[b + 1] - own else 0f) * gx
            val along = if (gy < 0f) (if (blockDown[b - bs] > 0f) e[b - bs] - own else 0f) * -gy else (if (blockDown[b] > 0f) e[b + bs] - own else 0f) * gy
            q[c] = max(q[c] + own + across + along, 0f)
        }
    }

    /** What is still wrong, as a share of all there was to do, for tests. */
    internal fun wrong(): Float {
        var all = 0.0
        var left = 0.0
        for (n in 0 until wetCells) {
            val c = cells[n]
            val k = n * TERMS
            val t = terms
            val r = t[k + 4] + t[k] * push[c - 1] + t[k + 1] * push[c + 1] + t[k + 2] * push[c - stride] + t[k + 3] * push[c + stride] - t[k + 7] * push[c]
            all += t[k + 4] * t[k + 4]
            if (push[c] > t[k + 6]) left += r * r
        }
        return sqrt(left / max(all, 1e-9)).toFloat()
    }

    /** What the push does to the speeds. */
    private fun apply() {
        val s = stride
        for (j in max(topRow, firstRow - 1) until ny) {
            for (c in at(0, j) until at(columns, j)) {
                if (uOpen[c] > 0f) u[c] -= gap(c - 1, c)
                if (vOpen[c] > 0f) v[c] -= gap(c - s, c)
            }
        }
        border()
    }

    /** Difference of the push between cell [a] and its neighbor [b] to the right or below. */
    private fun gap(a: Int, b: Int): Float {
        if (wet[a]) return if (wet[b]) push[b] - push[a] else if (solid[b]) 0f else -push[a] / share(HALF_FULL - dense[a], b)
        return if (!wet[b] || solid[a]) 0f else push[b] / share(HALF_FULL - dense[b], a)
    }

    /** Hands the speeds of the water on to the air around it, where parcels are on their way to. */
    private fun spread() {
        val s = stride
        for (c in max(topRow * s, s) until places - 1) {
            uKnown[c] = if (wet[c - 1] || wet[c]) 1 else 0
            vKnown[c] = if (wet[c - s] || wet[c]) 1 else 0
        }
        val from = max(topRow, firstRow - LAYERS - 1)
        for (layer in 1..LAYERS) {
            for (j in from until ny) for (c in at(0, j)..at(columns, j)) if (uKnown[c].toInt() == 0) spread(u, uKnown, c, layer)
            for (j in from..ny) for (c in at(0, j) until at(columns, j)) if (vKnown[c].toInt() == 0) spread(v, vKnown, c, layer)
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
        val px = px
        val py = py
        val vx = vx
        val vy = vy
        torn.fill(0f, topRow * stride)
        val per = 1f / h
        val s = stride
        val margin = h * MARGIN
        // Where the walls will be when the parcels have arrived
        val shift = leftSpeed * dt
        val left = margin + shift
        val right = max(left, width + rightSpeed * dt - margin)
        val ceiling = top + topSpeed * dt + margin
        val floor = floor - margin
        // Only from here on a parcel can be on the ground
        val nearGround = highestGround - margin
        val halfWay = dt * 0.5f * per
        val lastX = columns + 0.29f
        val firstY = topRow - 0.3f
        val lastY = ny - 0.01f
        isSpilling = maySpill > 0
        val spillsLeft = leftSpeed > 0f
        val spillsRight = rightSpeed < 0f
        var p = -1
        while (++p < count) {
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
            val my = min(max(gy + along * halfWay, firstY), lastY)
            i = (mx + 1f).toInt()
            j = (my + 0.5f).toInt()
            var nextX = px[p] + between(u, j * s + i, mx + 1f - i, my + 0.5f - j) * dt
            i = (mx + 0.5f).toInt()
            j = (my + 1f).toInt()
            var nextY = py[p] + between(v, j * s + i, mx + 0.5f - i, my + 1f - j) * dt
            if (maySpill > 0 && (spillsLeft && nextX < left || spillsRight && nextX > right)) {
                maySpill--
                spilled++
                // The last one takes its place, and is moved instead
                count--
                px[p] = px[count]
                py[p] = py[count]
                vx[p] = vx[count]
                vy[p] = vy[count]
                p--
                continue
            }
            if (nextX < left) { nextX = left; x = max(x, leftSpeed) }
            if (nextX > right) { nextX = right; x = min(x, rightSpeed) }
            nextX -= shift
            if (nextY < ceiling) { nextY = ceiling; y = max(y, topSpeed) }
            if (nextY > nearGround) {
                val under = min(floor, groundAt(nextX) - margin)
                if (nextY > under) { nextY = under; y = min(y, 0f) }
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
        /** Cells across the largest tank: just fine enough for a crest to fall over. */
        const val COLUMNS = 100
        const val PER_SIDE = 2
        const val STEP_S = 1f / 120f

        /** dp/s²: the tank seems nearly two meters wide, so waves take their time as large ones do. */
        const val GRAVITY = 2000f
        private const val TERMS = 8

        /** Cells across and down a block. */
        private const val BLOCK = 4

        /** Sweeps over all cells before and after what the blocks have found, and how often the two take turns. */
        private const val BEFORE = 2
        private const val AFTER = 2
        private const val ROUNDS = 2
        private const val OVER = 1.2f
        private const val BLOCK_SWEEPS = 6
        private const val BLOCK_OVER = 1.5f
        private const val SPREAD = 0.25f
        private const val LAYERS = 3
        private const val HALF_FULL = 0.5f

        /** How much of its own motion a parcel keeps: all of it is noise, and none of it is honey. */
        private const val LIVELY = 0.975f
        private const val FASTEST = 1600f
        private const val LETS_GO = 0.1f

        /** dp/s: from a wall that leaves faster than this the water comes off. */
        private const val PULLS_AWAY = 40f
        private const val SORT_EVERY = 12

        /** A wall that comes in may go over this much of the water on its way. The rest is wave enough. */
        private const val SPILLS = 0.65f

        /** Cells that parcels keep from the walls. */
        private const val MARGIN = 0.06f
        private const val LEAST_CELLS = 8
    }
}

@Suppress("NOTHING_TO_INLINE")
internal inline fun clamp(value: Float, low: Float, high: Float): Float = if (value < low) low else if (value > high) high else value

@Suppress("NOTHING_TO_INLINE")
internal inline fun clamp(value: Int, low: Int, high: Int): Int = if (value < low) low else if (value > high) high else value

/** The ground of a tank: how high it is at a place across, dp from the floor, in a tank of this width and height. */
fun interface WaterBed {
    fun height(x: Float, width: Float, height: Float): Float

    companion object {
        val None = WaterBed { _, _, _ -> 0f }

        /**
         * A beach on the left. Over it waves grow steep, break and run up, and little of them comes back. It
         * lies at the left wall, so of the beach of a tank [usual] dp wide a narrower one has the upper end.
         * The water stands [filled] of the tank's height, and the sand ends a little above it.
         *
         * On the left, because the moon and a setting sun always stand on the right: there the sea is deep
         * and their light comes through it.
         */
        fun beach(usual: Float, filled: Float) = WaterBed { x, _, height ->
            height * filled * ABOVE_WATER * SkyMath.smoothstep(usual * 0.30f, usual * 1.05f, usual - x)
        }

        private const val ABOVE_WATER = 1.05f
    }
}
