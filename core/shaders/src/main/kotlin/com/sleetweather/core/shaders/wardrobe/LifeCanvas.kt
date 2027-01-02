package com.sleetweather.core.shaders.wardrobe

import com.sleetweather.core.shaders.BoltRaster
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** By what the corners of a mesh follow from far fewer numbers, so that a GPU can work them out by itself: a [Sheet], or a part of a [Solid]. */
internal sealed interface MeshRule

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

    /** For what stands in the shade of something large: how much of the lamp gets to each corner and then how much of the light from everywhere, 0 to 1. */
    var gets: FloatArray? = null
        private set

    fun mayBeShaded(): LifeMesh {
        gets = FloatArray(x.size * 2) { 1f }
        return this
    }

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

    /** Null if its corners are all that is known of where it is. */
    var rule: MeshRule? = null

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

/**
 * Many small flat pieces, such as the leaves of a tree: each a kite that is twice as long as ([longX], [longY]) and
 * twice as wide as [wide], all of it as near and turned the same way and of one tone. So a [LifeCanvas] draws it
 * without asking anything twice, and gives it its light once and not for each sample. In meters, as a [LifeMesh].
 * Only for a picture that is seen from straight ahead.
 */
internal class LifeFlats(val count: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val z = FloatArray(count)
    val longX = FloatArray(count)
    val longY = FloatArray(count)
    val wide = FloatArray(count)
    val nx = FloatArray(count)
    val ny = FloatArray(count)
    val nz = FloatArray(count)
    val dye = arrayOfNulls<Dye>(count)
    val tone = FloatArray(count)

    /** 0..1: how much of the lamp gets to it, and how much of the light from everywhere, by what stands far from it in the picture's own world. */
    val sun = FloatArray(count) { 1f }
    val sky = FloatArray(count) { 1f }

    /** What of the lamp shines through it from behind, in place of what falls on its front, or below 0. */
    val through = FloatArray(count) { -1f }

    /** As [LifeMesh.ways], for each piece as a whole. */
    val ways = FloatArray(count * 4)

    // Where each is in the picture, in samples, how far it reaches there, and what a step to the right and down is along it and across
    val sx = FloatArray(count)
    val sy = FloatArray(count)
    val reachX = FloatArray(count)
    val reachY = FloatArray(count)
    val alongX = FloatArray(count)
    val alongY = FloatArray(count)
    val acrossX = FloatArray(count)
    val acrossY = FloatArray(count)

    // And its light: from everywhere, from the lamp, and what shines where it turns away
    val around = FloatArray(count)
    val lamp = FloatArray(count)
    val shines = FloatArray(count)

    val blockTop = FloatArray((count + BLOCK - 1) / BLOCK)
    val blockBottom = FloatArray(blockTop.size)

    companion object {
        const val BLOCK = 32
    }
}

/** Whoever draws meshes: a [LifeCanvas], or the GPU. */
internal interface LifeTarget {
    /** 0..1: how much of the next things is there, as cells of the Bayer matrix. */
    var share: Float

    /**
     * Draws [mesh]. With [inside], what looks away from the viewer shows that and not [art]; without, it is left
     * out. With [isSame] both sides are alike. It gives way to
     * whatever is no more than [yields] deeper, m, and its inside to more: only which of two is seen goes by that. It is only noted here, and must stay as it is until [finish].
     */
    fun draw(mesh: LifeMesh, art: Art, inside: Dye? = null, lift: Float = 0f, isSame: Boolean = false, yields: Float = 0f, insideYields: Float = yields)
}

