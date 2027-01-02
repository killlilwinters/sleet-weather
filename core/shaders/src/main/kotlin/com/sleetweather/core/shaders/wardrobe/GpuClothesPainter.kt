package com.sleetweather.core.shaders.wardrobe

import android.opengl.GLES31
import com.sleetweather.core.shaders.gpu.CellShaders
import com.sleetweather.core.shaders.gpu.GlProgram
import com.sleetweather.core.shaders.gpu.Workshop
import com.sleetweather.core.shaders.gpu.over
import com.sleetweather.core.shaders.gpu.overCells
import com.sleetweather.core.shaders.gpu.write
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * Draws [Clothes] as a [LifeCanvas] does, with the GPU. What changes from picture to picture is only where the points of the
 * cloth are and how everything stiff stands: some twenty thousand numbers. Patterns, triangles and all that follows from
 * how a garment is cut lie in the memory of the GPU, which spreads the cloth between its points, gives it its light and
 * makes cells of it ([ClothesShaders]). The two differ in few cells, by one tone.
 *
 * [LifeCanvas] is the one that tests and previews look at, and that works where there is no such GPU. Only for the
 * thread of its [shop]. What was handed in with [draw] must stay as it is until [finish].
 */
internal class GpuClothesPainter(private val shop: ClothesWorkshop) : LifeTarget {
    override var share = 1f

    /** What one mesh has in the memory of the GPU. */
    private class Kept(val mesh: LifeMesh, val art: Art, val inside: Dye?, val number: Int) {
        /** Among all corners, and if it is a sheet its first point among all of those, or its number as a body. */
        var first = 0
        var from = 0
        var artX = 0
        var artY = 0
    }

    /** What is handed in for this picture. */
    private class Shown(val mesh: LifeMesh, val art: Art, val inside: Dye?, val lift: Float, val isSame: Boolean, val yields: Float, val insideYields: Float, val share: Float)

    private val shown = ArrayList<Shown>()
    private var kept = LinkedHashMap<LifeMesh, Kept>()
    private val sheets = ArrayList<Kept>()
    private val bodies = ArrayList<Kept>()
    private val given = ArrayList<Kept>()
    private var sheetCorners = 0
    private var bodyCorners = 0
    private var givenCorners = 0
    private var hasSwells = false
    private var most = 0f

    // Made for what is kept, and anew when something comes that is not
    private val patterns = Workshop.buffer()
    private val beside = Workshop.buffer()
    private val forms = Workshop.buffer()
    private val places = Workshop.buffer()
    private val triangles = Workshop.buffer()
    private var artTexture = 0
    private var allTriangles = 0
    private var twoSided = 0

    private var points = FloatArray(0)
    private val poses = FloatArray(ClothesShaders.MOST_BODIES * Solid.POSE)
    private val table = FloatArray(ClothesShaders.MOST_MESHES * ClothesShaders.MESH_NUMBERS)

    // The picture, as [LifeCanvas.begin] has it
    private var columns = 0
    private var rows = 0
    private var fine = 1
    private var scale = 1f
    private var originX = 0f
    private var originY = 0f
    private var sinPitch = 0f
    private var cosPitch = 1f
    private var floor = 0f
    private val shiftX = IntArray(LifeCanvas.SHADOW_STEPS)
    private val shiftY = IntArray(LifeCanvas.SHADOW_STEPS)
    private val higher = FloatArray(LifeCanvas.SHADOW_STEPS)
    private val softer = FloatArray(LifeCanvas.SHADOW_STEPS)
    private val shifts = IntArray(LifeCanvas.SHADOW_STEPS * 2)
    private val steps = FloatArray(LifeCanvas.SHADOW_STEPS * 2)
    private val box = IntArray(4)
    private val range = IntArray(4)

    fun size(columns: Int, rows: Int, fine: Int) {
        this.columns = columns
        this.rows = rows
        this.fine = fine
    }

    fun begin(cellsPerMeter: Float, originColumn: Float, originRow: Float, pitch: Float, floor: Float) {
        shown.clear()
        share = 1f
        scale = cellsPerMeter * fine
        originX = originColumn * fine
        originY = originRow * fine
        sinPitch = kotlin.math.sin(pitch)
        cosPitch = kotlin.math.cos(pitch)
        this.floor = floor
    }

