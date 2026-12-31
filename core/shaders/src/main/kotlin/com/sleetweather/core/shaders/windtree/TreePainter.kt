package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.bayer8
import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeLight
import com.sleetweather.core.shaders.wardrobe.LifeSpace
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.wardrobe.each
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Draws a [LivingTree] into cells, with the canvas, the light and the kind of tones of the clothes in What to
 * Wear: every leaf is a small kite, every piece of wood a round rod. What makes a crown of ten thousand of them
 * read at one glance is where they look: a leaf is lit as a part of its tuft and its bough and only a little by
 * itself, so masses are round and dark between each other.
 *
 * Whatever is quick is drawn out along the way it has gone, by its speed in the simulation ([Twigs.EXPOSURE]) and
 * never by what the last picture showed: so it is the same at every frame rate, and a tree that stands still has none.
 */
class TreePainter internal constructor(private val tree: LivingTree, private val crew: Crew?, space: LifeSpace = LifeSpace()) {
    constructor(tree: LivingTree) : this(tree, null)

    private val foliage = tree.foliage
    private val wood = tree.wood
    private val twigs = tree.twigs
    private val days = tree.days
    private val canvas = LifeCanvas(crew, space)
    private val woodLayer = WoodLayer(tree)
    private val meadow = MeadowLayer(tree)
    private val hung = BooleanArray(twigs.leaves) { tree.days.falls[it] < foliage.leaves }
    private val leafMesh = kites((0 until twigs.leaves).count { hung[it] })
    private val trailMesh = kites((0 until twigs.leaves).count { hung[it] })

    /** Whether a leaf of each part is quick enough for a trail. */
    private val trails = BooleanArray(PARTS)
    private val firstLeaf = IntArray(twigs.count + 1).also { all -> for (t in 0 until twigs.count) all[t + 1] = all[t] + (0 until Twigs.LEAVES).count { hung[t * Twigs.LEAVES + it] } }

    // The middles of tufts and boughs, for where their leaves look
    private val tuftX = FloatArray(wood.tufts + 1)
    private val tuftY = FloatArray(wood.tufts + 1)
    private val tuftZ = FloatArray(wood.tufts + 1)
    private val tuftOf = FloatArray(wood.tufts + 1)
    private val boughX = FloatArray(wood.boughs + 1)
    private val boughY = FloatArray(wood.boughs + 1)
    private val boughZ = FloatArray(wood.boughs + 1)
    private val boughOf = FloatArray(wood.boughs + 1)
    private val middles = arrayOf(tuftX, tuftY, tuftZ, tuftOf, boughX, boughY, boughZ, boughOf)

    private val flurry = FlurryPainter(tree)
    private var clear = IntArray(0)
    private var view = TreeView(0f, 0f, 1f)

    /** What of the last picture is brighter than white where a display can show it. */
    val glints: Glints get() = flurry.glints

    /** Words stand in these rectangles of the picture, as left, top, right and bottom in cells: leaves are dark behind them, and no snow is bright. */
    fun keepClear(cells: IntArray) {
        clear = cells
    }

    /** Leaves that get behind a word lose half of their light, over the last cells before it in the steps of the matrix. */
    private fun dim(columns: Int, rows: Int, out: IntArray) {
        for (k in clear.indices step 4) {
            for (r in max(clear[k + 1] - SOFT, 0) until min(clear[k + 3] + SOFT, rows)) for (c in max(clear[k] - SOFT, 0) until min(clear[k + 2] + SOFT, columns)) {
                val argb = out[r * columns + c]
                if (argb ushr 24 != 255) continue
                val off = max(max(clear[k] - c, c - clear[k + 2] + 1), max(clear[k + 1] - r, r - clear[k + 3] + 1))
                if (off > 0 && off > bayer8(c, r) * (SOFT + 1)) continue
                out[r * columns + c] = (0xFF000000.toInt()) or ((argb shr 1) and 0x7F7F7F)
            }
        }
    }

