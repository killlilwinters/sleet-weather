package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeLight
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import com.sleetweather.core.shaders.wardrobe.RoomLight
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The other way to draw a [LivingTree], for comparison: every tuft is one lumpy body with leaves painted on
 * it, as a sweater is one with stitches on it. The same tree, wind and canvas as [TreePainter].
 */
internal class MassPainter(private val tree: LivingTree) {
    private val wood = tree.wood
    private val twigs = tree.twigs
    private val canvas = LifeCanvas()
    private val woodLayer = WoodLayer(tree, tree.foliage, false)
    private val meadow = MeadowLayer(tree, tree.foliage, false)
    private val mesh = LifeMesh(wood.tufts * ROUND * RINGS, wood.tufts * ROUND * (RINGS - 1) * 2).also { m ->
        var c = 0
        for (t in 0 until wood.tufts) for (r in 0 until RINGS - 1) for (k in 0 until ROUND) {
            val a = (t * RINGS + r) * ROUND + k
            val b = (t * RINGS + r) * ROUND + (k + 1) % ROUND
            for (i in intArrayOf(a, a + ROUND, b, b, a + ROUND, b + ROUND)) m.corner[c++] = i
        }
    }
    private val x = FloatArray(wood.tufts)
    private val y = FloatArray(wood.tufts)
    private val z = FloatArray(wood.tufts)
    private val many = FloatArray(wood.tufts)
    private val airX = FloatArray(wood.tufts)
    private val airY = FloatArray(wood.tufts)
    private val airZ = FloatArray(wood.tufts)

    private val art = Art(0f, 0f, 0.12f, 0.12f, 0.0011f) { u, v ->
        val n = (u * 1000).toInt() * 7919 + (v * 1000).toInt() * 104729
        val lot = (n xor (n ushr 7)) * 2654435 ushr 12 and 255
        dye = if (lot < 70) TreeDyes.LEAF_WARM else if (lot < 120) TreeDyes.LEAF_COOL else TreeDyes.LEAF
        tone = (lot / 255f - 0.5f) * 0.34f
    }

    fun paint(view: TreeView, columns: Int, rows: Int, cellDp: Float, fine: Int, light: RoomLight, out: IntArray) {
        canvas.size(columns, rows, fine)
        canvas.begin(1f / (cellDp * TreeView.DP), view.footX / cellDp, view.footY / cellDp, 0f)
        for (a in listOf(x, y, z, many, airX, airY, airZ)) a.fill(0f)
        for (t in 0 until twigs.count) {
            val u = wood.twigTuft[t]
            x[u] += twigs.x[t] + twigs.dirX[t] * 0.7f
            y[u] += twigs.y[t] + twigs.dirY[t] * 0.7f
            z[u] += twigs.z[t] + twigs.dirZ[t] * 0.7f
            airX[u] += twigs.airX[t]
            airY[u] += twigs.airY[t]
            airZ[u] += twigs.airZ[t]
            many[u]++
        }
        val s = view.scale * TreeView.DP
        for (u in 0 until wood.tufts) {
            val per = if (many[u] > 0f) 1f / many[u] else 0f
            val size = if (many[u] > 0f) 0.62f + 0.13f * min(many[u], 6f) else 0f
            val wx = airX[u] * per
            val wy = airY[u] * per
            val wz = airZ[u] * per
            val speed = sqrt(wx * wx + wy * wy + wz * wz)
            // The wind flattens a mass and draws it out
            val drawn = min(speed / 22f, 0.9f)
            for (r in 0 until RINGS) for (k in 0 until ROUND) {
                val i = (u * RINGS + r) * ROUND + k
                val up = 3.14159f * r / (RINGS - 1)
                val a = 6.28318f * k / ROUND + u
                val lump = 1f + 0.26f * sin(a * 2f + u * 1.7f + up * 3f) + 0.14f * sin(a * 3f + up * 5f + u)
                var nx = sin(up) * cos(a)
                var ny = cos(up)
                val nz = sin(up) * sin(a)
                val along = if (speed > 0.1f) (nx * wx + ny * wy + nz * wz) / speed else 0f
                val by = size * lump
                val stretch = by * along * drawn * 0.9f + drawn * size * 0.6f
                val px = x[u] * per + nx * by + if (speed > 0.1f) wx / speed * stretch else 0f
                val py = y[u] * per + ny * by * 0.72f * (1f - 0.3f * drawn)
                val pz = z[u] * per + nz * by + if (speed > 0.1f) wz / speed * stretch else 0f
                val near = TreeView.near(pz)
                mesh.x[i] = px * near * s
                mesh.y[i] = (TreeView.EYE * (near - 1f) - py * near) * s
                mesh.z[i] = TreeView.deep(pz) * s + TreeView.OFF_THE_GLASS
                nx += px * 0.04f
                ny += 0.1f
                mesh.nx[i] = nx
                mesh.ny[i] = -ny
                mesh.nz[i] = nz + 0.1f
                mesh.u[i] = 0.06f + 0.05f * abs(k * 2f / ROUND - 1f)
                mesh.v[i] = 0.01f + 0.09f * r / RINGS
            }
        }
        canvas.draw(mesh, art)
        woodLayer.draw(canvas, view, cellDp)
        meadow.draw(canvas, view, cellDp)
        canvas.finish(LifeLight(light.red, light.green, light.blue, light.key), out)
    }

    private companion object {
        const val ROUND = 9
        const val RINGS = 6
    }
}
