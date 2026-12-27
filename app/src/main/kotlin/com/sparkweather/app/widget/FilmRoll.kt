package com.sparkweather.app.widget

/**
 * One size of a widget with a film: what is behind the film and on it, encoded, and how far the film's edges
 * are from the widget's, in pixels.
 * @param film which of the pictures of each moment is cut for it.
 * @param light that of its [WidgetFilm], for new words.
 */
internal class FilmEdge(
    val size: WidgetDp,
    val film: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val ground: ByteArray,
    val content: ByteArray,
    val light: ByteArray?
)

/** A finished film with all sizes that share it. [frames] holds for each moment its picture in every cut. */
internal class FilmReel(val edges: List<FilmEdge>, val frames: List<List<ByteArray>>) {
    /** How much the views of all its sizes hold. */
    val bytes: Int get() = edges.sumOf { edge -> frames.sumOf { it[edge.film].size } }
}

/** A size that stands still. [content] is null when everything is in [ground]. */
internal class StillSize(val size: WidgetDp, val ground: ByteArray, val content: ByteArray?)

/**
 * All that a moving widget shows, in every size it has: enough to hand it over without painting anything.
 * @param look what its water has to have in common with a widget that keeps it under new words.
 * @param content that of its [FilmStamp].
 */
internal class FilmRoll(
    val look: Int,
    val content: Int,
    val isTinted: Boolean,
    val description: String,
    val reels: List<FilmReel>,
    val stills: List<StillSize>
) {
    /** Whether it has the [filmed] sizes in films of the same kind, and the [still] ones. */
    fun fits(filmed: List<Set<WidgetDp>>, still: Set<WidgetDp>): Boolean =
        reels.map { reel -> reel.edges.map { it.size }.toSet() } == filmed && stills.map { it.size }.toSet() == still

    /**
     * The same water with other words. The sizes that stand still are left out, as they would have to be
     * painted: a phone shows them only when it is turned, and until the new film comes the others do for that.
     */
    fun with(description: String, words: (FilmEdge) -> ByteArray) = FilmRoll(
        look, content, isTinted, description,
        reels.map { reel ->
            FilmReel(
                reel.edges.map { FilmEdge(it.size, it.film, it.left, it.top, it.right, it.bottom, it.ground, words(it), it.light) },
                reel.frames
            )
        },
        stills = emptyList()
    )
}
