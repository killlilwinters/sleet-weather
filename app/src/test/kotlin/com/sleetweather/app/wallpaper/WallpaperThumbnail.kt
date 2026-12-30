package com.sleetweather.app.wallpaper

import com.sleetweather.app.TestAppStrings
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

/** Makes the picture in Android's list of wallpapers. Run it with WALLPAPER_THUMBNAIL=1 when the look changes. */
class WallpaperThumbnail {
    @Test
    fun draw() {
        assumeTrue(System.getenv("WALLPAPER_THUMBNAIL") != null)
        val layout = WallpaperLayout(1080, 1920, 2.625f, 8, moves = false)
        val scene = WeatherSceneState(condition = WeatherCondition.SUNSET, solarElevationDeg = 4f, cloudCover = 0.25f, precipIntensity = 0f, windSpeed = 4f)
        val sea = SeaScape(layout, SeaReading(0.8f, SeaLight(5f, 1f, isMoon = false)), scene)
        val sky = StillSky.paint(scene, StillSkyView(sea.columns, sea.rows, discX = sea.disc.x, discY = sea.disc.y))
        val water = sea.open(seed = 7, from = 0).next(1)
        val image = BufferedImage(sea.columns * CELL, sea.rows * CELL, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val k = y / CELL * sea.columns + x / CELL
            image.setRGB(x, y, if (water[k] != 0) water[k] else sky[k])
        }
        ImageIO.write(image, "png", File(TestAppStrings.resDir(), "drawable-nodpi/wallpaper_thumbnail.png"))
    }

    private companion object {
        const val CELL = 4
    }
}
