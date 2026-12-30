package com.sleetweather.core.shaders

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import java.time.Duration

/**
 * A picture with one pixel to a cell that the GPU paints and keeps, for whoever draws on a surface without
 * Compose. A layer of the renderer would do for that, but it smooths what it enlarges, and an effect that
 * enlarges it by whole cells wants textures as large as the screen.
 */
internal class CellPicture : AutoCloseable {
    private val node = RenderNode("cells")
    private var renderer: HardwareRenderer? = null
    private var reader: ImageReader? = null
    private var columns = 0
    private var rows = 0

    // The screen may still be drawing the picture before this one
    private var shown: Image? = null
    private var before: Image? = null

    /** The picture as last [paint]ed. It stays in the memory of the GPU. */
    var bitmap: Bitmap? = null
        private set

    /** Paints it anew. False if there was no way to, and then the old one stays. */
    fun paint(columns: Int, rows: Int, draw: (Canvas) -> Unit): Boolean {
        if (columns != this.columns || rows != this.rows) {
            close()
            this.columns = columns
            this.rows = rows
        }
        val reader = reader ?: ImageReader.newInstance(columns, rows, PixelFormat.RGBA_8888, PICTURES, USAGE).also { reader = it }
        val renderer = renderer ?: HardwareRenderer().also {
            it.setName("cells")
            it.setContentRoot(node)
            it.setSurface(reader.surface)
            renderer = it
        }
        node.setPosition(0, 0, columns, rows)
        val canvas = node.beginRecording(columns, rows)
        try {
            draw(canvas)
        } finally {
            node.endRecording()
        }
        val result = renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
        if (result and LOST != 0) {
            // The GPU has dropped everything, as it may in the background. The next one begins anew
            letGo()
            return false
        }
        val image = reader.acquireLatestImage() ?: return false
        image.fence.await(LONGEST_WAIT)
        val picture = image.hardwareBuffer?.use { Bitmap.wrapHardwareBuffer(it, null) }
        if (picture == null) {
            image.close()
            return false
        }
        before?.close()
        before = shown
        shown = image
        bitmap = picture
        return true
    }

    private fun letGo() {
        renderer?.destroy()
        renderer = null
        before?.close()
        before = null
        shown?.close()
        shown = null
        reader?.close()
        reader = null
    }

    override fun close() {
        letGo()
        node.discardDisplayList()
        bitmap = null
        columns = 0
        rows = 0
    }

    private companion object {
        /** One on the screen, one that is leaving it, one being painted, and one that is waited for. */
        const val PICTURES = 4
        const val USAGE = HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
        const val LOST = HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND or HardwareRenderer.SYNC_CONTEXT_IS_STOPPED
        val LONGEST_WAIT: Duration = Duration.ofMillis(100)
    }
}