    override fun draw(mesh: LifeMesh, art: Art, inside: Dye?, lift: Float, isSame: Boolean, yields: Float, insideYields: Float) {
        if (share > 0f) shown += Shown(mesh, art, inside, lift, isSame, yields, insideYields, share)
    }

    /**
     * Paints what has been handed in into the window that the GPU is at, which is [wide] x [high] cells large and has the
     * picture in its upper left corner. False if the GPU cannot.
     */
    fun finish(light: LifeLight, wide: Int, high: Int): Boolean {
        if (!shop.fit(wide, high, fine)) return false
        if (shown.any { it.mesh !in kept }) keep()
        lookAround()
        tell()
        lay()
        drawAll(light)
        relief()
        makeCells(light)
        show()
        return true
    }

    /** Puts all that is drawn now into the memory of the GPU, and its other form if it is about to fold into one. */
    private fun keep() {
        // What has gone for good does not come along, but what only is not seen at the moment does
        val all = LinkedHashMap<LifeMesh, Kept>()
        fun add(mesh: LifeMesh, art: Art, inside: Dye?) = all.getOrPut(mesh) { Kept(mesh, art, inside, all.size) }
        for (one in shown) {
            add(one.mesh, one.art, one.inside)
            (one.mesh.rule as? Solid.Part)?.twin?.let { add(it.mesh, it.solid.forms[it.k].art, it.solid.forms[it.k].inside) }
        }
        for (one in kept.values) if (all.size < MOST_KEPT) add(one.mesh, one.art, one.inside)
        check(all.size <= ClothesShaders.MOST_MESHES)
        kept = all
        sheets.clear()
        bodies.clear()
        given.clear()
        for (one in all.values) when (one.mesh.rule) {
            is Sheet -> sheets += one
            is Solid.Part -> bodies += one
            null -> given += one
        }
        var corners = 0
        for (group in listOf(sheets, bodies, given)) for (one in group) {
            one.first = corners
            corners += one.mesh.x.size
        }
        sheetCorners = sheets.sumOf { it.mesh.x.size }
        bodyCorners = bodies.sumOf { it.mesh.x.size }
        givenCorners = given.sumOf { it.mesh.x.size }
        keepSheets()
        keepBodies()
        keepTriangles()
        keepArt()
        // Where each corner is on its pattern, and of which mesh it is
        val where = shop.room(corners * 3).asFloatBuffer()
        for (group in listOf(sheets, bodies, given)) for (one in group) for (i in one.mesh.x.indices) where.put(one.mesh.u[i]).put(one.mesh.v[i]).put(one.number.toFloat())
        hand(places, corners * 3)
    }

    /** What [Sheet] knows of each corner: between which points it is, how far it stands off and what is beside it. */
    private fun keepSheets() {
        hasSwells = sheets.any { (it.mesh.rule as Sheet).swells != null }
        most = sheets.maxOfOrNull { (it.mesh.rule as Sheet).swells?.max() ?: 0f } ?: 0f
        var from = 0
        val each = shop.room(sheetCorners * 4).asIntBuffer()
        for (one in sheets) {
            val sheet = one.mesh.rule as Sheet
            val pc = sheet.panel.columns
            val stride = pc + 2
            one.from = from
            for (r in 0 until sheet.rows) for (c in 0 until sheet.columns) {
                val c0 = min(c / sheet.finer, pc - 2)
                val r0 = min(r / sheet.finer, sheet.panel.rows - 2)
                each.put(from + r0 * stride + c0).put(stride)
                each.put(c - c0 * sheet.finer or (r - r0 * sheet.finer shl 4) or (sheet.finer shl 8) or if (sheet.panel.isBack) ClothesShaders.BACK else 0)
                each.put((sheet.swells?.get(r * sheet.columns + c) ?: 0f).toRawBits())
            }
            from += sheet.pointNumbers / Sheet.ONE_POINT
        }
        points = FloatArray(from * Sheet.ONE_POINT)
        hand(patterns, sheetCorners * 4)
        val ways = shop.room(sheetCorners * 4).asIntBuffer()
        for (one in sheets) {
            val sheet = one.mesh.rule as Sheet
            val other = sheet.other?.let { kept[it.mesh] }?.first
            val columns = sheet.columns
            for (r in 0 until sheet.rows) for (c in 0 until columns) {
                val i = one.first + r * columns + c
                val isClosed = other != null && r >= sheet.closedRow
                ways.put(if (c > 0) i - 1 else if (isClosed) other!! + r * columns + 1 else i)
                ways.put(if (c < columns - 1) i + 1 else if (isClosed) other!! + r * columns + columns - 2 else i)
                ways.put(if (r > 0) i - columns else i).put(if (r < sheet.rows - 1) i + columns else i)
            }
        }
        hand(beside, sheetCorners * 4)
    }

