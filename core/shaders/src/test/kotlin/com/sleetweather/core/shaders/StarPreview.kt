package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import java.time.Instant
import javax.imageio.ImageIO
import kotlin.math.cos
import kotlin.math.sin

/**
 * Night skies of several cities and hours to look at, for the main screen and for the cards of the list:
 * set `STAR_PREVIEW_OUT` to a folder. With `STAR_LINES`, the file constellations.lines.json of
 * d3-celestial, each comes a second time with the figures drawn over it. The app never draws those.
 */
class StarPreview {
    private val out = System.getenv("STAR_PREVIEW_OUT")?.let(::File)
    private val figures by lazy { System.getenv("STAR_LINES")?.let { read(File(it).readText()) }.orEmpty() }

    @Before
    fun isAskedFor() = assumeTrue(out != null)

    private class Shot(val name: String, latitude: Double, longitude: Double, time: String) {
        val place = SkyPlace.of(latitude, longitude, Instant.parse(time).epochSecond)
    }

    private val shots = listOf(
        Shot("Los Angeles, December, 7 PM", 34.05, -118.24, "2026-12-30T03:00:00Z"),
        Shot("Los Angeles, December, 10 PM", 34.05, -118.24, "2026-12-30T06:00:00Z"),
        Shot("Los Angeles, December, 1 AM", 34.05, -118.24, "2026-12-30T09:00:00Z"),
        Shot("Los Angeles, April, 10 PM", 34.05, -118.24, "2026-04-15T05:00:00Z"),
        Shot("Los Angeles, July, 10 PM", 34.05, -118.24, "2026-07-15T05:00:00Z"),
        Shot("Los Angeles, October, 9 PM", 34.05, -118.24, "2026-10-15T04:00:00Z"),
        Shot("Sydney, December, 10:30 PM", -33.87, 151.21, "2026-12-30T11:30:00Z"),
        Shot("Sydney, July, 9 PM", -33.87, 151.21, "2026-07-15T11:00:00Z"),
        Shot("London, May, 11 PM", 51.51, -0.13, "2026-05-10T22:00:00Z"),
        Shot("Tromso, December, 9 PM", 69.65, 18.96, "2026-12-30T20:00:00Z"),
        Shot("Singapore, December, 10 PM", 1.35, 103.82, "2026-12-30T14:00:00Z"),
        Shot("Singapore, May, 9:30 PM", 1.35, 103.82, "2026-05-15T13:30:00Z")
    )

    private fun night(place: SkyPlace, cover: Float = 0f) =
        WeatherSceneState(WeatherCondition.CLEAR_NIGHT, -40f, cover, 0f, 0.2f, moonPhase = 0.5f, seenFrom = place)

    /** A phone of 1080 x 2400 pixels at 2.75 to a dp. */
    private fun page(place: SkyPlace, cell: Int, cover: Float = 0f, hasMoon: Boolean = false): Pair<StarView, IntArray> {
        val view = StarView.page(1080 / cell, 2400 / cell)
        return view to StillSky.paint(night(place, cover), StillSkyView(view.columns, view.rows * 6 / 10, view.rows, unit = cell / 5f, hasDisc = hasMoon, discX = if (hasMoon) null else -3f).also { it.stars = view })
    }

    private fun card(place: SkyPlace, cell: Int, cover: Float = 0f): Pair<StarView, IntArray> {
        val rows = 731 / cell
        val visible = 333 / cell
        val view = StarView.window(1016 / cell, rows, visible)
        return view to StillSky.paint(night(place, cover), StillSkyView(view.columns, visible, rows, unit = cell / 5f * 1.6f, discX = 0.56f, discY = 0.17f).also { it.stars = view })
    }

    private fun picture(sky: Pair<StarView, IntArray>, cell: Int, place: SkyPlace, hasLines: Boolean): BufferedImage {
        val (view, cells) = sky
        val rows = cells.size / view.columns
        val image = BufferedImage(view.columns * cell, rows * cell, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until rows * cell) for (x in 0 until view.columns * cell) image.setRGB(x, y, cells[y / cell * view.columns + x / cell])
        if (hasLines) drawFigures(image, StarSky(place, view), cell)
        return image
    }

