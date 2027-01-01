package com.sleetweather.core.shaders.wardrobe

import com.sleetweather.core.shaders.BoltRaster
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What an open shutter does to a picture of cells. Each cell of something quick is not stretched but spread: its light
 * goes in equal parts to all the cells that it has passed while the shutter was open, so it is as much fainter as it is
 * longer, and what is behind it shows through. Its way is its own, from the simulation, so of two boughs one may be
 * drawn out to the left and the next one stand sharp because it is just turning round. Together that is the mean of
 * all the pictures of that time, for the price of one.
 *
 * A thing at rest keeps its cells to the last bit. For one picture at a time; its arrays belong to the [LifeSpace].
 */
internal class Smear {
    private var size = 0
    private var red = NONE
    private var green = NONE
    private var blue = NONE
    private var depth = NONE

    /** How long the way of each cell is, in cells, and 0 for whatever is as good as still. */
    private var long = NONE

    /** That way in two stretches, four numbers for each cell: the later one first, to the right and down. */
    private var ways = NONE
    /** How much of it is covered. */
    private var much = NONE

    /** The shade on the glass where nothing stands, below 0 where it lies still. */
    private var dims = NONE

    /** What has been laid down in each cell: its light, and how much of it. */
    private var sums = NONE
    private var kept = IntArray(0)
    private var columns = 0
    private var rows = 0
    private var longest = 0f
    private val any = BooleanArray(LifeCanvas.BANDS)
    private val anyShade = BooleanArray(LifeCanvas.BANDS)

    /** Nothing is drawn out by more than [longest] cells. */
    fun begin(columns: Int, rows: Int, longest: Float) {
        // Two bands that are worked at together must not reach the same cell
        this.longest = min(longest, rows / BANDS / 2 - 1f)
        val n = columns * rows
        if (size < n) {
            drop()
            red = FloatArray(n)
            green = FloatArray(n)
            blue = FloatArray(n)
            depth = FloatArray(n)
            long = FloatArray(n)
            ways = FloatArray(n * 4)
            much = FloatArray(n)
            dims = FloatArray(n)
            sums = FloatArray(n * 4)
            kept = IntArray(n)
            size = n
        }
        this.columns = columns
        this.rows = rows
        any.fill(false)
        anyShade.fill(false)
        long.fill(0f, 0, n)
        depth.fill(FAR, 0, n)
        dims.fill(0f, 0, n)
        sums.fill(0f, 0, n * 4)
    }

    fun drop() {
        size = 0
        red = NONE
        green = NONE
        blue = NONE
        depth = NONE
        long = NONE
        ways = NONE
        much = NONE
        dims = NONE
        sums = NONE
        kept = IntArray(0)
    }

    /** The cell [at] is opaque, and how near. */
    fun still(at: Int, near: Float) {
        depth[at] = near
    }

    /** How many cells long a [way] of two stretches is, and 0 if it is as good as none. */
    fun long(way: FloatArray): Float {
        val whole = max(abs(way[0]), abs(way[1])) + max(abs(way[2]), abs(way[3]))
        return if (whole <= SHARP) 0f else whole
    }

    /**
     * The cell [at] has come along [way], [whole] cells long. ([r], [g], [b]) is the light of all of it that is [covered],
     * [argb] what is seen of it as it stands still, and 0 if that is nothing.
     */
    fun quick(at: Int, near: Float, way: FloatArray, whole: Float, r: Float, g: Float, b: Float, covered: Float, argb: Int, band: Int) {
        any[band] = true
        // From nothing on, so that no cell ever jumps from sharp to drawn out
        val keeps = min(if (whole < 1f + SHARP) (whole - SHARP) * (1f + SHARP) else whole, longest) / whole
        val soft = min(whole * keeps * SOFTENS, 1f)
        for (q in 0..3) ways[at * 4 + q] = way[q] * keeps
        if (argb == 0) {
            much[at] = covered * soft
            long[at] = -whole * keeps
            red[at] = r
            green[at] = g
            blue[at] = b
            return
        }
        depth[at] = near
        long[at] = whole * keeps
        much[at] = 1f + (covered - 1f) * soft
        red[at] = LINEAR[argb ushr 16 and 255].let { it + (r - it) * soft }
        green[at] = LINEAR[argb ushr 8 and 255].let { it + (g - it) * soft }
        blue[at] = LINEAR[argb and 255].let { it + (b - it) * soft }
    }

    /** On the glass at cell [at] lies a shade of [dim], and what throws it has come along [way]. */
    fun shade(at: Int, dim: Float, way: FloatArray, band: Int) {
        val whole = long(way)
        if (whole == 0f) {
            dims[at] = -dim
            return
        }
        anyShade[band] = true
        dims[at] = dim
        // A cell of which a part is covered has a way already, and it is that of its leaf
        if (long[at] != 0f) return
        val keeps = min(if (whole < 1f + SHARP) (whole - SHARP) * (1f + SHARP) else whole, longest) / whole
        for (q in 0..3) ways[at * 4 + q] = way[q] * keeps
    }

