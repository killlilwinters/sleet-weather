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
    val triangles = triangles

    /**
     * For what may be quick: how far each corner has come in the later half of the time in which the shutter was open,
     * to the right and down, and then the same for the first half, in meters.
     */
    var ways: FloatArray? = null
        private set

    /**
     * How much of a cell it really covers where it is drawn as a whole one. A twig of 2 cm still has to be seen in a
     * cell of 16, but as it whips it is that much fainter.
     */
    var covers = 1f

    fun mayBeQuick(): LifeMesh {
        ways = FloatArray(x.size * 4)
        return this
    }

    fun went(vertex: Int, x: Float, y: Float, beforeX: Float, beforeY: Float) {
        val ways = ways ?: return
        val at = vertex * 4
        ways[at] = x
        ways[at + 1] = y
        ways[at + 2] = beforeX
        ways[at + 3] = beforeY
    }

    /** What it belongs to, for whoever wants to know which thing is seen where: tests. */
    var name = ""

    /** Where each corner is in the picture, in samples, and how near. */
    val sx = FloatArray(vertices)
    val sy = FloatArray(vertices)
    val sz = FloatArray(vertices)

    /** Between which rows of samples each [BLOCK] of triangles is, so that whoever draws a band of them can pass over the rest. */
    val blockTop = FloatArray((triangles + BLOCK - 1) / BLOCK)
    val blockBottom = FloatArray(blockTop.size)

    companion object {
        const val BLOCK = 32
    }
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
 * Arrays only, nothing is allocated for a picture. One thread at a time, which may have a [crew] to help it:
 * whatever is done in parts gives the very same picture as one after the other. Others on the same thread may
 * work in the same [space], which is only held from the beginning of [finish] to its end.
 */
internal class LifeCanvas(private val crew: Crew? = null, private val space: LifeSpace = LifeSpace()) {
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
    private var spareA = FloatArray(0)
    private var spareB = FloatArray(0)
    private var light = FloatArray(0)
    private var smear: Smear? = null

    /** Samples per meter, and where x = 0, y = 0 is on them. */
    private var scale = 1f
    private var originX = 0f
    private var originY = 0f
    private var sinPitch = 0f
    private var cosPitch = 1f

    fun size(columns: Int, rows: Int, fine: Int) {
        this.columns = columns
        this.rows = rows
        this.fine = fine
        w = columns * fine
        h = rows * fine
    }

    /** Takes the [space] as it is now: another picture may have made it larger since, and nobody keeps an old one alive. */
    private fun takeSpace() {
        space.fit(w * h)
        depth = space.depth
        nx = space.nx
        ny = space.ny
        nz = space.nz
        tone = space.tone
        dye = space.dye
        blurA = space.blurA
        blurB = space.blurB
        spareA = space.spareA
        spareB = space.spareB
        light = space.light
        shows = space.shows
    }

    private fun leaveSpace() {
        depth = NO_NUMBERS
        nx = NO_NUMBERS
        ny = NO_NUMBERS
        nz = NO_NUMBERS
        tone = NO_NUMBERS
        dye = NO_DYES
        blurA = NO_NUMBERS
        blurB = NO_NUMBERS
        spareA = NO_NUMBERS
        spareB = NO_NUMBERS
        light = NO_NUMBERS
        shows = NO_SHOWS
        smear = null
    }

    /**
     * [cellsPerMeter] cells to a meter, with the origin at a cell. Seen from [pitch] above, in radians. The
     * wall behind it is at z = 0 and the floor at y = [floor]: they are not drawn, and take the shade of what is.
     */
    fun begin(cellsPerMeter: Float, originColumn: Float, originRow: Float, pitch: Float, floor: Float = 1e6f) {
        handedIn = 0
        scale = cellsPerMeter * fine
        originX = originColumn * fine
        originY = originRow * fine
        sinPitch = kotlin.math.sin(pitch)
        cosPitch = kotlin.math.cos(pitch)
        share = 1f
        if (ground.size < h) ground = FloatArray(h)
        val edge = floor * cosPitch
        for (i in 0 until h) {
            val y = (i + 0.5f - originY) / scale
            ground[i] = if (y <= edge || sinPitch < 0.01f) -y * sinPitch / cosPitch else (y - edge) / sinPitch * cosPitch - floor * sinPitch
        }
    }

