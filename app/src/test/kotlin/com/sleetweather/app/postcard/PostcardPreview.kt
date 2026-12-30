package com.sleetweather.app.postcard

import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO

/**
 * Ideas for a picture of a city's weather that can be shared, drawn by the app's own painters. Nothing of it is
 * in the app. Set `POSTCARD_OUT` to a folder to get them and `WIDGET_PREVIEW_FONTS` as in `PreviewGlyphs`. The
 * lightning comes from `PostcardStorm` in core/shaders: run this, then that, then this again. Skipped without it.
 */
class PostcardPreview {
    private val out get() = checkNotNull(PostcardScene.out)

    @Before
    fun isAskedFor() = assumeTrue(PostcardScene.out != null)

    private fun save(name: String, card: PostcardCanvas, scale: Int = 4) = card.save(File(out, "$name.png"), scale)

    private fun save(name: String, picture: BufferedImage) {
        ImageIO.write(picture, "png", File(out, "$name.png").also { it.parentFile?.mkdirs() })
    }

    @Test
    fun recommended() {
        with(PostcardScenes) {
            for (scene in listOf(tokyo, paris, newYork, losAngeles, sydney, rio, sanFrancisco, london, newcastle, kyoto, toronto, frankfurt, parisShort, hidden)) {
                save("a-stamps/portrait-4x5/${scene.name}", StampCard.paint(scene, Shape.PORTRAIT))
            }
            for (scene in listOf(tokyo, paris, newYork, losAngeles, sydney, rio, newcastle, kyoto, toronto, frankfurt, hidden)) {
                save("a-stamps/story-9x16/${scene.name}", StampCard.paint(scene, Shape.STORY), 6)
                save("a-stamps/wide-3x2/${scene.name}", StampCard.paint(scene, Shape.LANDSCAPE))
            }
        }
    }

    @Test
    fun otherDirections() {
        with(PostcardScenes) {
            for (scene in listOf(tokyo, paris, sydney, losAngeles)) save("directions/b-glass-poster-${scene.name}", GlassPoster.paint(scene, Shape.PORTRAIT))
            for (scene in listOf(tokyoEvening, london)) {
                save("directions/c-panorama-${scene.name}", HoursPanorama.paint(scene, Shape.LANDSCAPE, 5))
                save("directions/c-panorama-portrait-${scene.name}", HoursPanorama.paint(scene, Shape.PORTRAIT, 4))
            }
        }
    }

    /** Three screens: the way in, a city that was chosen, and the place somebody is at. */
    @Test
    fun inTheApp() {
        with(PostcardScenes) {
            save("in-the-app/1-entry", PostcardMockup.entry(tokyo), 3)
            save("in-the-app/2-preview", PostcardMockup.preview(tokyo, StampCard.paint(tokyo, Shape.PORTRAIT), hasCity = true, isMine = false), 3)
            save("in-the-app/3-preview-my-location", PostcardMockup.preview(losAngeles, StampCard.paint(hidden, Shape.PORTRAIT), hasCity = false, isMine = true), 3)
            save("in-the-app/4-in-a-chat", PostcardSheet.chat(StampCard.paint(newYork, Shape.PORTRAIT), StampCard.paint(sydney, Shape.LANDSCAPE), "Wow! And here:").image)
        }
    }

    /** One picture for each frame. `ffmpeg` makes the film from them. */
    @Test
    fun films() {
        for ((name, film) in listOf("tokyo" to PostcardOverview.tokyoFilm(), "london" to PostcardOverview.londonFilm())) {
            for (i in 0 until film.count) save("film/$name/${String.format(Locale.ROOT, "%03d", i)}", film.frame(i))
        }
    }

    @Test
    fun overview() = save("overview", PostcardOverview.paint().image)
}
