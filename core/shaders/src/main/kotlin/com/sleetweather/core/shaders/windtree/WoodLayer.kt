package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The trunk with its roots, the boughs and the twigs of a [LivingTree], as round rods. */
internal class WoodLayer(private val tree: LivingTree) {
    private val foliage = tree.foliage
    private val lying = tree.lying
    private val wood = tree.wood
    private val limbs = tree.limbs
    private val twigs = tree.twigs
    private val woodMesh = strips(wood.pieces + TRUNK_CUTS + ROOTS, ACROSS)
    private val twigMesh = strips(wood.twigs * SHOOTS, 2)
    private val trailMesh = strips(wood.twigs * SHOOTS * 2, 2)
    private val snowMesh = if (lying != null) strips(wood.pieces + wood.twigs, 2) else null

    /** 0..1 for each twig: how much of it is seen between its leaves. */
    private val bare = FloatArray(wood.twigs) { t ->
        var hides = 0f
        for (i in t * Twigs.LEAVES until (t + 1) * Twigs.LEAVES) tree.days.falls[i].let { if (it < foliage.leaves) hides += foliage.long(it < foliage.stays) }
        smoothstep(0.1f, 0.6f, 1f - hides / Twigs.LEAVES)
    }
    private val isBare = bare.any { it > 0f }

    /** The piece that goes on from each, or -1 at its end. */
    private val next = IntArray(wood.pieces) { -1 }
    private var view = TreeView(0f, 0f, 1f)
    private var cellDp = 1f

    init {
        for (i in 1 until wood.pieces) if (wood.along[i] == 1f && wood.order[i] == wood.order[wood.parent[i]]) next[wood.parent[i]] = i
    }

    fun draw(canvas: LifeCanvas, view: TreeView, cellDp: Float) {
        this.view = view
        this.cellDp = cellDp
        layWood()
        canvas.draw(woodMesh, BARK)
        if (snowMesh != null && lying != null) {
            laySnow(snowMesh, lying)
            canvas.draw(snowMesh, SNOW, isSame = true)
        }
        // Among leaves nobody sees them; they would only be specks
        if (isBare) {
            val isQuick = layTwigs()
            canvas.draw(twigMesh, TWIG, isSame = true)
            if (isQuick) {
                // Where a twig has been it is thin: every third cell of the way it went
                canvas.share = TRAIL_SHARE
                canvas.draw(trailMesh, TWIG, isSame = true)
                canvas.share = 1f
            }
        }
    }

    private var strip = 0

    private fun layWood() {
        strip = 0
        for (i in 0 until wood.pieces) {
            val n = next[i]
            val l = wood.length[i].toDouble()
            val x0 = limbs.x[i].toFloat()
            val y0 = limbs.y[i].toFloat()
            val z0 = limbs.z[i].toFloat()
            val x1 = (limbs.x[i] + limbs.dirX[i] * l).toFloat()
            val y1 = (limbs.y[i] + limbs.dirY[i] * l).toFloat()
            val z1 = (limbs.z[i] + limbs.dirZ[i] * l).toFloat()
            val r0 = shownRadius(i)
            val r1 = if (n >= 0) shownRadius(n) else r0 * 0.6f
            if (i == 0) {
                // The trunk spreads into its roots
                for (c in 0..TRUNK_CUTS) {
                    val a = c / (TRUNK_CUTS + 1f)
                    val b = (c + 1) / (TRUNK_CUTS + 1f)
                    rod(mix(x0, x1, a), mix(y0, y1, a), z0, flared(mix(r0, r1, a), mix(y0, y1, a)), mix(x0, x1, b), mix(y0, y1, b), z0, flared(mix(r0, r1, b), mix(y0, y1, b)), 0f, 0f, 0f, 0f, y0 + a)
                }
                continue
            }
            // Bent rods meet edge to edge
            val p = wood.parent[i]
            val isOn = wood.along[i] == 1f && next[p] == i
            rod(
                x0, y0, z0, r0, x1, y1, z1, r1,
                if (isOn) limbs.dirX[p].toFloat() else 0f, if (isOn) limbs.dirY[p].toFloat() else 0f,
                if (n >= 0) limbs.dirX[n].toFloat() else 0f, if (n >= 0) limbs.dirY[n].toFloat() else 0f, i * 1.37f
            )
        }
        for (k in 0 until ROOTS) {
            val a = (k + 0.25f + 0.3f * sin(k * 5.1f)) / ROOTS * 6.2832f
            val c = cos(a)
            val s = sin(a)
            val out = 1.15f + 0.45f * sin(k * 2.7f)
            rod(c * 0.18f, 0.42f, s * 0.18f + 0.05f, 0.17f, c * out, 0.02f, s * out * 0.8f, 0.05f, 0f, 0f, 0f, 0f, k * 2.1f)
        }
    }

