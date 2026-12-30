package com.sleetweather.core.shaders.wardrobe

import com.sleetweather.core.shaders.BoltRaster
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A surface of triangles. x runs to the right of the picture, y down it and z to the viewer, in meters. */
internal class LifeMesh(vertices: Int, triangles: Int) {
    val x = FloatArray(vertices)
    val y = FloatArray(vertices)
    val z = FloatArray(vertices)
    val nx = FloatArray(vertices)
    val ny = FloatArray(vertices)
    val nz = FloatArray(vertices)
    val u = FloatArray(vertices)
    val v = FloatArray(vertices)
    val corner = IntArray(triangles * 3)
    var triangles = triangles
}

/** The light of the room: that of the city's sky, weak enough for white words over it. */
internal class LifeLight(
    /** What the tones of every dye are multiplied by, red, green and blue. */
    val red: Float = 1f,
    val green: Float = 1f,
    val blue: Float = 1f,
    /** 0..1: how hard the light from the top left is. Under a closed sky it comes from everywhere. */
    val key: Float = 1f,
    val shade: Int = 0x0A1220
)

/**
 * Draws a still life of cloth and leather into cells: one color for each cell of the pixel grid.
 *
 * Everything is first drawn finer than the cells, [fine] samples wide and high to each, as a relief: how
 * near a surface is, where it looks and what it is made of. Then light falls on that relief from the top
 * left, with the shade that one thing throws on the next and the dimness of deep folds. At last each cell
 * takes the stuff most of it shows and its mean light, in one of a few tones through the 8x8 Bayer matrix.
 *
 * Arrays only, nothing is allocated for a picture. One thread at a time.
 */
internal class LifeCanvas {
    var columns = 0
        private set
    var rows = 0
        private set
    private var fine = 1
    private var w = 0
    private var h = 0
    private var depth = FloatArray(0)
    private var nx = FloatArray(0)
    private var ny = FloatArray(0)
    private var nz = FloatArray(0)
    private var tone = FloatArray(0)
    private var dye = arrayOfNulls<Dye>(0)
    private var blurA = FloatArray(0)
    private var blurB = FloatArray(0)
    private var spare = FloatArray(0)
    private var light = FloatArray(0)

    /** Samples per meter, and where x = 0, y = 0 is on them. */
    private var scale = 1f
    private var originX = 0f
    private var originY = 0f
    private var sinPitch = 0f
    private var cosPitch = 1f

    fun size(columns: Int, rows: Int, fine: Int) {
        if (columns == this.columns && rows == this.rows && fine == this.fine) return
        this.columns = columns
        this.rows = rows
        this.fine = fine
        w = columns * fine
        h = rows * fine
        val n = w * h
        if (depth.size < n) {
            depth = FloatArray(n)
            nx = FloatArray(n)
            ny = FloatArray(n)
            nz = FloatArray(n)
            tone = FloatArray(n)
            dye = arrayOfNulls(n)
            blurA = FloatArray(n)
            blurB = FloatArray(n)
            spare = FloatArray(n)
            light = FloatArray(n)
        }
    }

    /**
     * [cellsPerMeter] cells to a meter, with the origin at a cell. Seen from [pitch] above, in radians. The
     * wall behind it is at z = 0 and the floor at y = [floor]: they are not drawn, and take the shade of what is.
     */
    fun begin(cellsPerMeter: Float, originColumn: Float, originRow: Float, pitch: Float, floor: Float = 1e6f) {
        depth.fill(NOTHING, 0, w * h)
        dye.fill(null, 0, w * h)
        scale = cellsPerMeter * fine
        originX = originColumn * fine
        originY = originRow * fine
        sinPitch = kotlin.math.sin(pitch)
        cosPitch = kotlin.math.cos(pitch)
        share = 1f
        fromX = w
        fromY = h
        toX = -1
        toY = -1
        if (ground.size < h) ground = FloatArray(h)
        val edge = floor * cosPitch
        for (i in 0 until h) {
            val y = (i + 0.5f - originY) / scale
            ground[i] = if (y <= edge || sinPitch < 0.01f) -y * sinPitch / cosPitch else (y - edge) / sinPitch * cosPitch - floor * sinPitch
        }
    }

    /** How near the wall behind everything is in each row, and the floor below it, as [depth] has it. */
    private var ground = FloatArray(0)

    /** The samples that something has been drawn into. */
    private var fromX = 0
    private var toX = 0
    private var fromY = 0
    private var toY = 0

    /** 0..1: how much of the next things is there, as cells of the Bayer matrix. */
    var share = 1f

    private var isSame = false

