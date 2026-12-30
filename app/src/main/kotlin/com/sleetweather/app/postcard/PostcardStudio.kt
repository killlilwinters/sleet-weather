package com.sleetweather.app.postcard

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Which card it is that somebody looks at, and sends. */
internal data class PostcardKind(val style: PostcardStyle, val shape: PostcardShape, val isPlaceHidden: Boolean)

/** A finished card, one pixel to a cell. The preview shows this bitmap, and this bitmap is sent. */
internal class PostcardPicture(val bitmap: Bitmap, val name: String?, val temp: String, val condition: String) {
    val image: ImageBitmap = bitmap.asImageBitmap()
}

/** The same card moving: all pictures of the loop. The preview plays them, and they become the video that is sent. */
internal class PostcardMovie(val kind: PostcardKind, val pictures: List<Bitmap>) {
    val images: List<ImageBitmap> = pictures.map { it.asImageBitmap() }
}

/**
 * Makes the cards of one forecast, each of them once and none on the main thread. What is on them is what
 * was known as the sheet opened: a card does not change while somebody looks at it.
 *
 * @param contentOf what they say, with the place or without.
 * @param scope as long as the sheet is open.
 */
@Stable
internal class PostcardStudio(
    private val scope: CoroutineScope,
    private val contentOf: (isPlaceHidden: Boolean) -> PostcardContent,
    makeType: () -> PostcardType
) {
    private val type by lazy(makeType)
    private val shown by lazy { contentOf(false) }
    private val hidden by lazy { contentOf(true) }
    private val made = mutableStateMapOf<PostcardKind, PostcardPicture>()
    private val making = HashMap<PostcardKind, Deferred<PostcardPicture>>()

    /** Null as long as it is not made. */
    fun pictureOf(kind: PostcardKind): PostcardPicture? = made[kind]

    /** Only from the main thread. */
    suspend fun make(kind: PostcardKind): PostcardPicture {
        val picture = making.getOrPut(kind) { scope.async(Painters) { paint(kind) } }.await()
        made[kind] = picture
        return picture
    }

    /** The film that was made last. There is only one, as it takes some 30 MB. */
    var movie by mutableStateOf<PostcardMovie?>(null)
        private set

    fun movieOf(kind: PostcardKind): PostcardMovie? = movie?.takeIf { it.kind == kind }

    /** Makes the film of [kind], a step on each of a few threads. Whoever asks for another one cancels this. */
    suspend fun film(kind: PostcardKind): PostcardMovie {
        movieOf(kind)?.let { return it }
        movie = null
        val pictures = withContext(Filming) {
            val film = designOf(kind).film()
            (0 until PostcardFilm.STEPS).map { step ->
                async {
                    ensureActive()
                    film.pictures(step).map(::bitmapOf)
                }
            }.awaitAll().flatten()
        }
        return PostcardMovie(kind, pictures).also { movie = it }
    }

    private fun contentFor(kind: PostcardKind) = if (kind.isPlaceHidden) hidden else shown
    private fun designOf(kind: PostcardKind) = PostcardDesign.of(kind.style, contentFor(kind), type, kind.shape)
    private fun bitmapOf(card: PostcardCanvas) = Bitmap.createBitmap(card.cells, card.columns, card.rows, Bitmap.Config.ARGB_8888)

    private fun paint(kind: PostcardKind): PostcardPicture {
        val content = contentFor(kind)
        return PostcardPicture(bitmapOf(designOf(kind).still()), content.name, content.temp, content.condition)
    }

    companion object {
        /** One for the card that is looked at, and one that may still be busy with the card before it. */
        private val Painters = Dispatchers.Default.limitedParallelism(2)

        /** Never all cores: somebody looks at the sheet meanwhile. */
        private val Filming = Dispatchers.Default.limitedParallelism((Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4))

        /**
         * All that may be looked at next, in the order in which it is wanted: the card on the screen, those
         * beside it, and the same one in other shapes.
         */
        fun orderFrom(kind: PostcardKind): List<PostcardKind> =
            listOf(kind) +
                PostcardStyle.entries.filter { it != kind.style }.sortedBy { abs(it.ordinal - kind.style.ordinal) }.map { kind.copy(style = it) } +
                PostcardShape.entries.filter { it != kind.shape }.map { kind.copy(shape = it) }
    }
}