    /** Each body as it was made, and what it may fold into. */
    private fun keepBodies() {
        val solids = bodies.map { (it.mesh.rule as Solid.Part).solid }.distinct()
        check(solids.size <= ClothesShaders.MOST_BODIES)
        val all = shop.room(bodyCorners * 16).asFloatBuffer()
        for (one in bodies) {
            val part = one.mesh.rule as Solid.Part
            one.from = solids.indexOf(part.solid)
            for (mesh in listOf(part.made, part.other ?: part.made)) check(mesh.x.size == one.mesh.x.size)
            for (i in one.mesh.x.indices) for (mesh in listOf(part.made, part.other ?: part.made)) {
                all.put(mesh.x[i]).put(mesh.y[i]).put(mesh.z[i]).put(one.from.toFloat())
                all.put(mesh.nx[i]).put(mesh.ny[i]).put(mesh.nz[i]).put(0f)
            }
        }
        hand(forms, bodyCorners * 16)
    }

    /** First what is seen from both sides, and then what is not. */
    private fun keepTriangles() {
        val ordered = kept.values.filter { isTwoSided(it) } + kept.values.filter { !isTwoSided(it) }
        twoSided = ordered.filter { isTwoSided(it) }.sumOf { it.mesh.corner.size }
        allTriangles = ordered.sumOf { it.mesh.corner.size }
        val all = shop.room(allTriangles).asIntBuffer()
        for (one in ordered) for (corner in one.mesh.corner) all.put(one.first + corner)
        hand(triangles, allTriangles)
    }

    /** A sheet without an inside is alike on both sides. */
    private fun isTwoSided(one: Kept) = one.inside != null || one.mesh.rule is Sheet

