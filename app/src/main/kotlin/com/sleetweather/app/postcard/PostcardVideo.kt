package com.sleetweather.app.postcard

import android.graphics.Bitmap
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException

/**
 * Writes the pictures of a film as an MP4 that everything can play, with the phone's own encoder. It has no
 * sound, and it says nothing of a place: `MediaMuxer` only writes one if it is told.
 */
internal object PostcardVideo {
    private const val TYPE = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val WAIT_US = 10_000L

    /** Hard edges and dither need more than a filmed picture, or they get blurred. */
    private const val BITS_PER_PIXEL = 0.5f

    /** An encoder that has said nothing for so long is not going to. */
    private const val PATIENCE_MS = 10_000L

    /** @param scale pixels to a cell, or fewer where the phone's encoder takes no picture that large. */
    @Throws(IOException::class)
    fun write(pictures: List<Bitmap>, fps: Float, scale: Int, file: File) {
        val columns = pictures.first().width
        val rows = pictures.first().height
        // Even, so that colors, which video has at half the size, have the edges of the cells as well
        val sizes = generateSequence(scale) { it - 2 }.takeWhile { it >= 2 }.map { it to formatOf(columns * it, rows * it, fps) }
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val (taken, name) = sizes.firstNotNullOfOrNull { size -> codecs.findEncoderForFormat(size.second)?.let { size to it } }
            ?: throw IOException("No encoder")
        val (cell, format) = taken
        val codec = MediaCodec.createByCodecName(name)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                encode(codec, muxer, pictures, fps, cell)
            } finally {
                muxer.release()
            }
        } catch (e: IllegalStateException) {
            // Which is what a codec's own errors are
            throw IOException(e)
        } finally {
            codec.release()
        }
    }

    private fun formatOf(width: Int, height: Int, fps: Float) = MediaFormat.createVideoFormat(TYPE, width, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, (width * height * fps * BITS_PER_PIXEL).toInt())
        setInteger(MediaFormat.KEY_FRAME_RATE, fps.toInt())
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
        setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
        setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
    }

    private fun encode(codec: MediaCodec, muxer: MediaMuxer, pictures: List<Bitmap>, fps: Float, cell: Int) {
        val writer = CellWriter(pictures.first().width, pictures.first().height, cell)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var next = 0
        var heard = System.currentTimeMillis()
        while (true) {
            if (next <= pictures.size) {
                val at = codec.dequeueInputBuffer(WAIT_US)
                if (at >= 0) {
                    val timeUs = (next * 1_000_000L / fps).toLong()
                    if (next < pictures.size) {
                        writer.write(pictures[next], checkNotNull(codec.getInputImage(at)))
                        codec.queueInputBuffer(at, 0, writer.bytes, timeUs, 0)
                    } else {
                        codec.queueInputBuffer(at, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                    next++
                    heard = System.currentTimeMillis()
                }
            }
            val out = codec.dequeueOutputBuffer(info, if (next > pictures.size) WAIT_US else 0L)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
            } else if (out >= 0) {
                heard = System.currentTimeMillis()
                // The first bytes only describe the video, and the track has them already
                val isPicture = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0
                if (isPicture) muxer.writeSampleData(track, checkNotNull(codec.getOutputBuffer(out)), info)
                codec.releaseOutputBuffer(out, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            if (System.currentTimeMillis() - heard > PATIENCE_MS) throw IOException("The encoder is silent")
        }
        muxer.stop()
        codec.stop()
    }

    /** Lays pictures of [columns] by [rows] cells into the encoder's own, [cell] pixels for each of them. */
    private class CellWriter(private val columns: Int, private val rows: Int, private val cell: Int) {
        private val cells = IntArray(columns * rows)
        private val line = ByteArray(columns * cell)
        val bytes = columns * cell * rows * cell * 3 / 2

        fun write(picture: Bitmap, image: Image) {
            picture.getPixels(cells, 0, columns, 0, 0, columns, rows)
            val (light, blue, red) = image.planes
            for (y in 0 until rows) {
                for (x in 0 until columns) line.fill(luma(cells[y * columns + x]), x * cell, (x + 1) * cell)
                for (i in 0 until cell) {
                    light.buffer.position((y * cell + i) * light.rowStride)
                    light.buffer.put(line)
                }
                chroma(blue, y, ::chromaBlue)
                chroma(red, y, ::chromaRed)
            }
        }

        private inline fun chroma(plane: Image.Plane, y: Int, of: (Int) -> Byte) {
            val half = cell / 2
            val buffer = plane.buffer
            for (x in 0 until columns) {
                val value = of(cells[y * columns + x])
                for (row in 0 until half) for (column in 0 until half) {
                    buffer.put((y * half + row) * plane.rowStride + (x * half + column) * plane.pixelStride, value)
                }
            }
        }
    }

    // BT.709 in the range that video has, 16 to 235 for light and 16 to 240 for color

    internal fun luma(argb: Int): Byte = (16.5f + (0.2126f * red(argb) + 0.7152f * green(argb) + 0.0722f * blue(argb)) * 219f / 255f).toInt().toByte()

    internal fun chromaBlue(argb: Int): Byte =
        (128.5f + (-0.2126f * red(argb) - 0.7152f * green(argb) + 0.9278f * blue(argb)) / 1.8556f * 224f / 255f).toInt().toByte()

    internal fun chromaRed(argb: Int): Byte =
        (128.5f + (0.7874f * red(argb) - 0.7152f * green(argb) - 0.0722f * blue(argb)) / 1.5748f * 224f / 255f).toInt().toByte()

    private fun red(argb: Int) = argb ushr 16 and 0xFF
    private fun green(argb: Int) = argb ushr 8 and 0xFF
    private fun blue(argb: Int) = argb and 0xFF
}
