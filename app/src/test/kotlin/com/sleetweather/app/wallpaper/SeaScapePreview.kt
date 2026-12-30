package com.sleetweather.app.wallpaper

import com.sleetweather.app.widget.SeaWindow
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SeaLight
import com.sleetweather.core.shaders.StillSky
import com.sleetweather.core.shaders.StillSkyView
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** The wallpaper's sea to look at, without a phone. Runs only with SEASCAPE_OUT set. */
class SeaScapePreview {
    private val out = System.getenv("SEASCAPE_OUT")

    private class Hour(val condition: WeatherCondition, val elevation: Float, val cover: Float = 0.2f, val moon: Float? = null)

    private val hours = listOf(
        Hour(WeatherCondition.CLEAR_DAY, 42f), Hour(WeatherCondition.SUNSET, 4f),
        Hour(WeatherCondition.CLEAR_NIGHT, -40f, 0.1f, moon = 24f), Hour(WeatherCondition.CLEAR_DAY, 30f, 0.95f)
    )

    @Test
    fun sheet() {
        assumeTrue(out != null)
        val cell = (System.getenv("SEASCAPE_PX") ?: "5").toInt()
        val layout = WallpaperLayout(1080, 2400, 2.625f, cell, moves = true)
        val heights = listOf(0.3f, 1.2f, 3f, 6f)
        val sheet = BufferedImage(hours.size * heights.size * (layout.columns + 4), layout.rows, BufferedImage.TYPE_INT_RGB)
        hours.forEachIndexed { i, hour ->
            val scene = WeatherSceneState(condition = hour.condition, solarElevationDeg = hour.elevation, cloudCover = hour.cover, precipIntensity = 0f, windSpeed = 4f)
            heights.forEachIndexed { j, meters ->
                val light = SeaLight.of(scene, hour.moon ?: -90f, 0.8f)
                val sea = SeaScape(layout, SeaReading(meters, light), scene)
                val sky = StillSky.paint(scene, StillSkyView(sea.columns, sea.rows, discX = sea.disc.x, discY = sea.disc.y, hasDisc = sea.disc.isSeen, discLight = sea.disc.light))
                val start = System.nanoTime()
                val loop = sea.open(seed = 7, from = 0)
                val began = System.nanoTime()
                val pictures = if (j == 1) 10 else 1
                var water = IntArray(0)
                repeat(pictures) { water = loop.next(1) }
                val first = (0 until sea.rows).first { y -> (0 until sea.columns).any { water[y * sea.columns + it] != 0 } }
                println("${hour.condition} $meters m: opened in ${(began - start) / 1_000_000} ms, ${(System.nanoTime() - began) / 1_000_000 / pictures} ms a picture, top ${sea.top}, highest $first of ${SeaWindow.FRAMES}, ${water.toSet().size} colors")
                val x0 = (i * heights.size + j) * (sea.columns + 4)
                for (k in water.indices) sheet.setRGB(x0 + k % sea.columns, k / sea.columns, if (water[k] != 0) water[k] else sky[k])
            }
        }
        ImageIO.write(sheet, "png", File(out, "seascape-$cell.png").also { it.parentFile?.mkdirs() })
    }
}
