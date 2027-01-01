package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Dye
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeFlats
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * What of a light far behind the tree gets through to the viewer, for each cell of its picture. Every leaf on the way
 * takes its share of the red, green and blue (Beer-Lambert), not only the one that is seen, so a thin edge is yellow,
 * a clump deep green and the middle of the crown dark. Wood lets nothing through.
 *
 * It knows nothing of any light, so it is as true for a picture that is some frames old as the picture itself:
 * [Backlight] puts the light in where the card is drawn.
 */
class ThroughCrown internal constructor() {
    var columns = 0
        private set
    var rows = 0
        private set

    /** 0..1: the share of each color that comes through what is there, without the gaps in it. */
    var red = NONE
        private set
    var green = NONE
        private set
    var blue = NONE
        private set

    /** 0..1: how much of the cell nothing stands before, and how much wood does. */
    var gap = NONE
        private set
    var solid = NONE
        private set

    /**
     * 0..1: a small gap with leaves all around it, which a light behind it makes a sparkle. Gaps open and close within a
     * picture or two as leaves flap, which is too quick for an eye: so a sparkle comes and goes in its own time, and one
     * whose gap has only moved on goes with it.
     */
    var pin = NONE
        private set

    /** The gaps of this picture alone, by number and by width, and the sparkles of the one before. */
    private var numbers = IntArray(0)
    private var widest = IntArray(0)
    private var gaps = NONE
    private var before = NONE
    private var hasBefore = false

    // One number for each sample
    private var w = 0
    private var h = 0
    private var takesRed = NONE
    private var takesGreen = NONE
    private var takesBlue = NONE
    private var wood = NONE
    private var things = NONE

    internal fun find(canvas: LifeCanvas, leaves: LifeFlats?, grain: FloatArray, layer: WoodLayer, columns: Int, rows: Int, fine: Int, samplesPerMeter: Float, cellDp: Float, isBlurred: Boolean, seconds: Float) {
        fit(columns, rows, fine)
        // What is quick has been in several places while the shutter was open
        val moments = if (isBlurred) MOMENTS else 1
        for (m in 0 until moments) {
            if (leaves != null) for (k in 0 until leaves.count) add(leaves, k, TAKES.getValue(leaves.dye[k]!!), (LEAST + OVER * grain[k]) * DENSE / moments, samplesPerMeter, m)
            canvas.forEachDrawn { mesh, _, _, _ ->
                add(mesh, samplesPerMeter, m, takenBy(mesh, layer), (if (mesh === layer.twigMesh) mesh.covers else 1f) / moments)
            }
        }
        val each = 1f / (fine * fine)
        for (r in 0 until rows) for (c in 0 until columns) {
            var sr = 0f
            var sg = 0f
            var sb = 0f
            var sGap = 0f
            var sWood = 0f
            for (y in r * fine until (r + 1) * fine) for (i in y * w + c * fine until y * w + (c + 1) * fine) {
                if (things[i] == 0f && wood[i] == 0f) {
                    sGap++
                    continue
                }
                val open = 1f - min(wood[i], 1f)
                val free = open * max(1f - things[i], 0f)
                sGap += free
                sWood += 1f - open
                sr += max(open * exp(-takesRed[i]) - free, 0f)
                sg += max(open * exp(-takesGreen[i]) - free, 0f)
                sb += max(open * exp(-takesBlue[i]) - free, 0f)
            }
            val at = r * columns + c
            red[at] = sr * each
            green[at] = sg * each
            blue[at] = sb * each
            // In the steps that a picture has, so that both painters find the same gaps
            gap[at] = (sGap * each * 255f + 0.5f).toInt() / 255f
            solid[at] = sWood * each
        }
        findGaps(cellDp)
        keepPins(cellDp, seconds)
    }

