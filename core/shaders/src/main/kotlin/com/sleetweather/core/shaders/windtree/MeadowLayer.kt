package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** The [Meadow], the leaves or the snow that lie on it, and the ones that are [Adrift]. */
internal class MeadowLayer(private val tree: LivingTree, private val foliage: Foliage, private val isSnowy: Boolean) {
    private val meadow = tree.meadow
    private val adrift = tree.adrift
    private val blades = LifeMesh(Meadow.COUNT * Meadow.BLADES * 5, Meadow.COUNT * Meadow.BLADES * 3).also { mesh ->
        for (k in 0 until Meadow.COUNT * Meadow.BLADES) for ((n, c) in intArrayOf(0, 1, 3, 0, 3, 2, 2, 3, 4).withIndex()) mesh.corner[k * 9 + n] = k * 5 + c
    }
    private val ground = LifeMesh(RIM + 1, RIM).also { mesh ->
        for (k in 0 until RIM) {
            mesh.corner[k * 3] = 0
            mesh.corner[k * 3 + 1] = 1 + k
            mesh.corner[k * 3 + 2] = 1 + (k + 1) % RIM
        }
    }
    private val flying = kites(Adrift.MOST)
    private val lying = if (foliage.loose >= 1f && !isSnowy) kites(LYING) else null
    private val lies = FloatArray(LYING * 4).also { all ->
        val random = FastRandom(97)
        for (i in 0 until LYING) {
            val a = random.range(0f, 6.2832f)
            val r = random.next()
            all[i * 4] = cos(a) * r * Meadow.WIDE * 0.95f
            all[i * 4 + 1] = sin(a) * r * Meadow.DEEP * 0.95f + Meadow.MIDDLE
            all[i * 4 + 2] = random.next()
            all[i * 4 + 3] = random.range(-0.8f, 0.8f)
        }
    }
    private val dyes = if (isSnowy) listOf(TreeDyes.SNOW, TreeDyes.HAY) else foliage.meadow
    private val art = Art(0f, 0f, TEXEL * dyes.size * SHADES, TEXEL, TEXEL) { x, _ ->
        val n = (x / TEXEL).toInt().coerceIn(0, dyes.size * SHADES - 1)
        dye = dyes[n / SHADES]
        tone = (n % SHADES - 1.2f) * 0.11f
    }

    fun draw(canvas: LifeCanvas, view: TreeView, cellDp: Float) {
        val s = view.scale * TreeView.DP
        layGround(s)
        canvas.draw(ground, art, isSame = true)
        layBlades(s, cellDp / view.scale)
        canvas.draw(blades, art, isSame = true)
        if (lying != null) {
            for (i in 0 until LYING) kite(lying, i, lies[i * 4], 0.28f, lies[i * 4 + 1], cos(lies[i * 4 + 3]) * 0.2f, sin(lies[i * 4 + 3]) * 0.09f, 0.13f, foliage.top(lies[i * 4 + 2], 3), s)
            canvas.draw(lying, foliage.art, isSame = true)
        }
        if (adrift.any) {
            for (i in 0 until Adrift.MOST) {
                if (!adrift.isThere[i]) {
                    flying.x.fill(-9f, i * 4, i * 4 + 4)
                    flying.y.fill(-9f, i * 4, i * 4 + 4)
                    continue
                }
                val flap = Twigs.flap(adrift.turn[i])
                val per = 1f / max(sqrt(adrift.velX[i] * adrift.velX[i] + adrift.velY[i] * adrift.velY[i]), 0.5f)
                val uv = if (flap > 0.62f) foliage.under(4) else foliage.top(adrift.lot[i], 5)
                // Never smaller than a cell, or it would come and go
                val long = max(0.24f, cellDp / view.scale * 0.72f)
                kite(flying, i, adrift.x[i], adrift.y[i], adrift.z[i], adrift.velX[i] * per * long, adrift.velY[i] * per * long, long * (0.35f + 0.5f * flap), uv, s)
            }
            canvas.draw(flying, foliage.art, isSame = true)
        }
    }