    /** All patterns in one picture, in rows of those that are nearly as high. */
    private fun keepArt() {
        val arts = kept.values.groupBy { it.art }
        var x = 0
        var y = 0
        var high = 0
        for ((art, of) in arts.entries.sortedByDescending { it.key.rows }) {
            if (x + art.columns > ART_WIDE) {
                x = 0
                y += high
                high = 0
            }
            for (one in of) {
                one.artX = x
                one.artY = y
            }
            x += art.columns
            high = max(high, art.rows)
        }
        if (artTexture != 0) GLES31.glDeleteTextures(1, intArrayOf(artTexture), 0)
        artTexture = shop.store(GLES31.GL_RGBA16F, ART_WIDE, y + high)
        for ((art, of) in arts) {
            val dots = shop.room(art.columns * art.rows * 4).asFloatBuffer()
            for (i in 0 until art.columns * art.rows) dots.put(shop.number(art.dye[i]!!).toFloat()).put(art.tone[i]).put(art.slopeX[i]).put(art.slopeY[i])
            dots.flip()
            GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, artTexture)
            GLES31.glTexSubImage2D(GLES31.GL_TEXTURE_2D, 0, of[0].artX, of[0].artY, art.columns, art.rows, GLES31.GL_RGBA, GLES31.GL_FLOAT, dots)
        }
        for (one in kept.values) one.inside?.let { shop.number(it) }
    }

    /** What has been put into [Workshop.room] goes to [buffer] and stays there. */
    private fun hand(buffer: Int, numbers: Int, use: Int = GLES31.GL_STATIC_DRAW) {
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, buffer)
        GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, max(numbers, 4) * 4, shop.roomAgain(max(numbers, 4)), use)
    }

    /** Takes the points as they are now, and finds where in the picture there is anything, in samples: whole cells, with room for the shade that is thrown to the lower right. */
    private fun lookAround() {
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        fun see(x: Float, y: Float, z: Float, around: Float) {
            val down = y * cosPitch + z * sinPitch
            left = min(left, x - around)
            right = max(right, x + around)
            top = min(top, down - around)
            bottom = max(bottom, down + around)
        }
        for (one in sheets) {
            val sheet = one.mesh.rule as Sheet
            val at = one.from * Sheet.ONE_POINT
            sheet.tell(points, at)
            // A spline never leaves the points it is made of
            for (k in at until at + sheet.pointNumbers step Sheet.ONE_POINT) see(points[k], points[k + 1], points[k + 2], most)
        }
        for (one in bodies) (one.mesh.rule as Solid.Part).solid.let { solid ->
            solid.tell(poses, one.from * Solid.POSE)
        }
        for (one in shown) when (val rule = one.mesh.rule) {
            is Solid.Part -> rule.solid.middle { x, y, z, around -> see(x, y, z, around) }
            null -> for (i in one.mesh.x.indices) see(one.mesh.x[i], one.mesh.y[i], one.mesh.z[i], 0f)
            is Sheet -> Unit
        }
        val last = LifeCanvas.shadeSteps(scale, shiftX, shiftY, higher, softer) - 1
        val w = columns * fine
        val h = rows * fine
        box[0] = (left * scale + originX - 1f).toInt().coerceIn(0, w) / fine * fine
        box[1] = (top * scale + originY - 1f).toInt().coerceIn(0, h) / fine * fine
        box[2] = ((right * scale + originX + 1f).toInt() - shiftX[last] + fine).coerceIn(0, w)
        box[3] = ((bottom * scale + originY + 1f).toInt() - shiftY[last] + fine).coerceIn(0, h)
    }

    /** What is new in this picture. */
    private fun tell() {
        shop.room(points.size).asFloatBuffer().put(points)
        hand(shop.points, points.size, GLES31.GL_STREAM_DRAW)
        shop.room(poses.size).asFloatBuffer().put(poses)
        hand(shop.poses, poses.size, GLES31.GL_STREAM_DRAW)
        table.fill(0f)
        for (one in shown) {
            val kept = kept.getValue(one.mesh)
            val at = kept.number * ClothesShaders.MESH_NUMBERS
            val art = one.art
            table[at] = one.lift
            table[at + 1] = one.yields
            table[at + 2] = one.insideYields
            table[at + 3] = one.share
            table[at + 4] = kept.artX.toFloat()
            table[at + 5] = kept.artY.toFloat()
            table[at + 6] = art.columns.toFloat()
            table[at + 7] = art.rows.toFloat()
            table[at + 8] = art.left
            table[at + 9] = art.top
            table[at + 10] = art.perMeter
            table[at + 11] = if (one.isSame || one.inside == null) 0f else shop.number(one.inside).toFloat()
        }
        shop.room(table.size).asFloatBuffer().put(table)
        hand(shop.meshes, table.size, GLES31.GL_STREAM_DRAW)
        if (givenCorners == 0) return
        val all = shop.room(givenCorners * GIVEN_NUMBERS).asFloatBuffer()
        for (one in given) one.mesh.run { all.put(x).put(y).put(z).put(nx).put(ny).put(nz) }
        hand(shop.given, givenCorners * GIVEN_NUMBERS, GLES31.GL_STREAM_DRAW)
    }

    /** Works out where all corners are. */
    private fun lay() {
        shop.fitCorners(sheetCorners + bodyCorners + givenCorners)
        fun run(name: String, source: String, count: Int, vararg buffers: Int, more: GlProgram.() -> Unit = {}) {
            if (count == 0) return
            with(shop.program(name) { GlProgram.compute(source) }) {
                use()
                number("uCount", count)
                more()
                for ((k, buffer) in buffers.withIndex()) GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, k, buffer)
                GLES31.glDispatchCompute((count + 63) / 64, 1, 1)
            }
        }
        // What nothing stands off from is where it is at once
        run("spread", ClothesShaders.SPREAD, sheetCorners, shop.points, patterns, beside, if (hasSwells) shop.spread else shop.corners)
        GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
        if (hasSwells) {
            run("swell", ClothesShaders.SWELL, sheetCorners, shop.spread, patterns, beside, shop.corners)
            GLES31.glMemoryBarrier(GLES31.GL_SHADER_STORAGE_BARRIER_BIT)
        }
        run("looks", ClothesShaders.LOOKS, sheetCorners, shop.corners, patterns, beside, shop.looks)
        GLES31.glBindBufferBase(GLES31.GL_UNIFORM_BUFFER, 0, shop.poses)
        run("bodies", ClothesShaders.BODIES, bodyCorners, forms, shop.corners, shop.looks) { number("uFirst", sheetCorners) }
        var from = 0
        for (one in given) {
            run("given", ClothesShaders.GIVEN, one.mesh.x.size, shop.given, shop.corners, shop.looks) {
                number("uFirst", one.first)
                number("uFrom", from)
            }
            from += one.mesh.x.size * GIVEN_NUMBERS
        }
        GLES31.glMemoryBarrier(GLES31.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT)
    }

    private fun drawAll(light: LifeLight) {
        val w = columns * fine
        val h = rows * fine
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, shop.target)
        GLES31.glViewport(0, 0, w, h)
        GLES31.glDepthMask(true)
        GLES31.glClearDepthf(0f)
        GLES31.glClearColor(0f, 0f, 0f, 0f)
        GLES31.glClear(GLES31.GL_COLOR_BUFFER_BIT or GLES31.GL_DEPTH_BUFFER_BIT)
        GLES31.glEnable(GLES31.GL_DEPTH_TEST)
        GLES31.glDepthFunc(GLES31.GL_GREATER)
        GLES31.glDisable(GLES31.GL_BLEND)
        GLES31.glEnable(GLES31.GL_CULL_FACE)
        val hasShares = shown.any { it.share < 1f }
        // Before anything is bound, as it may have to be made
        val colors = shop.colors()
        with(shop.program("draw $hasShares") { GlProgram.drawing(ClothesShaders.VERTEX, ClothesShaders.fragment(hasShares)) }) {
            use()
            three("uCanvas", scale, originX, originY)
            pair("uSize", w.toFloat(), h.toFloat())
            pair("uPitch", sinPitch, cosPitch)
            three("uLamp", light.x, light.y, light.z)
            pair("uBright", LifeCanvas.AMBIENT * (1.25f - 0.25f * light.key), LifeCanvas.KEY * (0.75f + 0.25f * light.key))
            number("uFine", fine)
            texture("uArt", 0, artTexture)
            texture("uDyes", 1, colors)
            if (hasShares) texture("uGrains", 2, shop.grains)
            GLES31.glBindBufferBase(GLES31.GL_UNIFORM_BUFFER, 0, shop.meshes)
            for ((k, buffer) in intArrayOf(shop.corners, shop.looks, places).withIndex()) {
                GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, buffer)
                GLES31.glEnableVertexAttribArray(k)
                GLES31.glVertexAttribPointer(k, if (k < 2) 4 else 3, GLES31.GL_FLOAT, false, 0, 0)
            }
            GLES31.glBindBuffer(GLES31.GL_ELEMENT_ARRAY_BUFFER, triangles)
            number("uBack", 0)
            GLES31.glCullFace(GLES31.GL_BACK)
            GLES31.glDrawElements(GLES31.GL_TRIANGLES, allTriangles, GLES31.GL_UNSIGNED_INT, 0)
            number("uBack", 1)
            GLES31.glCullFace(GLES31.GL_FRONT)
            GLES31.glDrawElements(GLES31.GL_TRIANGLES, twoSided, GLES31.GL_UNSIGNED_INT, 0)
            for (k in 0..2) GLES31.glDisableVertexAttribArray(k)
        }
        GLES31.glCullFace(GLES31.GL_BACK)
        GLES31.glDisable(GLES31.GL_CULL_FACE)
        GLES31.glDisable(GLES31.GL_DEPTH_TEST)
    }

    private val near get() = max(1, (LifeCanvas.CREASE_M * scale).toInt())
    private val wide get() = max(2, (LifeCanvas.LAYER_M * scale).toInt())

    /** How near everything is, and the means of that along the rows, for the [box] and as far around it as anybody in it looks. */
    private fun relief() {
        if (isEmpty()) return
        val far = max(wide, -min(shiftX.min(), shiftY.min())) + 2
        around(far)
        with(shop.program("relief") { GlProgram.compute(ClothesShaders.RELIEF) }) {
            use()
            texture("uDepth", 0, shop.depth)
            texture("uKind", 1, shop.kind)
            pair("uLast", columns * fine - 1, rows * fine - 1)
            four("uGround", scale, originY, floor, floor * cosPitch)
            pair("uPitch", sinPitch, cosPitch)
            write(0, shop.near, GLES31.GL_R32F)
            over(range)
        }
        around(wide + 1)
        range[0] = box[0]
        range[2] = box[2]
        with(shop.program("rows") { GlProgram.compute(ClothesShaders.ROWS) }) {
            use()
            texture("uNear", 0, shop.near)
            pair("uRadius", near, wide)
            write(0, shop.rowMeans, GLES31.GL_R32UI)
            over(range)
        }
    }

    private fun isEmpty() = box[0] >= box[2] || box[1] >= box[3]

    /** The [box] and so many samples around it, as far as the textures go. */
    private fun around(samples: Int) {
        for (k in 0..1) {
            range[k] = max(0, box[k] - samples)
            range[k + 2] = min((if (k == 0) shop.columns else shop.rows) * fine, box[k + 2] + samples)
        }
    }

    private fun makeCells(light: LifeLight) {
        for (k in shiftX.indices) {
            shifts[k * 2] = shiftX[k]
            shifts[k * 2 + 1] = shiftY[k]
            steps[k * 2] = higher[k]
            steps[k * 2 + 1] = softer[k]
        }
        with(shop.program("cells $fine") { GlProgram.compute(ClothesShaders.cells(fine)) }) {
            use()
            texture("uNear", 0, shop.near)
            texture("uLight", 1, shop.light)
            texture("uKind", 2, shop.kind)
            texture("uMeans", 3, shop.rowMeans)
            texture("uDyes", 4, shop.colors())
            texture("uGrains", 5, shop.grains)
            pair("uRadius", near, wide)
            pair("uTo", columns, rows)
            GLES31.glUniform4i(at("uBox"), box[0], box[1], box[2], box[3])
            GLES31.glUniform2iv(at("uShift"), LifeCanvas.SHADOW_STEPS, shifts, 0)
            GLES31.glUniform2fv(at("uStep"), LifeCanvas.SHADOW_STEPS, steps, 0)
            three("uRoom", light.red, light.green, light.blue)
            three("uShade", (light.shade ushr 16 and 255).toFloat(), (light.shade ushr 8 and 255).toFloat(), (light.shade and 255).toFloat())
            write(0, shop.cells, GLES31.GL_R32UI)
            overCells(columns, rows)
        }
    }

    private fun show() {
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, 0)
        GLES31.glViewport(0, 0, shop.columns, shop.rows)
        with(shop.program("show") { GlProgram.drawing(CellShaders.SHOW_VERTEX, CellShaders.SHOW) }) {
            use()
            texture("uKept", 0, shop.cells)
            GLES31.glDrawArrays(GLES31.GL_TRIANGLES, 0, 3)
        }
    }

    fun close() {
        if (!shop.gl.isOpen) return
        val all = intArrayOf(patterns, beside, forms, places, triangles)
        GLES31.glDeleteBuffers(all.size, all, 0)
        GLES31.glDeleteTextures(1, intArrayOf(artTexture), 0)
    }

    private companion object {
        /** Dots of all patterns beside each other. */
        const val ART_WIDE = 2048

        /** More than any clothes are made of: what was drawn once and is not now is given up beyond that. */
        const val MOST_KEPT = 100
        const val GIVEN_NUMBERS = 6
    }
}
