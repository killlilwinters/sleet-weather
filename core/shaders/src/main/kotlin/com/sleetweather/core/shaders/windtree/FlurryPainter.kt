package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.bayer8
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the [Flurry] over a finished picture of the tree. A flake is one cell, or as many as it takes to be as
 * large at every Pixel Size. Each is dim until one of its faces throws the light at the viewer; then it is bright for
 * a moment, with a faint glow on the cells beside it. As every flake turns at its own pace, the veil glitters all over
 * and never flashes as a whole. The snow that still lies has a few such faces too, which move with the wood alone.
 */
internal class FlurryPainter(private val tree: LivingTree) {
    val flurry = tree.flurry
    val limbs = tree.limbs
    val wood = tree.wood
    private var veil = FloatArray(0)
    private var shine = FloatArray(0)
    private var columns = 0
    private var rows = 0
    val glints = Glints()

    /** [clear] has the rectangles in which words stand, as left, top, right and bottom in cells: there it is only faint. */
    fun paint(view: TreeView, columns: Int, rows: Int, cellDp: Float, light: SnowLight, clear: IntArray, out: IntArray, isBlurred: Boolean = true) {
        glints.clear()
        val lying = tree.lying ?: return
        this.columns = columns
        this.rows = rows
        if (veil.size < columns * rows) {
            veil = FloatArray(columns * rows)
            shine = FloatArray(columns * rows)
        }
        veil.fill(0f)
        shine.fill(0f)
        val wide = wide(cellDp)
        eachFacet(view, columns, rows, cellDp, lying) { c, r, flash ->
            // Only where the snow itself is seen, which is the brightest thing on the tree
            val under = out[r * columns + c]
            if (under ushr 24 == 255 && (under and 255) > 0x90) put(c, r, 1, 0f, flash)
        }
        eachFlake(view, columns, rows, cellDp) { c, r, isBehind, whole, flash, backX, backY ->
            // What is behind the crown is seen between its boughs only
            val isOverTree = out[r * columns + c] ushr 24 == 255
            if (isOverTree && isBehind) return@eachFlake
            val body = whole * if (isOverTree) OVER_TREE else 1f
            val long = if (isBlurred) max(abs(backX), abs(backY)).toInt() / wide else 0
            val thin = 1f / (1f + 0.15f * long)
            put(c, r, wide, body * thin, flash)
            for (k in 1..long) {
                val tc = c + (backX * k / long).roundToInt()
                val tr = r + (backY * k / long).roundToInt()
                if (tc < 1 || tr < 1 || tc >= columns - wide || tr >= rows - wide) break
                put(tc, tr, wide, body * thin * (1f - 0.7f * k / long), flash * STREAK_SHINES)
            }
        }
        finish(light, clear, out)
    }

    /** How many cells wide a flake is. */
    fun wide(cellDp: Float) = max(1, (FLAKE_DP / cellDp).roundToInt())

    /** Each flake in the air: its cell, whether it is behind most of the crown, how much it is seen, how bright it flashes, and the way it has come, in cells. */
    inline fun eachFlake(view: TreeView, columns: Int, rows: Int, cellDp: Float, use: (c: Int, r: Int, isBehind: Boolean, body: Float, flash: Float, backX: Float, backY: Float) -> Unit) {
        val wide = wide(cellDp)
        if (flurry.flying > 0) for (i in 0 until Flurry.MOST) if (flurry.isThere[i]) {
            val near = TreeView.near(flurry.z[i])
            val c = ((view.footX + flurry.x[i] * near * view.scale) / cellDp).toInt()
            val r = ((view.footY + (TreeView.EYE * (near - 1f) - flurry.y[i] * near) * view.scale) / cellDp).toInt()
            if (c < 1 || r < 1 || c >= columns - wide || r >= rows - wide) continue
            val shows = flurry.shows(i) * mix(0.55f, 1f, ((flurry.z[i] + 8f) / 14f).coerceIn(0f, 1f))
            val flash = faces(flurry.turn[i], WIDTH) * mix(0.3f, 1.05f, flurry.lot[i])
            // What is quick is drawn out along the way it has come, and its light with it
            val per = near * view.scale * STREAK_S / cellDp
            use(c, r, flurry.z[i] < BEHIND, shows * (0.5f + 0.5f * flurry.lot[(i * 7 + 1) % Flurry.MOST]), shows * flash, -flurry.velX[i] * per, flurry.velY[i] * per)
        }
    }

    /** 0..1: how much a face that is turned by [turn], of 0..1, looks where the light goes to the viewer. */
    fun faces(turn: Float, width: Float): Float {
        val t = max(0f, 1f - abs(turn - 0.5f) / width)
        return t * t * (3f - 2f * t)
    }

