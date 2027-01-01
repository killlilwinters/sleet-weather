package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.Dye
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeLight
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import com.sleetweather.core.shaders.wardrobe.LifeTarget
import com.sleetweather.core.shaders.wardrobe.Smear
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The [Meadow], the leaves or the snow that lie on it, and the ones that are [Adrift]. */
internal class MeadowLayer(private val tree: LivingTree, private val shade: CrownShade? = null) {
    private val foliage = tree.foliage
    private val meadow = tree.meadow
    val adrift = tree.adrift
    private val blades = LifeMesh(Meadow.COUNT * Meadow.BLADES * 5, Meadow.COUNT * Meadow.BLADES * 3).mayBeQuick().also { mesh ->
        for (k in 0 until Meadow.COUNT * Meadow.BLADES) for ((n, c) in intArrayOf(0, 1, 3, 0, 3, 2, 2, 3, 4).withIndex()) mesh.corner[k * 9 + n] = k * 5 + c
    }
    private val ground = disc()
    private val snow = disc()

    private fun disc() = LifeMesh(RIM + 1, RIM).also { mesh ->
        for (k in 0 until RIM) {
            mesh.corner[k * 3] = 0
            mesh.corner[k * 3 + 1] = 1 + k
            mesh.corner[k * 3 + 2] = 1 + (k + 1) % RIM
        }
    }
    private val flying = kites(Adrift.MOST).mayBeQuick()
    private val lying = if (foliage.lying > 0f) kites((LYING * foliage.lying).toInt()) else null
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

    /** 0..1: how much of it is under snow. */
    private var white = 0f
    private val art = Art(0f, 0f, TEXEL * DYES.size * SHADES, TEXEL, TEXEL) { x, _ ->
        val n = (x / TEXEL).toInt().coerceIn(0, DYES.size * SHADES - 1)
        dye = DYES[n / SHADES]
        tone = (n % SHADES - 1.2f) * 0.11f
    }

    private var shadeEdition = 0

    init {
        if (shade != null) {
            blades.mayBeShaded()
            ground.mayBeShaded()
        }
    }

    /** The shade of the crown on the grass. It lies still: a swaying one would only be restless. */
    private fun shadeBy(shade: CrownShade) {
        shadeEdition = shade.edition
        fun put(gets: FloatArray, v: Int, x: Float, z: Float) {
            gets[v * 2] = 0.2f + 0.8f * shade.sunAt(x, 0.2f, z)
            gets[v * 2 + 1] = 0.45f + 0.55f * shade.skyAt(x, 0.2f, z)
        }
        for (t in 0 until Meadow.COUNT) for (b in 0 until Meadow.BLADES) {
            val k = t * Meadow.BLADES + b
            put(blades.gets!!, k * 5, meadow.x[t] + meadow.apartX[k], meadow.z[t] + meadow.apartZ[k])
            for (q in 1..4) for (n in 0..1) blades.gets!![(k * 5 + q) * 2 + n] = blades.gets!![k * 10 + n]
        }
        for (k in 0..RIM) {
            val a = k * 6.2832f / RIM
            val r = if (k == 0) 0f else 0.55f
            put(ground.gets!!, k, cos(a) * r * Meadow.WIDE, sin(a) * r * Meadow.DEEP + Meadow.MIDDLE)
        }
    }

    fun draw(canvas: LifeTarget, view: TreeView, cellDp: Float) {
        if (shade != null && shade.edition != shadeEdition) shadeBy(shade)
        val s = view.scale * TreeView.DP
        white = smoothstep(0.004f, COVERS_M, tree.lying?.ground ?: 0f)
        layGround(ground, s, 1.5f, 0f)
        canvas.draw(ground, art, isSame = true)
        if (white > 0f) {
            layGround(snow, s, SNOW * SHADES + 5.4f, 0.02f)
            canvas.share = white
            canvas.draw(snow, art, isSame = true)
            canvas.share = 1f
        }
        layBlades(s, cellDp / view.scale)
        canvas.draw(blades, art, isSame = true)
        if (lying != null) {
            for (i in 0 until lying.x.size / 4) {
                val lot = lies[i * 4 + 2]
                // Snow covers them one by one
                if ((i * 5 % 13) / 13f < white) {
                    lying.hideKite(i)
                    continue
                }
                val uv = if ((i * 7 % 17) / 17f < foliage.browned) Foliage.brown(4) else Foliage.fallen(lot, 3)
                kite(lying, i, lies[i * 4], 0.28f, lies[i * 4 + 1], cos(lies[i * 4 + 3]) * 0.2f, sin(lies[i * 4 + 3]) * 0.09f, 0.13f, uv, s)
            }
            canvas.draw(lying, Foliage.ART, isSame = true)
        }
        if (adrift.any) {
            for (i in 0 until Adrift.MOST) if (adrift.isThere[i] && !isQuick(i, view, cellDp)) lie(i, half(i, view, cellDp), s) else flying.hideKite(i)
            canvas.draw(flying, Foliage.ART, isSame = true)
        }
    }

