package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The tree as it stands in still air: its wood in straight pieces, each on the one that bears it, and the
 * twigs with leaves on them. In meters, x to the east, y up and z towards the viewer, who looks north, from
 * the foot of the trunk. Grown from a seed, so it is the same tree every time.
 *
 * A bearing piece always has a lower number than what it bears.
 */
internal class Wood(seed: Int = SEED) {
    private val random = FastRandom(seed)

    var pieces = 0
        private set
    val parent = IntArray(MOST_PIECES)

    /** Where on its [parent] a piece begins, as a share of that one's length. */
    val along = FloatArray(MOST_PIECES)
    val x = FloatArray(MOST_PIECES)
    val y = FloatArray(MOST_PIECES)
    val z = FloatArray(MOST_PIECES)

    /** Which way it goes, a vector of length 1, and how far. */
    val dirX = FloatArray(MOST_PIECES)
    val dirY = FloatArray(MOST_PIECES)
    val dirZ = FloatArray(MOST_PIECES)
    val length = FloatArray(MOST_PIECES)
    val radius = FloatArray(MOST_PIECES)

    /** 0 for the trunk, 1 for a bough, 2 for a branch on it. */
    val order = IntArray(MOST_PIECES)

    var twigs = 0
        private set
    val twigOn = IntArray(MOST_TWIGS)
    val twigAlong = FloatArray(MOST_TWIGS)
    val twigX = FloatArray(MOST_TWIGS)
    val twigY = FloatArray(MOST_TWIGS)
    val twigZ = FloatArray(MOST_TWIGS)
    val twigLength = FloatArray(MOST_TWIGS)

    /** The bough a twig belongs to and the tuft on it: its leaves are lit as a part of both. */
    val twigBough = IntArray(MOST_TWIGS)
    val twigTuft = IntArray(MOST_TWIGS)
    var boughs = 0
        private set
    var tufts = 0
        private set

    init {
        grow()
        thicken()
        tuckIn()
    }

    /**
     * The lowest bough reached out below the crown to the left, as low boughs do for light, and spoiled its
     * outline. So it is grown like all others, for the lots of those to stay theirs, and then set higher on the
     * trunk, shorter and rising, until it closes the crown from below as the one on the other side does.
     */
    private fun tuckIn() {
        val first = pieceOf(LOWEST)
        var last = first
        for (t in 0 until twigs) if (twigBough[t] == LOWEST) last = max(last, twigOn[t])
        parent[first] = LOWEST_ON
        along[first] = LOWEST_AT
        // Turned about the level line across it, and a little about the trunk
        val flat = 1f / sqrt(dirX[first] * dirX[first] + dirZ[first] * dirZ[first])
        val awayX = dirX[first] * flat
        val awayZ = dirZ[first] * flat
        fun turned(dx: Float, dy: Float, dz: Float, set: (Float, Float, Float) -> Unit) {
            val away = dx * awayX + dz * awayZ
            val out = away * cos(LOWEST_RISES) - dy * sin(LOWEST_RISES)
            val up = away * sin(LOWEST_RISES) + dy * cos(LOWEST_RISES)
            val x = dx + (out - away) * awayX
            val z = dz + (out - away) * awayZ
            set(x * cos(LOWEST_TURNS) - z * sin(LOWEST_TURNS), up, x * sin(LOWEST_TURNS) + z * cos(LOWEST_TURNS))
        }
        for (i in first..last) {
            turned(dirX[i], dirY[i], dirZ[i]) { x, y, z ->
                dirX[i] = x
                dirY[i] = y
                dirZ[i] = z
            }
            length[i] *= LOWEST_LONG
            // As slender as the others, or it would stand stiff in a wind that bends them
            radius[i] *= LOWEST_LONG
            val on = parent[i]
            x[i] = x[on] + dirX[on] * length[on] * along[i]
            y[i] = y[on] + dirY[on] * length[on] * along[i]
            z[i] = z[on] + dirZ[on] * length[on] * along[i]
        }
        for (t in 0 until twigs) if (twigBough[t] == LOWEST) turned(twigX[t], twigY[t], twigZ[t]) { x, y, z ->
            twigX[t] = x
            twigY[t] = y
            twigZ[t] = z
        }
    }

    /** The piece with which a bough leaves the trunk. */
    private fun pieceOf(bough: Int): Int {
        var i = twigOn[(0 until twigs).first { twigBough[it] == bough }]
        while (order[parent[i]] > 0) i = parent[i]
        return i
    }

    private fun piece(on: Int, at: Float, dx: Float, dy: Float, dz: Float, long: Float, order: Int): Int {
        val i = pieces++
        parent[i] = on
        along[i] = at
        if (on >= 0) {
            x[i] = x[on] + dirX[on] * length[on] * at
            y[i] = y[on] + dirY[on] * length[on] * at
            z[i] = z[on] + dirZ[on] * length[on] * at
        }
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        dirX[i] = dx / l
        dirY[i] = dy / l
        dirZ[i] = dz / l
        length[i] = long
        this.order[i] = order
        return i
    }