    private fun flared(r: Float, y: Float) = r * (1f + 0.75f * exp(-y / 0.34f))

    /** Limbs a little thicker than they are, or they would be lost among cells. */
    private fun shownRadius(i: Int): Float {
        val least = cellDp / view.scale * if (wood.order[i] == 1) 0.44f else 0.27f
        return max(wood.radius[i] * if (wood.order[i] == 0) 1.12f else 1.3f, least)
    }

    /** A round rod from one place to another. [bx], [by] is the direction of the one before it and [ax], [ay] of the one after, 0 without. */
    private fun rod(x0: Float, y0: Float, z0: Float, r0: Float, x1: Float, y1: Float, z1: Float, r1: Float, bx: Float, by: Float, ax: Float, ay: Float, along: Float) {
        val mesh = woodMesh
        val s = view.scale * TreeView.DP
        val base = strip++ * ACROSS * 2
        val dx = x1 - x0
        val dy = y1 - y0
        val dl = 1f / max(sqrt(dx * dx + dy * dy), 1e-4f)
        for (end in 0..1) {
            val x = if (end == 0) x0 else x1
            val y = if (end == 0) y0 else y1
            val z = if (end == 0) z0 else z1
            val r = if (end == 0) r0 else r1
            var tx = dx * dl + if (end == 0) bx else ax
            var ty = dy * dl + if (end == 0) by else ay
            val tl = sqrt(tx * tx + ty * ty)
            if (tl < 0.3f) {
                tx = dx * dl
                ty = dy * dl
            } else {
                tx /= tl
                ty /= tl
            }
            val near = TreeView.near(z)
            val cx = x * near * s
            val cy = (TreeView.EYE * (near - 1f) - y * near) * s
            val cz = TreeView.deep(z) * s + TreeView.OFF_THE_GLASS
            for (c in 0 until ACROSS) {
                val e = c / (ACROSS - 1f) * 2f - 1f
                val high = sqrt(max(1f - e * e, 0f))
                val i = base + end * ACROSS + c
                // To the right of the way it goes, in a picture whose y runs down
                mesh.x[i] = cx + ty * e * r * near * s
                mesh.y[i] = cy + tx * e * r * near * s
                mesh.z[i] = cz + high * r * s * 0.6f
                mesh.nx[i] = ty * e
                mesh.ny[i] = tx * e
                mesh.nz[i] = high * 0.9f + 0.1f
                mesh.u[i] = (e * 0.5f + 0.5f) * BARK_WIDE
                mesh.v[i] = ((along * 0.05f) % (BARK_HIGH * 0.5f)) + if (end == 0) 0f else min(1f / dl * s, BARK_HIGH * 0.45f)
            }
        }
    }

