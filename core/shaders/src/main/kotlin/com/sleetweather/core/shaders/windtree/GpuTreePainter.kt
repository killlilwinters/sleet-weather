package com.sleetweather.core.shaders.windtree

import android.opengl.GLES31
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.Dye
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeLight
import com.sleetweather.core.shaders.wardrobe.LifeMesh
import com.sleetweather.core.shaders.wardrobe.LifeTarget
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.wardrobe.Smear
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Draws a [LivingTree] as [TreePainter] does, with the GPU. What changes from picture to picture is only how the wood and
 * its twigs stand: some ten thousand numbers. The leaves lie in the memory of the GPU, and it lays them at their twigs, gives
 * them their light and makes cells of them ([TreeShaders]). So a phone has a new picture for every frame and has hardly
 * worked for it. The two painters differ in a few of a hundred cells, by one tone.
 *
 * [TreePainter] is the one that tests and previews look at, and that works where there is no such GPU.
 */
internal class GpuTreePainter(grown: GrownTree, private val shop: TreeWorkshop) {
    private val tree = grown.tree
    private val foliage = tree.foliage
    private val twigs = tree.twigs
    private val wood = tree.wood
    private val known = grown.leaves
    private val woodLayer = grown.wood
    private val meadow = grown.meadow
    private val flurry = FlurryPainter(tree)
    private val meshes = Meshes()
    private val leaves = TreeWorkshop.buffer()
    private val stands = TreeWorkshop.texture()
    private val corners = HashMap<LifeMesh, Int>()
    private val row = FloatArray(twigs.count * 4)
    private var edition = 0
    private var words = IntArray(0)

    /** The sparkles of this picture and of the one before, which are this tree's own, and when that was. */
    private val sparkles = IntArray(2)
    private var sparkleCells = 0
    private var hasBefore = false
    private var seenAt = 0L

    /** Where sparkles are in this picture and in the one before, in cells: left, top, right and bottom. */
    private var range = IntArray(4)
    private var rangeBefore = IntArray(4)
    private val disc = floatArrayOf(0f, 0f, EVERYWHERE)

    /** Where anything stands before the light, in cells, and all around that is glass. */
    private val behind = IntArray(4)

    /**
     * Where the light behind the tree is, in cells of the picture, and how large. Only gaps before it shine, so they are looked
     * for only there and a little around it, as far as a page scrolls until the picture is seen. Without it, everywhere.
     */
    fun sparkleAround(x: Float, y: Float, radius: Float) {
        disc[0] = x
        disc[1] = y
        disc[2] = radius * AROUND_DISC
    }

    fun sparkleEverywhere() = sparkleAround(0f, 0f, EVERYWHERE)

    /** As in [TreePainter]. */
    var isShutterOpen = true
    val glints = Glints()

    init {
        GLES31.glTexStorage2D(GLES31.GL_TEXTURE_2D, 1, GLES31.GL_RGBA32F, twigs.count, TWIG_ROWS)
    }

    fun keepClear(cells: IntArray) {
        words = cells.copyOf(min(cells.size, MOST_WORDS * 4))
    }

    /** What has been handed in for a picture, until all of it goes to the GPU at once. */
    private inner class Meshes : LifeTarget {
        override var share = 1f
        val mesh = arrayOfNulls<LifeMesh>(MOST_MESHES)
        val art = arrayOfNulls<Art>(MOST_MESHES)
        val isSame = BooleanArray(MOST_MESHES)
        val shares = FloatArray(MOST_MESHES)
        var count = 0

        override fun draw(mesh: LifeMesh, art: Art, inside: Dye?, lift: Float, isSame: Boolean, yields: Float, insideYields: Float) {
            if (share <= 0f) return
            this.mesh[count] = mesh
            this.art[count] = art
            this.isSame[count] = isSame
            shares[count++] = share
        }

        fun clear() {
            count = 0
            share = 1f
        }
    }

    /** Where the canvas is in the samples of a picture: m of it to a meter of the tree, samples to one of those, and the foot. */
    private class Canvas(view: TreeView, cellDp: Float, val fine: Int) {
        val meter = view.scale * TreeView.DP
        val scale = 1f / (cellDp * TreeView.DP) * fine
        val x = view.footX / cellDp * fine
        val y = view.footY / cellDp * fine
    }

    /**
     * Paints as [TreePainter.paint], with its corners cut to round ones of [corner] cells, into the window that [Gl] is
     * at. False if the GPU cannot. [hasRoom] is true if glints above white can be shown: then [readGlints] has them. With
     * [seesThrough] the window is three times as high: what the tree lets through of a light behind it follows below the
     * picture, as [ThroughCrown] finds it: red, green and gap, and then blue, wood and sparkles.
     */
    fun paint(view: TreeView, columns: Int, rows: Int, cellDp: Float, fine: Int, light: RoomLight, snowLight: SnowLight, low: Float, corner: Int, hasRoom: Boolean, seesThrough: Boolean = false): Boolean {
        val hasWays = isShutterOpen
        if (!shop.fit(columns, rows, fine, hasWays)) return false
        val canvas = Canvas(view, cellDp, fine)
        val lamp = known.lamp(light, low)
        if (known.edition != edition) hangLeaves(lamp)
        known.findMiddles()
        meshes.clear()
        woodLayer.draw(meshes, view, cellDp)
        meadow.draw(meshes, view, cellDp)
        draw(canvas, columns * fine, rows * fine, lamp, hasWays)
        findBox(canvas, columns * fine, rows * fine)
        if (seesThrough && !seeThrough(canvas, columns, rows, cellDp, hasWays)) return false
        blur(columns * fine, rows * fine)
        makeCells(canvas, columns, rows, lamp, hasWays)
        if (hasWays) smear(columns, rows, lamp)
        fly(view, cellDp, columns, rows, fine, lamp)
        finish(view, cellDp, columns, rows, snowLight, corner, hasRoom, seesThrough)
        return true
    }