    private fun twig(on: Int, at: Float, dx: Float, dy: Float, dz: Float, long: Float) {
        if (twigs == MOST_TWIGS) return
        val i = twigs++
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        twigOn[i] = on
        twigAlong[i] = at
        twigX[i] = dx / l
        twigY[i] = dy / l
        twigZ[i] = dz / l
        twigLength[i] = long
        twigBough[i] = boughs
        twigTuft[i] = tufts
    }

    private fun grow() {
        // The trunk goes on as a leader to the top, and is never quite straight
        val steps = floatArrayOf(1.4f, 1.5f, 1.7f, 1.8f, 1.8f, 1.7f, 1.6f, 1.5f, 1.4f, 1.3f)
        var on = -1
        var leanX = -0.05f
        var leanZ = 0f
        for ((n, step) in steps.withIndex()) {
            on = piece(on, 1f, leanX, 1f, leanZ, step, 0)
            val free = 0.08f + 0.03f * n
            leanX = (leanX * 0.3f + random.range(-free, free)).coerceIn(-0.26f, 0.26f)
            leanZ = (leanZ * 0.3f + random.range(-free, free)).coerceIn(-0.2f, 0.2f)
        }
        val trunk = pieces
        // Each bough reaches for a place of its own on the outside of a round crown. By the golden angle no two of
        // them have the same, as each looks for light where the others leave some
        var turn = FIRST_TURN
        for (n in 0 until BOUGHS) {
            val t = (n + 0.5f) / BOUGHS
            val top = HEIGHT * mix(0.17f, 0.93f, t.pow(0.94f)) + random.range(-0.4f, 0.4f)
            turn += GOLDEN + random.range(-0.22f, 0.22f)
            val reach = crownRadius(top / HEIGHT) * random.range(0.84f, 1.10f)
            // Low boughs come out below their ends and hang over, high ones begin deep inside and rise
            val from = (top - reach * mix(-0.05f, 1.15f, t) - 0.6f).coerceIn(HEIGHT * mix(0.135f, 0.30f, t), HEIGHT * mix(0.2f, 0.72f, t))
            var piece = 0
            while (piece < trunk - 1 && y[piece] + dirY[piece] * length[piece] < from) piece++
            val share = ((from - y[piece]) / (dirY[piece] * length[piece])).coerceIn(0f, 1f)
            boughs = n + 1
            bough(piece, share, turn, reach, top)
        }
        // The leader ends in a head of its own
        boughs++
        for (i in trunk - 3 until trunk) {
            tufts++
            crown(i, 6 + 3 * (i - trunk + 3), 1.1f)
        }
        boughs++
        tufts++
    }

    /** m from the trunk to the outside of the crown at a share of the height: broadest in the lower half, and round at the top. */
    private fun crownRadius(h: Float): Float {
        val i = (0 until SHAPE.size / 2 - 1).first { it == SHAPE.size / 2 - 2 || h < SHAPE[it * 2 + 2] }
        return mix(SHAPE[i * 2 + 1], SHAPE[i * 2 + 3], smoothstep(SHAPE[i * 2], SHAPE[i * 2 + 2], h))
    }

    private fun bough(on: Int, at: Float, turn: Float, reach: Float, top: Float) {
        val fromX = x[on] + dirX[on] * length[on] * at
        val fromY = y[on] + dirY[on] * length[on] * at
        val fromZ = z[on] + dirZ[on] * length[on] * at
        val toX = cos(turn) * reach
        val toZ = sin(turn) * reach
        val long = sqrt((toX - fromX) * (toX - fromX) + (top - fromY) * (top - fromY) + (toZ - fromZ) * (toZ - fromZ))
        val count = if (long > 5.6f) 5 else if (long > 3.6f) 4 else 3
        // An arch: up and out first, then over to its end
        val midX = mix(fromX, toX, 0.42f) + random.range(-0.7f, 0.7f)
        val midZ = mix(fromZ, toZ, 0.42f) + random.range(-0.7f, 0.7f)
        val midY = mix(fromY, top, 0.55f) + 0.13f * long + random.range(-0.2f, 0.5f)
        var parent = on
        var start = at
        var lastX = fromX
        var lastY = fromY
        var lastZ = fromZ
        var side = random.range(0f, 6.28f)
        for (k in 0 until count) {
            val t = (k + 1f) / count
            fun arch(a: Float, b: Float, c: Float) = (1f - t) * (1f - t) * a + 2f * t * (1f - t) * b + t * t * c
            val crooked = 0.16f * long / count
            val nextX = arch(fromX, midX, toX) + random.range(-crooked, crooked)
            val nextY = arch(fromY, midY, top) + random.range(-crooked, crooked)
            val nextZ = arch(fromZ, midZ, toZ) + random.range(-crooked, crooked)
            val dx = nextX - lastX
            val dy = nextY - lastY
            val dz = nextZ - lastZ
            parent = piece(parent, start, dx, dy, dz, sqrt(dx * dx + dy * dy + dz * dz), 1)
            start = 1f
            lastX = x[parent] + dirX[parent] * length[parent]
            lastY = y[parent] + dirY[parent] * length[parent]
            lastZ = z[parent] + dirZ[parent] * length[parent]
            if (k == 0) continue
            // Branches all around it, one after the other, which make its mass as thick as it is wide
            val many = if (k == 1 && count > 4) 1 else 2
            for (m in 0 until many) {
                val share = (k + (m + 0.6f) / many) / count
                side += GOLDEN + random.range(-0.4f, 0.4f)
                branch(parent, (m + 0.6f) / many, side, (1.1f + 0.24f * reach) * mix(1.12f, 0.72f, share) * random.range(0.8f, 1.15f))
            }
            tufts++
            crown(parent, if (k == count - 1) 4 else 1, 1.05f)
        }
    }