    private fun layGround(s: Float) {
        for (k in 0..RIM) {
            val a = k * 6.2832f / RIM
            val r = if (k == 0) 0f else 0.52f + 0.09f * sin(k * 2.3f) + 0.06f * sin(k * 5.7f)
            val x = cos(a) * r * Meadow.WIDE
            val z = sin(a) * r * Meadow.DEEP + Meadow.MIDDLE
            val near = TreeView.near(z)
            ground.x[k] = x * near * s
            ground.y[k] = TreeView.EYE * (near - 1f) * s
            ground.z[k] = (TreeView.deep(z) - LOW) * s + TreeView.OFF_THE_GLASS
            ground.nx[k] = 0f
            ground.ny[k] = -0.75f
            ground.nz[k] = 0.66f
            ground.u[k] = (if (isSnowy) 5.4f else 1.5f) * TEXEL
        }
    }

    private fun layBlades(s: Float, cell: Float) {
        val mesh = blades
        val half = max(0.05f, cell * 0.42f)
        for (t in 0 until Meadow.COUNT) for (b in 0 until Meadow.BLADES) {
            val k = t * Meadow.BLADES + b
            val x = meadow.x[t] + meadow.apartX[k]
            val z = meadow.z[t] + meadow.apartZ[k]
            val long = meadow.high[t] * meadow.long[k] * if (isSnowy) 0.62f else 1f
            val lx = meadow.leanX[t] + meadow.ownX[k]
            val lz = meadow.leanZ[t]
            // A bent blade is as long as a straight one: up first, and over with its tip
            val up = 1f / sqrt(1f + (lx * lx + lz * lz) * 0.35f)
            val over = 1f / sqrt(1f + (lx * lx + lz * lz) * 1.6f)
            val isPale = meadow.lot[k] < if (isSnowy) 0.2f else 0.24f + 0.3f * (over - 1f) * -1f
            val kind = if (isPale && dyes.size > 1) SHADES else 0
            for (q in 0..4) {
                val part = q / 2
                val y = if (part == 0) 0f else if (part == 1) long * 0.5f * up else long * 0.5f * (up + over)
                val out = if (part == 0) 0f else if (part == 1) long * 0.5f * up * 0.6f else long * 0.5f * (up * 0.6f + over * 1.26f)
                val pz = z + out * lz
                val near = TreeView.near(pz)
                val side = (if (part == 2) 0f else if (q and 1 == 0) -half else half) * if (part == 1) 0.9f else 1f
                val v = k * 5 + q
                mesh.x[v] = (x + out * lx + side) * near * s
                mesh.y[v] = (TreeView.EYE * (near - 1f) - y * near) * s
                mesh.z[v] = (TreeView.deep(pz) - LOW + 0.3f + y * 0.4f) * s + TreeView.OFF_THE_GLASS
                mesh.nx[v] = lx * 0.25f - 0.25f
                mesh.ny[v] = -0.6f
                mesh.nz[v] = 0.75f
                val tone = if (isSnowy) 5f + part * 0.5f else 0.9f + part * (1.7f + meadow.lot[k])
                mesh.u[v] = (kind + tone.coerceAtMost(SHADES - 0.5f)) * TEXEL
                mesh.v[v] = TEXEL * 0.5f
            }
        }
    }

    /** A leaf at a place, half as long as ([dx], [dy]) and half as wide as [wide], m. */
    private fun kite(mesh: LifeMesh, i: Int, x: Float, y: Float, z: Float, dx: Float, dy: Float, wide: Float, uv: Float, s: Float) {
        val near = TreeView.near(z)
        val cx = x * near * s
        val cy = (TreeView.EYE * (near - 1f) - y * near) * s
        val per = wide / max(sqrt(dx * dx + dy * dy), 1e-3f)
        for (q in 0..3) {
            val v = i * 4 + q
            val along = if (q == 0) -1f else if (q == 3) 1f else 0f
            val side = if (q == 1) -per else if (q == 2) per else 0f
            mesh.x[v] = cx + (dx * along + dy * side) * near * s
            mesh.y[v] = cy - (dy * along - dx * side) * near * s
            mesh.z[v] = TreeView.deep(z) * s + TreeView.OFF_THE_GLASS
            mesh.nx[v] = -0.2f
            mesh.ny[v] = -0.5f
            mesh.nz[v] = 0.84f
            mesh.u[v] = uv
        }
    }

    private companion object {
        /** The meadow lies nearer to the glass than the tree: so its shade is short, and the roots are seen on it, m. */
        const val LOW = 1.5f
        const val RIM = 28
        const val LYING = 110
        const val SHADES = 7
        const val TEXEL = 0.003f
    }
}