    /** What the GPU would write for a shader: with 1 red, green and gap, and with 2 blue, wood and sparkles. */
    internal fun asPicture(which: Int, out: IntArray): IntArray {
        fun part(of: FloatArray, i: Int) = (of[i].coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        val (a, b, c) = if (which == 1) listOf(red, green, gap) else listOf(blue, solid, pin)
        for (i in 0 until columns * rows) out[i] = (0xFF shl 24) or (part(a, i) shl 16) or (part(b, i) shl 8) or part(c, i)
        return out
    }

    private fun fit(columns: Int, rows: Int, fine: Int) {
        val n = columns * rows
        if (red.size < n) {
            red = FloatArray(n)
            green = FloatArray(n)
            blue = FloatArray(n)
            gap = FloatArray(n)
            solid = FloatArray(n)
            pin = FloatArray(n)
            gaps = FloatArray(n)
            numbers = IntArray(n)
            widest = IntArray(n)
            before = FloatArray(n)
        }
        if (columns != this.columns || rows != this.rows) hasBefore = false
        val samples = n * fine * fine
        if (wood.size < samples) {
            takesRed = FloatArray(samples)
            takesGreen = FloatArray(samples)
            takesBlue = FloatArray(samples)
            wood = FloatArray(samples)
            things = FloatArray(samples)
        }
        for (all in arrayOf(takesRed, takesGreen, takesBlue, wood, things)) all.fill(0f, 0, samples)
        this.columns = columns
        this.rows = rows
        w = columns * fine
        h = rows * fine
    }

    private fun take(i: Int, takes: FloatArray, much: Float) {
        takesRed[i] += takes[0] * much
        takesGreen[i] += takes[1] * much
        takesBlue[i] += takes[2] * much
    }

    private fun add(flats: LifeFlats, k: Int, takes: FloatArray, much: Float, scale: Float, moment: Int) {
        val ways = flats.ways
        val sx = flats.sx[k] - if (moment == 0) 0f else (ways[k * 4] + if (moment == 2) ways[k * 4 + 2] else 0f) * scale
        val sy = flats.sy[k] - if (moment == 0) 0f else (ways[k * 4 + 1] + if (moment == 2) ways[k * 4 + 3] else 0f) * scale
        val top = max((sy - flats.reachY[k] + 0.5f).toInt(), 0)
        val bottom = min((sy + flats.reachY[k] + 0.5f).toInt() - 1, h - 1)
        val left = max((sx - flats.reachX[k] + 0.5f).toInt(), 0)
        val right = min((sx + flats.reachX[k] + 0.5f).toInt() - 1, w - 1)
        val is1 = much * ONCE
        for (py in top..bottom) for (px in left..right) {
            val fx = px + 0.5f - sx
            val fy = py + 0.5f - sy
            if (abs(fx * flats.alongX[k] + fy * flats.alongY[k]) + abs(fx * flats.acrossX[k] + fy * flats.acrossY[k]) > 1f) continue
            val i = py * w + px
            take(i, takes, much)
            things[i] += is1
        }
    }

    /** With [takes] something thin, and without it wood. */
    private fun add(mesh: LifeMesh, scale: Float, moment: Int, takes: FloatArray?, share: Float) {
        val ways = mesh.ways.takeIf { moment > 0 }
        fun x(v: Int) = mesh.sx[v] - if (ways == null) 0f else (ways[v * 4] + if (moment == 2) ways[v * 4 + 2] else 0f) * scale
        fun y(v: Int) = mesh.sy[v] - if (ways == null) 0f else (ways[v * 4 + 1] + if (moment == 2) ways[v * 4 + 3] else 0f) * scale
        for (t in 0 until mesh.triangles) {
            val a = mesh.corner[t * 3]
            val b = mesh.corner[t * 3 + 1]
            val c = mesh.corner[t * 3 + 2]
            val x0 = x(a)
            val y0 = y(a)
            val x1 = x(b)
            val y1 = y(b)
            val x2 = x(c)
            val y2 = y(c)
            val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
            if (abs(area) < 1e-6f) continue
            val inv = 1f / area
            for (py in max((min(y0, min(y1, y2)) + 0.5f).toInt(), 0)..min((max(y0, max(y1, y2)) + 0.5f).toInt() - 1, h - 1)) {
                for (px in max((min(x0, min(x1, x2)) + 0.5f).toInt(), 0)..min((max(x0, max(x1, x2)) + 0.5f).toInt() - 1, w - 1)) {
                    val fx = px + 0.5f - x2
                    val fy = py + 0.5f - y2
                    val wa = (fx * (y1 - y2) + fy * (x2 - x1)) * inv
                    val wb = (fx * (y2 - y0) + fy * (x0 - x2)) * inv
                    if (wa < 0f || wb < 0f || wa + wb > 1f) continue
                    val i = py * w + px
                    if (takes == null) wood[i] += share else {
                        take(i, takes, share)
                        things[i] += share
                    }
                }
            }
        }
    }

    /** The widest place of each small gap. */
    private fun findGaps(cellDp: Float) {
        val ring = max(1, (RING_DP / cellDp + 0.5f).toInt())
        numbers.fill(0, 0, columns * rows)
        for (r in ring until rows - ring) for (c in ring until columns - ring) {
            val at = r * columns + c
            val here = gap[at]
            if (here < PIN_FROM) continue
            var around = 0f
            var isBest = true
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                around += gap[at + (dy * columns + dx) * ring]
                val beside = gap[at + dy * columns + dx]
                if (beside > here || (beside == here && dy * 2 + dx > 0)) isBest = false
            }
            around /= 8f
            if (!isBest || around > OPEN_AT) continue
            numbers[at] = numberOf(min((here - PIN_FROM) / (1f - PIN_FROM) * 1.5f, 1f) * min((OPEN_AT - around) / 0.25f, 1f), c, r)
        }
        // Each stands by itself: of those near each other only the widest stays, which has the highest number far around
        val apart = (APART_DP / cellDp + 0.5f).toInt()
        for (r in 0 until rows) for (c in 0 until columns) {
            var most = 0
            for (i in r * columns + max(c - apart, 0)..r * columns + min(c + apart, columns - 1)) if (Integer.compareUnsigned(numbers[i], most) > 0) most = numbers[i]
            widest[r * columns + c] = most
        }
        for (r in 0 until rows) for (c in 0 until columns) {
            val here = numbers[r * columns + c]
            val isWidest = here != 0 && (max(r - apart, 0)..min(r + apart, rows - 1)).none { Integer.compareUnsigned(widest[it * columns + c], here) > 0 }
            gaps[r * columns + c] = if (isWidest) (here ushr 2 * PLACE_BITS) / WIDTHS.toFloat() else 0f
        }
    }