    /** A ridge of snow along the upper side of each piece, as high as what lies on it, and a little on its twigs. */
    private fun laySnow(mesh: LifeMesh, lying: LyingSnow) {
        val least = cellDp / view.scale
        for (i in 0 until wood.pieces) {
            val much = lying.share(i)
            val l = wood.length[i].toDouble()
            // The first of it is seen as a line, which then grows
            val high = sqrt(much) * max(0.16f, least * 1.35f)
            val r = shownRadius(i)
            snowAlong(
                mesh, i, if (much < SPECK) 0f else high, r * 0.55f, r, limbs.x[i].toFloat(), limbs.y[i].toFloat(), limbs.z[i].toFloat(),
                (limbs.x[i] + limbs.dirX[i] * l).toFloat(), (limbs.y[i] + limbs.dirY[i] * l).toFloat(), (limbs.z[i] + limbs.dirZ[i] * l).toFloat()
            )
        }
        for (t in 0 until twigs.count) {
            val much = lying.share(wood.twigOn[t]) * bare[t]
            val l = wood.twigLength[t] * 0.8f
            val level = smoothstep(0.3f, 0.8f, sqrt(max(1f - twigs.dirY[t] * twigs.dirY[t], 0f)))
            val high = if (much < SPECK) 0f else sqrt(much) * level * max(0.08f, least * 0.62f)
            snowAlong(mesh, wood.pieces + t, high, 0f, 0.03f, twigs.x[t], twigs.y[t], twigs.z[t], twigs.x[t] + twigs.dirX[t] * l, twigs.y[t] + twigs.dirY[t] * l, twigs.z[t] + twigs.dirZ[t] * l)
        }
    }

    private fun snowAlong(mesh: LifeMesh, strip: Int, high: Float, above: Float, before: Float, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float) {
        val s = view.scale * TreeView.DP
        // From left to right always: a strip that is seen from behind would have the light from the other side
        val isBack = x1 * TreeView.near(z1) > x0 * TreeView.near(z0)
        for (end in 0..1) {
            val z = if (end == 0) z0 else z1
            val near = TreeView.near(z)
            for (c in 0..1) {
                val v = strip * 4 + (if (isBack) 1 - end else end) * 2 + c
                mesh.x[v] = (if (end == 0) x0 else x1) * near * s
                mesh.y[v] = (TreeView.EYE * (near - 1f) - ((if (end == 0) y0 else y1) + above + high * c) * near) * s
                mesh.z[v] = TreeView.deep(z) * s + TreeView.OFF_THE_GLASS + before * s
                mesh.nx[v] = 0f
                mesh.ny[v] = -0.8f
                mesh.nz[v] = 0.6f
            }
        }
    }

