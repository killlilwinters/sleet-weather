package com.sleetweather.app

import com.sleetweather.core.model.WeatherCondition
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.Color
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Draws long skylines over their cards, to be looked at before a phone is: with SKYLINE_PREVIEW_OUT set
 * to a folder, each city by day, at dusk, at night and in snow, for some windows and Pixel Sizes.
 */
class SkylinePreview {
    private val out = System.getenv("SKYLINE_PREVIEW_OUT")?.let(::File)

    private class Window(val name: String, val width: Int, val height: Int, val density: Float, val isOpen: Boolean = false)

    private val windows = listOf(
        Window("wide", 2448, 1848, 2.75f),
        Window("wide-sidebar", 2448, 1848, 2.75f, isOpen = true),
        Window("square", 2076, 2152, 2.4375f),
        Window("square-sidebar", 2076, 2152, 2.4375f, isOpen = true),
        Window("passport", 1223, 1780, 2.75f)
    )
    private val cities = mapOf(
        "tokyo" to CitySkyline(Landmark.TOKYO_TOWER),
        "golden-gate" to CitySkyline(Landmark.GOLDEN_GATE),
        "los-angeles" to CitySkyline(Landmark.GRIFFITH_OBSERVATORY),
        "town" to CitySkyline(null, 42),
        "gables" to CitySkyline(null, 43)
    )
    private val weathers = listOf(WeatherCondition.CLEAR_DAY, WeatherCondition.SUNSET, WeatherCondition.CLEAR_NIGHT, WeatherCondition.SNOW, WeatherCondition.FOG)

    @Test
    fun draw() {
        assumeTrue(out != null)
        val folder = checkNotNull(out).apply { mkdirs() }
        for (window in windows) for (cell in listOf(2, 5, 8)) for ((name, city) in cities) {
            val rows = weathers.map { picture(window, cell, city, it) }
            val sheet = BufferedImage(window.width, rows.sumOf { it.height + 8 }, BufferedImage.TYPE_INT_RGB)
            val g = sheet.createGraphics()
            var y = 0
            for (row in rows) {
                g.drawImage(row, 0, y, null)
                y += row.height + 8
            }
            ImageIO.write(sheet, "png", File(folder, "$name-${window.name}-$cell.png"))
        }
    }

    private fun picture(window: Window, cell: Int, city: CitySkyline, weather: WeatherCondition): BufferedImage {
        val d = window.density
        val layout = WindowLayout.of(window.width / d, window.height / d, window.isOpen, hasSkylines = true)
        val page = layout.page
        val left = ((layout.pageStart + page.start) * d).toInt()
        val width = window.width - left - (page.end * d).toInt()
        val hero = (217 * d).toInt()
        val place = HeroGeometry.place(window.height.toFloat(), hero.toFloat(), 30 * d, 52 * d, 18 * d, page.cardTop, longSkylineRoom(d, cell.toFloat()))
        val room = place.room(hero)
        val sky = SkylineLook.of(weather.toSceneState(), aspect = window.width / window.height.toFloat())
        val height = (room + 60 * d).toInt()
        val image = BufferedImage(window.width, height, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(sky.sky)
        g.fillRect(0, 0, image.width, height)
        val grid = skylineGrid(layout, page, d, width, room, cell)
        val foot = place.cardTop.toInt()
        if (grid != null) {
            val frame = SkylineFrame.of(grid, left, width, foot)
            val pixels = SkylinePainter.paint(city, sky, grid, column = frame.column, row = frame.row)
            val art = BufferedImage(grid.columns, grid.rows + grid.footing, BufferedImage.TYPE_INT_ARGB)
            art.setRGB(0, 0, art.width, art.height, pixels, 0, art.width)
            g.drawImage(art, left + frame.left, frame.top - (foot - room), art.width * cell, art.height * cell, null)
        }
        // The cards
        val squares = if (page.columns == 4) listOf(2, 2) else if (page.columns == 3) listOf(1, 2) else listOf(2)
        var x = left.toFloat()
        for (count in squares) {
            val w = (count * page.cell + (count - 1) * WindowLayout.GAP) * d
            g.color = Color(sky.sky).darker()
            g.fill(RoundRectangle2D.Float(x, room.toFloat(), w, 200 * d, 52 * d, 52 * d))
            x += w + WindowLayout.GAP * d
        }
        return image
    }
}
