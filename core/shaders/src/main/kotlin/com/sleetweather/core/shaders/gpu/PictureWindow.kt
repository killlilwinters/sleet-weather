package com.sleetweather.core.shaders.gpu

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Process

/**
 * The pictures of one tree or wardrobe that the GPU paints, one after the other, each of [columns] x [rows] cells. They stay in its memory, and the app's renderer reads
 * them there. Whoever shows one says by its number that it is [taken], so that no picture is painted over while it is on the screen.
 *
 * Android hands a picture over only once the GPU is done with it, and whoever asks for it waits for so long. That is a
 * thread which does nothing else, or what is painted would stand still meanwhile.
 */
internal class PictureWindow private constructor(private val gl: Gl, val columns: Int, val rows: Int, private val reader: ImageReader, val window: EGLSurface, private val waiting: Handler) : AutoCloseable {
    private val images = ArrayDeque<Pair<Int, Image>>()
    private var number = 0
    private var given = 0

    /** The number of the newest picture that has come to the screen. */
    @Volatile
    var taken = 0

    /** False while the screen and the GPU still have all there are. */
    fun hasRoom(): Boolean = synchronized(images) {
        while (images.isNotEmpty() && images.first().first <= taken - LEAVES_AFTER) {
            images.removeFirst().second.close()
            given--
        }
        given < MOST
    }

    /** Hands over what was drawn to [take], with its number, as soon as it is done, and nothing if it got lost. On the waiting thread. */
    fun show(take: (Bitmap?, Int) -> Unit): Boolean {
        if (!gl.show(window)) return false
        val n = ++number
        synchronized(images) { given++ }
        waiting.post { take(receive(n), n) }
        return true
    }

    private fun receive(n: Int): Bitmap? {
        val image = reader.acquireNextImage()
        val bitmap = image?.hardwareBuffer?.use { Bitmap.wrapHardwareBuffer(it, null) }
        synchronized(images) {
            if (bitmap != null) images.addLast(n to image) else {
                image?.close()
                given--
            }
        }
        return bitmap
    }

    override fun close() {
        gl.close(window)
        // After those that are still awaited
        waiting.post {
            images.forEach { it.second.close() }
            images.clear()
            reader.close()
        }
    }

    companion object {
        /** One is on the screen, two have left it and may still be read, and three are on their way. */
        private const val MOST = 6
        private const val LEAVES_AFTER = 3
        private const val USAGE = HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE

        /** One for the trees and one for the clothes, so that neither waits for the other. */
        private val waiting = HashMap<String, Handler>()

        private fun waitingFor(what: String): Handler = synchronized(waiting) {
            waiting.getOrPut(what) { Handler(HandlerThread("$what pictures", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper) }
        }

        /** [what] is painted, for the name of the thread that waits. */
        fun open(gl: Gl, what: String, columns: Int, rows: Int): PictureWindow? {
            val reader = ImageReader.newInstance(columns, rows, PixelFormat.RGBA_8888, MOST + 1, USAGE)
            val window = gl.windowOn(reader.surface)
            if (window == null) {
                reader.close()
                return null
            }
            return PictureWindow(gl, columns, rows, reader, window, waitingFor(what))
        }
    }
}
