package com.sleetweather.core.shaders

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import com.sleetweather.core.shaders.windtree.Gl

/**
 * The pictures of one tree that the GPU paints, one after the other. They stay in its memory, and the app's renderer reads
 * them there. Whoever shows one says by its number that it is [taken], so that no picture is painted over while it is on the screen.
 *
 * Android hands a picture over only once the GPU is done with it, and whoever asks for it waits for so long. That is a
 * thread which does nothing else, or the tree would stand still meanwhile.
 */
internal class TreeWindow private constructor(private val gl: Gl, val side: Int, val rows: Int, private val reader: ImageReader, val window: EGLSurface) : AutoCloseable {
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
        private val waiting by lazy { Handler(HandlerThread("tree pictures", Process.THREAD_PRIORITY_DISPLAY).apply { start() }.looper) }

        fun open(gl: Gl, side: Int, rows: Int = side): TreeWindow? {
            val reader = ImageReader.newInstance(side, rows, PixelFormat.RGBA_8888, MOST + 1, USAGE)
            val window = gl.windowOn(reader.surface)
            if (window == null) {
                reader.close()
                return null
            }
            return TreeWindow(gl, side, rows, reader, window)
        }
    }
}