    private var shadeRgb = 0
    private var mostShade = 0f
    private var shadeTones = 0
    private val shadePart: (Int) -> Unit = { k -> spreadShade(k * 2 + odd) }
    private val mixShadePart: (Int) -> Unit = { mixShade(rows * it / LifeCanvas.BANDS, rows * (it + 1) / LifeCanvas.BANDS, out!!) }

    /** Gives the shade on the glass the same time as what throws it, before the things themselves are spread over it. [tones] steps of [rgb], up to [most]. */
    fun finishShade(crew: Crew?, cells: IntArray, rgb: Int, most: Float, tones: Int) {
        if (anyShade.none { it }) return
        out = cells
        shadeRgb = rgb and 0xFFFFFF
        mostShade = most
        shadeTones = tones
        for (n in 0..1) {
            odd = n
            crew.each((BANDS + 1 - n) / 2, shadePart)
        }
        crew.each(LifeCanvas.BANDS, mixShadePart)
        out = null
    }

    private fun spreadShade(band: Int) {
        val columns = columns
        val sums = sums
        for (r in rows * band / BANDS until rows * (band + 1) / BANDS) for (at in r * columns until (r + 1) * columns) {
            val dim = dims[at]
            if (dim == 0f) continue
            if (dim < 0f) {
                sums[at * 4] -= dim
                continue
            }
            sums[at * 4 + 1] = 1f
            var backX = at - r * columns + 0.5f
            var backY = r + 0.5f
            var aheadX = backX
            var aheadY = backY
            for (q in at * 4..at * 4 + 2 step 2) {
                val dx = ways[q]
                val dy = ways[q + 1]
                // Of a long way some places will do, others for each neighbor: a shade is soft
                val whole = max(abs(dx), abs(dy))
                val many = if (whole < SPARSE) whole.toInt() + 1 else SPARSE.toInt() + (whole - SPARSE).toInt() / 5
                val one = 0.5f * dim / many
                val per = 1f / many
                val first = if (whole < SPARSE) 0.5f else GRAINS[(r and 7) * 8 + (at and 7)]
                for (k in 0 until many) {
                    val part = (k + first) * per
                    val fx = backX - dx * part
                    val fy = backY - dy * part
                    if (fx >= 0f && fy >= 0f && fx < columns && fy < rows) {
                        val to = fy.toInt() * columns + fx.toInt()
                        sums[to * 4] += one
                        sums[to * 4 + 1] = 1f
                    }
                    // Where it has come from under the tree, nobody has seen it: it was there all the same
                    val gx = aheadX + dx * part
                    val gy = aheadY + dy * part
                    if (gx >= 0f && gy >= 0f && gx < columns && gy < rows && depth[gy.toInt() * columns + gx.toInt()] > FAR) sums[at * 4] += one
                }
                backX -= dx
                backY -= dy
                aheadX += dx
                aheadY += dy
            }
        }
    }

    private fun mixShade(from: Int, until: Int, out: IntArray) {
        for (r in from until until) for (c in 0 until columns) {
            val at = r * columns + c
            if (sums[at * 4] == 0f && sums[at * 4 + 1] == 0f) continue
            if (sums[at * 4 + 1] > 0f && depth[at] == FAR) {
                val step = floor(min(sums[at * 4], mostShade) * shadeTones + GRAINS[(r and 7) * 8 + (c and 7)]).toInt()
                out[at] = if (step <= 0) 0 else (step * 255 / shadeTones shl 24) or shadeRgb
            }
            sums[at * 4] = 0f
            sums[at * 4 + 1] = 0f
        }
    }

    private val spreadPart: (Int) -> Unit = { k -> spread(k * 2 + odd) }
    private val mixPart: (Int) -> Unit = { mix(rows * it / LifeCanvas.BANDS, rows * (it + 1) / LifeCanvas.BANDS, out!!) }
    private val keepPart: (Int) -> Unit = { out!!.copyInto(kept, columns * (rows * it / LifeCanvas.BANDS), columns * (rows * it / LifeCanvas.BANDS), columns * (rows * (it + 1) / LifeCanvas.BANDS)) }
    private var odd = 0
    private var out: IntArray? = null

    /** Spreads all that is quick over [cells]. */
    fun finish(crew: Crew?, cells: IntArray) {
        if (any.none { it }) return
        out = cells
        // What is between two bands that are worked at is never reached by both
        for (n in 0..1) {
            odd = n
            crew.each((BANDS + 1 - n) / 2, spreadPart)
        }
        crew.each(LifeCanvas.BANDS, keepPart)
        crew.each(LifeCanvas.BANDS, mixPart)
        out = null
    }