    /**
     * [columns] x [rows] cells of [cellDp] each into [out], 0 where the glass is seen. [fine] samples to a cell.
     */
    fun paint(view: TreeView, columns: Int, rows: Int, cellDp: Float, fine: Int, light: RoomLight, out: IntArray, snowLight: SnowLight = SnowLight.DAY) {
        this.view = view
        canvas.size(columns, rows, fine)
        canvas.begin(1f / (cellDp * TreeView.DP), view.footX / cellDp, view.footY / cellDp, 0f)
        middles()
        crew.each(PARTS, layPart)
        if (foliage.leaves > 0f) canvas.draw(leafMesh, Foliage.ART)
        if (trails.any { it }) canvas.draw(trailMesh, Foliage.ART, isSame = true)
        woodLayer.draw(canvas, view, cellDp)
        meadow.draw(canvas, view, cellDp)
        canvas.finish(LifeLight(light.red, light.green, light.blue, light.key), out)
        dim(columns, rows, out)
        flurry.paint(view, columns, rows, cellDp, snowLight, clear, out)
    }

    private fun middles() {
        for (sums in middles) sums.fill(0f)
        for (t in 0 until twigs.count) {
            val l = wood.twigLength[t] * 0.6f
            val x = twigs.x[t] + twigs.dirX[t] * l
            val y = twigs.y[t] + twigs.dirY[t] * l
            val z = twigs.z[t] + twigs.dirZ[t] * l
            val u = wood.twigTuft[t]
            val b = wood.twigBough[t]
            tuftX[u] += x
            tuftY[u] += y
            tuftZ[u] += z
            tuftOf[u]++
            boughX[b] += x
            boughY[b] += y
            boughZ[b] += z
            boughOf[b]++
        }
        for (u in tuftOf.indices) if (tuftOf[u] > 0f) {
            tuftX[u] /= tuftOf[u]
            tuftY[u] /= tuftOf[u]
            tuftZ[u] /= tuftOf[u]
        }
        for (b in boughOf.indices) if (boughOf[b] > 0f) {
            boughX[b] /= boughOf[b]
            boughY[b] /= boughOf[b]
            boughZ[b] /= boughOf[b]
        }
    }

    private val layPart: (Int) -> Unit = { part -> trails[part] = lay(twigs.count * part / PARTS, twigs.count * (part + 1) / PARTS) }