    /**
     * Draws [mesh]. With [inside], what looks away from the viewer shows that and not [art]; without, it is left
     * out. With [isSame] both sides are alike.
     */
    fun draw(mesh: LifeMesh, art: Art, inside: Dye? = null, lift: Float = 0f, isSame: Boolean = false) {
        this.isSame = isSame
        val corner = mesh.corner
        var t = 0
        val end = mesh.triangles * 3
        while (t < end) {
            triangle(mesh, corner[t], corner[t + 1], corner[t + 2], art, inside, lift)
            t += 3
        }
    }

    private fun triangle(m: LifeMesh, a: Int, b: Int, c: Int, art: Art, inside: Dye?, lift: Float) {
        val s = scale
        val sp = sinPitch
        val cp = cosPitch
        val x0 = m.x[a] * s + originX
        val y0 = (m.y[a] * cp + m.z[a] * sp) * s + originY
        val x1 = m.x[b] * s + originX
        val y1 = (m.y[b] * cp + m.z[b] * sp) * s + originY
        val x2 = m.x[c] * s + originX
        val y2 = (m.y[c] * cp + m.z[c] * sp) * s + originY
        val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
        if (area > -1e-6f && area < 1e-6f) return
        val isBack = area < 0f
        if (isBack && inside == null && !isSame) return
        var left = floor(min(x0, min(x1, x2))).toInt()
        var right = floor(max(x0, max(x1, x2))).toInt()
        var top = floor(min(y0, min(y1, y2))).toInt()
        var bottom = floor(max(y0, max(y1, y2))).toInt()
        if (left < 0) left = 0
        if (top < 0) top = 0
        if (right >= w) right = w - 1
        if (bottom >= h) bottom = h - 1
        if (left > right || top > bottom) return
        if (left < fromX) fromX = left
        if (top < fromY) fromY = top
        if (right > toX) toX = right
        if (bottom > toY) toY = bottom
        val z0 = m.z[a] * cp - m.y[a] * sp + lift
        val z1 = m.z[b] * cp - m.y[b] * sp + lift
        val z2 = m.z[c] * cp - m.y[c] * sp + lift
        // Along the pattern, for what stands out of the cloth
        val du1 = m.u[b] - m.u[a]
        val dv1 = m.v[b] - m.v[a]
        val du2 = m.u[c] - m.u[a]
        val dv2 = m.v[c] - m.v[a]
        val det = du1 * dv2 - du2 * dv1
        val per = if (abs(det) < 1e-10f) 0f else 1f / det
        val ex1 = m.x[b] - m.x[a]
        val ey1 = m.y[b] - m.y[a]
        val ez1 = m.z[b] - m.z[a]
        val ex2 = m.x[c] - m.x[a]
        val ey2 = m.y[c] - m.y[a]
        val ez2 = m.z[c] - m.z[a]
        val tx = (ex1 * dv2 - ex2 * dv1) * per
        val ty = (ey1 * dv2 - ey2 * dv1) * per
        val tz = (ez1 * dv2 - ez2 * dv1) * per
        val bx = (ex2 * du1 - ex1 * du2) * per
        val by = (ey2 * du1 - ey1 * du2) * per
        val bz = (ez2 * du1 - ez1 * du2) * per
        val inv = 1f / area
        val dax = (y1 - y2) * inv
        val day = (x2 - x1) * inv
        val dbx = (y2 - y0) * inv
        val dby = (x0 - x2) * inv
        val side = if (isBack) -1f else 1f
        for (py in top..bottom) {
            val fy = py + 0.5f
            var wa = (left + 0.5f - x2) * dax + (fy - y2) * day
            var wb = (left + 0.5f - x2) * dbx + (fy - y2) * dby
            var i = py * w + left
            for (px in left..right) {
                val wc = 1f - wa - wb
                if (wa >= -EDGE && wb >= -EDGE && wc >= -EDGE) {
                    val z = wa * z0 + wb * z1 + wc * z2
                    if (z > depth[i] && (share >= 1f || GRAINS[(py / fine and 7) * 8 + (px / fine and 7)] < share)) {
                        depth[i] = z
                        val at = art.at(wa * m.u[a] + wb * m.u[b] + wc * m.u[c], wa * m.v[a] + wb * m.v[b] + wc * m.v[c])
                        val gx = art.slopeX[at]
                        val gy = art.slopeY[at]
                        var qx = (wa * m.nx[a] + wb * m.nx[b] + wc * m.nx[c]) * side
                        var qy = (wa * m.ny[a] + wb * m.ny[b] + wc * m.ny[c]) * side
                        var qz = (wa * m.nz[a] + wb * m.nz[b] + wc * m.nz[c]) * side
                        if (!isBack || isSame) {
                            qx -= tx * gx + bx * gy
                            qy -= ty * gx + by * gy
                            qz -= tz * gx + bz * gy
                            dye[i] = art.dye[at]
                            tone[i] = art.tone[at]
                        } else {
                            dye[i] = inside
                            tone[i] = 0f
                        }
                        val l = 1f / sqrt(qx * qx + qy * qy + qz * qz + 1e-12f)
                        nx[i] = qx * l
                        ny[i] = (qy * cp + qz * sp) * l
                        nz[i] = (qz * cp - qy * sp) * l
                    }
                }
                wa += dax
                wb += dbx
                i++
            }
        }
    }

