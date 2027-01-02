package com.sleetweather.core.shaders.wardrobe

import android.opengl.GLES31
import com.sleetweather.core.shaders.gpu.Gl
import com.sleetweather.core.shaders.gpu.Workshop

/** What all clothes that are painted by the GPU share, see [Workshop]. The patterns are not in it, as each garment has its own. */
internal class ClothesWorkshop(gl: Gl) : Workshop(gl) {
    /** The points of the cloth in this picture, where its bodies are, what its meshes are like and the corners that are handed in. */
    val points = buffer()
    val poses = buffer()
    val meshes = buffer()
    val given = buffer()

    /** The corners of this picture: between their points, where they are at last, and where they look. */
    val spread = buffer()
    val corners = buffer()
    val looks = buffer()
    private var cornersFor = 0
    private val textures = IntArray(TEXTURES)
    private val frame = IntArray(1)

    /** How large the textures of cells are. A picture may be smaller, and is in their upper left corner then. */
    var columns = 0
        private set
    var rows = 0
        private set
    private var fine = 0
    val depth get() = textures[0]
    val light get() = textures[1]
    val kind get() = textures[2]
    val near get() = textures[3]
    val rowMeans get() = textures[4]
    val cells get() = textures[5]
    val target get() = frame[0]
    private var table = 0
    private var inTable = 0

    init {
        GLES31.glGenFramebuffers(1, frame, 0)
    }

    /** From 1 on, as 0 is nothing. */
    fun number(dye: Dye): Int = numberOf(dye)

    /** A row for each dye: its tones, and behind them how light creeps around it, its sheen, its gloss and how small that is. */
    fun colors(): Int {
        if (inTable == dyes.size) return table
        if (table != 0) GLES31.glDeleteTextures(1, intArrayOf(table), 0)
        val wide = Dye.TONES + 1
        val all = FloatArray(wide * (dyes.size + 1) * 4)
        for ((n, dye) in dyes.withIndex()) {
            val row = (n + 1) * wide * 4
            for (tone in 0 until Dye.TONES) for (part in 0..2) all[row + tone * 4 + part] = (dye.tones[tone] ushr (16 - 8 * part) and 255).toFloat()
            floatArrayOf(dye.wrap, dye.sheen, dye.gloss, dye.glossPower).copyInto(all, row + Dye.TONES * 4)
        }
        table = texture()
        GLES31.glTexImage2D(GLES31.GL_TEXTURE_2D, 0, GLES31.GL_RGBA32F, wide, dyes.size + 1, 0, GLES31.GL_RGBA, GLES31.GL_FLOAT, floats(all))
        inTable = dyes.size
        return table
    }

    /** Makes room for a picture of this size. False if the GPU cannot draw into it. */
    fun fit(columns: Int, rows: Int, fine: Int): Boolean {
        if (columns == this.columns && rows == this.rows && fine == this.fine) return true
        GLES31.glDeleteTextures(TEXTURES, textures, 0)
        textures.fill(0)
        this.columns = 0
        val w = columns * fine
        val h = rows * fine
        textures[0] = store(GLES31.GL_DEPTH_COMPONENT32F, w, h)
        textures[1] = store(GLES31.GL_RGBA16F, w, h)
        textures[2] = store(GLES31.GL_RGBA16F, w, h)
        textures[3] = store(GLES31.GL_R32F, w, h)
        textures[4] = store(GLES31.GL_R32UI, w, h)
        textures[5] = store(GLES31.GL_R32UI, columns, rows)
        GLES31.glBindFramebuffer(GLES31.GL_FRAMEBUFFER, target)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_DEPTH_ATTACHMENT, GLES31.GL_TEXTURE_2D, depth, 0)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_COLOR_ATTACHMENT0, GLES31.GL_TEXTURE_2D, light, 0)
        GLES31.glFramebufferTexture2D(GLES31.GL_FRAMEBUFFER, GLES31.GL_COLOR_ATTACHMENT1, GLES31.GL_TEXTURE_2D, kind, 0)
        GLES31.glDrawBuffers(2, intArrayOf(GLES31.GL_COLOR_ATTACHMENT0, GLES31.GL_COLOR_ATTACHMENT1), 0)
        if (GLES31.glCheckFramebufferStatus(GLES31.GL_FRAMEBUFFER) != GLES31.GL_FRAMEBUFFER_COMPLETE) return false
        this.columns = columns
        this.rows = rows
        this.fine = fine
        return true
    }

    /** Makes room for so many corners. */
    fun fitCorners(count: Int) {
        if (cornersFor >= count) return
        cornersFor = count
        for (each in intArrayOf(spread, corners, looks)) {
            GLES31.glBindBuffer(GLES31.GL_SHADER_STORAGE_BUFFER, each)
            GLES31.glBufferData(GLES31.GL_SHADER_STORAGE_BUFFER, count * 16, null, GLES31.GL_DYNAMIC_COPY)
        }
    }

    private companion object {
        const val TEXTURES = 6
    }
}