    /** Faces in the snow on the boughs that shine just now. They are frozen in, so they sparkle as the wood sways and are still when it is. */
    inline fun eachFacet(view: TreeView, columns: Int, rows: Int, cellDp: Float, lying: LyingSnow, use: (c: Int, r: Int, flash: Float) -> Unit) {
        for (i in 0 until wood.pieces) {
            val much = lying.share(i)
            if (much < 0.2f) continue
            for (k in 0..1) {
                val lot = ((i * 5 + k) * 3571 % 1013) / 1013f
                val turned = lot + (limbs.dirX[i] + limbs.dirY[i] * 0.7 + limbs.dirZ[i] * 0.5).toFloat() * FACETS
                val bright = faces(turned - floor(turned), WIDTH) * min(1f, much * 2f)
                if (bright < 0.35f) continue
                val d = wood.length[i] * ((i * 7 + k * 3) % 10 + 0.5) / 10
                val z = (limbs.z[i] + limbs.dirZ[i] * d).toFloat()
                val near = TreeView.near(z)
                val c = ((view.footX + (limbs.x[i] + limbs.dirX[i] * d).toFloat() * near * view.scale) / cellDp).toInt()
                val r = ((view.footY + (TreeView.EYE * (near - 1f) - ((limbs.y[i] + limbs.dirY[i] * d).toFloat() + wood.radius[i] + 0.1f) * near) * view.scale) / cellDp).toInt()
                if (c < 1 || r < 1 || c >= columns - 1 || r >= rows - 1) continue
                use(c, r, bright * 0.9f)
            }
        }
    }

    private fun put(column: Int, row: Int, wide: Int, body: Float, flash: Float) {
        for (r in row until row + wide) for (c in column until column + wide) {
            val at = r * columns + c
            veil[at] += body
            if (flash > shine[at]) shine[at] = flash
        }
        if (flash < 0.4f) return
        val glow = flash * GLOW
        for (k in 0 until wide) {
            veil[(row - 1) * columns + column + k] += glow
            veil[(row + wide) * columns + column + k] += glow
            veil[(row + k) * columns + column - 1] += glow
            veil[(row + k) * columns + column + wide] += glow
        }
    }

    private fun finish(light: SnowLight, clear: IntArray, out: IntArray) {
        for (r in 0 until rows) for (c in 0 until columns) {
            val at = r * columns + c
            val body = veil[at]
            val flash = shine[at]
            if (body <= 0f && flash <= 0f) continue
            val quiet = if (isClear(c, r, clear)) BEHIND_WORDS else 1f
            val step = bayer8(c, r)
            // A thick veil gets no more than white
            val much = min(body, 1f) * light.shows
            val tone = (much * TONES + step).toInt() / TONES.toFloat()
            var argb = out[at]
            if (tone > 0f) argb = over(argb, light.body, min(tone, 1f) * quiet)
            // What may be above white is as good as white without it
            val spark = if (flash > ABOVE_FROM) light.flashes else (flash * light.flashes * SPARKS + step * 0.6f).toInt() / SPARKS.toFloat()
            if (spark > 0f) argb = over(argb, light.glint, min(spark, 1f) * quiet)
            out[at] = argb
            if (flash > ABOVE_FROM && quiet == 1f && light.above > 1f) {
                val best = min((flash - ABOVE_FROM) / (1f - ABOVE_FROM), 1f)
                glints.add(at, 1f + (light.above - 1f) * best * best)
            }
        }
    }

    private fun isClear(c: Int, r: Int, clear: IntArray): Boolean {
        for (k in clear.indices step 4) if (c >= clear[k] && r >= clear[k + 1] && c < clear[k + 2] && r < clear[k + 3]) return true
        return false
    }

    private fun over(base: Int, rgb: Int, share: Float): Int {
        val a = (base ushr 24) / 255f
        val whole = share + a * (1f - share)
        fun part(s: Int) = (((rgb ushr s and 255) * share + (base ushr s and 255) * a * (1f - share)) / whole + 0.5f).toInt() shl s
        return ((whole * 255f + 0.5f).toInt() shl 24) or part(16) or part(8) or part(0)
    }

    internal companion object {
        const val FLAKE_DP = 1.9f

        /** s that are drawn out into a streak: a cell or two in a strong wind, and nothing in a breeze. */
        const val STREAK_S = 0.11f

        /** Less than what glows by itself or goes above white: that is the flake's own place alone. */
        const val STREAK_SHINES = 0.36f

        /** m: further away than this it is behind most of the crown. */
        const val BEHIND = -0.8f

        /** Among the boughs flakes are only a haze with glints in it: as bright as over the glass they would be noise. */
        const val OVER_TREE = 0.32f

        /** Of a turn, to both sides: so long a face throws its light. */
        const val WIDTH = 0.11f

        /** How many times a face in the lying snow passes the light while its bough turns by a radian. */
        const val FACETS = 5f
        const val GLOW = 0.36f
        const val TONES = 5
        const val SPARKS = 3

        /** Only the best of the glints are brighter than white. */
        const val ABOVE_FROM = 0.72f
        const val BEHIND_WORDS = 0.35f
    }
}