    /**
     * Lets light fall on what has been drawn and writes the cells to [out], 0 where there is nothing. Only
     * what is near something is looked at, so an empty place costs nothing.
     */
    fun finish(room: LifeLight, out: IntArray) {
        out.fill(0, 0, columns * rows)
        if (toX < fromX) return
        val near = max(1, (CREASE_M * scale).toInt())
        val wide = max(2, (LAYER_M * scale).toInt())
        val lx = LIGHT_X
        val ly = LIGHT_Y
        val lz = LIGHT_Z
        val flat = sqrt(lx * lx + ly * ly)
        // Towards the light, in samples and meters
        val stepS = max(1f, SHADOW_STEP_M * scale)
        val rise = stepS / scale * lz / flat
        var steps = 0
        for (k in 1..SHADOW_STEPS) {
            shiftX[k - 1] = (lx / flat * stepS * k).toInt()
            shiftY[k - 1] = (ly / flat * stepS * k).toInt()
            higher[k - 1] = rise * k
            softer[k - 1] = 1f / (SOFT_M * (0.6f + 0.5f * k))
            steps = k
        }
        // Whole cells, with room for the shade that is thrown to the lower right
        val x0 = max(0, fromX - 1) / fine * fine
        val y0 = max(0, fromY - 1) / fine * fine
        val x1 = min(w, (min(w - 1, toX - shiftX[steps - 1] + 1) / fine + 1) * fine)
        val y1 = min(h, (min(h - 1, toY - shiftY[steps - 1] + 1) / fine + 1) * fine)
        // How much nearer everything around is: what lies deeper than that is in the dim
        fillWall(x0, y0, x1, y1)
        blur(near, blurA, x0, y0, x1, y1)
        blur(wide, blurB, x0, y0, x1, y1)
        val key = room.key
        val ambient = AMBIENT * (1.25f - 0.25f * key)
        val lamp = KEY * (0.75f + 0.25f * key)
        for (y in y0 until y1) {
            var i = y * w + x0
            for (x in x0 until x1) {
                val stuff = dye[i]
                val z = depth[i]
                // The shade of what stands between here and the light
                var lit = 1f
                for (k in 0 until steps) {
                    val sx = x + shiftX[k]
                    val sy = y + shiftY[k]
                    if (sx < x0 || sy < y0) break
                    val over = depth[sy * w + sx] - z - higher[k]
                    if (over > 0f) {
                        val soft = 1f - over * softer[k]
                        if (soft < lit) {
                            lit = soft
                            if (lit <= 0f) { lit = 0f; break }
                        }
                    }
                }
                if (stuff == null) {
                    light[i++] = lit
                    continue
                }
                var crease = (blurA[i] - z) * CREASES
                if (crease < 0f) crease = 0f else if (crease > 0.65f) crease = 0.65f
                var layer = (blurB[i] - z) * LAYERS
                if (layer < 0f) layer = 0f else if (layer > 0.6f) layer = 0.6f
                val open = (1f - crease) * (1f - layer)
                val nl = nx[i] * lx + ny[i] * ly + nz[i] * lz
                val wrapped = max(0f, (nl + stuff.wrap) / (1f + stuff.wrap))
                val sky = 0.62f - 0.38f * ny[i]
                val away = 1f - max(0f, nz[i])
                var l = ambient * sky * open + lamp * wrapped * (0.25f + 0.75f * lit) * (0.4f + 0.6f * open)
                l += stuff.sheen * away * away * open * (0.4f + 0.6f * lit)
                if (stuff.gloss > 0f && lit > 0f) {
                    val hn = nx[i] * HALF_X + ny[i] * HALF_Y + nz[i] * HALF_Z
                    if (hn > 0f) l += stuff.glint(hn) * lit
                }
                light[i++] = l + tone[i - 1] * (0.35f + 0.65f * open)
            }
        }
        resolve(room, out, x0 / fine, y0 / fine, x1 / fine, y1 / fine)
    }

    private val shiftX = IntArray(SHADOW_STEPS)
    private val shiftY = IntArray(SHADOW_STEPS)
    private val higher = FloatArray(SHADOW_STEPS)
    private val softer = FloatArray(SHADOW_STEPS)

    private fun fillWall(x0: Int, y0: Int, x1: Int, y1: Int) {
        for (y in y0 until y1) {
            val wall = ground[y]
            for (i in y * w + x0 until y * w + x1) if (depth[i] == NOTHING) depth[i] = wall
        }
    }