    /** True if one of them has a trail. */
    private fun lay(from: Int, until: Int): Boolean {
        if (foliage.leaves <= 0f) return false
        var isQuick = false
        val mesh = leafMesh
        val s = view.scale * TreeView.DP
        for (t in from until until) {
            val u = wood.twigTuft[t]
            val b = wood.twigBough[t]
            val dx = twigs.dirX[t]
            val dy = twigs.dirY[t]
            val dz = twigs.dirZ[t]
            val speed = twigs.air[t]
            val per = if (speed < 0.01f) 0f else 1f / speed
            val ax = twigs.airX[t] * per
            val ay = twigs.airY[t] * per
            val az = twigs.airZ[t] * per
            // Leaves turn into the wind, a twig closes and trails
            val hard = min(speed / 14f, 1.7f)
            val lies = 2.4f * hard * sqrt(hard)
            val closes = 1f / (1f + 0.45f * hard)
            val trails = 0.36f * hard * hard
            val turns = min(0.03f + 0.30f * hard * hard, 0.55f)
            // What flaps quicker than a picture is open shows both of its sides at once, and the leaves of a twig run together
            val blurs = smoothstep(13f, 27f, speed)
            val shivers = if (speed < Twigs.STILL) (if (tree.wind.isKnown) Twigs.BREATHES else 0f) else min(0.10f + speed * 0.03f, 0.34f)
            val twigKind = (t * 40503 ushr 3 and 1023) / 1024f
            val twigSide = (t * 7703 % 1019) / 1019f
            var k = firstLeaf[t]
            for (i in t * Twigs.LEAVES until (t + 1) * Twigs.LEAVES) {
                if (!hung[i]) continue
                val l = twigs.at[i] * wood.twigLength[t]
                val trail = trails * twigs.steady[i]
                val px = twigs.x[t] + dx * l + twigs.besideX[i] * closes + ax * trail
                val py = twigs.y[t] + dy * l + twigs.besideY[i] * closes + ay * trail
                val pz = twigs.z[t] + dz * l + twigs.besideZ[i] * closes + az * trail
                // Along the leaf
                var gx = dx * 0.6f + twigs.lookX[i] + ax * lies
                var gy = dy * 0.6f + twigs.lookY[i] - 0.25f + ay * lies
                var gz = dz * 0.6f + twigs.lookZ[i] + az * lies
                val gl = 1f / sqrt(gx * gx + gy * gy + gz * gz + 1e-6f)
                gx *= gl
                gy *= gl
                gz *= gl
                // The mass it is a part of
                val tx = px - tuftX[u]
                val ty = (py - tuftY[u]) * 1.25f + 0.1f
                val tz = pz - tuftZ[u]
                val bx = px - boughX[b]
                val by = py - boughY[b] + 0.2f
                val bz = pz - boughZ[b]
                val tl = OF_TUFT / sqrt(tx * tx + ty * ty + tz * tz + 0.12f)
                val bl = (1f - OF_TUFT) / sqrt(bx * bx + by * by + bz * bz + 0.12f)
                var nx = tx * tl + bx * bl + px * 0.02f + twigs.lookX[i] * OWN
                var ny = ty * tl + by * bl + (py - 9f) * 0.012f + twigs.lookY[i] * OWN
                var nz = tz * tl + bz * bl + pz * 0.02f + 0.1f + twigs.lookZ[i] * OWN
                val nl = 1f / sqrt(nx * nx + ny * ny + nz * nz + 1e-6f)
                nx *= nl
                ny *= nl
                nz *= nl
                // A shivering leaf shows now one side and now the other, and now its edge
                val flap = mix(Twigs.flap(twigs.phase[i]), 0.5f, blurs)
                val isLively = twigs.steady[i] < shivers
                val turned = turns * (if (isLively) 0.55f + 0.6f * flap else 0.8f)
                val runs = (i * 5209 % 1013) / 1013f < blurs
                val isUnder = (if (runs) twigSide else twigs.steady[i] * 7.3f % 1f) < turned && speed > 1f
                // Dim inside the crown and under a tuft, whatever shades it there. Neighbors differ by a tone at most
                val inX = px / 7.2f
                val inY = (py - 9.4f) / 7.6f
                val inZ = pz / 7.2f
                val open = smoothstep(0.35f, 1.0f, sqrt(inX * inX + inY * inY + inZ * inZ)) * 0.5f + smoothstep(-0.8f, 0.6f, py - tuftY[u]) * 0.5f
                val tone = (open * 6.4f - 1.1f + mix((i * 2654435 ushr 7 and 255) / 230f, 0.55f, blurs) + if (isLively && flap > 0.72f) 1f else 0.7f * blurs).toInt().coerceIn(0, Foliage.TONES - 1)
                val kind = if (runs) twigKind else (i * 40503 ushr 4 and 1023) / 1024f
                val turning = days.turns[i]
                val greening = days.greens[i]
                val isStaying = days.falls[i] < foliage.stays
                val uv = if (isUnder) foliage.under(turning, greening, isStaying, tone) else foliage.top(kind, turning, greening, isStaying, tone)
                val near = TreeView.near(pz)
                val half = twigs.long[i] * 0.5f * foliage.long(isStaying) * near * s
                // Shorter where it points at the viewer, and never quite gone
                var sx = gx
                var sy = -gy
                val sl = sqrt(sx * sx + sy * sy)
                if (sl < 0.35f) {
                    val more = 0.35f / max(sl, 1e-3f)
                    sx *= more
                    sy *= more
                }
                val wide = half * (0.62f - 0.14f * min(hard, 1f)) * if (isLively) 0.75f + 0.25f * flap else 1f
                val el = 1f / sqrt(sx * sx + sy * sy)
                val cx = px * near * s
                val cy = (TreeView.EYE * (near - 1f) - py * near) * s
                val cz = TreeView.deep(pz) * s + TreeView.OFF_THE_GLASS
                val ex = -sy * el * wide
                val ey = sx * el * wide
                val v = k * 4
                mesh.x[v] = cx - sx * half
                mesh.y[v] = cy - sy * half
                mesh.x[v + 1] = cx - ex
                mesh.y[v + 1] = cy - ey
                mesh.x[v + 2] = cx + ex
                mesh.y[v + 2] = cy + ey
                mesh.x[v + 3] = cx + sx * half
                mesh.y[v + 3] = cy + sy * half
                for (q in v..v + 3) {
                    mesh.z[q] = cz
                    mesh.nx[q] = nx
                    mesh.ny[q] = -ny
                    mesh.nz[q] = nz
                    mesh.u[q] = uv
                }
                // How far it went while the picture was open, m
                val wentX = (twigs.goesX[t] + twigs.turnsX[t] * l) * Twigs.EXPOSURE
                val wentY = (twigs.goesY[t] + twigs.turnsY[t] * l) * Twigs.EXPOSURE
                val went = sqrt(wentX * wentX + wentY * wentY)
                if (went > Twigs.SHARP) {
                    isQuick = true
                    val out = min(went - Twigs.SHARP, Twigs.LONGEST_TRAIL) / went * near * s
                    trail(v, cx, cy, cz, -wentX * out, wentY * out, wide, uv, tone)
                } else {
                    trailMesh.hideKite(k)
                }
                k++
            }
        }
        return isQuick
    }