    /** How near the wall behind everything is in each row, and the floor below it, as [depth] has it. */
    private var ground = FloatArray(0)

    /** The samples that something has been drawn into, and the same for each band. */
    private class Extent {
        var fromX = 0
        var toX = 0
        var fromY = 0
        var toY = 0
    }

    private val extents = Array(BANDS) { Extent() }

    /** 0..1: how much of the next things is there, as cells of the Bayer matrix. */
    var share = 1f

    // What has been handed in for this picture, and which triangle of it each sample shows
    private val meshes = arrayOfNulls<LifeMesh>(MOST_MESHES)
    private val arts = arrayOfNulls<Art>(MOST_MESHES)
    private val insides = arrayOfNulls<Dye>(MOST_MESHES)
    private val sames = BooleanArray(MOST_MESHES)
    private val lifts = FloatArray(MOST_MESHES)
    private val yields = FloatArray(MOST_MESHES)
    private val insideYields = FloatArray(MOST_MESHES)
    private val shares = FloatArray(MOST_MESHES)
    private var handedIn = 0
    private var shows = IntArray(0)

    /**
     * Draws [mesh]. With [inside], what looks away from the viewer shows that and not [art]; without, it is left
     * out. With [isSame] both sides are alike. It gives way to
     * whatever is no more than [yields] deeper, m, and its inside to more: only which of two is seen goes by that. It is only noted here, and must stay as it is until [finish].
     */
    fun draw(mesh: LifeMesh, art: Art, inside: Dye? = null, lift: Float = 0f, isSame: Boolean = false, yields: Float = 0f, insideYields: Float = yields) {
        if (handedIn == MOST_MESHES || share <= 0f) return
        val n = handedIn++
        meshes[n] = mesh
        arts[n] = art
        insides[n] = inside
        sames[n] = isSame
        lifts[n] = lift
        this.yields[n] = yields
        this.insideYields[n] = insideYields
        shares[n] = share
    }

    /** All that has been handed in for this picture, and whether it is seen from behind too: for tests. */
    fun forEachDrawn(look: (mesh: LifeMesh, isTwoSided: Boolean, yields: Float, insideYields: Float) -> Unit) {
        for (n in 0 until handedIn) look(meshes[n]!!, insides[n] != null || sames[n], yields[n], insideYields[n])
    }

    private val placePart: (Int) -> Unit = { n -> place(meshes[n]!!, lifts[n]) }