    private fun drawFigures(image: BufferedImage, sky: StarSky, cell: Int) = image.createGraphics().run {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        stroke = BasicStroke(2f)
        for ((name, lines) in figures) {
            var n = 0
            var sumX = 0f
            var sumY = 0f
            color = Color(90, 150, 220, 170)
            for (line in lines) {
                var before: Pair<Float, Float>? = null
                for ((ra, dec) in line) {
                    val r = Math.toRadians(ra)
                    val d = Math.toRadians(dec)
                    val now = if (sky.find((cos(d) * cos(r)).toFloat(), (cos(d) * sin(r)).toFloat(), sin(d).toFloat())) sky.column * cell to sky.row * cell else null
                    if (now != null && before != null) {
                        drawLine(before.first.toInt(), before.second.toInt(), now.first.toInt(), now.second.toInt())
                        if (now.first > 0 && now.first < image.width && now.second > 0 && now.second < image.height) { n++; sumX += now.first; sumY += now.second }
                    }
                    before = now
                }
            }
            if (n > 2) {
                color = Color(150, 205, 255)
                font = Font(Font.SANS_SERIF, Font.PLAIN, 26)
                drawString(name, sumX / n - 20f, sumY / n)
            }
        }
        dispose()
    }

    private fun sheet(name: String, pictures: List<Pair<String, BufferedImage>>, perRow: Int) {
        val wide = pictures.maxOf { it.second.width } + 16
        val high = pictures.maxOf { it.second.height } + 52
        val sheet = BufferedImage(wide * perRow, high * ((pictures.size + perRow - 1) / perRow), BufferedImage.TYPE_INT_RGB)
        val g = sheet.createGraphics()
        g.font = Font(Font.SANS_SERIF, Font.PLAIN, 28)
        pictures.forEachIndexed { i, (label, image) ->
            g.drawString(label, i % perRow * wide + 6, i / perRow * high + 32)
            g.drawImage(image, i % perRow * wide, i / perRow * high + 44, null)
        }
        ImageIO.write(sheet, "png", File(out, "$name.png").also { it.parentFile?.mkdirs() })
    }

    private fun sheets(name: String, cell: Int, perRow: Int, sky: (SkyPlace, Int) -> Pair<StarView, IntArray>) {
        for (hasLines in listOf(false, true)) {
            if (hasLines && figures.isEmpty()) continue
            sheet("$name-$cell${if (hasLines) "-figures" else ""}", shots.map { it.name to picture(sky(it.place, cell), cell, it.place, hasLines) }, perRow)
        }
    }

    @Test
    fun pages() = listOf(2, 5, 8).forEach { cell -> sheets("page", cell, 6) { place, c -> page(place, c) } }

    @Test
    fun cards() = listOf(2, 5, 8).forEach { cell -> sheets("card", cell, 3) { place, c -> card(place, c) } }

    /** The glow of the moon covers the stars near it, also Sirius: the hours in which it goes by behind. */
    @Test
    fun moonlitNight() {
        val hours = listOf("06:00", "08:00", "09:30").map { Shot("Los Angeles, $it UTC", 34.05, -118.24, "2026-12-30T$it:00Z") }
        for (cell in listOf(2, 5, 8)) {
            sheet("moonlit-page-$cell", listOf(0f, 0.45f).flatMap { cover -> hours.map { "${it.name}, clouds $cover" to picture(page(it.place, cell, cover, hasMoon = true), cell, it.place, false) } }, 3)
            sheet("moonlit-card-$cell", listOf(0f, 0.45f).flatMap { cover -> hours.map { "${it.name}, clouds $cover" to picture(card(it.place, cell, cover), cell, it.place, false) } }, 3)
        }
    }

    /** Enough of JSON for this one file: the name of each figure and its lines. */
    private fun read(json: String): List<Pair<String, List<List<Pair<Double, Double>>>>> =
        json.split("\"type\":\"Feature\"", "\"type\": \"Feature\"").drop(1).map { feature ->
            val name = Regex("\"id\"\\s*:\\s*\"(\\w+)\"").find(feature)!!.groupValues[1]
            val body = feature.substringAfter("\"coordinates\"").substringAfter('[')
            name to body.split(Regex("]\\s*]")).map { line ->
                Regex("\\[\\s*(-?[\\d.]+)\\s*,\\s*(-?[\\d.]+)").findAll(line + "]").map { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() }.toList()
            }.filter { it.size > 1 }
        }
}