    /** From the leaf at vertex [v] back to where it came from, ([dx], [dy]) away, ever narrower, and a tone lighter as light comes through it. */
    private fun trail(v: Int, cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, wide: Float, uv: Float, tone: Int) {
        val mesh = trailMesh
        val leaf = leafMesh
        val per = wide * 0.8f / max(sqrt(dx * dx + dy * dy), 1e-6f)
        mesh.x[v] = cx - dx * 0.2f
        mesh.y[v] = cy - dy * 0.2f
        mesh.x[v + 1] = cx + dx * 0.25f - dy * per
        mesh.y[v + 1] = cy + dy * 0.25f + dx * per
        mesh.x[v + 2] = cx + dx * 0.25f + dy * per
        mesh.y[v + 2] = cy + dy * 0.25f - dx * per
        mesh.x[v + 3] = cx + dx * TAPERS
        mesh.y[v + 3] = cy + dy * TAPERS
        for (q in v..v + 3) {
            mesh.z[q] = cz - BEHIND
            // Its far end lies on another side of the tuft than the leaf, and has the light of that side
            val by = (if (q == v + 3) 1f else 0.3f) * LIT_THERE
            mesh.nx[q] = leaf.nx[v] + dx * by
            mesh.ny[q] = leaf.ny[v] + dy * by
            mesh.nz[q] = leaf.nz[v]
            // Its tones lie side by side, so it goes through the ones between
            mesh.u[q] = if (q == v + 3) uv + Foliage.TEXEL * min(1, Foliage.TONES - 1 - tone) else uv
        }
    }

    private companion object {
        /** How much a leaf looks where it likes. */
        const val OWN = 0.12f

        /** And how much more as a part of its tuft than of its bough. */
        const val OF_TUFT = 0.66f
        const val PARTS = 8

        /** Cells around a word in which leaves get dark. */
        const val SOFT = 3

        /** A trail ends in a point, so it looks shorter than it is. */
        const val TAPERS = 1.15f

        /** What a meter of the canvas away changes of where a surface looks: a tuft is about 1.2 m of the tree wide. */
        const val LIT_THERE = 40f

        /** A trail lies behind its leaf, in m of the canvas. */
        const val BEHIND = 0.0003f
    }
}
