package com.sleetweather.core.shaders

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The air in the water of a [WaterTank] and the water in its air. Where water falls onto water or
 * tears, it takes air with it, and the harder the more. What becomes of a fleck depends only on where
 * it is (after Ihmsen and others, "Unified Spray, Foam and Bubbles"): in the air it is spray and falls,
 * under water it is a bubble that rises, and at the surface it is foam, floats along and dissolves.
 *
 * Each has its own place between the front and the back of the tank, so foam lies on the surface as
 * patches and not as a line.
 */
class WaterFroth(private val tank: WaterTank, private val surface: WaterSurface, seed: Int = 3) {
    private val random = SeaRandom(seed)
    var count = 0
        private set
    val x = FloatArray(MOST)
    val y = FloatArray(MOST)

    /** 0 at the front glass, 1 at the back. */
    val z = FloatArray(MOST)
    private val vx = FloatArray(MOST)
    private val vy = FloatArray(MOST)

    /** Seconds left, and how many it began with. */
    val left = FloatArray(MOST)
    val whole = FloatArray(MOST)
    val kind = ByteArray(MOST)
    private var owed = 0f
    private var wander = 0f

    private val nx = tank.nx
    private val ny = tank.ny

    /** How much foam lies in each cell of the tank, in [SLICES] from its front to its back. */
    private val foam = FloatArray(nx * ny * SLICES)

    /** How many bubbles are seen in each cell: those near the front, and those behind them less. */
    private val air = FloatArray(nx * ny)

    /** How far the skin of the water has drifted at each place across, and with it the holes in the foam. */
    private val drift = FloatArray(nx)
    private val wasDrift = FloatArray(nx)
    private var drifts = nx

    fun clear() {
        count = 0
        drift.fill(0f)
    }

    fun step(dt: Float) {
        born(dt)
        carry(dt)
        val pull = WaterTank.GRAVITY
        val gx = tank.pullX
        val gy = tank.pullY
        val right = tank.width - 0.5f
        val ceiling = tank.top + 0.5f
        val shifted = tank.shifted
        var i = 0
        while (i < count) {
            // The wall from which all is counted may have gone on
            x[i] -= shifted
            val depth = surface.at(x[i], y[i])
            val wx = tank.across(x[i], y[i])
            val wy = tank.along(x[i], y[i])
            var spent = dt
            when {
                depth > IN_AIR -> {
                    kind[i] = SPRAY
                    vx[i] += gx * pull * dt
                    vy[i] += gy * pull * dt
                    // Air holds small drops back
                    val drag = 1f - 0.8f * dt
                    vx[i] *= drag
                    vy[i] *= drag
                    spent = dt * 0.6f
                }
                depth < -UNDER -> {
                    kind[i] = BUBBLE
                    val near = min(1f, dt * 14f)
                    val rise = RISE * (0.5f + whole[i] / LONGEST)
                    vx[i] += (wx - gx * rise - vx[i]) * near
                    vy[i] += (wy - gy * rise - vy[i]) * near
                    spent = dt * 0.35f
                }
                else -> {
                    if (kind[i] == SPRAY && left[i] > 0.5f) left[i] *= 0.5f
                    kind[i] = FOAM
                    vx[i] = wx
                    vy[i] = wy
                    // Back onto the surface
                    val off = depth.coerceIn(-1f, 1f) * min(1f, dt * 20f) * 1.5f
                    x[i] -= surface.slopeX(x[i], y[i]) * off
                    y[i] -= surface.slopeY(x[i], y[i]) * off
                    z[i] = (z[i] + (random.next() - 0.5f) * dt * 0.5f).coerceIn(0f, 1f)
                }
            }
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            left[i] -= spent
            if (tank.isRunOver(x[i])) left[i] = 0f
            if (x[i] < 0.5f) { x[i] = 0.5f; vx[i] = abs(vx[i]) * 0.2f }
            if (x[i] > right) { x[i] = right; vx[i] = -abs(vx[i]) * 0.2f }
            if (y[i] < ceiling) { y[i] = ceiling; vy[i] = abs(vy[i]) * 0.2f }
            val ground = tank.groundAt(x[i]) - 0.5f
            if (y[i] > ground) {
                // The sand drinks what falls onto it, and bubbles stay over it
                if (kind[i] == SPRAY) left[i] = 0f
                y[i] = ground
                vy[i] = -abs(vy[i]) * 0.2f
            }
            if (left[i] <= 0f) {
                count--
                x[i] = x[count]; y[i] = y[count]; z[i] = z[count]
                vx[i] = vx[count]; vy[i] = vy[count]
                left[i] = left[count]; whole[i] = whole[count]; kind[i] = kind[count]
            } else {
                i++
            }
        }
    }