    /**
     * Has the driver make all that a light behind the tree needs, by using it once, so that it holds nothing up when a page
     * scrolls to the sun. Right after [paint], with the same numbers.
     */
    fun rehearse(view: TreeView, columns: Int, rows: Int, cellDp: Float, fine: Int) {
        seeThrough(Canvas(view, cellDp, fine), columns, rows, cellDp, isShutterOpen)
        hasBefore = false
        showing(seesThrough = true)
    }

    /** What is in the way of a light behind the tree: [ThroughCrown], of the leaves and the wood as they have just been drawn. */
    private fun seeThrough(canvas: Canvas, columns: Int, rows: Int, cellDp: Float, hasWays: Boolean): Boolean {
        shop.fitBehind()
        shop.momentsOf(listOf(this, canvas.x, canvas.y, canvas.scale, hasWays, edition))
        GLES31.glViewport(0, 0, columns * canvas.fine, rows * canvas.fine)
        GLES31.glClearColor(0f, 0f, 0f, 0f)
        GLES31.glDisable(GLES31.GL_DEPTH_TEST)
        GLES31.glDisable(GLES31.GL_CULL_FACE)
        // All of them count, and not only the nearest
        GLES31.glEnable(GLES31.GL_BLEND)
        GLES31.glBlendEquation(GLES31.GL_FUNC_ADD)
        GLES31.glBlendFunc(GLES31.GL_ONE, GLES31.GL_ONE)
        val many = if (hasWays) ThroughCrown.MOMENTS else 1
        val used = ArrayList<TreeWorkshop.Moment>(many)
        for (n in 0 until many) {
            val step = tree.steps - n * Past.STEPS / 2
            used += (if (n > 0) shop.momentAt(step) else null) ?: shop.roomFor(step, tree.steps, used).also {
                if (!it.fit()) return false
                drawMoment(it, canvas, (columns * canvas.fine).toFloat(), (rows * canvas.fine).toFloat(), n, many, hasWays)
            }
        }
        GLES31.glDisable(GLES31.GL_BLEND)
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, 0)
        // Around all that is there, with room for a look around a gap at its edge
        val ring = max(1, (ThroughCrown.RING_DP / cellDp + 0.5f).toInt())
        for (k in 0..3) behind[k] = (box[k] / canvas.fine + if (k < 2) -ring else ring + 1).coerceIn(0, if (k and 1 == 0) columns else rows)
        with(shop.program("through ${canvas.fine} $many") { GlProgram.compute(TreeShaders.through(canvas.fine, many)) }) {
            use()
            for ((n, moment) in used.withIndex()) {
                texture("uTaken$n", n * 2, moment.takes)
                texture("uWoods$n", n * 2 + 1, moment.woods)
            }
            write(0, shop.one, GLES31.GL_RGBA8)
            write(1, shop.two, GLES31.GL_RGBA8)
            over(behind)
        }
        val last = range
        range = rangeBefore
        rangeBefore = last
        for (k in 0..1) {
            range[k] = max((disc[k] - disc[2]).toInt(), box[k] / canvas.fine)
            range[k + 2] = min((disc[k] + disc[2]).toInt(), box[k + 2] / canvas.fine)
        }
        if (range[0] >= range[2] || range[1] >= range[3]) {
            hasBefore = false
            return true
        }
        with(shop.program("gaps") { GlProgram.compute(TreeShaders.GAPS) }) {
            use()
            texture("uOne", 0, shop.one)
            number("uRing", ring)
            write(0, shop.gaps, GLES31.GL_R32UI)
            over(range)
        }
        val apart = (ThroughCrown.APART_DP / cellDp + 0.5f).toInt()
        with(shop.program("gaps beside") { GlProgram.compute(TreeShaders.GAPS_BESIDE) }) {
            use()
            texture("uGaps", 0, shop.gaps)
            number("uApart", apart)
            write(0, shop.gapsBeside, GLES31.GL_R32UI)
            over(range)
        }
        with(shop.program("gaps apart") { GlProgram.compute(TreeShaders.GAPS_APART) }) {
            use()
            texture("uGaps", 0, shop.gaps)
            texture("uWidest", 1, shop.gapsBeside)
            number("uApart", apart)
            write(0, shop.gapsApart, GLES31.GL_R32F)
            over(range)
        }
        keepSparkles(columns, rows, cellDp)
        return true
    }

    /** One of the [moments] of a picture: now, or the [n]th before, from the way that everything has come since. */
    private fun drawMoment(to: TreeWorkshop.Moment, canvas: Canvas, w: Float, h: Float, n: Int, moments: Int, hasWays: Boolean) {
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, to.frame)
        GLES31.glClear(GLES31.GL_COLOR_BUFFER_BIT)
        if (known.drawn > 0) with(shop.program("leaves before $hasWays") { GlProgram.drawing(TreeShaders.leafBeforeVertex(hasWays), TreeShaders.LEAF_BEFORE) }) {
            use()
            pair("uSize", w, h)
            number("uShare", 1f / moments)
            texture("uDyes", 1, shop.colors)
            GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, shop.laid)
            val numbers = TreeShaders.laidNumbers(hasWays)
            for (k in 1 until numbers / 4) {
                GLES31.glEnableVertexAttribArray(k)
                GLES31.glVertexAttribPointer(k, 4, GLES31.GL_FLOAT, false, numbers * 4, k * 16)
                GLES31.glVertexAttribDivisor(k, 1)
            }
            pair("uBack", if (n > 0) 1f else 0f, if (n > 1) 1f else 0f)
            shop.leaveWood(true)
            GLES31.glDrawArraysInstanced(GLES31.GL_TRIANGLE_STRIP, 0, 4, known.drawn)
            shop.leaveWood(false)
            for (k in 1 until numbers / 4) GLES31.glVertexAttribDivisor(k, 0)
        }
        with(shop.program("meshes before $hasWays") { GlProgram.drawing(TreeShaders.meshBeforeVertex(hasWays), TreeShaders.MESH_BEFORE) }) {
            use()
            four("uCanvas", canvas.meter, canvas.scale, canvas.x, canvas.y)
            pair("uSize", w, h)
            pair("uBack", if (n > 0) 1f else 0f, if (n > 1) 1f else 0f)
            GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, shop.vertices)
            for (k in 0..1) GLES31.glEnableVertexAttribArray(k)
            var at = 0
            for (i in 0 until meshes.count) {
                val mesh = meshes.mesh[i]!!
                val many = mesh.x.size * 4
                for (k in 0..1) GLES31.glVertexAttribPointer(k, 1, GLES31.GL_FLOAT, false, 0, at + k * many)
                at += 8 * many
                if (hasWays && mesh.ways != null) {
                    GLES31.glEnableVertexAttribArray(8)
                    GLES31.glVertexAttribPointer(8, 4, GLES31.GL_FLOAT, false, 0, at)
                    at += many * 4
                } else {
                    GLES31.glDisableVertexAttribArray(8)
                    GLES31.glVertexAttrib4f(8, 0f, 0f, 0f, 0f)
                }
                if (mesh.gets != null) at += many * 2
                val takes = ThroughCrown.takenBy(mesh, woodLayer)
                val share = (if (mesh === woodLayer.twigMesh) mesh.covers else 1f) / moments
                if (takes == null) four("uTakes", 0f, 0f, 0f, 0f) else four("uTakes", takes[0] * share, takes[1] * share, takes[2] * share, share)
                number("uWood", if (takes == null) share else 0f)
                GLES31.glBindBuffer(GLES31.GL_ELEMENT_ARRAY_BUFFER, cornersOf(mesh))
                GLES31.glDrawElements(GLES31.GL_TRIANGLES, mesh.triangles * 3, GLES31.GL_UNSIGNED_INT, 0)
            }
            for (k in 0..8) GLES31.glDisableVertexAttribArray(k)
        }
    }

    /** As [ThroughCrown] lets its sparkles follow the gaps. */
    private fun keepSparkles(columns: Int, rows: Int, cellDp: Float) {
        if (sparkleCells != columns * rows) {
            GLES31.glDeleteTextures(2, sparkles, 0)
            for (k in 0..1) sparkles[k] = shop.store(GLES31.GL_R32F, columns, rows)
            sparkleCells = columns * rows
            hasBefore = false
        }
        sparkles.reverse()
        val seconds = tree.secondsSince(seenAt)
        seenAt = tree.steps
        with(shop.program("sparkles") { GlProgram.compute(TreeShaders.SPARKLES) }) {
            use()
            texture("uGaps", 0, shop.gapsApart)
            texture("uBefore", 1, sparkles[1])
            number("uNear", max(1, (ThroughCrown.MOVES_DP / cellDp + 0.5f).toInt()))
            number("uIsNew", if (!hasBefore || seconds < 0f || seconds > ThroughCrown.FORGETS_S) 1 else 0)
            pair("uTurns", seconds / ThroughCrown.COMES_S, seconds / ThroughCrown.GOES_S)
            pair("uWasFrom", rangeBefore[0], rangeBefore[1])
            pair("uWasTo", rangeBefore[2], rangeBefore[3])
            write(0, sparkles[0], GLES31.GL_R32F)
            over(range)
        }
        hasBefore = true
    }

    /** What never changes of each leaf while the light lasts. */
    private fun hangLeaves(lamp: LifeLight) {
        edition = known.edition
        if (known.drawn == 0) return
        val all = shop.room(known.drawn * TreeShaders.LEAF_NUMBERS).asFloatBuffer()
        val look = TreeLeaves.Look()
        for (t in 0 until twigs.count) for (i in t * twigs.each until (t + 1) * twigs.each) if (known.hung[i]) {
            known.look(t, i, lamp, look)
            // Beside the whole number of its tone is how thick it is, for a light behind it
            val tone = look.tone.toInt() + look.grain * 0.5f
            all.put(twigs.at[i] * wood.twigLength[t]).put(twigs.besideX[i]).put(twigs.besideY[i]).put(twigs.besideZ[i])
            all.put(twigs.lookX[i]).put(twigs.lookY[i]).put(twigs.lookZ[i]).put(twigs.steady[i])
            all.put(twigs.long[i] * 0.5f * foliage.long(tree.days.falls[i] < foliage.stays)).put(twigs.phase[i]).put(twigs.pace[i]).put(look.through)
            all.put(look.sees).put(look.flecked).put(if (look.gets > 0f) look.litFrom / look.gets else TreeLeaves.NEVER).put(look.green)
            all.put(look.top.toFloat()).put(look.under.toFloat()).put(tone).put(t.toFloat())
        }
        all.flip()
        GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, leaves)
        GLES31.glBufferData(GLES31.GL_ARRAY_BUFFER, known.drawn * TreeShaders.LEAF_NUMBERS * 4, all, GLES31.GL_STATIC_DRAW)
    }

    /** How each twig stands now, and the way it has come while the shutter was open. */
    private fun tellTwigs(hasWays: Boolean) {
        val rows = if (hasWays) TWIG_ROWS else STANDING_ROWS
        val all = shop.room(twigs.count * 4 * rows).asFloatBuffer()
        fun put(x: FloatArray, y: FloatArray, z: FloatArray, w: FloatArray?) {
            for (t in 0 until twigs.count) {
                row[t * 4] = x[t]
                row[t * 4 + 1] = y[t]
                row[t * 4 + 2] = z[t]
                row[t * 4 + 3] = if (w != null) w[t] else 0f
            }
            all.put(row)
        }
        put(twigs.x, twigs.y, twigs.z, twigs.air)
        put(twigs.dirX, twigs.dirY, twigs.dirZ, twigs.closes)
        for (t in 0 until twigs.count) {
            row[t * 4] = twigs.trailsX[t]
            row[t * 4 + 1] = twigs.trailsY[t]
            row[t * 4 + 2] = twigs.trailsZ[t]
            row[t * 4 + 3] = twigs.shivered(t)
        }
        all.put(row)
        for (t in 0 until twigs.count) {
            val per = if (twigs.air[t] < 0.01f) 0f else 1f / twigs.air[t]
            row[t * 4] = twigs.airX[t] * per
            row[t * 4 + 1] = twigs.airY[t] * per
            row[t * 4 + 2] = twigs.airZ[t] * per
        }
        all.put(row)
        for (t in 0 until twigs.count) {
            val u = wood.twigTuft[t]
            row[t * 4] = known.tuftX[u]
            row[t * 4 + 1] = known.tuftY[u]
            row[t * 4 + 2] = known.tuftZ[u]
        }
        all.put(row)
        for (t in 0 until twigs.count) {
            val b = wood.twigBough[t]
            row[t * 4] = known.boughX[b]
            row[t * 4 + 1] = known.boughY[b]
            row[t * 4 + 2] = known.boughZ[b]
        }
        all.put(row)
        if (hasWays) {
            val past = twigs.past
            val was = past.all
            val n = past.stride
            val m = past.middle
            val o = past.oldest
            fun put(x: Int, y: Int, z: Int, w: Int) {
                for (isLater in listOf(true, false)) {
                    for (t in 0 until n) for ((q, v) in intArrayOf(x, y, z, w).withIndex()) {
                        row[t * 4 + q] = if (v < 0) 0f else if (isLater) past.now(v)[t] - was[m + v * n + t] else was[m + v * n + t] - was[o + v * n + t]
                    }
                    all.put(row)
                }
            }
            put(0, 1, 3, 4)
            put(6, 7, 8, -1)
        }
        all.flip()
        GLES31.glActiveTexture(GLES31.GL_TEXTURE0)
        GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, stands)
        GLES31.glTexSubImage2D(GLES31.GL_TEXTURE_2D, 0, 0, 0, twigs.count, rows, GLES31.GL_RGBA, GLES31.GL_FLOAT, all)
    }

    private fun draw(canvas: Canvas, w: Int, h: Int, lamp: LifeLight, hasWays: Boolean) {
        val hasLeaves = known.drawn > 0
        val key = lamp.key
        val ambient = LifeCanvas.AMBIENT * (1.25f - 0.25f * key)
        val bright = LifeCanvas.KEY * (0.75f + 0.25f * key)
        fun GlProgram.tellRoom() {
            use()
            four("uCanvas", canvas.meter, canvas.scale, canvas.x, canvas.y)
            pair("uSize", w.toFloat(), h.toFloat())
            three("uLamp", lamp.x, lamp.y, lamp.z)
            pair("uBright", ambient, bright)
            if (hasWays) number("uWayCells", canvas.scale / canvas.fine)
            texture("uDyes", 1, shop.colors)
        }
        if (hasLeaves) {
            tellTwigs(hasWays)
            with(shop.program("lay $hasWays") { GlProgram.compute(TreeShaders.lay(hasWays)) }) {
                tellRoom()
                texture("uTwigs", 0, stands)
                pair("uBreath", twigs.breathed(), if (tree.wind.isKnown) Twigs.BREATHES else 0f)
                number("uCount", known.drawn)
                shop.layOut(known.drawn * TreeShaders.laidNumbers(hasWays))
                GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, leaves)
                GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 1, shop.laid)
                GLES31.glDispatchCompute((known.drawn + 63) / 64, 1, 1)
                GLES31.glMemoryBarrier(GLES31.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT)
            }
        }
        tellMeshes(hasWays)
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, shop.target)
        GLES31.glViewport(0, 0, w, h)
        GLES31.glDepthMask(true)
        GLES31.glClearDepthf(0f)
        GLES31.glClearColor(0f, 0f, 0f, 0f)
        GLES31.glClear(GLES31.GL_COLOR_BUFFER_BIT or GLES31.GL_DEPTH_BUFFER_BIT)
        GLES31.glEnable(GLES31.GL_DEPTH_TEST)
        GLES31.glDepthFunc(GLES31.GL_GREATER)
        GLES31.glDisable(GLES31.GL_BLEND)
        GLES31.glDisable(GLES31.GL_CULL_FACE)
        if (hasLeaves) {
            val program = shop.program("leaves $hasWays") { GlProgram.drawing(TreeShaders.leafVertex(hasWays), TreeShaders.leafFragment(hasWays)) }
            program.use()
            program.pair("uSize", w.toFloat(), h.toFloat())
            GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, shop.laid)
            val numbers = TreeShaders.laidNumbers(hasWays)
            for (n in 0 until numbers / 4) {
                GLES31.glEnableVertexAttribArray(n)
                GLES31.glVertexAttribPointer(n, 4, GLES31.GL_FLOAT, false, numbers * 4, n * 16)
                GLES31.glVertexAttribDivisor(n, 1)
            }
            GLES31.glDrawArraysInstanced(GLES31.GL_TRIANGLE_STRIP, 0, 4, known.drawn)
            for (n in 0 until numbers / 4) GLES31.glVertexAttribDivisor(n, 0)
        }
        val program = shop.program("meshes $hasWays") { GlProgram.drawing(TreeShaders.meshVertex(hasWays), TreeShaders.meshFragment(hasWays)) }
        program.tellRoom()
        program.texture("uGrains", 2, shop.grains)
        GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, shop.vertices)
        for (n in 0..7) GLES31.glEnableVertexAttribArray(n)
        var at = 0
        for (k in 0 until meshes.count) {
            val mesh = meshes.mesh[k]!!
            val art = meshes.art[k]!!
            val many = mesh.x.size * 4
            for (n in 0..7) {
                GLES31.glVertexAttribPointer(n, 1, GLES31.GL_FLOAT, false, 0, at)
                at += many
            }
            if (hasWays && mesh.ways != null) {
                GLES31.glEnableVertexAttribArray(8)
                GLES31.glVertexAttribPointer(8, 4, GLES31.GL_FLOAT, false, 0, at)
                at += many * 4
            } else {
                GLES31.glDisableVertexAttribArray(8)
                GLES31.glVertexAttrib4f(8, 0f, 0f, 0f, 0f)
            }
            if (mesh.gets != null) {
                GLES31.glEnableVertexAttribArray(9)
                GLES31.glVertexAttribPointer(9, 2, GLES31.GL_FLOAT, false, 0, at)
                at += many * 2
            } else {
                GLES31.glDisableVertexAttribArray(9)
                GLES31.glVertexAttrib2f(9, 1f, 1f)
            }
            program.texture("uArt", 3, shop.art(art))
            program.three("uArtFrom", art.left, art.top, art.perMeter)
            program.three("uShows", mesh.covers, meshes.shares[k], canvas.fine.toFloat())
            if (meshes.isSame[k]) GLES31.glDisable(GLES31.GL_CULL_FACE) else GLES31.glEnable(GLES31.GL_CULL_FACE)
            GLES31.glBindBuffer(GLES31.GL_ELEMENT_ARRAY_BUFFER, cornersOf(mesh))
            GLES31.glDrawElements(GLES31.GL_TRIANGLES, mesh.triangles * 3, GLES31.GL_UNSIGNED_INT, 0)
        }
        for (n in 0..9) GLES31.glDisableVertexAttribArray(n)
        GLES31.glDisable(GLES31.GL_CULL_FACE)
        GLES31.glDisable(GLES31.GL_DEPTH_TEST)
    }

    /** All the corners of this picture go over at once. */
    private fun tellMeshes(hasWays: Boolean) {
        var many = 0
        for (k in 0 until meshes.count) meshes.mesh[k]!!.let { many += it.x.size * (8 + (if (hasWays && it.ways != null) 4 else 0) + if (it.gets != null) 2 else 0) }
        val all = shop.room(many).asFloatBuffer()
        for (k in 0 until meshes.count) meshes.mesh[k]!!.let { mesh ->
            all.put(mesh.x).put(mesh.y).put(mesh.z).put(mesh.nx).put(mesh.ny).put(mesh.nz).put(mesh.u).put(mesh.v)
            if (hasWays) mesh.ways?.let { all.put(it) }
            mesh.gets?.let { all.put(it) }
        }
        all.flip()
        GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, shop.vertices)
        GLES31.glBufferData(GLES31.GL_ARRAY_BUFFER, many * 4, all, GLES31.GL_STREAM_DRAW)
    }

    private fun cornersOf(mesh: LifeMesh): Int = corners.getOrPut(mesh) {
        val all = shop.room(mesh.corner.size).asIntBuffer().put(mesh.corner).apply { flip() }
        TreeWorkshop.buffer().also {
            GLES31.glBindBuffer(GLES31.GL_ELEMENT_ARRAY_BUFFER, it)
            GLES31.glBufferData(GLES31.GL_ELEMENT_ARRAY_BUFFER, mesh.corner.size * 4, all, GLES31.GL_STATIC_DRAW)
        }
    }

    private val box = IntArray(4)
    private var near = 1
    private var wide = 2

    /** Where in the picture there is anything of the tree, its shade and what it has passed with them, in samples: left, top, right, bottom. */
    private fun findBox(canvas: Canvas, w: Int, h: Int) {
        near = max(1, (LifeCanvas.CREASE_M * canvas.scale).toInt())
        wide = max(2, (LifeCanvas.LAYER_M * canvas.scale).toInt())
        val steps = LifeCanvas.shadeSteps(canvas.scale, shiftX, shiftY, higher, softer)
        var left = Float.MAX_VALUE
        var top = Float.MAX_VALUE
        var right = -Float.MAX_VALUE
        var bottom = -Float.MAX_VALUE
        for (k in 0 until meshes.count) {
            val mesh = meshes.mesh[k]!!
            for (x in mesh.x) {
                left = min(left, x)
                right = max(right, x)
            }
            for (y in mesh.y) {
                top = min(top, y)
                bottom = max(bottom, y)
            }
        }
        // The leaves go a little beyond the twigs they hang at
        val beyond = (if (known.drawn > 0) BEYOND_M * canvas.meter * canvas.scale else 0f) + wide + 2 + if (isShutterOpen) longest(canvas, h / canvas.fine) * canvas.fine else 0f
        box[0] = (left * canvas.scale + canvas.x - beyond).toInt().coerceIn(0, w)
        box[1] = (top * canvas.scale + canvas.y - beyond).toInt().coerceIn(0, h)
        box[2] = (right * canvas.scale + canvas.x + beyond).toInt().minus(shiftX[steps - 1]).coerceIn(0, w)
        box[3] = (bottom * canvas.scale + canvas.y + beyond).toInt().minus(shiftY[steps - 1]).coerceIn(0, h)
        for (k in 0..1) box[k] = box[k] / canvas.fine * canvas.fine
    }

    /** The longest way that is blurred, in cells: no longer than the Kotlin painter's, whose bands must not reach each other. */
    private fun longest(canvas: Canvas, rows: Int) = min(TreePainter.LONGEST_WAY * canvas.meter * canvas.scale / canvas.fine, rows / Smear.BANDS / 2 - 1f)

    private fun blur(w: Int, h: Int) {
        with(shop.program("rows") { GlProgram.compute(TreeShaders.ROWS) }) {
            use()
            texture("uDepth", 0, shop.depth)
            pair("uRadius", near, wide)
            tellBox()
            write(0, shop.rowMeans, GLES31.GL_R32UI)
            overCells(w, h)
        }
    }

    private fun GlProgram.tellBox() = GLES31.glUniform4i(at("uBox"), box[0], box[1], box[2], box[3])

    private val shiftX = IntArray(LifeCanvas.SHADOW_STEPS)
    private val shiftY = IntArray(LifeCanvas.SHADOW_STEPS)
    private val higher = FloatArray(LifeCanvas.SHADOW_STEPS)
    private val softer = FloatArray(LifeCanvas.SHADOW_STEPS)
    private val shifts = IntArray(LifeCanvas.SHADOW_STEPS * 2)
    private val steps = FloatArray(LifeCanvas.SHADOW_STEPS * 2)

    private fun makeCells(canvas: Canvas, columns: Int, rows: Int, lamp: LifeLight, hasWays: Boolean) {
        val fine = canvas.fine
        for (k in shiftX.indices) {
            shifts[k * 2] = shiftX[k]
            shifts[k * 2 + 1] = shiftY[k]
            steps[k * 2] = higher[k]
            steps[k * 2 + 1] = softer[k]
        }
        with(shop.program("cells $fine $hasWays") { GlProgram.compute(TreeShaders.cells(fine, hasWays)) }) {
            use()
            texture("uDepth", 0, shop.depth)
            texture("uLight", 1, shop.light)
            texture("uKind", 2, shop.kind)
            texture("uMeans", 3, shop.rowMeans)
            pair("uRadius", near, wide)
            tellBox()
            texture("uDyes", 4, shop.colors)
            texture("uGrains", 5, shop.grains)
            GLES31.glUniform2iv(at("uShift"), LifeCanvas.SHADOW_STEPS, shifts, 0)
            GLES31.glUniform2fv(at("uStep"), LifeCanvas.SHADOW_STEPS, steps, 0)
            three("uRoom", lamp.red, lamp.green, lamp.blue)
            tellShade(lamp)
            write(0, shop.cells, GLES31.GL_R32UI)
            if (hasWays) {
                texture("uWay", 6, shop.way)
                number("uLongest", longest(canvas, rows))
                write(1, shop.quick, GLES31.GL_RGBA16F)
                write(2, shop.ways, GLES31.GL_RGBA16F)
            }
            overCells(columns, rows)
        }
    }

    private fun GlProgram.tellShade(lamp: LifeLight) =
        three("uShade", (lamp.shade ushr 16 and 255).toFloat(), (lamp.shade ushr 8 and 255).toFloat(), (lamp.shade and 255).toFloat())

    private fun smear(columns: Int, rows: Int, lamp: LifeLight) {
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, shop.sums)
        // Nothing of it gets out of the box. A blurred picture has one sample to a cell
        val here = box
        fun GlProgram.tellCells() {
            use()
            texture("uDepth", 0, shop.depth)
            texture("uQuick", 1, shop.quick)
            texture("uWays", 2, shop.ways)
            texture("uGrains", 3, shop.grains)
        }
        with(shop.program("spread shade") { GlProgram.compute(TreeShaders.SPREAD_SHADE) }) {
            tellCells()
            over(here)
        }
        with(shop.program("mix shade") { GlProgram.compute(TreeShaders.MIX_SHADE) }) {
            tellCells()
            tellShade(lamp)
            write(0, shop.cells, GLES31.GL_R32UI)
            over(here)
        }
        with(shop.program("spread") { GlProgram.compute(TreeShaders.SPREAD) }) {
            tellCells()
            over(here)
        }
        with(shop.program("mix") { GlProgram.compute(TreeShaders.MIX) }) {
            tellCells()
            texture("uKept", 4, shop.cells)
            write(0, shop.cellsToo, GLES31.GL_R32UI)
            overCells(columns, rows)
        }
        shop.swapCells()
    }

    /** The torn leaves in the air. */
    private fun fly(view: TreeView, cellDp: Float, columns: Int, rows: Int, fine: Int, lamp: LifeLight) {
        if (!meadow.adrift.any) return
        val adrift = meadow.adrift
        val isSharp = !isShutterOpen
        val all = shop.room(MOST_AIR * TreeShaders.AIR_NUMBERS).asIntBuffer()
        var many = 0
        fun tell(x: Float, y: Float, half: Float, alongs: Int, acrosses: Int, depth: Float) {
            all.put(x.toRawBits()).put(y.toRawBits()).put(adrift.longX.toRawBits()).put(adrift.longY.toRawBits()).put(adrift.wideX.toRawBits()).put(adrift.wideY.toRawBits())
            all.put(half.toRawBits()).put(alongs.toFloat().toRawBits()).put(acrosses.toFloat().toRawBits()).put(depth.toRawBits())
            many++
        }
        if (isSharp) meadow.eachSharp(view, cellDp, lamp) { x, y, half, alongs, acrosses, depth, rgb ->
            tell(x, y, half, alongs, acrosses, depth)
            all.put(LifeCanvas.litBy(rgb, lamp)).put(0).put(0).put(0)
        } else meadow.eachMoment(view, cellDp, lamp) { x, y, half, alongs, acrosses, depth, rgb, share ->
            if (many < MOST_AIR) {
                tell(x, y, half, alongs, acrosses, depth)
                fun linear(shift: Int, room: Float) = ((rgb ushr shift and 255) / 255f).let { it * it * room * room }.toRawBits()
                all.put(linear(16, lamp.red)).put(linear(8, lamp.green)).put(linear(0, lamp.blue)).put(share.toRawBits())
            }
        }
        if (many == 0) return
        tellList(all, many, TreeShaders.AIR_NUMBERS)
        with(shop.program("air $isSharp") { GlProgram.compute(TreeShaders.air(isSharp)) }) {
            use()
            texture("uDepth", 0, shop.depth)
            number("uCount", many)
            number("uFine", fine)
            pair("uCells2", columns, rows)
            GLES31.glDispatchCompute((many + 15) / 16, 1, 1)
            settle()
        }
        with(shop.program("mix air $isSharp") { GlProgram.compute(TreeShaders.mixAir(isSharp)) }) {
            use()
            texture("uGrains", 0, shop.grains)
            pair("uCells2", columns, rows)
            readAndWrite(shop.cells)
            overCells(columns, rows)
        }
    }

    private fun tellList(all: java.nio.IntBuffer, many: Int, numbers: Int) {
        all.flip()
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, shop.list)
        GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, many * numbers * 4, all, GLES31.GL_STREAM_DRAW)
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, shop.sums)
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 1, shop.list)
    }

    private fun GlProgram.tellWords() {
        number("uWordCount", words.size / 4)
        if (words.isNotEmpty()) GLES31.glUniform4iv(at("uWords"), words.size / 4, words, 0)
    }

    private fun finish(view: TreeView, cellDp: Float, columns: Int, rows: Int, light: SnowLight, corner: Int, hasRoom: Boolean, seesThrough: Boolean) {
        val lying = tree.lying
        GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 0, shop.sums)
        if (lying != null) {
            val wide = flurry.wide(cellDp)
            val all = shop.room((Flurry.MOST + wood.pieces * 2) * TreeShaders.FLAKE_NUMBERS).asIntBuffer()
            var many = 0
            flurry.eachFacet(view, columns, rows, cellDp, lying) { c, r, flash ->
                all.put(r shl 16 or c).put(2).put(0).put(flash.toRawBits()).put(0).put(0)
                many++
            }
            flurry.eachFlake(view, columns, rows, cellDp) { c, r, isBehind, body, flash, backX, backY ->
                all.put(r shl 16 or c).put(if (isBehind) 1 else 0).put(body.toRawBits()).put(flash.toRawBits())
                all.put((if (isShutterOpen) backX else 0f).toRawBits()).put((if (isShutterOpen) backY else 0f).toRawBits())
                many++
            }
            if (many > 0) {
                tellList(all, many, TreeShaders.FLAKE_NUMBERS)
                with(shop.program("flakes") { GlProgram.compute(TreeShaders.FLAKES) }) {
                    use()
                    texture("uKept", 0, shop.cells)
                    texture("uGrains", 1, shop.grains)
                    number("uCount", many)
                    number("uWide", wide)
                    pair("uCells2", columns, rows)
                    tellWords()
                    GLES31.glDispatchCompute((many + 15) / 16, 1, 1)
                    settle()
                }
            }
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, shop.glints)
            GLES31.glBufferSubData(GLES31.GL_SHADER_STORAGE_BUFFER, 0, 4, shop.room(1).putInt(0, 0).limit(4))
            GLES31.glBindBufferBase(GLES31.GL_SHADER_STORAGE_BUFFER, 2, shop.glints)
        }
        with(shop.program("last ${lying != null}") { GlProgram.compute(TreeShaders.last(lying != null)) }) {
            use()
            texture("uGrains", 0, shop.grains)
            number("uCorner", corner)
            tellWords()
            if (lying != null) {
                fun color(name: String, rgb: Int) = three(name, (rgb ushr 16 and 255).toFloat(), (rgb ushr 8 and 255).toFloat(), (rgb and 255).toFloat())
                color("uBody", light.body)
                color("uGlint", light.glint)
                three("uShines", light.shows, light.flashes, if (hasRoom) light.above else 1f)
            }
            readAndWrite(shop.cells)
            overCells(columns, rows)
        }
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, 0)
        GLES31.glViewport(0, 0, columns, if (seesThrough) rows * ThroughCrown.PICTURES else rows)
        with(showing(seesThrough)) {
            use()
            texture("uKept", 0, shop.cells)
            if (seesThrough) {
                texture("uOne", 1, shop.one)
                texture("uTwo", 2, shop.two)
                texture("uSparkles", 3, sparkles[0])
                tell(range)
                pair("uBoxFrom", behind[0], behind[1])
                pair("uBoxTo", behind[2], behind[3])
            }
            GLES31.glDrawArrays(GLES31.GL_TRIANGLES, 0, 3)
        }
    }

    private fun showing(seesThrough: Boolean) = shop.program("show $seesThrough") { GlProgram.drawing(TreeShaders.SHOW_VERTEX, TreeShaders.show(seesThrough)) }

    /** What of the last picture is brighter than white, into [glints], and the color of each into [colors]. Waits for the GPU, so only for a display that can show it. */
    fun readGlints(colors: IntArray) {
        glints.clear()
        if (tree.lying == null) return
        GLES31.glMemoryBarrier(GLES31.GL_BUFFER_UPDATE_BARRIER_BIT)
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, shop.glints)
        val all = (GLES31.glMapBufferRange(GLES31.GL_SHADER_STORAGE_BUFFER, 0, TreeWorkshop.GLINT_BYTES, GLES31.GL_MAP_READ_BIT) as? java.nio.ByteBuffer ?: return).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer()
        val found = HashMap<Int, Int>()
        for (n in 0 until min(all.get(0), (TreeWorkshop.GLINT_BYTES / 4 - 1) / TreeShaders.GLINT_NUMBERS)) {
            val at = 1 + n * TreeShaders.GLINT_NUMBERS
            found[all.get(at)] = all.get(at + 1)
            glints.add(all.get(at), Float.fromBits(all.get(at + 2)))
        }
        GLES31.glUnmapBuffer(GLES31.GL_SHADER_STORAGE_BUFFER)
        for (n in 0 until glints.count) colors[n] = found.getValue(glints.cell[n])
    }

    private fun write(unit: Int, texture: Int, format: Int) = GLES31.glBindImageTexture(unit, texture, 0, false, 0, GLES31.GL_WRITE_ONLY, format)

    private fun readAndWrite(texture: Int) = GLES31.glBindImageTexture(0, texture, 0, false, 0, GLES31.GL_READ_WRITE, GLES31.GL_R32UI)

    private fun overCells(columns: Int, rows: Int) {
        GLES31.glDispatchCompute((columns + 7) / 8, (rows + 7) / 8, 1)
        settle()
    }

    /** Left, top, right and bottom of the cells that are worked at. */
    private fun GlProgram.tell(cells: IntArray) {
        pair("uFrom", cells[0], cells[1])
        pair("uTo", cells[2], cells[3])
    }

    private fun GlProgram.over(cells: IntArray) {
        tell(cells)
        overCells(cells[2] - cells[0], cells[3] - cells[1])
    }

    /** What has been written so far can be read from now on. */
    private fun settle() = GLES31.glMemoryBarrier(GLES31.GL_TEXTURE_FETCH_BARRIER_BIT or GLES31.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT or GLES31.GL_SHADER_STORAGE_BARRIER_BIT)

    fun close() {
        if (!shop.gl.isOpen) return
        val all = intArrayOf(leaves) + corners.values
        GLES31.glDeleteBuffers(all.size, all, 0)
        GLES31.glDeleteTextures(3, intArrayOf(stands) + sparkles, 0)
        corners.clear()
    }

    companion object {
        /** Rectangles with words in them that a card may have. */
        const val MOST_WORDS = 24
        private const val MOST_MESHES = 12
        private const val TWIG_ROWS = 10

        /** So far from the wood no leaf ever gets, m. */
        private const val BEYOND_M = 1.6f
        private const val STANDING_ROWS = 6
        private const val EVERYWHERE = 1e6f

        /** In radii: what shines is within 1.12 of them, and the rest is for the scroll. */
        private const val AROUND_DISC = 2.2f

        /** Torn leaves at all of their moments: some five each. */
        private const val MOST_AIR = Adrift.MOST * 16
    }
}