    private val counted = arrayOfNulls<Dye>(16)
    private val counts = IntArray(16)
    private val sums = FloatArray(16)

    private fun resolve(room: LifeLight, out: IntArray, x0: Int, y0: Int, x1: Int, y1: Int) {
        val f = fine
        val all = f * f
        for (cy in y0 until y1) for (cx in x0 until x1) {
            var kinds = 0
            var covered = 0
            var shade = 0f
            for (y in cy * f until cy * f + f) for (x in cx * f until cx * f + f) {
                val i = y * w + x
                val stuff = dye[i]
                if (stuff == null) {
                    shade += 1f - light[i]
                    continue
                }
                covered++
                var k = 0
                while (k < kinds && counted[k] !== stuff) k++
                if (k == kinds) {
                    if (kinds == counted.size) k = 0 else {
                        counted[k] = stuff
                        counts[k] = 0
                        sums[k] = 0f
                        kinds++
                    }
                }
                counts[k]++
                sums[k] += light[i]
            }
            val grain = GRAINS[(cy and 7) * 8 + (cx and 7)]
            val o = cy * columns + cx
            if (covered * 2 < all) {
                val dim = shade / (all - covered) * WALL_SHADE
                val step = floor(dim * SHADE_TONES + grain).toInt()
                out[o] = if (step <= 0) 0 else (step * 255 / SHADE_TONES shl 24) or (room.shade and 0xFFFFFF)
                continue
            }
            var best = 0
            for (k in 1 until kinds) if (counts[k] > counts[best]) best = k
            val stuff = counted[best]!!
            val value = (sums[best] / counts[best]).coerceIn(0f, 1f) * (Dye.TONES - 1)
            val base = floor(value)
            // Less grain than an even dither would have: it is for the turn of a fold and not for all of it
            val part = ((value - base - 0.5f) * GRAIN + 0.5f)
            val tone = (base.toInt() + if (part > grain) 1 else 0).coerceIn(0, Dye.TONES - 1)
            out[o] = lit(stuff.tones[tone], room)
        }
    }

    private fun lit(argb: Int, room: LifeLight): Int {
        val r = min(255, ((argb shr 16 and 0xFF) * room.red).toInt())
        val g = min(255, ((argb shr 8 and 0xFF) * room.green).toInt())
        val b = min(255, ((argb and 0xFF) * room.blue).toInt())
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private var sums2 = FloatArray(0)

    /** The mean depth around each sample. Row by row in both directions, as memory likes it. */
    private fun blur(radius: Int, to: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int) {
        val per = 1f / (2 * radius + 1)
        val left = x0
        val right = x1 - 1
        for (y in y0 until y1) {
            val row = y * w
            var sum = depth[row + left] * radius
            for (k in 0..radius) sum += depth[row + min(right, left + k)]
            for (x in left..right) {
                spare[row + x] = sum * per
                sum += depth[row + min(right, x + radius + 1)] - depth[row + max(left, x - radius)]
            }
        }
        if (sums2.size < w) sums2 = FloatArray(w)
        val sum = sums2
        for (x in left..right) sum[x] = spare[y0 * w + x] * radius
        for (k in 0..radius) {
            val row = min(y1 - 1, y0 + k) * w
            for (x in left..right) sum[x] += spare[row + x]
        }
        for (y in y0 until y1) {
            val row = y * w
            val more = min(y1 - 1, y + radius + 1) * w
            val less = max(y0, y - radius) * w
            for (x in left..right) {
                to[row + x] = sum[x] * per
                sum[x] += spare[more + x] - spare[less + x]
            }
        }
    }

    companion object {
        private const val NOTHING = -1e9f
        private val GRAINS = FloatArray(64) { BoltRaster.bayer8(it and 7, it shr 3) }
        private const val EDGE = 1e-4f

        /** Towards the light: from the top left and from the front. */
        const val LIGHT_X = -0.46f
        const val LIGHT_Y = -0.56f
        const val LIGHT_Z = 0.69f
        private val HALF = sqrt(LIGHT_X * LIGHT_X + LIGHT_Y * LIGHT_Y + (LIGHT_Z + 1f) * (LIGHT_Z + 1f))
        private val HALF_X = LIGHT_X / HALF
        private val HALF_Y = LIGHT_Y / HALF
        private val HALF_Z = (LIGHT_Z + 1f) / HALF
        private const val AMBIENT = 0.34f
        private const val KEY = 0.72f

        private const val CREASE_M = 0.012f
        private const val LAYER_M = 0.045f
        private const val CREASES = 45f
        private const val LAYERS = 14f
        private const val SHADOW_STEP_M = 0.011f
        private const val SHADOW_STEPS = 7
        private const val SOFT_M = 0.012f
        private const val WALL_SHADE = 0.42f
        private const val SHADE_TONES = 7
        private const val GRAIN = 0.5f
    }
}