    private fun spread(band: Int) {
        val columns = columns
        for (r in rows * band / BANDS until rows * (band + 1) / BANDS) for (at in r * columns until (r + 1) * columns) {
            val isSeen = long[at] > 0f
            if (long[at] == 0f) continue
            val near = (if (isSeen) depth[at] else 0f) + GIVES
            val cr = red[at]
            val cg = green[at]
            val cb = blue[at]
            var fromX = at - r * columns + 0.5f
            var fromY = r + 0.5f
            // Each stretch has taken half of the time, however long it is
            for (q in at * 4..at * 4 + 2 step 2) {
                val dx = ways[q]
                val dy = ways[q + 1]
                val isFlat = abs(dx) >= abs(dy)
                val length = max(abs(dx), abs(dy))
                // A long way is laid down in some of its cells: its neighbors lie in between. What is thin has none
                val stride = if (much[at] < THIN) 1 else 1 + (length / DENSE).toInt()
                val first = if (stride > 1) (at + r * 2) % stride else 0
                val whole = length.toInt()
                val one = 0.5f * much[at] * stride / (1f + length)
                val per = if (length > 0f) 1f / length else 0f
                val stepX = dx * per
                val stepY = dy * per
                var k = first
                while (k <= whole + 1) {
                    val share = if (k <= whole) one else one * (length - whole)
                    val fx = fromX - stepX * k
                    val fy = fromY - stepY * k
                    k += stride
                    if (share <= 0f || fx < 0f || fy < 0f || fx >= columns || fy >= rows) break
                    if (stride > 1) {
                        lay(fy.toInt() * columns + fx.toInt(), near, share, cr, cg, cb)
                        continue
                    }
                    // Between two rows, or columns, it lies on both
                    val side = (if (isFlat) fy else fx) + 0.5f
                    val other = side.toInt()
                    val part = side - other
                    if (isFlat) {
                        val to = other * columns + fx.toInt()
                        if (part > 0f && other < rows) lay(to, near, share * part, cr, cg, cb)
                        if (other > 0) lay(to - columns, near, share * (1f - part), cr, cg, cb)
                    } else {
                        val to = fy.toInt() * columns + other
                        if (part > 0f && other < columns) lay(to, near, share * part, cr, cg, cb)
                        if (other > 0) lay(to - 1, near, share * (1f - part), cr, cg, cb)
                    }
                }
                fromX -= dx
                fromY -= dy
            }
        }
    }

    private fun lay(to: Int, near: Float, share: Float, r: Float, g: Float, b: Float) {
        // Behind what stands still before it, it is not seen
        if (depth[to] > near && long[to] == 0f) return
        val sums = sums
        val at = to * 4
        sums[at] += r * share
        sums[at + 1] += g * share
        sums[at + 2] += b * share
        sums[at + 3] += share
    }

    private fun mix(from: Int, until: Int, out: IntArray) {
        val columns = columns
        for (r in from until until) for (c in 0 until columns) {
            val at = r * columns + c
            val quick = sums[at * 4 + 3]
            if (quick <= 0f) continue
            val red = sums[at * 4]
            val green = sums[at * 4 + 1]
            val blue = sums[at * 4 + 2]
            val grain = GRAINS[(r and 7) * 8 + (c and 7)]
            if (quick >= 1f) {
                put(out, at, red / quick, green / quick, blue / quick, 1f, grain)
                continue
            }
            val rest = 1f - quick
            if (long[at] <= 0f) {
                val argb = out[at]
                val a = (argb ushr 24) / 255f * rest
                put(out, at, red + LINEAR[argb ushr 16 and 255] * a, green + LINEAR[argb ushr 8 and 255] * a, blue + LINEAR[argb and 255] * a, quick + a, grain)
                continue
            }
            // It has only just come here. For the rest of the time there was whatever is in the gaps ahead of it now, as those have come by before
            var steps = 0f
            var a = 0f
            var gaps = 0f
            var gr = 0f
            var gg = 0f
            var gb = 0f
            var fromX = c + 0.5f
            var fromY = r + 0.5f
            for (q in at * 4..at * 4 + 2 step 2) {
                val dx = ways[q]
                val dy = ways[q + 1]
                val many = max(abs(dx), abs(dy)).toInt() + 1
                // Each stretch counts as much as the other
                val one = 1f / many
                for (k in 1..many) {
                    val fx = fromX + dx * k * one
                    val fy = fromY + dy * k * one
                    if (fx < 0f || fy < 0f || fx >= columns || fy >= rows) break
                    steps += one
                    val from = fy.toInt() * columns + fx.toInt()
                    if (long[from] > 0f) continue
                    gaps += one
                    val argb = kept[from]
                    val part = (argb ushr 24) / 255f * one
                    a += part
                    gr += LINEAR[argb ushr 16 and 255] * part
                    gg += LINEAR[argb ushr 8 and 255] * part
                    gb += LINEAR[argb and 255] * part
                }
                fromX += dx
                fromY += dy
            }
            // And where there is no gap it is more of what goes by: in the thick of a crown are only more leaves behind
            val each = if (steps > 0f) rest / steps else 0f
            val even = 1f + rest * (if (steps > 0f) (steps - gaps) / steps else 1f) / quick
            put(out, at, red * even + gr * each, green * even + gg * each, blue * even + gb * each, quick * even + a * each, grain)
        }
    }

