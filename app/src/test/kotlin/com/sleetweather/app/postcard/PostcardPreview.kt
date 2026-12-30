package com.sleetweather.app.postcard

import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * All postcards on a computer, as large as they are sent. Set `POSTCARD_OUT` to a folder to get them and
 * `WIDGET_PREVIEW_FONTS` as in `PreviewGlyphs`; `POSTCARD_ONLY` keeps to files with that in their names.
 */
class PostcardPreview {
    private val out = System.getenv("POSTCARD_OUT")?.let(::File)
    private val only = System.getenv("POSTCARD_ONLY")?.let(::Regex)

    @Before
    fun isAskedFor() = assumeTrue(out != null)

    /** On all cores: there are more than a hundred. */
    private fun save(cards: List<Triple<String, Int, () -> PostcardCanvas>>) = cards
        .filter { (name) -> only?.containsMatchIn(name) != false }
        .parallelStream().forEach { (name, scale, card) ->
            ImageIO.write(card().enlarged(scale), "png", File(out, "$name.png").also { it.parentFile?.mkdirs() })
        }

    @Test
    fun cards() = save(PostcardStyle.entries.flatMap { style ->
        PostcardShape.entries.flatMap { shape ->
            fun card(name: String, content: PostcardContent) = Triple("${style.id}/${shape.name.lowercase()}/$name", shape.scale) {
                PostcardDesign.of(style, content, PostcardExamples.type, shape).still()
            }
            val hidden = listOf(PostcardExamples.tokyoSunset, PostcardExamples.losAngelesNight, PostcardExamples.london)
            PostcardExamples.all.map { card(it.name, it.content()) } +
                hidden.map { card("hidden-${it.name}", it.content(isPlaceHidden = true)) } +
                card("fahrenheit", PostcardExamples.sydney.content(useFahrenheit = true))
        }
    })

    /** Every picture of some films, for `ffmpeg -framerate 12.5`. Only with `POSTCARD_FILM`, as they are many. */
    @Test
    fun films() {
        assumeTrue(System.getenv("POSTCARD_FILM") != null)
        val moving = with(PostcardExamples) { listOf(tokyoSunset, losAngelesNight, london) }
        for (style in PostcardStyle.entries) for (example in moving) {
            val name = "film/${style.id}-${example.name}"
            if (only?.containsMatchIn(name) == false) continue
            val film = PostcardDesign.of(style, example.content(), PostcardExamples.type, PostcardShape.PORTRAIT).film()
            val start = System.nanoTime()
            film.pictures(0)
            println("$name: a step takes ${(System.nanoTime() - start) / 1_000_000} ms")
            (0 until PostcardFilm.STEPS).toList().parallelStream().forEach { step ->
                film.pictures(step).forEachIndexed { i, picture ->
                    val file = File(out, "$name/%03d.png".format(step * PostcardFilm.SKY_EVERY + i)).also { it.parentFile?.mkdirs() }
                    ImageIO.write(picture.enlarged(2), "png", file)
                }
            }
        }
    }
}

/** One cell to [scale] by [scale] pixels. */
internal fun PostcardCanvas.enlarged(scale: Int): BufferedImage {
    val image = BufferedImage(columns * scale, rows * scale, BufferedImage.TYPE_INT_RGB)
    val row = IntArray(columns * scale)
    for (y in 0 until rows) {
        for (x in row.indices) row[x] = cells[y * columns + x / scale]
        for (i in 0 until scale) image.setRGB(0, y * scale + i, row.size, 1, row, 0, row.size)
    }
    return image
}