    private fun carry(dt: Float) {
        drift.copyInto(wasDrift)
        val columns = tank.columns
        // Water comes into new columns with the drift of the last one before them
        if (columns > drifts) for (i in drifts until columns) wasDrift[i] = wasDrift[drifts - 1]
        drifts = columns
        for (i in 0 until columns) {
            var j = tank.topRow
            while (j < ny - 1 && !tank.wet[tank.at(i, j)]) j++
            val x = (i + 0.5f) * tank.h
            val moved = tank.across(x, (j + 0.5f) * tank.h) * dt
            val from = clamp((x - moved + tank.shifted) / tank.h - 0.5f, 0f, columns - 1.001f)
            val k = from.toInt()
            val before = wasDrift[k] + (wasDrift[k + 1] - wasDrift[k]) * (from - k)
            // Slowly back, or a whirl would wind it up without end
            drift[i] = ((before - moved) * (1f - 0.4f * dt)).coerceIn(-300f, 300f)
        }
        // Water that is pressed together does not press the holes into stripes
        var before = drift[0]
        for (i in 1 until columns - 1) {
            val here = drift[i]
            drift[i] = here + (before - 2f * here + drift[i + 1]) * 0.15f
            before = here
        }
    }

    /** Where the water that is now at [x] had been, for a pattern that floats with it. */
    fun origin(x: Float): Float = x + seenTravelled + driftAt(x)

    internal fun driftAt(x: Float): Float {
        val at = clamp(x / tank.h - 0.5f, 0f, seenColumns - 1.001f)
        val i = at.toInt()
        return seenDrift[i] + (seenDrift[i + 1] - seenDrift[i]) * (at - i)
    }

    // All of the picture is of one moment, also if the water has moved on
    private val seenDrift = FloatArray(nx)
    private var seenTravelled = 0f
    private var seenColumns = nx

    // Where there is any at all
    private val foamIn = BooleanArray(nx + 1)
    private val airIn = BooleanArray(ny + 1)

    /** False where no foam is near, whatever the height. */
    fun hasFoamAt(x: Float): Boolean = foamIn[clamp((x / tank.h).toInt(), 0, nx)]
    fun hasAirAt(y: Float): Boolean = airIn[clamp((y / tank.h).toInt(), 0, ny)]

    /** Adds up the flecks for a picture. Until the next time all that is asked about places is of now. */
    fun gather() {
        drift.copyInto(seenDrift)
        seenTravelled = tank.travelled
        seenColumns = tank.columns
        foam.fill(0f)
        air.fill(0f)
        foamIn.fill(false)
        airIn.fill(false)
        for (n in 0 until count) {
            val fresh = min(1f, left[n] / whole[n] * 1.8f)
            val gx = clamp(x[n] / tank.h - 0.5f, 0f, tank.columns - 1.001f)
            val gy = clamp(y[n] / tank.h - 0.5f, 0f, ny - 1.001f)
            val i = gx.toInt()
            val j = gy.toInt()
            val tx = gx - i
            val ty = gy - j
            if (kind[n] == FOAM) {
                for (near in max(0, i - FRAYS)..min(nx, i + FRAYS + 1)) foamIn[near] = true
                val gz = z[n] * (SLICES - 1.001f)
                val k = gz.toInt()
                val tz = gz - k
                add(foam, k * nx * ny + j * nx + i, tx, ty, fresh * (1f - tz))
                add(foam, (k + 1) * nx * ny + j * nx + i, tx, ty, fresh * tz)
            } else if (kind[n] == BUBBLE) {
                for (near in max(0, j - 1)..min(ny, j + 2)) airIn[near] = true
                add(air, j * nx + i, tx, ty, fresh * (1f - 0.7f * z[n]))
            }
        }
    }

    private fun add(to: FloatArray, at: Int, tx: Float, ty: Float, part: Float) {
        to[at] += part * (1f - tx) * (1f - ty)
        to[at + 1] += part * tx * (1f - ty)
        to[at + nx] += part * (1f - tx) * ty
        to[at + nx + 1] += part * tx * ty
    }

    /** How much foam lies around a place, 1 where it covers the water. */
    fun foamAt(x: Float, y: Float, z: Float): Float {
        val gz = z.coerceIn(0f, 1f) * (SLICES - 1.001f)
        val k = gz.toInt()
        val near = sample(foam, k * nx * ny, x, y)
        return (near + (sample(foam, (k + 1) * nx * ny, x, y) - near) * (gz - k)) * SLICES / COVERS
    }

    fun airAt(x: Float, y: Float): Float = sample(air, 0, x, y) / HAZE