/** The light of the room: that of the city's sky, weak enough for white words over it. */
internal class LifeLight(
    /** What the tones of every dye are multiplied by, red, green and blue. */
    val red: Float = 1f,
    val green: Float = 1f,
    val blue: Float = 1f,
    /** 0..1: how hard the light from the top left is. Under a closed sky it comes from everywhere. */
    val key: Float = 1f,
    val shade: Int = 0x0A1220,
    /** Where the lamp is, for how bright a surface is. Shades always fall as if it were at the usual place. */
    val x: Float = LifeCanvas.LIGHT_X,
    val y: Float = LifeCanvas.LIGHT_Y,
    val z: Float = LifeCanvas.LIGHT_Z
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
internal class LifeCanvas(private val crew: Crew? = null, private val space: LifeSpace = LifeSpace()) : LifeTarget {
    var columns = 0
        private set
    var rows = 0
        private set
    var fine = 1
        private set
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
        hasFlats = false
        hasShaded = false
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

    override var share = 1f

    // What has been handed in for this picture, and which triangle of it each sample shows
    private val meshes = arrayOfNulls<LifeMesh>(MOST_MESHES)
    private val flats = arrayOfNulls<LifeFlats>(MOST_MESHES)
    private var hasFlats = false
    private var hasShaded = false
    private val arts = arrayOfNulls<Art>(MOST_MESHES)
    private val insides = arrayOfNulls<Dye>(MOST_MESHES)
    private val sames = BooleanArray(MOST_MESHES)
    private val lifts = FloatArray(MOST_MESHES)
    private val yields = FloatArray(MOST_MESHES)
    private val insideYields = FloatArray(MOST_MESHES)
    private val shares = FloatArray(MOST_MESHES)
    private var handedIn = 0
    private var shows = IntArray(0)

    override fun draw(mesh: LifeMesh, art: Art, inside: Dye?, lift: Float, isSame: Boolean, yields: Float, insideYields: Float) {
        if (handedIn == MOST_MESHES || share <= 0f) return
        val n = handedIn++
        if (mesh.gets != null) hasShaded = true
        meshes[n] = mesh
        flats[n] = null
        arts[n] = art
        insides[n] = inside
        sames[n] = isSame
        lifts[n] = lift
        this.yields[n] = yields
        this.insideYields[n] = insideYields
        shares[n] = share
    }

    /** Draws [pieces], which must stay as they are until [finish]. */
    fun draw(pieces: LifeFlats) {
        if (handedIn == MOST_MESHES || pieces.count == 0) return
        val n = handedIn++
        meshes[n] = null
        flats[n] = pieces
        insides[n] = null
        sames[n] = false
        hasFlats = true
    }

    /** All that has been handed in for this picture, and whether it is seen from behind too: for tests. */
    fun forEachDrawn(look: (mesh: LifeMesh, isTwoSided: Boolean, yields: Float, insideYields: Float) -> Unit) {
        for (n in 0 until handedIn) meshes[n]?.let {
            (it.rule as? Solid.Part)?.lay()
            look(it, insides[n] != null || sames[n], yields[n], insideYields[n])
        }
    }

    private val placePart: (Int) -> Unit = { n ->
        meshes[n]?.let {
            (it.rule as? Solid.Part)?.lay()
            place(it, lifts[n])
        }
    }
    private val placeFlatsPart: (Int) -> Unit = { part ->
        for (n in 0 until handedIn) flats[n]?.let { one ->
            val blocks = one.blockTop.size
            place(one, blocks * part / FLAT_PARTS, blocks * (part + 1) / FLAT_PARTS)
        }
    }

    /** Where flat pieces are in the picture, and the light that falls on them where nothing is in its way. */
    private fun place(flats: LifeFlats, fromBlock: Int, untilBlock: Int) {
        val s = scale
        val key = room.key
        val ambient = AMBIENT * (1.25f - 0.25f * key)
        val lamp = KEY * (0.75f + 0.25f * key)
        val toX = room.x
        val toY = room.y
        val toZ = room.z
        for (block in fromBlock until untilBlock) {
            var top = Float.MAX_VALUE
            var bottom = -Float.MAX_VALUE
            for (k in block * LifeFlats.BLOCK until min((block + 1) * LifeFlats.BLOCK, flats.count)) {
                val lx = flats.longX[k] * s
                val ly = flats.longY[k] * s
                val long = sqrt(lx * lx + ly * ly)
                val wide = flats.wide[k] * s
                val per = 1f / max(long, 1e-6f)
                val ox = -ly * per
                val oy = lx * per
                flats.sx[k] = flats.x[k] * s + originX
                val y = flats.y[k] * s + originY
                flats.sy[k] = y
                flats.reachX[k] = max(abs(lx), abs(ox * wide))
                val reach = max(abs(ly), abs(oy * wide))
                flats.reachY[k] = reach
                flats.alongX[k] = lx * per * per
                flats.alongY[k] = ly * per * per
                val perWide = 1f / max(wide, 1e-6f)
                flats.acrossX[k] = ox * perWide
                flats.acrossY[k] = oy * perWide
                top = min(top, y - reach)
                bottom = max(bottom, y + reach)
                val stuff = flats.dye[k]!!
                val ny = flats.ny[k]
                val nz = flats.nz[k]
                val nl = flats.nx[k] * toX + ny * toY + nz * toZ
                flats.around[k] = ambient * (0.62f - 0.38f * ny) * flats.sky[k]
                val through = flats.through[k]
                flats.lamp[k] = lamp * flats.sun[k] * if (through >= 0f) through else max(0f, (nl + stuff.wrap) / (1f + stuff.wrap))
                val away = 1f - max(0f, nz)
                flats.shines[k] = stuff.sheen * away * away * flats.sky[k]
            }
            flats.blockTop[block] = top
            flats.blockBottom[block] = bottom
        }
    }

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
            val mesh = meshes[n]
            if (mesh == null) {
                cover(flats[n]!!, n shl MESH_SHIFT, from, until, extent)
                continue
            }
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

    private fun cover(flats: LifeFlats, id: Int, from: Int, until: Int, extent: Extent) {
        val depth = depth
        val shows = shows
        val w = w
        val last = w - 1
        var fromX = extent.fromX
        var fromY = extent.fromY
        var toX = extent.toX
        var toY = extent.toY
        for (block in flats.blockTop.indices) {
            if (flats.blockBottom[block] < from || flats.blockTop[block] > until) continue
            for (k in block * LifeFlats.BLOCK until min((block + 1) * LifeFlats.BLOCK, flats.count)) {
                val sy = flats.sy[k]
                val reachY = flats.reachY[k]
                // The samples are at the middles
                var top = (sy - reachY + 0.5f).toInt()
                var bottom = (sy + reachY + 0.5f).toInt() - 1
                if (top < from) top = from
                if (bottom >= until) bottom = until - 1
                if (top > bottom) continue
                val sx = flats.sx[k]
                val reachX = flats.reachX[k]
                var left = (sx - reachX + 0.5f).toInt()
                var right = (sx + reachX + 0.5f).toInt() - 1
                if (left < 0) left = 0
                if (right > last) right = last
                if (left > right) continue
                if (left < fromX) fromX = left
                if (top < fromY) fromY = top
                if (right > toX) toX = right
                if (bottom > toY) toY = bottom
                val z = flats.z[k]
                val ax = flats.alongX[k]
                val ay = flats.alongY[k]
                val bx = flats.acrossX[k]
                val by = flats.acrossY[k]
                val fx = left + 0.5f - sx
                for (py in top..bottom) {
                    val fy = py + 0.5f - sy
                    var a = fx * ax + fy * ay
                    var b = fx * bx + fy * by
                    for (i in py * w + left..py * w + right) {
                        if (z > depth[i] && abs(a) + abs(b) <= 1f + 2f * EDGE) {
                            depth[i] = z
                            shows[i] = id or k
                        }
                        a += ax
                        b += bx
                    }
                }
            }
        }
        extent.fromX = fromX
        extent.fromY = fromY
        extent.toX = toX
        extent.toY = toY
    }

    /** Works out what each sample shows: its stuff, its tone and where it looks. */
    private fun paint(x0: Int, y0: Int, x1: Int, y1: Int) {
        val sp = sinPitch
        val cp = cosPitch
        var last = -1
        var m: LifeMesh? = null
        var art: Art? = null
        var flat: Dye? = null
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
                    flat = null
                    val mesh = meshes[n]
                    if (mesh == null) {
                        flat = flats[n]!!.dye[id and ONE_OF_THEM]
                        dye[i++] = flat
                        continue
                    }
                    m = mesh
                    art = arts[n]
                    val t = (id and ONE_OF_THEM) * 3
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
                } else if (flat != null) {
                    dye[i++] = flat
                    continue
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
        this.room = room
        crew.each(handedIn, placePart)
        if (hasFlats) crew.each(FLAT_PARTS, placeFlatsPart)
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
        val steps = shadeSteps(scale, shiftX, shiftY, higher, softer)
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
        this.out = out
        this.steps = steps
        crew.each(BANDS, paintPart)
        crew.each(STRIPS, blurPart)
        crew.each(BANDS, lightPart)
        smear?.finishShade(crew, out, room.shade, WALL_SHADE, SHADE_TONES)
        smear?.finish(crew, out)
        this.out = null
        leaveSpace()
    }

    /** After [finish], and until anybody else paints in the same space: true if nothing in the middle of this cell is nearer than [near]. */
    fun isFree(column: Int, row: Int, near: Float): Boolean = space.depth[(row * fine + fine / 2) * columns * fine + column * fine + fine / 2] <= near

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
        light(from(part), from(part + 1), counters[part])
        resolve(room, out!!, x0 / fine, from(part) / fine, x1 / fine, from(part + 1) / fine, counters[part], part)
    }

    private fun light(from: Int, until: Int, counter: Counter) {
        val lx = room.x
        val ly = room.y
        val lz = room.z
        val get = counter.way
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
                var thrower = 0
                for (k in 0 until steps) {
                    val sx = x + shiftX[k]
                    val sy = y + shiftY[k]
                    if (sx < x0 || sy < y0) break
                    val over = depth[sy * w + sx] - z - higher[k]
                    if (over > 0f) {
                        val soft = 1f - over * softer[k]
                        if (soft < lit) {
                            lit = soft
                            thrower = sy * w + sx
                            if (lit <= 0f) { lit = 0f; break }
                        }
                    }
                }
                if (stuff == null) {
                    // Nothing is shown there, so it can say what throws its shade
                    shows[i] = thrower
                    light[i++] = lit
                    continue
                }
                var crease = (blurA[i] - z) * CREASES
                if (crease < 0f) crease = 0f else if (crease > 0.65f) crease = 0.65f
                var layer = (blurB[i] - z) * LAYERS
                if (layer < 0f) layer = 0f else if (layer > 0.6f) layer = 0.6f
                val open = (1f - crease) * (1f - layer)
                if (hasFlats) {
                    val id = shows[i]
                    val flats = flats[id ushr MESH_SHIFT]
                    if (flats != null) {
                        val k = id and ONE_OF_THEM
                        light[i++] = flats.around[k] * open + flats.lamp[k] * (0.25f + 0.75f * lit) * (0.4f + 0.6f * open) +
                            flats.shines[k] * open * (0.4f + 0.6f * lit) + flats.tone[k] * (0.35f + 0.65f * open)
                        continue
                    }
                }
                val nl = nx[i] * lx + ny[i] * ly + nz[i] * lz
                val wrapped = max(0f, (nl + stuff.wrap) / (1f + stuff.wrap))
                var sky = 0.62f - 0.38f * ny[i]
                val away = 1f - max(0f, nz[i])
                if (hasShaded) {
                    val gets = meshes[shows[i] ushr MESH_SHIFT]!!.gets
                    if (gets != null) {
                        mixCorners(i, gets, 2, get)
                        lit *= get[0]
                        sky *= get[1]
                    }
                }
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
        val mesh = meshes[id ushr MESH_SHIFT]
        if (mesh == null) {
            flats[id ushr MESH_SHIFT]!!.ways.copyInto(way, 0, (id and ONE_OF_THEM) * 4, (id and ONE_OF_THEM) * 4 + 4)
            return true
        }
        mixCorners(i, mesh.ways ?: return false, 4, way)
        return true
    }

    /** Mixes what the corners of the triangle that sample [i] shows have: the first [count] numbers of each, into [to]. */
    private fun mixCorners(i: Int, of: FloatArray, count: Int, to: FloatArray) {
        val id = shows[i]
        val mesh = meshes[id ushr MESH_SHIFT]!!
        val t = (id and ONE_OF_THEM) * 3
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
        for (q in 0 until count) to[q] = wa * of[a * count + q] + wb * of[b * count + q] + wc * of[c * count + q]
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
                if (dim > 0f && smear != null) tellShade(o, cx, cy, dim, counter, band)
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

    /** Hands the shade on a cell of the glass to the [smear]. It has come the same way as what throws most of it. */
    private fun tellShade(o: Int, cx: Int, cy: Int, dim: Float, counter: Counter, band: Int) {
        val smear = smear ?: return
        val f = fine
        var darkest = -1
        for (y in cy * f until cy * f + f) for (x in cx * f until cx * f + f) {
            val i = y * w + x
            if (dye[i] == null && light[i] < if (darkest < 0) 1f else light[darkest]) darkest = i
        }
        val way = counter.way
        if (darkest < 0 || !findWay(shows[darkest], way)) way.fill(0f)
        val per = scale / f
        for (q in 0..3) way[q] *= per
        smear.shade(o, dim, way, band)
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
        smear.quick(o, depth[i], way, long, r * each * room.red * room.red, g * each * room.green * room.green, b * each * room.blue * room.blue, covered / (f * f).toFloat() * (meshes[shows[i] ushr MESH_SHIFT]?.covers ?: 1f), argb, band)
    }

    fun lit(argb: Int, room: LifeLight): Int = litBy(argb, room)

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
        fun litBy(argb: Int, room: LifeLight): Int {
            val r = min(255, ((argb shr 16 and 0xFF) * room.red).toInt())
            val g = min(255, ((argb shr 8 and 0xFF) * room.green).toInt())
            val b = min(255, ((argb and 0xFF) * room.blue).toInt())
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

        /** How far to go towards the light for each step of a shade, in samples of which there are [scale] to a meter, how much higher something there has to be and how soft its shade is. */
        fun shadeSteps(scale: Float, shiftX: IntArray, shiftY: IntArray, higher: FloatArray, softer: FloatArray): Int {
            val flat = sqrt(LIGHT_X * LIGHT_X + LIGHT_Y * LIGHT_Y)
            val stepS = max(1f, SHADOW_STEP_M * scale)
            val rise = stepS / scale * LIGHT_Z / flat
            for (k in 1..SHADOW_STEPS) {
                shiftX[k - 1] = (LIGHT_X / flat * stepS * k).toInt()
                shiftY[k - 1] = (LIGHT_Y / flat * stepS * k).toInt()
                higher[k - 1] = rise * k
                softer[k - 1] = 1f / (SOFT_M * (0.6f + 0.5f * k))
            }
            return SHADOW_STEPS
        }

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
        private const val ONE_OF_THEM = (1 shl MESH_SHIFT) - 1

        /** Into so many parts flat pieces are shared out. */
        private const val FLAT_PARTS = 8

        /** Towards the light: from the top left and from the front. */
        const val LIGHT_X = -0.46f
        const val LIGHT_Y = -0.56f
        const val LIGHT_Z = 0.69f
        private val HALF = sqrt(LIGHT_X * LIGHT_X + LIGHT_Y * LIGHT_Y + (LIGHT_Z + 1f) * (LIGHT_Z + 1f))
        val HALF_X = LIGHT_X / HALF
        val HALF_Y = LIGHT_Y / HALF
        val HALF_Z = (LIGHT_Z + 1f) / HALF
        const val AMBIENT = 0.34f
        const val KEY = 0.72f

        const val CREASE_M = 0.012f
        const val LAYER_M = 0.045f
        const val CREASES = 45f
        const val LAYERS = 14f
        private const val SHADOW_STEP_M = 0.011f
        const val SHADOW_STEPS = 7
        private const val SOFT_M = 0.012f
        const val WALL_SHADE = 0.42f
        const val SHADE_TONES = 7
        const val GRAIN = 0.5f
    }
}
