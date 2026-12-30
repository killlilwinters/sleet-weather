package com.sleetweather.app.wallpaper

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * The pictures of a sea in a file: half a byte for each cell, since a sea has some twelve colors and one more for the
 * sky. They are read where they lie, so a film of any size takes no memory of the app, and Android may drop its pages
 * and even the file: then the film is made again.
 *
 * It is written picture by picture and says how many there are, so whoever was stopped goes on from there.
 */
internal class SeaReel private constructor(private val file: RandomAccessFile, private val pages: ByteBuffer) : Closeable {
    /** What it shows, see [SeaKey]. */
    val key: Int = pages.getInt(KEY_AT)
    val columns: Int = pages.getInt(COLUMNS_AT)

    /** From the highest wave down to the foot of the screen. */
    val rows: Int = pages.getInt(ROWS_AT)
    val pictures: Int = pages.getInt(PICTURES_AT)
    private val colors = IntArray(COLORS)

    /** Writes picture [i] into [to], one ARGB color for each cell and 0 where the sky is seen. */
    fun read(i: Int, to: IntArray) {
        for (k in colors.indices) colors[k] = pages.getInt(COLORS_AT + k * 4)
        var at = HEAD + i.mod(pictures) * bytesOf(columns, rows)
        val cells = columns * rows
        var k = 0
        while (k < cells) {
            val two = pages.get(at++).toInt()
            to[k++] = colors[two and 0xF]
            if (k < cells) to[k++] = colors[two ushr 4 and 0xF]
        }
    }

    override fun close() = file.close()

    /** Adds picture after picture to a new or unfinished film. */
    class Maker private constructor(private val file: RandomAccessFile, private val columns: Int, private val rows: Int) : Closeable {
        private val colors = IntArray(COLORS)
        private var known = 1
        private val packed = ByteArray(bytesOf(columns, rows))
        var pictures = 0
            private set

        /** The [cells] of [row] and all below it. */
        fun add(cells: IntArray, row: Int) {
            val from = row * columns
            val count = columns * rows
            packed.fill(0)
            for (k in 0 until count) {
                val number = numberOf(cells[from + k])
                packed[k ushr 1] = (packed[k ushr 1].toInt() or (number shl (k and 1) * 4)).toByte()
            }
            file.seek(HEAD + pictures.toLong() * packed.size)
            file.write(packed)
            file.seek(COLORS_AT.toLong())
            file.write(ByteBuffer.allocate(COLORS * 4).apply { colors.forEach(::putInt) }.array())
            // Last of all, so that a picture counts only once it is there
            file.seek(PICTURES_AT.toLong())
            file.writeInt(++pictures)
        }

        private fun numberOf(color: Int): Int {
            if (color == 0) return 0
            for (i in 1 until known) if (colors[i] == color) return i
            if (known < COLORS) {
                colors[known] = color
                return known++
            }
            // Cannot happen with the sea as it is. One of its other tones is better than none
            return (1 until COLORS).minBy { i -> CHANNELS.sumOf { (colors[i] ushr it and 0xFF).minus(color ushr it and 0xFF).let { d -> d * d } } }
        }

        override fun close() = file.close()

        companion object {
            /** Goes on with [file] if that is an unfinished film of [key], and otherwise begins it anew. */
            fun open(file: File, key: Int, columns: Int, rows: Int): Maker {
                val begun = runCatching { SeaReel.open(file) }.getOrNull()
                val goesOn = begun != null && begun.key == key && begun.columns == columns && begun.rows == rows
                begun?.close()
                if (!goesOn) file.delete()
                file.parentFile?.mkdirs()
                val access = RandomAccessFile(file, "rw")
                val maker = Maker(access, columns, rows)
                if (goesOn && begun != null) {
                    maker.pictures = begun.pictures
                    for (k in 1 until COLORS) begun.pages.getInt(COLORS_AT + k * 4).takeIf { it != 0 }?.let { maker.colors[maker.known++] = it }
                } else {
                    access.write(ByteBuffer.allocate(HEAD).putInt(MAGIC).putInt(key).putInt(columns).putInt(rows).putInt(0).array())
                }
                return maker
            }
        }
    }

    companion object {
        private const val MAGIC = 0x53454131
        private const val KEY_AT = 4
        private const val COLUMNS_AT = 8
        private const val ROWS_AT = 12
        private const val PICTURES_AT = 16
        private const val COLORS_AT = 20
        private const val COLORS = 16
        private const val HEAD = COLORS_AT + COLORS * 4
        private val CHANNELS = intArrayOf(0, 8, 16)

        private fun bytesOf(columns: Int, rows: Int) = (columns * rows + 1) / 2

        /** The film in [file], or null if there is none with a single picture that can be trusted. */
        fun open(file: File): SeaReel? {
            if (!file.isFile) return null
            val access = try {
                RandomAccessFile(file, "r")
            } catch (_: IOException) {
                return null
            }
            val reel = runCatching {
                val pages = access.channel.map(FileChannel.MapMode.READ_ONLY, 0, access.length())
                SeaReel(access, pages).takeIf {
                    pages.getInt(0) == MAGIC && it.columns in 1..MOST_CELLS && it.rows in 1..MOST_CELLS && it.pictures > 0 &&
                        access.length() >= HEAD + it.pictures.toLong() * bytesOf(it.columns, it.rows)
                }
            }.getOrNull()
            if (reel == null) access.close()
            return reel
        }

        private const val MOST_CELLS = 10_000
    }
}