    /** True for a leaf that goes too fast to be seen as one: [fly] draws it. */
    fun isQuick(i: Int, view: TreeView, cellDp: Float): Boolean {
        val x = adrift.velX[i]
        val y = adrift.velY[i]
        val cells = Past.SECONDS * view.scale / cellDp
        return (x * x + y * y) * cells * cells > QUICK * QUICK
    }

    /** A leaf in the air as it is turned just now, half as long as [long], m. */
    private fun lie(i: Int, long: Float, s: Float) {
        adrift.pose(i, 0f)
        val near = TreeView.near(adrift.z[i])
        val cx = adrift.x[i] * near * s
        val cy = (TreeView.EYE * (near - 1f) - adrift.y[i] * near) * s
        val lot = adrift.lot[i]
        // Light as it catches the light, and dull from below
        val uv = if (adrift.face < 0f) foliage.under(lot, 1f, false, 3) else foliage.top(lot, lot, 1f, false, 3 + (adrift.face * 2.9f).toInt())
        // On edge it is thin, but never quite gone
        val wl = sqrt(adrift.wideX * adrift.wideX + adrift.wideY * adrift.wideY)
        val wide = long * LEAF_WIDE * max(wl, 0.3f) / max(wl, 1e-3f)
        val wentX = adrift.velX[i] * Past.SECONDS * 0.5f * near * s
        val wentY = -adrift.velY[i] * Past.SECONDS * 0.5f * near * s
        val mesh = flying
        for (q in 0..3) {
            val v = i * 4 + q
            val along = if (q == 0) -long else if (q == 3) long else 0f
            val side = if (q == 1) -wide else if (q == 2) wide else 0f
            mesh.x[v] = cx + (adrift.longX * along + adrift.wideX * side) * near * s
            mesh.y[v] = cy - (adrift.longY * along + adrift.wideY * side) * near * s
            mesh.z[v] = TreeView.deep(adrift.z[i]) * s + TreeView.OFF_THE_GLASS
            mesh.nx[v] = -0.2f
            mesh.ny[v] = -0.5f
            mesh.nz[v] = 0.84f
            mesh.u[v] = uv
            mesh.went(v, wentX, wentY, wentX, wentY)
        }
    }

    /**
     * Draws the leaves that fly by over the finished picture. An eye follows a single leaf, so it is only drawn out by
     * about its own length, whatever its speed, and one can see it tumble: its bright face, a glint as it catches the
     * sun, its thin edge and its pale underside. It is laid down at every cell of that way as it was turned there. They
     * throw no shade: nobody could tell which is whose.
     */
    fun fly(view: TreeView, cellDp: Float, smear: Smear, room: LifeLight, out: IntArray) {
        if (!adrift.any) return
        smear.beginAir()
        eachMoment(view, cellDp, room) { x, y, half, alongs, acrosses, depth, rgb, share ->
            smear.dye(rgb, room)
            for (a in 0 until alongs) for (w in 0 until acrosses) {
                val u = ((a + 0.5f) / alongs * 2f - 1f) * half
                // A leaf is widest in its middle
                val v = ((w + 0.5f) / acrosses * 2f - 1f) * half * LEAF_WIDE * (1f - abs(u) / half)
                smear.lay(x + adrift.longX * u + adrift.wideX * v, y - adrift.longY * u - adrift.wideY * v, depth, share)
            }
        }
        smear.finishAir(out)
    }

    /**
     * Poses each leaf that goes by as it was at each moment of its way, and says where its middle was, in cells, half its
     * length, in how many dots it is laid down, how near it is, its color and how much of a cell each dot covers.
     */
    inline fun eachMoment(view: TreeView, cellDp: Float, room: LifeLight, use: (x: Float, y: Float, half: Float, alongs: Int, acrosses: Int, depth: Float, rgb: Int, share: Float) -> Unit) {
        val per = view.scale / cellDp
        for (i in 0 until Adrift.MOST) if (adrift.isThere[i] && isQuick(i, view, cellDp)) {
            val near = TreeView.near(adrift.z[i])
            val cells = near * per
            val x = view.footX / cellDp + adrift.x[i] * cells
            val y = view.footY / cellDp + (TreeView.EYE * (near - 1f) - adrift.y[i] * near) * per
            val depth = TreeView.deep(adrift.z[i]) * view.scale * TreeView.DP + TreeView.OFF_THE_GLASS
            val speed = sqrt(adrift.velX[i] * adrift.velX[i] + adrift.velY[i] * adrift.velY[i])
            val opens = min(Past.SECONDS, adrift.long[i] / speed)
            val way = speed * opens * cells
            val moments = way.toInt() + 2
            val half = half(i, view, cellDp) * cells
            val alongs = max((half * 2f * 1.3f).toInt(), 2)
            val acrosses = max((half * LEAF_WIDE * 1.6f).toInt(), 1)
            for (m in 0 until moments) {
                val ago = opens * m / (moments - 1)
                adrift.pose(i, ago)
                val area = max(abs(adrift.face), THIN) * half * half * LEAF_WIDE * 2f
                use(x - adrift.velX[i] * ago * cells, y + adrift.velY[i] * ago * cells, half, alongs, acrosses, depth, colorOf(i, room), area / (alongs * acrosses * moments) * SEEN)
            }
        }
    }

