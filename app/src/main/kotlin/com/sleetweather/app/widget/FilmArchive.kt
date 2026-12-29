package com.sleetweather.app.widget

import android.content.Context
import android.util.Log
import com.sleetweather.core.model.SkyPlace
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.CRC32

/**
 * The film of each widget on disk. Android forgets what widgets show when the phone starts and when the app
 * is updated, and with this they move again at once. All of it is in the cache, as it can be made again from
 * what is stored: Android or the user may empty that at any moment, and a widget without its film then says
 * that it is being made.
 */
internal class FilmArchive(private val folder: File) {
    constructor(context: Context) : this(File(context.cacheDir, "widget_films"))

    private fun file(widgetId: Int) = File(folder, "$widgetId$FILM")

    fun has(widgetId: Int): Boolean = file(widgetId).isFile

    /** Null if there is none. One that is broken or written by another version is thrown away. */
    fun read(widgetId: Int): FilmRoll? {
        val file = file(widgetId)
        if (!file.isFile) return null
        return runCatching { decode(file.readBytes()) }.getOrElse {
            tell("Film of widget $widgetId cannot be read", it)
            file.delete()
            null
        }
    }

    /** Keeps [roll] in place of what the widget had. [placed] are the widgets there are: nobody needs the films of others. */
    fun write(widgetId: Int, roll: FilmRoll, placed: Set<Int>) {
        runCatching {
            val bytes = encode(roll)
            tidy(placed + widgetId)
            if (bytes.size > MOST_BYTES) throw IOException("${bytes.size} bytes are too many")
            folder.mkdirs()
            val new = File(folder, "$widgetId$NEW")
            FileOutputStream(new).use {
                it.write(bytes)
                // Or a phone that goes off now might keep the name and lose what is in it
                it.fd.sync()
            }
            if (!new.renameTo(file(widgetId))) throw IOException("not renamed")
            dropParts(widgetId)
            makeRoom(widgetId)
        }.onFailure {
            tell("Film of widget $widgetId not kept", it)
            delete(widgetId)
        }
    }

    fun delete(widgetId: Int) {
        file(widgetId).delete()
        File(folder, "$widgetId$NEW").delete()
        dropParts(widgetId)
    }

    /**
     * What there is of a film that is being made for a widget. The [key] tells it from others, and is in the
     * name too: whoever still works on another film for a moment does not write into this one. [seenFrom] is
     * whose stars it gets if nothing has been made of it.
     */
    fun part(widgetId: Int, key: Int, seenFrom: SkyPlace? = null): FilmPart {
        folder.mkdirs()
        return FilmPart(partFile(widgetId, key), key, seenFrom ?: SkyPlace.NOWHERE)
    }

    /** Throws away what was begun for a widget and is no longer wanted. */
    fun dropPartsBut(widgetId: Int, keys: List<Int>) {
        val wanted = keys.map { partFile(widgetId, it) }
        files().filter { it.name.startsWith("$widgetId-") && it !in wanted }.forEach(File::delete)
    }

    private fun partFile(widgetId: Int, key: Int) = File(folder, "$widgetId-${Integer.toHexString(key)}$PART")

    private fun dropParts(widgetId: Int) = dropPartsBut(widgetId, emptyList())

    private fun files(): List<File> = folder.listFiles().orEmpty().toList()

    private fun tidy(placed: Set<Int>) = files().filter { file ->
        file.name.takeWhile { it.isDigit() }.toIntOrNull() !in placed
    }.forEach(File::delete)

    /** The films that were made longest ago go first, and the one just made never. */
    private fun makeRoom(widgetId: Int) {
        val all = files().sortedBy { it.lastModified() }.toMutableList()
        while (all.sumOf { it.length() } > MOST_BYTES) {
            val oldest = all.firstOrNull { it != file(widgetId) } ?: return
            oldest.delete()
            all -= oldest
        }
    }

