package com.sleetweather.core.shaders.gpu

import android.opengl.GLES31
import android.util.Log
import com.sleetweather.core.shaders.bayer8
import com.sleetweather.core.shaders.wardrobe.Dye
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * What everything of one kind that the GPU paints shares, such as all trees: its programs, its dyes and the textures in which a
 * picture is made. So there is one of each, however many pages are kept ready. Only for the thread that has [gl].
 */
internal abstract class Workshop(val gl: Gl) : AutoCloseable {
    private val programs = HashMap<String, GlProgram>()
    protected val dyes = ArrayList<Dye>()

    /** The 8x8 Bayer matrix. */
    val grains: Int = texture()

    init {
        GLES31.glTexImage2D(GLES31.GL_TEXTURE_2D, 0, GLES31.GL_R32F, 8, 8, 0, GLES31.GL_RED, GLES31.GL_FLOAT, floats(FloatArray(64) { bayer8(it and 7, it shr 3) }))
    }

    /** From 1 on, as 0 is nothing. */
    protected fun numberOf(dye: Dye): Int {
        val at = dyes.indexOf(dye)
        if (at >= 0) return at + 1
        dyes += dye
        return dyes.size
    }

    /** Programs are made when they are first needed, and stay. */
    fun program(name: String, make: () -> GlProgram): GlProgram = programs.getOrPut(name, make)

    fun store(format: Int, w: Int, h: Int) = texture().also { GLES31.glTexStorage2D(GLES31.GL_TEXTURE_2D, 1, format, w, h) }

    private var bytes = ByteBuffer.allocateDirect(0)

    /** Room for [count] numbers that go to the GPU at once: one for all, as each is handed over before the next one is filled. */
    fun room(count: Int): ByteBuffer {
        if (bytes.capacity() < count * 4) bytes = ByteBuffer.allocateDirect(maxOf(count * 5, LEAST_BYTES)).order(ByteOrder.nativeOrder())
        bytes.clear()
        return bytes
    }

    /** The first [count] numbers of what has been put into that room. */
    fun roomAgain(count: Int): ByteBuffer = bytes.apply { clear().limit(count * 4) }

    override fun close() = gl.close()

    companion object {
        private const val LEAST_BYTES = 1 shl 12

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

// What the painters do with textures of cells

internal fun write(unit: Int, texture: Int, format: Int) = GLES31.glBindImageTexture(unit, texture, 0, false, 0, GLES31.GL_WRITE_ONLY, format)

internal fun readAndWrite(texture: Int) = GLES31.glBindImageTexture(0, texture, 0, false, 0, GLES31.GL_READ_WRITE, GLES31.GL_R32UI)

/** In groups of 8 x 8. */
internal fun overCells(columns: Int, rows: Int) {
    GLES31.glDispatchCompute((columns + 7) / 8, (rows + 7) / 8, 1)
    settle()
}

/** Left, top, right and bottom of the cells that are worked at. */
internal fun GlProgram.tell(cells: IntArray) {
    pair("uFrom", cells[0], cells[1])
    pair("uTo", cells[2], cells[3])
}

internal fun GlProgram.over(cells: IntArray) {
    tell(cells)
    overCells(cells[2] - cells[0], cells[3] - cells[1])
}

/** What has been written so far can be read from now on. */
internal fun settle() = GLES31.glMemoryBarrier(GLES31.GL_TEXTURE_FETCH_BARRIER_BIT or GLES31.GL_SHADER_IMAGE_ACCESS_BARRIER_BIT or GLES31.GL_SHADER_STORAGE_BARRIER_BIT)

/** The workshop of a thread, or none where there is no GPU for it, or where it has failed too often. Only for that thread. */
internal class SharedWorkshop<T : Workshop>(private val what: String, private val make: (Gl) -> T) {
    private var workshop: T? = null
    private var failures = 0

    /** Made when it is first asked for. */
    fun get(): T? {
        workshop?.let { return it }
        if (failures >= MOST_FAILURES) return null
        workshop = try {
            Gl.open()?.let(make)
        } catch (e: IllegalStateException) {
            Log.w("Sleet", "No GPU for the $what", e)
            null
        }
        if (workshop == null) failures = MOST_FAILURES
        return workshop
    }

    /** All that was made with it has to begin anew. In the background Android may take the GPU away, so that is no reason to give up at once. */
    fun drop(hasFailed: Boolean = true) {
        if (hasFailed) failures++
        workshop?.close()
        workshop = null
    }

    private companion object {
        const val MOST_FAILURES = 3
    }
}
