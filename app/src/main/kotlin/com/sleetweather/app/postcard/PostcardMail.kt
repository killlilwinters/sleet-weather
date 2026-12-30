package com.sleetweather.app.postcard

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.scale
import java.io.File
import java.io.IOException
import kotlin.random.Random

/**
 * Hands a finished card over to Android's share sheet. Nothing leaves the phone before the user has picked
 * an app there, and that app can read this one file and no other.
 *
 * Neither the file nor its name says where the card is from: a bitmap knows of no place, and all cards are
 * called the same.
 */
internal class PostcardMail(private val context: Context) {
    private val tray = PostcardTray(File(context.cacheDir, FOLDER))

    /** Writes [picture] at the size it is sent in. Not on the main thread. */
    @Throws(IOException::class)
    fun write(picture: PostcardPicture, scale: Int): Uri {
        val file = tray.next(PICTURE)
        val card = picture.bitmap
        // Whole cells, so nothing is blurred
        val large = card.scale(card.width * scale, card.height * scale, filter = false)
        try {
            file.outputStream().use { if (!large.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("No PNG") }
        } finally {
            large.recycle()
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.postcards", file)
    }

    /** Writes [movie] as a video. Takes some seconds, and not on the main thread. */
    @Throws(IOException::class)
    fun write(movie: PostcardMovie, scale: Int): Uri {
        val file = tray.next(VIDEO)
        PostcardVideo.write(movie.pictures, PostcardFilm.FPS, scale, file)
        return FileProvider.getUriForFile(context, "${context.packageName}.postcards", file)
    }

    /** Throws away what was sent long ago. Not on the main thread. */
    fun tidy() = tray.tidy()

    companion object {
        /** As in `res/xml/postcard_paths.xml`. */
        private const val FOLDER = "postcards"
        private const val PICTURE = "postcard.png"
        private const val VIDEO = "postcard.mp4"
        const val IMAGE = "image/png"
        const val FILM = "video/mp4"

        /** [label] is what Android calls it, for example on the clipboard. */
        fun send(context: Context, uri: Uri, mimeType: String, label: String): Boolean {
            val send = Intent(Intent.ACTION_SEND)
                .setType(mimeType)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            send.clipData = ClipData.newUri(context.contentResolver, label, uri)
            return runCatching { context.startActivity(Intent.createChooser(send, null)) }.isSuccess
        }
    }
}

/**
 * The folder for cards on their way out, each in one of its own, so that all can have the same name. The app
 * that was given a card may read it later, once somebody has written a line to it, so they stay a day.
 */
internal class PostcardTray(private val folder: File, private val nowMs: () -> Long = System::currentTimeMillis) {
    /** A file that is not there yet, called [name]. */
    @Throws(IOException::class)
    fun next(name: String): File {
        tidy()
        val place = File(folder, Random.nextLong().toULong().toString(36))
        if (!place.mkdirs()) throw IOException("No room for a postcard")
        return File(place, name)
    }

    fun tidy() {
        val cards = folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        cards.filterIndexed { at, card -> at >= MOST || nowMs() - card.lastModified() > KEPT_MS }.forEach { it.deleteRecursively() }
    }

    companion object {
        const val KEPT_MS = 24 * 60 * 60 * 1000L
        const val MOST = 12
    }
}