    /** Higher for a wider gap, and of two that are alike for the later one. Never the same for two, and 0 is none. */
    private fun numberOf(wide: Float, column: Int, row: Int) =
        if (wide <= 0f) 0 else max((wide * WIDTHS + 0.5f).toInt(), 1) shl 2 * PLACE_BITS or (row shl PLACE_BITS) or column

    /** Lets the sparkles follow the gaps, [seconds] after the last picture. */
    private fun keepPins(cellDp: Float, seconds: Float) {
        val was = pin
        pin = before
        before = was
        val isNew = !hasBefore || seconds < 0f || seconds > FORGETS_S
        hasBefore = true
        if (isNew) {
            gaps.copyInto(pin, 0, 0, columns * rows)
            return
        }
        val near = max(1, (MOVES_DP / cellDp + 0.5f).toInt())
        val up = seconds / COMES_S
        val down = seconds / GOES_S
        for (r in 0 until rows) for (c in 0 until columns) {
            val at = r * columns + c
            val here = gaps[at]
            var most = 0f
            var isBeside = false
            for (y in max(r - near, 0)..min(r + near, rows - 1)) for (x in max(c - near, 0)..min(c + near, columns - 1)) {
                most = max(most, was[y * columns + x])
                if (gaps[y * columns + x] > 0f) isBeside = true
            }
            pin[at] = if (here > most) min(here, most + up) else if (here > 0f) max(here, most - down) else if (isBeside) 0f else max(was[at] - down, 0f)
        }
    }