    /** The color of leaf [i] as it was last posed. */
    fun colorOf(i: Int, room: LifeLight): Int {
        val at = look(i, room)
        val tone = Foliage.LIGHTER[at] + lit(room)
        return Foliage.COLORS[at].tones[(tone.coerceIn(0f, 1f) * (Dye.TONES - 1) + 0.5f).toInt()]
    }

    /** Which of the colors of [Foliage] leaf [i] has as it was last posed: pale from below, and yellower with the sun behind it. */
    private fun look(i: Int, room: LifeLight): Int {
        val lot = adrift.lot[i]
        if (adrift.face < 0f) return foliage.underAt(lot, 1f, false, 3)
        val isBehind = facesSun(room) < -0.1f && room.key > 0.6f && foliage.isGreen(lot, 1f, false)
        return if (isBehind) Foliage.LIT_AT * Foliage.TONES + 4 else foliage.topAt(lot, lot, 1f, false, 3)
    }

    private fun facesSun(room: LifeLight) = adrift.normX * room.x - adrift.normY * room.y + abs(adrift.face) * room.z

    /** 0..1: how bright the side that is seen is. The face of a leaf is smooth and glints for a moment, its edge is dark. */
    private fun lit(room: LifeLight): Float {
        val sun = facesSun(room)
        val face = abs(adrift.face)
        // Half way between the sun and the viewer
        val half = 1f / sqrt(room.x * room.x + room.y * room.y + (room.z + 1f) * (room.z + 1f))
        val shine = (adrift.normX * room.x - adrift.normY * room.y + face * (room.z + 1f)) * half
        val glint = if (adrift.face > 0f) smoothstep(0.94f, 0.99f, shine) * room.key else 0f
        return (0.3f + 0.42f * abs(sun)) * (0.55f + 0.45f * smoothstep(0f, 0.35f, face)) + 0.5f * glint
    }

    /**
     * The same for a picture of a single instant: each is as sharp as the crown, in whole cells and in the one color that
     * its side has just now. It throws no shade either, which would be all that is seen of a leaf of two cells.
     */
    fun flySharp(view: TreeView, cellDp: Float, canvas: LifeCanvas, columns: Int, rows: Int, room: LifeLight, out: IntArray) {
        if (!adrift.any) return
        eachSharp(view, cellDp, room) { x, y, half, alongs, acrosses, depth, rgb ->
            val argb = canvas.lit(rgb, room)
            for (a in 0 until alongs) for (w in 0 until acrosses) {
                val u = ((a + 0.5f) / alongs * 2f - 1f) * half
                val v = ((w + 0.5f) / acrosses * 2f - 1f) * half * LEAF_WIDE * (1f - abs(u) / half)
                val c = floor(x + adrift.longX * u + adrift.wideX * v).toInt()
                val r = floor(y - adrift.longY * u - adrift.wideY * v).toInt()
                if (c in 0 until columns && r in 0 until rows && canvas.isFree(c, r, depth)) out[r * columns + c] = argb
            }
        }
    }

    /** As [eachMoment], for the one in which a sharp picture is taken. */
    inline fun eachSharp(view: TreeView, cellDp: Float, room: LifeLight, use: (x: Float, y: Float, half: Float, alongs: Int, acrosses: Int, depth: Float, rgb: Int) -> Unit) {
        val per = view.scale / cellDp
        for (i in 0 until Adrift.MOST) if (adrift.isThere[i] && isQuick(i, view, cellDp)) {
            val near = TreeView.near(adrift.z[i])
            val cells = near * per
            val half = half(i, view, cellDp) * cells
            adrift.pose(i, 0f)
            use(
                view.footX / cellDp + adrift.x[i] * cells, view.footY / cellDp + (TreeView.EYE * (near - 1f) - adrift.y[i] * near) * per, half,
                max((half * 2f * 1.3f).toInt(), 2), max((half * LEAF_WIDE * 2.6f).toInt(), 1),
                TreeView.deep(adrift.z[i]) * view.scale * TreeView.DP + TreeView.OFF_THE_GLASS, colorOf(i, room)
            )
        }
    }