    /** True if one of them is quick enough for a trail. */
    private fun layTwigs(): Boolean {
        var isQuick = false
        val mesh = twigMesh
        val s = view.scale * TreeView.DP
        val full = max(0.014f, cellDp / view.scale * mix(0.22f, 0.27f, 1f - foliage.leaves)) * s
        for (t in 0 until twigs.count) for (k in 0 until SHOOTS) {
            val r = full * bare[t]
            val l = if (bare[t] <= 0f || (k > 0 && (t * 7 + k * 5) % 9 > 2)) 0f else wood.twigLength[t]
            // The twig itself, and smaller ones that leave it to both sides
            val from = if (k == 0) 0f else 0.25f + 0.2f * k
            val n = t * Twigs.LEAVES + k
            var gx = twigs.dirX[t]
            var gy = twigs.dirY[t]
            var gz = twigs.dirZ[t]
            val x0 = twigs.x[t] + gx * l * from
            val y0 = twigs.y[t] + gy * l * from
            val z0 = twigs.z[t] + gz * l * from
            var long = l * 1.05f
            if (k > 0) {
                val hard = min(twigs.air[t] / 14f, 1.7f)
                val per = 0.5f * hard / max(twigs.air[t], 0.01f)
                gx += twigs.lookX[n] * 0.95f + twigs.airX[t] * per
                gy += twigs.lookY[n] * 0.6f + 0.2f + twigs.airY[t] * per
                gz += twigs.lookZ[n] * 0.95f + twigs.airZ[t] * per
                val gl = 1f / sqrt(gx * gx + gy * gy + gz * gz)
                gx *= gl
                gy *= gl
                gz *= gl
                long = l * (0.72f - 0.1f * k)
            }
            val z = z0 + gz * long
            val near0 = TreeView.near(z0)
            val near1 = TreeView.near(z)
            val ax = x0 * near0 * s
            val ay = (TreeView.EYE * (near0 - 1f) - y0 * near0) * s
            val bx = (x0 + gx * long) * near1 * s
            val by = (TreeView.EYE * (near1 - 1f) - (y0 + gy * long) * near1) * s
            val el = r / max(sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay)), 1e-6f)
            val ex = -(by - ay) * el
            val ey = (bx - ax) * el
            val v = (t * SHOOTS + k) * 4
            for (q in 0..3) {
                val end = q shr 1
                val side = if (q and 1 == 0) -1f else 1f
                mesh.x[v + q] = (if (end == 0) ax else bx) + ex * side * (if (end == 0) 1f else 0.7f)
                mesh.y[v + q] = (if (end == 0) ay else by) + ey * side * (if (end == 0) 1f else 0.7f)
                mesh.z[v + q] = TreeView.deep(if (end == 0) z0 else z) * s + TreeView.OFF_THE_GLASS
                mesh.nx[v + q] = -0.2f
                mesh.ny[v + q] = -0.45f
                mesh.nz[v + q] = 0.87f
                mesh.u[v + q] = BARK_WIDE * 0.5f
                mesh.v[v + q] = 0.01f
            }
            // Its end is mostly quicker than its beginning, so what it sweeps over is a fan
            val fromX = twigs.goesX[t] + twigs.turnsX[t] * l * from
            val fromY = twigs.goesY[t] + twigs.turnsY[t] * l * from
            val toX = twigs.goesX[t] + twigs.turnsX[t] * (l * from + long)
            val toY = twigs.goesY[t] + twigs.turnsY[t] * (l * from + long)
            val went = sqrt(toX * toX + toY * toY) * Twigs.EXPOSURE
            val sweeps = if (l <= 0f || went < Twigs.SHARP * 1.5f) 0f else Twigs.EXPOSURE * min(went, Twigs.LONGEST_TRAIL) / went * s
            if (sweeps > 0f) isQuick = true
            val f = (t * SHOOTS + k) * 8
            for (q in 0..7) {
                // Two strips: from the twig half the way back, and on from there
                val back = (if (q % 4 < 2) 0f else 0.5f) + if (q < 4) 0f else 0.5f
                val isEnd = q and 1 == 1
                val vx = (if (isEnd) toX else fromX) * sweeps * back
                val vy = (if (isEnd) toY else fromY) * sweeps * back
                trailMesh.x[f + q] = if (sweeps > 0f) (if (isEnd) bx else ax) - vx else -9f
                trailMesh.y[f + q] = if (sweeps > 0f) (if (isEnd) by else ay) + vy else -9f
                trailMesh.z[f + q] = mesh.z[v] - TRAIL_BEHIND
                trailMesh.nx[f + q] = 0.3f
                trailMesh.ny[f + q] = 0.2f
                trailMesh.nz[f + q] = 0.87f
                trailMesh.u[f + q] = BARK_WIDE * 0.5f
                trailMesh.v[f + q] = 0.01f
            }
        }
        return isQuick
    }

    private companion object {
        const val ACROSS = 5
        const val TRUNK_CUTS = 5
        const val ROOTS = 7
        const val SHOOTS = 4
        const val BARK_WIDE = 0.05f
        const val TRAIL_SHARE = 0.34f
        const val TRAIL_BEHIND = 0.0008f

        /** Less than this share of what a branch can hold is not seen. */
        const val SPECK = 0.02f
        const val BARK_HIGH = 0.4f

        /** Furrows that run along the wood. */
        val BARK = Art(0f, 0f, BARK_WIDE, BARK_HIGH) { x, y ->
            dye = TreeDyes.BARK
            val row = (y / 0.014f + sin(x * 900f) * 0.9f)
            val furrow = abs(sin(x * 420f + 1.4f * sin(row * 0.9f)))
            tone = (furrow - 0.62f) * 0.22f
        }

        val SNOW = Art(0f, 0f, 0.01f, 0.01f) { _, _ -> dye = TreeDyes.SNOW }
        val TWIG = Art(0f, 0f, BARK_WIDE, 0.01f) { _, _ -> dye = TreeDyes.TWIG }
    }
}