    internal companion object {
        private val NONE = FloatArray(0)

        /** The tree and the two that tell what it lets through, one below the other, where the GPU paints them. */
        const val PICTURES = 3

        /** What something that is no leaf takes of the light, and null for wood, which takes all. */
        fun takenBy(mesh: LifeMesh, layer: WoodLayer): FloatArray? = when {
            mesh === layer.woodMesh || mesh === layer.twigMesh -> null
            mesh === layer.snowMesh -> SNOW
            // The ground is a disc of few triangles
            mesh.triangles < GROUND_TO -> GROUND
            else -> GRASS
        }

        const val MOMENTS = 3

        /** A leaf takes so much more or less than another, as it is thick or hangs aslant. */
        const val LEAST = 0.55f
        const val OVER = 0.9f

        /** The crown is this much thinner than its leaves would make it: most of them are no wider than what is drawn of them, and light finds its way around. */
        const val DENSE = 0.85f
        const val ONCE = 4f
        const val GROUND_TO = 40

        /** dp around a gap in which there have to be leaves. */
        const val RING_DP = 3.6f
        const val APART_DP = 6.5f
        const val PIN_FROM = 0.35f
        const val OPEN_AT = 0.55f

        /** A gap has one of so many widths, and a number of 32 bits has room for that, its row and its column. */
        const val WIDTHS = 1023
        const val PLACE_BITS = 11

        /** How long a sparkle takes to come and to go, s, and how far its gap may get from one picture to the next. */
        const val COMES_S = 0.14f
        const val GOES_S = 0.24f
        const val MOVES_DP = 2.2f

        /** After such a pause all of them are new. */
        const val FORGETS_S = 0.5f

        // What a leaf takes of the red, green and blue. Green ones keep the red and even more the blue, autumn's have lost what took the red
        private val SUMMER = floatArrayOf(0.55f, 0.24f, 1.55f)
        val TAKES: Map<Dye, FloatArray> = mapOf(
            TreeDyes.LEAF to SUMMER, TreeDyes.PALE to SUMMER,
            TreeDyes.LEAF_COOL to floatArrayOf(0.70f, 0.28f, 1.40f),
            TreeDyes.LEAF_WARM to floatArrayOf(0.40f, 0.21f, 1.65f),
            TreeDyes.LEAF_LIT to floatArrayOf(0.40f, 0.21f, 1.65f),
            TreeDyes.FRESH to floatArrayOf(0.27f, 0.10f, 1.30f), TreeDyes.FRESH_PALE to floatArrayOf(0.27f, 0.10f, 1.30f),
            TreeDyes.TINGED to floatArrayOf(0.26f, 0.22f, 1.50f),
            TreeDyes.TINGED_WARM to floatArrayOf(0.18f, 0.27f, 1.60f),
            TreeDyes.GOLD to floatArrayOf(0.10f, 0.28f, 1.70f),
            TreeDyes.COPPER to floatArrayOf(0.14f, 0.52f, 1.90f),
            TreeDyes.RUST to floatArrayOf(0.24f, 0.80f, 1.90f),
            TreeDyes.STRAW to floatArrayOf(0.14f, 0.30f, 1.20f),
            TreeDyes.BROWN to floatArrayOf(0.50f, 0.90f, 1.80f)
        )
        val GRASS = floatArrayOf(0.60f, 0.25f, 1.40f)
        val GROUND = floatArrayOf(4f, 4f, 4f)
        val SNOW = floatArrayOf(0.34f, 0.26f, 0.18f)
    }
}