    /** Half of the length of leaf [i], m. Never smaller than a cell, or it would come and go. */
    fun half(i: Int, view: TreeView, cellDp: Float) = max(adrift.long[i] * 0.5f, cellDp / view.scale * 0.72f)

    private fun layGround(ground: LifeMesh, s: Float, texel: Float, above: Float) {
        for (k in 0..RIM) {
            val a = k * 6.2832f / RIM
            val r = if (k == 0) 0f else 0.52f + 0.09f * sin(k * 2.3f) + 0.06f * sin(k * 5.7f)
            val x = cos(a) * r * Meadow.WIDE
            val z = sin(a) * r * Meadow.DEEP + Meadow.MIDDLE
            val near = TreeView.near(z)
            ground.x[k] = x * near * s
            ground.y[k] = TreeView.EYE * (near - 1f) * s
            ground.z[k] = (TreeView.deep(z) - LOW + above) * s + TreeView.OFF_THE_GLASS
            ground.nx[k] = 0f
            ground.ny[k] = -0.75f
            ground.nz[k] = 0.66f
            ground.u[k] = texel * TEXEL
        }
    }

    private fun layBlades(s: Float, cell: Float) {
        val mesh = blades
        val half = max(0.05f, cell * 0.42f)
        val past = meadow.past
        for (t in 0 until Meadow.COUNT) for (b in 0 until Meadow.BLADES) {
            val sways = meadow.leanX[t] - past.all[past.middle + t]
            val swayed = past.all[past.middle + t] - past.all[past.oldest + t]
            val k = t * Meadow.BLADES + b
            val x = meadow.x[t] + meadow.apartX[k]
            val z = meadow.z[t] + meadow.apartZ[k]
            val long = meadow.high[t] * meadow.long[k] * mix(1f, 0.62f, white)
            val lx = meadow.leanX[t] + meadow.ownX[k]
            val lz = meadow.leanZ[t]
            // A bent blade is as long as a straight one: up first, and over with its tip
            val up = 1f / sqrt(1f + (lx * lx + lz * lz) * 0.35f)
            val over = 1f / sqrt(1f + (lx * lx + lz * lz) * 1.6f)
            val isPale = meadow.lot[k] < 0.24f + 0.3f * (over - 1f) * -1f
            // A few stick out of any snow. Each blade fades and is covered at its own time
            val isWhite = meadow.lot[k] > 1f - 0.8f * white
            val isDry = (k * 3571 % 1013) / 1013f < foliage.dry
            val kind = SHADES * if (isWhite) SNOW else if (isPale) 1 else if (isDry) HAY else 0
            for (q in 0..4) {
                val part = q / 2
                val y = if (part == 0) 0f else if (part == 1) long * 0.5f * up else long * 0.5f * (up + over)
                val out = if (part == 0) 0f else if (part == 1) long * 0.5f * up * 0.6f else long * 0.5f * (up * 0.6f + over * 1.26f)
                val pz = z + out * lz
                val near = TreeView.near(pz)
                val side = (if (part == 2) 0f else if (q and 1 == 0) -half else half) * if (part == 1) 0.9f else 1f
                val v = k * 5 + q
                mesh.x[v] = (x + out * lx + side) * near * s
                mesh.went(v, out * sways * near * s, 0f, out * swayed * near * s, 0f)
                mesh.y[v] = (TreeView.EYE * (near - 1f) - y * near) * s
                mesh.z[v] = (TreeView.deep(pz) - LOW + 0.3f + y * 0.4f) * s + TreeView.OFF_THE_GLASS
                mesh.nx[v] = lx * 0.25f - 0.25f
                mesh.ny[v] = -0.6f
                mesh.nz[v] = 0.75f
                val tone = if (isWhite) 5f + part * 0.5f else 0.9f + part * (1.7f + meadow.lot[k])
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

    internal companion object {
        /** The meadow lies nearer to the glass than the tree: so its shade is short, and the roots are seen on it, m. */
        const val LOW = 1.5f
        const val RIM = 28
        const val LYING = 230

        /** So deep a snow hides the grass, m. */
        const val COVERS_M = 0.09f

        /** How wide a leaf in the air is for its length. */
        const val LEAF_WIDE = 0.6f

        /** Cells it has to go while the shutter is open to be drawn as a streak. */
        const val QUICK = 1.5f

        /** What is left of its width on edge. */
        const val THIN = 0.2f

        /** It is shown a little stronger than it is, or the thin ones would be lost in the steps. */
        const val SEEN = 2.8f
        const val SHADES = 7
        const val TEXEL = 0.003f
        val DYES = listOf(TreeDyes.GRASS, TreeDyes.GRASS_PALE, TreeDyes.HAY, TreeDyes.SNOW)
        const val HAY = 2
        const val SNOW = 3
    }
}