    companion object {
        private const val FILM = ".film"
        private const val NEW = ".new"
        private const val PART = ".part"

        /** For all widgets together. A film takes half a megabyte, at the finest pixels two. */
        const val MOST_BYTES = 24 * 1024 * 1024

        /** "SPRK" and the version of the format: to be raised when that changes. */
        private const val FORMAT = 0x5350524B_00000001L

        /** No picture of a widget is larger. Whatever says so is broken. */
        private const val MOST_PICTURE = 4 * 1024 * 1024
        private const val MOST_IN_LIST = 200

        private fun tell(what: String, why: Throwable) = runCatching { Log.w("PixelWidgets", what, why) }

        fun encode(roll: FilmRoll): ByteArray {
            val body = ByteArrayOutputStream()
            DataOutputStream(body).run {
                writeLong(FORMAT)
                writeInt(roll.look)
                writeInt(roll.content)
                writeBoolean(roll.isTinted)
                writeUTF(roll.description)
                list(roll.reels) { reel ->
                    list(reel.edges) {
                        size(it.size)
                        intArrayOf(it.film, it.left, it.top, it.right, it.bottom).forEach(::writeInt)
                        picture(it.ground)
                        picture(it.content)
                        maybe(it.light)
                    }
                    list(reel.frames) { frame -> list(frame) { picture(it) } }
                }
                list(roll.stills) {
                    size(it.size)
                    picture(it.ground)
                    maybe(it.content)
                }
                writeLong(sumOf(body.toByteArray()))
            }
            return body.toByteArray()
        }

        fun decode(bytes: ByteArray): FilmRoll {
            val end = bytes.size - Long.SIZE_BYTES
            if (end <= 0) throw IOException("cut off")
            val input = DataInputStream(ByteArrayInputStream(bytes))
            if (input.readLong() != FORMAT) throw IOException("another format")
            if (DataInputStream(ByteArrayInputStream(bytes, end, Long.SIZE_BYTES)).readLong() != sumOf(bytes, end)) throw IOException("broken")
            return input.run {
                FilmRoll(
                    look = readInt(),
                    content = readInt(),
                    isTinted = readBoolean(),
                    description = readUTF(),
                    reels = list {
                        val edges = list { FilmEdge(size(), readInt(), readInt(), readInt(), readInt(), readInt(), picture(), picture(), maybe()) }
                        val frames = list { list { picture() } }
                        if (frames.size != SeaWindow.FRAMES || frames.any { frame -> edges.any { it.film !in frame.indices } }) throw IOException("incomplete")
                        FilmReel(edges, frames)
                    },
                    stills = list { StillSize(size(), picture(), maybe()) }
                )
            }
        }

        fun sumOf(bytes: ByteArray, size: Int = bytes.size): Long = CRC32().apply { update(bytes, 0, size) }.value

        private fun DataOutputStream.size(size: WidgetDp) {
            writeFloat(size.width)
            writeFloat(size.height)
        }

        private fun DataInputStream.size() = WidgetDp(readFloat(), readFloat())

        fun DataOutputStream.picture(bytes: ByteArray) {
            writeInt(bytes.size)
            write(bytes)
        }

        fun DataInputStream.picture(): ByteArray {
            val size = readInt()
            if (size !in 0..MOST_PICTURE) throw IOException("$size bytes for a picture")
            return ByteArray(size).also(::readFully)
        }

        private fun DataOutputStream.maybe(bytes: ByteArray?) {
            writeBoolean(bytes != null)
            if (bytes != null) picture(bytes)
        }

        private fun DataInputStream.maybe(): ByteArray? = if (readBoolean()) picture() else null

        private inline fun <T> DataOutputStream.list(all: List<T>, write: (T) -> Unit) {
            writeInt(all.size)
            all.forEach(write)
        }

        private inline fun <T> DataInputStream.list(read: () -> T): List<T> {
            val size = readInt()
            if (size !in 0..MOST_IN_LIST) throw IOException("$size in a list")
            return List(size) { read() }
        }
    }
}

/**
 * The pictures of a film as far as it has come, written one after another. Android may end the app at any
 * moment, most of all right after the phone's start, and the next one to work on the film begins where this
 * one ended. A picture that was only half written counts as not there.
 */
internal class FilmPart(private val file: File, private val key: Int, seenFrom: SkyPlace) {
    /** Those there are already. */
    val frames: List<List<ByteArray>>

    /**
     * Whose stars the film has: those of the moment when it was begun. Hours may lie between two runs of the
     * app, and all pictures of a film, and the ground behind it, must have one sky.
     */
    val seenFrom: SkyPlace
    private var isBroken = false

    init {
        val found = ArrayList<List<ByteArray>>()
        var end = 0L
        var begunWith: SkyPlace? = null
        runCatching {
            val bytes = if (file.isFile) file.readBytes() else ByteArray(0)
            val input = DataInputStream(ByteArrayInputStream(bytes))
            if (bytes.isNotEmpty() && input.readLong() == FORMAT && input.readInt() == key) {
                val sky = SkyPlace(input.readFloat(), input.readFloat(), input.readLong())
                end = (bytes.size - input.available()).toLong()
                begunWith = sky
                while (input.available() > 0 && found.size < SeaWindow.FRAMES) with(FilmArchive) {
                    val body = input.picture()
                    if (input.readLong() != sumOf(body)) return@runCatching
                    val frame = DataInputStream(ByteArrayInputStream(body))
                    // Of two who have worked on it, one may have begun later
                    if (frame.readInt() != found.size) return@runCatching
                    found += List(frame.readInt()) { frame.picture() }
                    end = (bytes.size - input.available()).toLong()
                }
            }
        }
        frames = found
        val stars = begunWith ?: seenFrom
        this.seenFrom = stars
        runCatching {
            if (end == 0L) file.writeBytes(ByteArrayOutputStream().also { out ->
                DataOutputStream(out).run {
                    writeLong(FORMAT)
                    writeInt(key)
                    writeFloat(stars.latitude)
                    writeFloat(stars.longitude)
                    writeLong(stars.epochSec)
                }
            }.toByteArray()) else FileOutputStream(file, true).use { it.channel.truncate(end) }
        }.onFailure { isBroken = true }
    }

    /** Not being able to write costs nothing but the work, should it be interrupted. [index]: which picture of the film it is. */
    fun add(index: Int, frame: List<ByteArray>) {
        // Thrown away meanwhile, with the picture that was just being painted: a file without its beginning is of no use
        if (!file.isFile) isBroken = true
        if (isBroken) return
        runCatching {
            val body = ByteArrayOutputStream()
            with(FilmArchive) {
                DataOutputStream(body).run {
                    writeInt(index)
                    writeInt(frame.size)
                    frame.forEach { picture(it) }
                }
                val whole = ByteArrayOutputStream()
                DataOutputStream(whole).run {
                    picture(body.toByteArray())
                    writeLong(sumOf(body.toByteArray()))
                }
                FileOutputStream(file, true).use { it.write(whole.toByteArray()) }
            }
        }.onFailure { isBroken = true }
    }

    private companion object {
        /** "PART" and the version of the format. */
        const val FORMAT = 0x50415254_00000002L
    }
}