    private var dyeR = 0f
    private var dyeG = 0f
    private var dyeB = 0f

    /** For what flies by over a picture that is finished: first this, then [dye] and [lay] for each of it, and [finishAir]. */
    fun beginAir() = sums.fill(0f, 0, columns * rows * 4)

    fun dye(rgb: Int, room: LifeLight) {
        dyeR = LINEAR[rgb ushr 16 and 255] * room.red * room.red
        dyeG = LINEAR[rgb ushr 8 and 255] * room.green * room.green
        dyeB = LINEAR[rgb and 255] * room.blue * room.blue
    }

    /** Covers so much of the cell at ([x], [y]), unless something nearer stands there. */
    fun lay(x: Float, y: Float, near: Float, share: Float) {
        if (x < 0f || y < 0f || x >= columns || y >= rows) return
        val to = y.toInt() * columns + x.toInt()
        if (depth[to] > near) return
        sums[to * 4] += dyeR * share
        sums[to * 4 + 1] += dyeG * share
        sums[to * 4 + 2] += dyeB * share
        sums[to * 4 + 3] += share
    }

    fun finishAir(out: IntArray) {
        for (at in 0 until columns * rows) {
            val quick = sums[at * 4 + 3]
            if (quick <= 0f) continue
            val much = min(quick, 1f)
            val per = much / quick
            val argb = out[at]
            val a = (argb ushr 24) / 255f * (1f - much)
            put(
                out, at, sums[at * 4] * per + LINEAR[argb ushr 16 and 255] * a, sums[at * 4 + 1] * per + LINEAR[argb ushr 8 and 255] * a, sums[at * 4 + 2] * per + LINEAR[argb and 255] * a,
                much + a, GRAINS[(at / columns and 7) * 8 + (at % columns and 7)]
            )
        }
    }

    /** A light in premultiplied numbers as a cell of few tones. */
    private fun put(out: IntArray, at: Int, r: Float, g: Float, b: Float, a: Float, grain: Float) {
        val alpha = min(floor(a * SHARES + grain), SHARES)
        if (alpha <= 0f) {
            out[at] = 0
            return
        }
        val per = 1f / a
        val lr = sqrt(r * per)
        val lg = sqrt(g * per)
        val lb = sqrt(b * per)
        val value = (lr * 0.3f + lg * 0.6f + lb * 0.1f) * TONES
        val base = floor(value)
        val part = (value - base - 0.5f) * GRAIN + 0.5f
        val tone = (base + if (part > grain) 1f else 0f) / max(value, 1e-3f) * 255f
        out[at] = ((alpha / SHARES * 255f).toInt() shl 24) or (min(lr * tone, 255f).toInt() shl 16) or (min(lg * tone, 255f).toInt() shl 8) or min(lb * tone, 255f).toInt()
    }

    internal companion object {
        val NONE = FloatArray(0)
        fun between(a: Int, b: Int, part: Float) = LINEAR[a] + (LINEAR[b] - LINEAR[a]) * part

        /** From nothing to all of the mean light of a cell, and not only what most of it shows, over this part of a cell. */
        const val SOFTENS = 0.6f

        /** Cells: of a longer way not every one is taken. */
        const val DENSE = 5f
        const val THIN = 0.95f

        /** Places in which the shade of a stretch is laid down one by one. */
        const val SPARSE = 2f
        val LINEAR = FloatArray(256) { (it / 255f) * (it / 255f) }
        val GRAINS = FloatArray(64) { BoltRaster.bayer8(it and 7, it shr 3) }
        const val FAR = -1e9f

        /** Bands for the spreading: each at least twice as high as the longest way. */
        const val BANDS = 12

        /** Cells: what goes less far stays as sharp as it is. */
        const val SHARP = 0.25f

        /** What is as near as this to what it passes still goes before it, m of the canvas. */
        const val GIVES = 0.004f
        const val SHARES = 8f
        const val TONES = 15f
        const val GRAIN = 0.6f
    }
}
