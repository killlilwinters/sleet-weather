package com.sleetweather.core.shaders.windtree

import android.opengl.GLES31
import android.opengl.GLES32
import com.sleetweather.core.shaders.bayer8
import com.sleetweather.core.shaders.wardrobe.Art
import com.sleetweather.core.shaders.wardrobe.Dye
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * What all trees that are painted by the GPU share: its programs, the dyes and the patterns, and the textures in which a
 * picture is made. So there is one of each, however many pages are kept ready. Only for the thread that has [gl].
 */
internal class TreeWorkshop(val gl: Gl) : AutoCloseable {
    private val programs = HashMap<String, GlProgram>()
    private val dyes = ArrayList<Dye>()
    private val arts = HashMap<Art, Int>()
    val grains: Int
    val colors: Int

    /** The vertices of this picture, and what flies in it. */
    val vertices = buffer()
    val list = buffer()

    /** Where the leaves of this picture hang. */
    val laid = buffer()
    private var laidBytes = 0
    val sums = buffer()
    val glints = buffer()
    var columns = 0
        private set
    var rows = 0
        private set
    private var fine = 0
    private var hasWays = false
    private val textures = IntArray(TEXTURES)
    private val frame = IntArray(1 + MOMENTS)
    val depth get() = textures[0]
    val light get() = textures[1]
    val kind get() = textures[2]
    val rowMeans get() = textures[3]
    val cells get() = textures[4]

    // Only for what is blurred
    val cellsToo get() = textures[5]
    val way get() = textures[6]
    val quick get() = textures[7]
    val ways get() = textures[8]
    val target get() = frame[0]

    // What a light behind the tree finds on its way, made with the first picture that asks for it: what is left
    // for each cell, and its small gaps
    private val seen = IntArray(SEEN)
    val one get() = seen[0]
    val two get() = seen[1]
    val gaps get() = seen[2]
    val gapsBeside get() = seen[3]
    val gapsApart get() = seen[4]