    /** Where its corners are in the picture. */
    private fun place(mesh: LifeMesh, lift: Float) {
        val s = scale
        val sp = sinPitch
        val cp = cosPitch
        val px = mesh.sx
        val py = mesh.sy
        val pz = mesh.sz
        for (i in px.indices) {
            val y = mesh.y[i]
            val z = mesh.z[i]
            px[i] = mesh.x[i] * s + originX
            py[i] = (y * cp + z * sp) * s + originY
            pz[i] = z * cp - y * sp + lift
        }
        val corner = mesh.corner
        for (block in mesh.blockTop.indices) {
            var top = Float.MAX_VALUE
            var bottom = -Float.MAX_VALUE
            for (k in block * LifeMesh.BLOCK * 3 until min((block + 1) * LifeMesh.BLOCK, mesh.triangles) * 3) {
                val y = py[corner[k]]
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
            mesh.blockTop[block] = top
            mesh.blockBottom[block] = bottom
        }
    }

    /**
     * Notes the nearest triangle for each sample of a band of rows: most of a garment lies behind something,
     * and what is never seen is never painted.
     */
    private val coverPart: (Int) -> Unit = { band ->
        val from = h.toLong() * band / BANDS
        val until = h.toLong() * (band + 1) / BANDS
        cover(from.toInt(), until.toInt(), extents[band])
    }

    private fun cover(from: Int, until: Int, extent: Extent) {
        depth.fill(NOTHING, from * w, until * w)
        extent.fromX = w
        extent.fromY = h
        extent.toX = -1
        extent.toY = -1
        val depth = depth
        val shows = shows
        val w = w
        // Loop in loop and no function of its own: some forty thousand triangles come by, most of them no larger than a cell
        for (n in 0 until handedIn) {
            val mesh = meshes[n]!!
            val sx = mesh.sx
            val sy = mesh.sy
            val sz = mesh.sz
            val corner = mesh.corner
            val isTwoSided = insides[n] != null || sames[n]
            val share = shares[n]
            val outside = yields[n]
            val inside = insideYields[n]
            for (block in mesh.blockTop.indices) {
                if (mesh.blockBottom[block] < from || mesh.blockTop[block] > until) continue
                for (t in block * LifeMesh.BLOCK until min((block + 1) * LifeMesh.BLOCK, mesh.triangles)) {
                    val a = corner[t * 3]
                    val b = corner[t * 3 + 1]
                    val c = corner[t * 3 + 2]
                    val y0 = sy[a]
                    val y1 = sy[b]
                    val y2 = sy[c]
                    // The samples are at the middles
                    var top = (min(y0, min(y1, y2)) + 0.5f).toInt()
                    var bottom = (max(y0, max(y1, y2)) + 0.5f).toInt() - 1
                    if (top < from) top = from
                    if (bottom >= until) bottom = until - 1
                    if (top > bottom) continue
                    val x0 = sx[a]
                    val x1 = sx[b]
                    val x2 = sx[c]
                    var left = (min(x0, min(x1, x2)) + 0.5f).toInt()
                    var right = (max(x0, max(x1, x2)) + 0.5f).toInt() - 1
                    if (left < 0) left = 0
                    if (right >= w) right = w - 1
                    if (left > right) continue
                    val area = (x1 - x0) * (y2 - y0) - (x2 - x0) * (y1 - y0)
                    if (area < 1e-6f && (!isTwoSided || area > -1e-6f)) continue
                    if (left < extent.fromX) extent.fromX = left
                    if (top < extent.fromY) extent.fromY = top
                    if (right > extent.toX) extent.toX = right
                    if (bottom > extent.toY) extent.toY = bottom
                    val id = n shl MESH_SHIFT or t
                    val inv = 1f / area
                    val dax = (y1 - y2) * inv
                    val day = (x2 - x1) * inv
                    val dbx = (y2 - y0) * inv
                    val dby = (x0 - x2) * inv
                    // What it gives way by says only who is seen, and is no part of how near it is
                    val z2 = sz[c] - if (area < 0f) inside else outside
                    val za = sz[a] - sz[c]
                    val zb = sz[b] - sz[c]
                    val dz = dax * za + dbx * zb
                    val fx = left + 0.5f - x2
                    for (py in top..bottom) {
                        val fy = py + 0.5f - y2
                        var wa = fx * dax + fy * day
                        var wb = fx * dbx + fy * dby
                        var z = wa * za + wb * zb + z2
                        var i = py * w + left
                        for (px in left..right) {
                            if (wa >= -EDGE && wb >= -EDGE && wa + wb <= 1f + EDGE && z > depth[i] && (share >= 1f || GRAINS[(py / fine and 7) * 8 + (px / fine and 7)] < share)) {
                                depth[i] = z
                                shows[i] = id
                            }
                            wa += dax
                            wb += dbx
                            z += dz
                            i++
                        }
                    }
                }
            }
        }
    }

    /** Works out what each sample shows: its stuff, its tone and where it looks. */
    private fun paint(x0: Int, y0: Int, x1: Int, y1: Int) {
        val sp = sinPitch
        val cp = cosPitch
        var last = -1
        var m: LifeMesh? = null
        var art: Art? = null
        var isInside = false
        var isTurned = false
        var gaveWay = 0f
        var side = 1f
        var a = 0
        var b = 0
        var c = 0
        var dax = 0f; var day = 0f; var dbx = 0f; var dby = 0f
        var tx = 0f; var ty = 0f; var tz = 0f
        var bx = 0f; var by = 0f; var bz = 0f
        for (y in y0 until y1) {
            var i = y * w + x0
            for (x in x0 until x1) {
                if (depth[i] == NOTHING) {
                    dye[i++] = null
                    continue
                }
                val id = shows[i]
                if (id != last) {
                    last = id
                    val n = id ushr MESH_SHIFT
                    val mesh = meshes[n]!!
                    m = mesh
                    art = arts[n]
                    val t = (id and (1 shl MESH_SHIFT) - 1) * 3
                    a = mesh.corner[t]
                    b = mesh.corner[t + 1]
                    c = mesh.corner[t + 2]
                    val px2 = mesh.sx[c]
                    val py2 = mesh.sy[c]
                    val area = (mesh.sx[b] - mesh.sx[a]) * (py2 - mesh.sy[a]) - (px2 - mesh.sx[a]) * (mesh.sy[b] - mesh.sy[a])
                    val inv = 1f / area
                    dax = (mesh.sy[b] - py2) * inv
                    day = (px2 - mesh.sx[b]) * inv
                    dbx = (py2 - mesh.sy[a]) * inv
                    dby = (mesh.sx[a] - px2) * inv
                    val isBack = area < 0f
                    side = if (isBack) -1f else 1f
                    isInside = isBack && !sames[n]
                    gaveWay = if (isBack) insideYields[n] else yields[n]
                    isTurned = false
                }
                depth[i] += gaveWay
                val mesh = m!!
                val fx = x + 0.5f - mesh.sx[c]
                val fy = y + 0.5f - mesh.sy[c]
                val wa = fx * dax + fy * day
                val wb = fx * dbx + fy * dby
                val wc = 1f - wa - wb
                var qx = (wa * mesh.nx[a] + wb * mesh.nx[b] + wc * mesh.nx[c]) * side
                var qy = (wa * mesh.ny[a] + wb * mesh.ny[b] + wc * mesh.ny[c]) * side
                var qz = (wa * mesh.nz[a] + wb * mesh.nz[b] + wc * mesh.nz[c]) * side
                if (isInside) {
                    dye[i] = insides[shows[i] ushr MESH_SHIFT]
                    tone[i] = 0f
                } else {
                    val from = art!!
                    val at = from.at(wa * mesh.u[a] + wb * mesh.u[b] + wc * mesh.u[c], wa * mesh.v[a] + wb * mesh.v[b] + wc * mesh.v[c])
                    val gx = from.slopeX[at]
                    val gy = from.slopeY[at]
                    if (gx != 0f || gy != 0f) {
                        if (!isTurned) {
                            isTurned = true
                            // Along the pattern, for what stands out of the cloth. Most of it is smooth and never asks
                            val du1 = mesh.u[b] - mesh.u[a]
                            val dv1 = mesh.v[b] - mesh.v[a]
                            val du2 = mesh.u[c] - mesh.u[a]
                            val dv2 = mesh.v[c] - mesh.v[a]
                            val det = du1 * dv2 - du2 * dv1
                            val per = if (abs(det) < 1e-10f) 0f else 1f / det
                            val ex1 = mesh.x[b] - mesh.x[a]
                            val ey1 = mesh.y[b] - mesh.y[a]
                            val ez1 = mesh.z[b] - mesh.z[a]
                            val ex2 = mesh.x[c] - mesh.x[a]
                            val ey2 = mesh.y[c] - mesh.y[a]
                            val ez2 = mesh.z[c] - mesh.z[a]
                            tx = (ex1 * dv2 - ex2 * dv1) * per
                            ty = (ey1 * dv2 - ey2 * dv1) * per
                            tz = (ez1 * dv2 - ez2 * dv1) * per
                            bx = (ex2 * du1 - ex1 * du2) * per
                            by = (ey2 * du1 - ey1 * du2) * per
                            bz = (ez2 * du1 - ez1 * du2) * per
                        }
                        qx -= tx * gx + bx * gy
                        qy -= ty * gx + by * gy
                        qz -= tz * gx + bz * gy
                    }
                    dye[i] = from.dye[at]
                    tone[i] = from.tone[at]
                }
                val l = 1f / sqrt(qx * qx + qy * qy + qz * qz + 1e-12f)
                nx[i] = qx * l
                ny[i] = (qy * cp + qz * sp) * l
                nz[i] = (qz * cp - qy * sp) * l
                i++
            }
        }
    }

    /**
     * Lets light fall on what has been drawn and writes the cells to [out], 0 where there is nothing. Only
     * what is near something is looked at, so an empty place costs nothing.
     */
    fun finish(room: LifeLight, out: IntArray, longestWay: Float = 0f) {
        out.fill(0, 0, columns * rows)
        smear = if (longestWay > 0f) space.smear else null
        takeSpace()
        smear?.begin(columns, rows, longestWay * scale / fine)
        crew.each(handedIn, placePart)
        crew.each(BANDS, coverPart)
        var fromX = w
        var fromY = h
        var toX = -1
        var toY = -1
        for (e in extents) {
            fromX = min(fromX, e.fromX)
            fromY = min(fromY, e.fromY)
            toX = max(toX, e.toX)
            toY = max(toY, e.toY)
        }
        if (toX < fromX) return leaveSpace()
        near = max(1, (CREASE_M * scale).toInt())
        wide = max(2, (LAYER_M * scale).toInt())
        if (sumsA.size < w) {
            sumsA = FloatArray(w)
            sumsB = FloatArray(w)
        }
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
        this.x0 = x0
        this.y0 = y0
        this.x1 = x1
        this.y1 = y1
        this.room = room
        this.out = out
        this.steps = steps
        crew.each(BANDS, paintPart)
        crew.each(STRIPS, blurPart)
        crew.each(BANDS, lightPart)
        smear?.finish(crew, out)
        this.out = null
        leaveSpace()
    }

    // What is being worked at, for all who help
    private var x0 = 0
    private var y0 = 0
    private var x1 = 0
    private var y1 = 0
    private var steps = 0
    private var near = 1
    private var wide = 2
    private var room = LifeLight()
    private var out: IntArray? = null

    /** Whole rows of cells. */
    private fun from(part: Int) = y0 + (y1 - y0) / fine * part / BANDS * fine

    private val paintPart: (Int) -> Unit = { part ->
        val from = from(part)
        val until = from(part + 1)
        paint(x0, from, x1, until)
        fillWall(x0, from, x1, until)
        blurRows(near, spareA, x0, from, x1, until)
        blurRows(wide, spareB, x0, from, x1, until)
    }
    private val blurPart: (Int) -> Unit = { part ->
        // Few and wide, or two of them would write to the same line of the memory
        val from = x0 + (x1 - x0) * part / STRIPS
        val until = x0 + (x1 - x0) * (part + 1) / STRIPS
        blurColumns(near, spareA, blurA, sumsA, from, y0, until, y1)
        blurColumns(wide, spareB, blurB, sumsB, from, y0, until, y1)
    }
    private val lightPart: (Int) -> Unit = { part ->
        light(from(part), from(part + 1))
        resolve(room, out!!, x0 / fine, from(part) / fine, x1 / fine, from(part + 1) / fine, counters[part], part)
    }

    private fun light(from: Int, until: Int) {
        val lx = LIGHT_X
        val ly = LIGHT_Y
        val lz = LIGHT_Z
        val x0 = x0
        val x1 = x1
        val steps = steps
        val key = room.key
        val ambient = AMBIENT * (1.25f - 0.25f * key)
        val lamp = KEY * (0.75f + 0.25f * key)
        for (y in from until until) {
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

    private class Counter {
        val counted = arrayOfNulls<Dye>(16)
        val counts = IntArray(16)
        val sums = FloatArray(16)
        val way = FloatArray(4)
    }

    /** Finds how far what sample [i] shows has come, in meters, into [way]. False for what always stands still. */
    private fun findWay(i: Int, way: FloatArray): Boolean {
        val id = shows[i]
        val mesh = meshes[id ushr MESH_SHIFT]!!
        val ways = mesh.ways ?: return false
        val t = (id and (1 shl MESH_SHIFT) - 1) * 3
        val a = mesh.corner[t]
        val b = mesh.corner[t + 1]
        val c = mesh.corner[t + 2]
        val x2 = mesh.sx[c]
        val y2 = mesh.sy[c]
        val per = 1f / ((mesh.sx[b] - mesh.sx[a]) * (y2 - mesh.sy[a]) - (x2 - mesh.sx[a]) * (mesh.sy[b] - mesh.sy[a]))
        val fx = i % w + 0.5f - x2
        val fy = i / w + 0.5f - y2
        val wa = (fx * (mesh.sy[b] - y2) + fy * (x2 - mesh.sx[b])) * per
        val wb = (fx * (y2 - mesh.sy[a]) + fy * (mesh.sx[a] - x2)) * per
        val wc = 1f - wa - wb
        for (q in 0..3) way[q] = wa * ways[a * 4 + q] + wb * ways[b * 4 + q] + wc * ways[c * 4 + q]
        return true
    }

    private val counters = Array(BANDS) { Counter() }

    private fun resolve(room: LifeLight, out: IntArray, x0: Int, y0: Int, x1: Int, y1: Int, counter: Counter, band: Int) {
        val counted = counter.counted
        val counts = counter.counts
        val sums = counter.sums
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
                if (covered > 0 && smear != null) tellSmear(room, o, cx, cy, covered, 0, null, counter, band)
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
            if (smear != null) tellSmear(room, o, cx, cy, covered, out[o], stuff, counter, band)
        }
    }

    /**
     * Hands a cell that is quick to the [smear]: one sample speaks for its way, all of them for its light and for how
     * much of it is covered, since what moves goes over parts of cells too. [argb] is what it is as it stands still.
     */
    private fun tellSmear(room: LifeLight, o: Int, cx: Int, cy: Int, covered: Int, argb: Int, stuff: Dye?, counter: Counter, band: Int) {
        val smear = smear ?: return
        val f = fine
        val from = cy * f * w + cx * f
        var i = from
        while (if (stuff == null) dye[i] == null else dye[i] !== stuff) i += if ((i - cx * f) % w == f - 1) w - f + 1 else 1
        val way = counter.way
        if (!findWay(i, way)) {
            if (stuff != null) smear.still(o, depth[i])
            return
        }
        val per = scale / f
        for (q in 0..3) way[q] *= per
        val long = smear.long(way)
        if (long == 0f) {
            if (stuff != null) smear.still(o, depth[i])
            return
        }
        var r = 0f
        var g = 0f
        var b = 0f
        for (y in 0 until f) for (x in 0 until f) {
            val at = from + y * w + x
            val tones = (dye[at] ?: continue).tones
            val value = light[at].coerceIn(0f, 1f) * (Dye.TONES - 1)
            val low = min(value.toInt(), Dye.TONES - 2)
            val part = value - low
            val one = tones[low]
            val other = tones[low + 1]
            r += Smear.between(one ushr 16 and 255, other ushr 16 and 255, part)
            g += Smear.between(one ushr 8 and 255, other ushr 8 and 255, part)
            b += Smear.between(one and 255, other and 255, part)
        }
        val each = 1f / covered
        smear.quick(o, depth[i], way, long, r * each * room.red * room.red, g * each * room.green * room.green, b * each * room.blue * room.blue, covered / (f * f).toFloat() * meshes[shows[i] ushr MESH_SHIFT]!!.covers, argb, band)
    }

    private fun lit(argb: Int, room: LifeLight): Int {
        val r = min(255, ((argb shr 16 and 0xFF) * room.red).toInt())
        val g = min(255, ((argb shr 8 and 0xFF) * room.green).toInt())
        val b = min(255, ((argb and 0xFF) * room.blue).toInt())
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private var sumsA = FloatArray(0)
    private var sumsB = FloatArray(0)

    /** The mean depth around each sample: first along the rows. */
    private fun blurRows(radius: Int, spare: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int) {
        val depth = depth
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
    }

    /** And then down the columns, row by row, as memory likes it. */
    private fun blurColumns(radius: Int, spare: FloatArray, to: FloatArray, sum: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int) {
        val per = 1f / (2 * radius + 1)
        val left = x0
        val right = x1 - 1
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
        private val NO_NUMBERS = FloatArray(0)
        private val NO_DYES = arrayOfNulls<Dye>(0)
        private val NO_SHOWS = IntArray(0)

        private val GRAINS = FloatArray(64) { BoltRaster.bayer8(it and 7, it shr 3) }
        private const val EDGE = 1e-4f
        private const val MOST_MESHES = 256

        /** Into so many bands the picture is cut for those who paint it: enough that nobody waits long for the one with the most in it. */
        const val BANDS = 12
        private const val STRIPS = 3
        private const val MESH_SHIFT = 20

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