    private fun sample(of: FloatArray, start: Int, x: Float, y: Float): Float {
        val gx = clamp(x / tank.h - 0.5f, 0f, seenColumns - 1.001f)
        val gy = clamp(y / tank.h - 0.5f, 0f, ny - 1.001f)
        val i = gx.toInt()
        val j = gy.toInt()
        val tx = gx - i
        val at = start + j * nx + i
        val a = of[at] + (of[at + 1] - of[at]) * tx
        val b = of[at + nx] + (of[at + nx + 1] - of[at + nx]) * tx
        return a + (b - a) * (gy - j)
    }

    /** Lays the foam into a [WaterAtlas] from its row [row] on, 1 where it covers the water. */
    internal fun write(to: ShortArray, columns: Int, row: Int, points: Int) {
        val across = min(seenColumns, points)
        val share = SLICES / COVERS
        val slice = nx * ny
        for (j in tank.topRow until ny) {
            var at = (row + j - tank.topRow) * columns * 4
            to.fill(0, at, at + columns * 4)
            for (i in 0 until across) {
                if (foamIn[i]) for (k in 0 until SLICES) {
                    val much = foam[k * slice + j * nx + i]
                    if (much > 0f) to[at + (k shr 2) * nx * 4 + (k and 3)] = WaterAtlas.half(much * share)
                }
                at += 4
            }
        }
    }

    /** New flecks where the water has just been torn or thrown together. */
    private fun born(dt: Float) {
        wander += dt * 0.05f
        for (j in tank.topRow until tank.ny) for (i in 0 until tank.columns) {
            val c = tank.at(i, j)
            // Only near the air: deep down water rubs against the bed, and that makes no foam
            if (!tank.wet[c] || surface.awayFromAir(c) > TAKES_AIR) continue
            // Where a wave runs out over the sand its last water is thin. It parts all the time, but quietly
            val thin = clamp(1f - (tank.groundAt((i + 0.5f) * tank.h) - (j + 0.5f) * tank.h) / SHALLOW_DP, 0f, 1f)
            val calm = thin * QUIET
            val hit = min(tank.struck[c] - BLOWS - calm * 1.5f, 400f)
            val torn = sqrt(tank.torn[c] / 4f) - TEARS - calm
            if (hit <= 0f && torn <= 0f) continue
            owed += (max(0f, hit) * PER_HIT + max(0f, torn) * PER_TEAR) * dt
            while (owed >= 1f) {
                owed -= 1f
                // The more there is, the less comes, so that a storm does not end at a limit
                if (random.next() * MOST > count) add(i, j, max(0f, hit) + max(0f, torn) * 6f)
            }
        }
    }

    private fun add(i: Int, j: Int, force: Float) {
        val n = count++
        x[n] = min((i + random.next()) * tank.h, tank.width)
        y[n] = (j + random.next()) * tank.h
        // Not all along a crest breaks at once: of two places the one where it does more
        val a = random.next()
        val b = random.next()
        val along = (x[n] + tank.travelled) * 0.011f
        z[n] = if (WaterRipples.at(along, a * 0.55f + wander) > WaterRipples.at(along, b * 0.55f + wander)) a else b
        val angle = random.next() * 6.2832f
        val scatter = min(force, 260f) * 0.45f * random.next()
        vx[n] = tank.across(x[n], y[n]) + cos(angle) * scatter - tank.pullX * scatter * 0.5f
        vy[n] = tank.along(x[n], y[n]) + sin(angle) * scatter - tank.pullY * scatter * 0.5f
        // Most are gone soon, and a few stay long: so a patch thins out and does not vanish
        val r = random.next()
        whole[n] = SHORTEST + (LONGEST - SHORTEST) * r * r
        left[n] = whole[n]
        kind[n] = BUBBLE
    }

    companion object {
        const val MOST = 2600
        internal const val SLICES = 7

        /** Cells from where foam is seen to where its flecks are, at the most: its patches are ragged. */
        private const val FRAYS = 8

        /** So many flecks to a cell and a slice cover it, and so many bubbles make it milky. */
        private const val COVERS = 4.5f
        private const val HAZE = 3.2f
        const val SPRAY: Byte = 0
        const val FOAM: Byte = 1
        const val BUBBLE: Byte = 2
        private const val IN_AIR = 2.2f
        private const val UNDER = 2.5f

        /** dp/s that a large bubble rises. */
        private const val RISE = 75f
        private const val SHORTEST = 0.35f
        private const val LONGEST = 5f

        /** Flecks a second from a cell, for each dp/s of a blow and of parcels that part. */
        private const val PER_HIT = 1.1f
        private const val PER_TEAR = 7f
        private const val TEARS = 16f
        private const val BLOWS = 55f
        private const val TAKES_AIR = 4

        /** In water less deep than this, dp, it takes up to so much more to make foam. */
        private const val SHALLOW_DP = 14f
        private const val QUIET = 32f
    }
}