    /**
     * What leaves and wood take of that light in each sample at one moment, as some moments make a picture that is blurred.
     * The next pictures need it again, and painting it once saves most of what a light behind the tree costs.
     */
    inner class Moment internal constructor(private val n: Int) {
        private val textures = IntArray(2)
        val takes get() = textures[0]
        val woods get() = textures[1]
        val frame get() = this@TreeWorkshop.frame[1 + n]

        /** False if the GPU cannot draw into it. */
        fun fit(): Boolean {
            if (textures[0] != 0) return true
            textures[0] = store(GLES31.GL_RGBA16F, columns * fine, rows * fine)
            textures[1] = store(GLES31.GL_R8, columns * fine, rows * fine)
            GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, frame)
            for (k in 0..1) GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_COLOR_ATTACHMENT0 + k, GLES31.GL_TEXTURE_2D, textures[k], 0)
            GLES31.glDrawBuffers(2, intArrayOf(GLES31.GL_COLOR_ATTACHMENT0, GLES31.GL_COLOR_ATTACHMENT1), 0)
            return GLES31.glCheckFramebufferStatus(GLES31.GL_FRAMEBUFFER) == GLES31.GL_FRAMEBUFFER_COMPLETE
        }

        fun drop() {
            GLES31.glDeleteTextures(2, textures, 0)
            textures.fill(0)
        }
    }

    private val moments = Array(MOMENTS) { Moment(it) }
    private val steps = MomentSteps(MOMENTS)
    private var momentsOf: Any? = null

    /** Whose moments these are: with another tree, place or season none of the old ones counts. */
    fun momentsOf(what: Any) {
        if (what == momentsOf) return
        momentsOf = what
        steps.forget()
    }

    /** One that was painted at about this step. */
    fun momentAt(step: Long): Moment? = moments.getOrNull(steps.at(step))

    /** Room to paint the one of this [step], and none of those [used] in this picture. */
    fun roomFor(step: Long, now: Long, used: List<Moment>): Moment = moments[steps.roomFor(step, now) { moments[it] in used }]

    init {
        val all = FloatArray(64) { bayer8(it and 7, it shr 3) }
        grains = texture()
        GLES31.glTexImage2D(GLES31.GL_TEXTURE_2D, 0, GLES31.GL_R32F, 8, 8, 0, GLES31.GL_RED, GLES31.GL_FLOAT, floats(all))
        // Row 0 has which dye each color of a leaf is. Then a row for each dye: its tones, and beside the first ones how light
        // creeps around it and its sheen, and behind them what a leaf of it takes of the red, green and blue
        for (dye in Foliage.COLORS) numberOf(dye)
        for (dye in listOf(TreeDyes.BARK, TreeDyes.TWIG, TreeDyes.SNOW, TreeDyes.GRASS, TreeDyes.GRASS_PALE, TreeDyes.HAY)) numberOf(dye)
        val leaves = Foliage.COLORS.size / Foliage.TONES
        val wide = maxOf(leaves, Dye.TONES + 1)
        val table = FloatArray(wide * (dyes.size + 1) * 4)
        for (n in 0 until leaves) table[n * 4] = numberOf(Foliage.COLORS[n * Foliage.TONES]).toFloat()
        for ((n, dye) in dyes.withIndex()) {
            val row = (n + 1) * wide * 4
            for (tone in 0 until Dye.TONES) for (part in 0..2) table[row + tone * 4 + part] = (dye.tones[tone] ushr (16 - 8 * part) and 255).toFloat()
            table[row + 3] = dye.wrap
            table[row + 7] = dye.sheen
            ThroughCrown.TAKES[dye]?.copyInto(table, row + Dye.TONES * 4)
        }
        colors = texture()
        GLES31.glTexImage2D(GLES31.GL_TEXTURE_2D, 0, GLES31.GL_RGBA32F, wide, dyes.size + 1, 0, GLES31.GL_RGBA, GLES31.GL_FLOAT, floats(table))
        GLES31.glGenFramebuffers(frame.size, frame, 0)
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, glints)
        GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, GLINT_BYTES, null, GLES31.GL_DYNAMIC_READ)
    }

    /** From 1 on, as 0 is nothing. */
    private fun numberOf(dye: Dye): Int {
        val at = dyes.indexOf(dye)
        if (at >= 0) return at + 1
        dyes += dye
        return dyes.size
    }

    /** Programs are made when they are first needed, and stay. */
    fun program(name: String, make: () -> GlProgram): GlProgram = programs.getOrPut(name, make)

    /** Whether single pictures of several can be left as they are while a program draws. */
    private val hasMasks = IntArray(2).also {
        GLES31.glGetIntegerv(GLES31.GL_MAJOR_VERSION, it, 0)
        GLES31.glGetIntegerv(GLES31.GL_MINOR_VERSION, it, 1)
    }.let { it[0] * 10 + it[1] >= 32 }

    /** Spares the GPU adding nothing to the picture of the wood while leaves are drawn, which have none. */
    fun leaveWood(isLeft: Boolean) {
        if (hasMasks) GLES32.glColorMaski(1, !isLeft, !isLeft, !isLeft, !isLeft)
    }

    private val rehearsed = HashSet<Any>()

    /** Does [play] the first time it is asked to for such a [size]. */
    fun rehearseOnce(size: Any, play: () -> Unit) {
        if (rehearsed.add(size)) play()
    }

    /** What a pattern is made of at each dot: its dye, its tone and its slopes. */
    fun art(art: Art): Int = arts.getOrPut(art) {
        val dots = FloatArray(art.columns * art.rows * 4)
        for (i in 0 until art.columns * art.rows) {
            dots[i * 4] = numberOf(art.dye[i]!!).toFloat()
            dots[i * 4 + 1] = art.tone[i]
            dots[i * 4 + 2] = art.slopeX[i]
            dots[i * 4 + 3] = art.slopeY[i]
        }
        texture().also { GLES31.glTexImage2D(GLES31.GL_TEXTURE_2D, 0, GLES31.GL_RGBA32F, art.columns, art.rows, 0, GLES31.GL_RGBA, GLES31.GL_FLOAT, floats(dots)) }
    }

    /** Makes room for a picture of this size. False if the GPU cannot draw into it. */
    fun fit(columns: Int, rows: Int, fine: Int, hasWays: Boolean): Boolean {
        if (columns == this.columns && rows == this.rows && fine == this.fine && hasWays == this.hasWays) return true
        drop()
        val w = columns * fine
        val h = rows * fine
        textures[0] = store(GLES31.GL_DEPTH_COMPONENT32F, w, h)
        textures[1] = store(GLES31.GL_RGBA16F, w, h)
        textures[2] = store(GLES31.GL_RGBA8, w, h)
        textures[3] = store(GLES31.GL_R32UI, w, h)
        textures[4] = store(GLES31.GL_R32UI, columns, rows)
        if (hasWays) {
            textures[5] = store(GLES31.GL_R32UI, columns, rows)
            textures[6] = store(GLES31.GL_RGBA16F, w, h)
            textures[7] = store(GLES31.GL_RGBA16F, columns, rows)
            textures[8] = store(GLES31.GL_RGBA16F, columns, rows)
        }
        GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, sums)
        // Four numbers for each cell where things are blurred, else two
        val bytes = columns * rows * if (hasWays) 16 else 8
        GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, bytes, ByteBuffer.allocateDirect(bytes), GLES31.GL_DYNAMIC_COPY)
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, target)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_DEPTH_ATTACHMENT, GLES31.GL_TEXTURE_2D, depth, 0)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_COLOR_ATTACHMENT0, GLES31.GL_TEXTURE_2D, light, 0)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_COLOR_ATTACHMENT1, GLES31.GL_TEXTURE_2D, kind, 0)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_COLOR_ATTACHMENT2, GLES31.GL_TEXTURE_2D, if (hasWays) way else 0, 0)
        GLES31.glDrawBuffers(if (hasWays) 3 else 2, intArrayOf(GLES31.GL_COLOR_ATTACHMENT0, GLES31.GL_COLOR_ATTACHMENT1, GLES31.GL_COLOR_ATTACHMENT2), 0)
        if (GLES31.glCheckFramebufferStatus(GLES31.GL_FRAMEBUFFER) != GLES31.GL_FRAMEBUFFER_COMPLETE) return false
        this.columns = columns
        this.rows = rows
        this.fine = fine
        this.hasWays = hasWays
        return true
    }

    /** The same for what is seen of a light behind it. */
    fun fitBehind() {
        if (seen[0] != 0) return
        for (k in 0..1) seen[k] = store(GLES31.GL_RGBA8, columns, rows)
        for (k in 2..3) seen[k] = store(GLES31.GL_R32UI, columns, rows)
        seen[4] = store(GLES31.GL_R32F, columns, rows)
    }

    fun swapCells() {
        val one = textures[4]
        textures[4] = textures[5]
        textures[5] = one
    }

    fun store(format: Int, w: Int, h: Int) = texture().also { GLES31.glTexStorage2D(GLES31.GL_TEXTURE_2D, 1, format, w, h) }

    private fun drop() {
        GLES31.glDeleteTextures(TEXTURES, textures, 0)
        textures.fill(0)
        GLES31.glDeleteTextures(SEEN, seen, 0)
        seen.fill(0)
        for (moment in moments) moment.drop()
        steps.forget()
        columns = 0
    }

    /** Makes room for so many numbers in [laid]. */
    fun layOut(numbers: Int) {
        if (laidBytes >= numbers * 4) return
        laidBytes = numbers * 4
        GLES31.glBindBuffer(GLES31.GL_ARRAY_BUFFER, laid)
        GLES31.glBufferData(GLES31.GL_ARRAY_BUFFER, laidBytes, null, GLES31.GL_DYNAMIC_COPY)
    }

    private var bytes = ByteBuffer.allocateDirect(0)

    /** Room for [count] numbers that go to the GPU at once: one for all, as each is handed over before the next one is filled. */
    fun room(count: Int): ByteBuffer {
        if (bytes.capacity() < count * 4) bytes = ByteBuffer.allocateDirect(count * 5).order(ByteOrder.nativeOrder())
        bytes.clear()
        return bytes
    }

    override fun close() = gl.close()

    companion object {
        private const val TEXTURES = 9
        private const val SEEN = 5

        /** At 60 pictures a second there is one for every other step while the shutter is open, its first and its last included. */
        private const val MOMENTS = Past.STEPS / 2 + 1

        /** So many glints are looked at, of which the brightest are kept: 256 of three numbers each, and how many there are. */
        const val GLINT_BYTES = (256 * TreeShaders.GLINT_NUMBERS + 1) * 4

        fun texture(): Int {
            val id = IntArray(1)
            GLES31.glGenTextures(1, id, 0)
            GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, id[0])
            for (side in listOf(GLES31.GL_TEXTURE_MIN_FILTER, GLES31.GL_TEXTURE_MAG_FILTER)) GLES31.glTexParameteri(GLES31.GL_TEXTURE_2D, side, GLES31.GL_NEAREST)
            for (side in listOf(GLES31.GL_TEXTURE_WRAP_S, GLES31.GL_TEXTURE_WRAP_T)) GLES31.glTexParameteri(GLES31.GL_TEXTURE_2D, side, GLES31.GL_CLAMP_TO_EDGE)
            return id[0]
        }

        fun buffer(): Int {
            val id = IntArray(1)
            GLES31.glGenBuffers(1, id, 0)
            return id[0]
        }

        fun floats(all: FloatArray): FloatBuffer = ByteBuffer.allocateDirect(all.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(all).apply { rewind() }
    }
}