    /** A branch that leaves [on] to the [side], an angle around it. */
    private fun branch(on: Int, at: Float, side: Float, reach: Float) {
        // Across the bough, level and upright
        val flat = 1f / sqrt(dirX[on] * dirX[on] + dirZ[on] * dirZ[on] + 1e-4f)
        val ax = -dirZ[on] * flat
        val az = dirX[on] * flat
        val c = cos(side)
        // Hardly any hang straight down, where there is no light
        val s = sin(side) * (if (sin(side) < 0f) 0.55f else 0.95f) + 0.10f
        var dx = dirX[on] * 0.75f + ax * c
        var dy = dirY[on] * 0.4f + s
        var dz = dirZ[on] * 0.75f + az * c
        val count = if (reach > 2.5f) 3 else 2
        tufts++
        var parent = on
        var start = at
        for (k in 0 until count) {
            parent = piece(parent, start, dx, dy, dz, reach / count, 2)
            start = 1f
            dx = dirX[parent] + random.range(-0.3f, 0.3f)
            dy = dirY[parent] * 0.75f + random.range(-0.15f, 0.25f)
            dz = dirZ[parent] + random.range(-0.3f, 0.3f)
            crown(parent, if (k == count - 1) 4 else 1, 0.98f)
        }
    }

    /** [many] twigs with leaves around the piece [on], to all sides but most of them to the light. */
    private fun crown(on: Int, many: Int, long: Float) {
        for (i in 0 until many) {
            val at = if (many < 3) random.range(0.4f, 1f) else mix(0.35f, 1f, (i + random.next()) / many)
            val a = random.range(0f, 2f * PI.toFloat())
            val c = random.range(-0.75f, 1f)
            val s = sqrt(1f - c * c)
            twig(on, at, dirX[on] * 0.6f + cos(a) * s, dirY[on] * 0.45f + c * 0.8f, dirZ[on] * 0.6f + sin(a) * s, long * random.range(0.75f, 1.2f))
        }
    }

    /** As much wood in a branch as in all that it bears together, which is Leonardo's rule: so the stiffness follows from the shape. */
    private fun thicken() {
        val area = FloatArray(pieces)
        for (i in 0 until twigs) area[twigOn[i]] += TWIG_RADIUS * TWIG_RADIUS
        for (i in pieces - 1 downTo 0) {
            area[i] += WOOD_PER_METER * length[i]
            radius[i] = sqrt(area[i])
            if (parent[i] >= 0) area[parent[i]] += area[i]
        }
    }

    companion object {
        const val SEED = 7

        /** The bough that [tuckIn] sets anew: on which piece of the trunk and where on it, how long it is of what it was, and how far it is turned up and about the trunk. Tuned by eye. */
        const val LOWEST = 1
        private const val LOWEST_ON = 2
        private const val LOWEST_AT = 0.3f
        private const val LOWEST_LONG = 0.74f
        private const val LOWEST_RISES = 0.17f
        private const val LOWEST_TURNS = 0.1f
        const val HEIGHT = 17.9f
        private const val BOUGHS = 24
        private const val FIRST_TURN = 1.1f

        /** Share of the height, and how far the crown reaches there, m. */
        private val SHAPE = floatArrayOf(0.10f, 6.4f, 0.22f, 8.2f, 0.40f, 8.4f, 0.58f, 7.6f, 0.76f, 5.9f, 0.90f, 3.7f, 1.02f, 1.2f)
        private const val GOLDEN = 2.399963f
        const val MOST_PIECES = 640
        const val MOST_TWIGS = 1300

        /** Where a twig leaves its branch, m. */
        private const val TWIG_RADIUS = 0.0088f

        /** m² that a branch gains for each meter of its own: it grows thicker towards the trunk also where it bears nothing. */
        private const val WOOD_PER_METER = 0.00007f
    }
}
