package com.sleetweather.core.shaders.gpu

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES31
import android.util.Log
import android.view.Surface

/**
 * The GPU for one thread of its own, apart from the app's renderer, which goes on beside it. It asks for what Android and the
 * driver report and for no model: where any of it is missing there is none, and whoever wanted it paints with Kotlin.
 */
internal class Gl private constructor(private val display: EGLDisplay, private val config: EGLConfig, private val context: EGLContext, private val nowhere: EGLSurface) : AutoCloseable {
    /** False once it is closed: what was made in it is gone with it, and its numbers may be those of others now. */
    var isOpen = true
        private set

    /** A window that is drawn into, or null if there is no way to. */
    fun windowOn(surface: Surface): EGLSurface? =
        EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0).takeIf { it != null && it != EGL14.EGL_NO_SURFACE }

    /** Draws into [window] from now on, and with null only into textures. */
    fun goTo(window: EGLSurface?): Boolean = EGL14.eglMakeCurrent(display, window ?: nowhere, window ?: nowhere, context)

    /** Hands over what has been drawn into [window], as soon as the GPU is done with it. */
    fun show(window: EGLSurface): Boolean = EGL14.eglSwapBuffers(display, window)

    fun close(window: EGLSurface) {
        if (isOpen) goTo(null)
        EGL14.eglDestroySurface(display, window)
    }

    override fun close() {
        if (!isOpen) return
        isOpen = false
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, nowhere)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    companion object {
        private const val ES3 = 0x40
        private const val MAJOR = 0x3098
        private const val MINOR = 0x30FB

        /** A context with compute programs and targets of half floats, current on this thread, or null. */
        fun open(): Gl? {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, version, 0, version, 1)) return null
            val wants = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, ES3, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val many = IntArray(1)
            if (!EGL14.eglChooseConfig(display, wants, 0, configs, 0, 1, many, 0) || many[0] == 0) return null
            val config = configs[0] ?: return null
            val context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(MAJOR, 3, MINOR, 1, EGL14.EGL_NONE), 0)
            if (context == null || context == EGL14.EGL_NO_CONTEXT) return null
            val nowhere = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            val gl = Gl(display, config, context, nowhere)
            val extensions = if (gl.goTo(null)) GLES31.glGetString(GLES31.GL_EXTENSIONS).orEmpty() else ""
            if ("GL_EXT_color_buffer_half_float" in extensions || "GL_EXT_color_buffer_float" in extensions) return gl
            gl.close()
            return null
        }
    }
}

/** A program and where its uniforms are. Throws if the driver cannot make it. */
internal class GlProgram private constructor(private val id: Int) {
    private val places = HashMap<String, Int>()

    fun use() = GLES31.glUseProgram(id)

    fun at(name: String): Int = places.getOrPut(name) { GLES31.glGetUniformLocation(id, name) }

    fun number(name: String, x: Int) = GLES31.glUniform1i(at(name), x)
    fun number(name: String, x: Float) = GLES31.glUniform1f(at(name), x)
    fun pair(name: String, x: Int, y: Int) = GLES31.glUniform2i(at(name), x, y)
    fun pair(name: String, x: Float, y: Float) = GLES31.glUniform2f(at(name), x, y)
    fun three(name: String, x: Float, y: Float, z: Float) = GLES31.glUniform3f(at(name), x, y, z)
    fun four(name: String, x: Float, y: Float, z: Float, w: Float) = GLES31.glUniform4f(at(name), x, y, z, w)

    fun texture(name: String, unit: Int, texture: Int) {
        GLES31.glActiveTexture(GLES31.GL_TEXTURE0 + unit)
        GLES31.glBindTexture(GLES31.GL_TEXTURE_2D, texture)
        GLES31.glUniform1i(at(name), unit)
    }

    companion object {
        fun compute(source: String) = GlProgram(link(GLES31.GL_COMPUTE_SHADER to source))

        fun drawing(vertex: String, fragment: String) = GlProgram(link(GLES31.GL_VERTEX_SHADER to vertex, GLES31.GL_FRAGMENT_SHADER to fragment))

        private fun link(vararg parts: Pair<Int, String>): Int {
            val program = GLES31.glCreateProgram()
            val state = IntArray(1)
            for ((kind, source) in parts) {
                val shader = GLES31.glCreateShader(kind)
                GLES31.glShaderSource(shader, source)
                GLES31.glCompileShader(shader)
                GLES31.glGetShaderiv(shader, GLES31.GL_COMPILE_STATUS, state, 0)
                if (state[0] == 0) {
                    val why = GLES31.glGetShaderInfoLog(shader)
                    Log.w("Sleet", "The GPU cannot make a program: $why")
                    error("$why")
                }
                GLES31.glAttachShader(program, shader)
                GLES31.glDeleteShader(shader)
            }
            GLES31.glLinkProgram(program)
            GLES31.glGetProgramiv(program, GLES31.GL_LINK_STATUS, state, 0)
            if (state[0] == 0) {
                val why = GLES31.glGetProgramInfoLog(program)
                Log.w("Sleet", "The GPU cannot make a program: $why")
                error("$why")
            }
            return program
        }
    }
}
