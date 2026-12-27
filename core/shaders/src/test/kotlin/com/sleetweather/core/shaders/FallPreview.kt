package com.sleetweather.core.shaders

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.sleetweather.core.model.FallRate
import com.sleetweather.core.model.WeatherCondition
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.ceil

/**
 * Pictures of the rain and snow around the viewer without a phone: [FallAround], the field, what
 * lands and the water on the glass as they run in the app, over a screenshot.
 *
 * Skipped unless FALL_PREVIEW_OUT names a folder to write to and FALL_PREVIEW_BG a screenshot of the
 * app, 1080 px wide. FALL_PREVIEW_PX is the Pixel Size, FALL_PREVIEW_ONLY the sheets that are wanted.
 */
class FallPreview {
    private val out = System.getenv("FALL_PREVIEW_OUT")?.let(::File)
    private val background = System.getenv("FALL_PREVIEW_BG")?.let(::File)
    private val px = System.getenv("FALL_PREVIEW_PX")?.toFloatOrNull() ?: 5f
    private val only = System.getenv("FALL_PREVIEW_ONLY")?.takeIf { it.isNotEmpty() }?.split(',')
    private val density = 2.75f

    private class Shot(
        val name: String,
        val mm: Float,
        val windKmh: Float,
        val pitch: Float = 0f,
        /** The phone looks to the north; the wind comes from here. */
        val windFrom: Float = 0f,
        val isSnow: Boolean = false,
        val tempC: Float = -6f,
        val walk: Float = 0f,
        val isFog: Boolean = false,
        val lean: Float = 0f,
        val isAround: Boolean = true
    )

    private fun shoot(shot: Shot, seconds: Float, scene: IntArray, w: Int, h: Int): BufferedImage {
        val registry = WeatherCardBoundsRegistry()
        registry.register("hourly", CardWeatherBounds(Rect(44f, h * 0.57f, w - 44f, h * 0.57f + 560f), 60f, collidesWithWeather = true))
        val simulation = PrecipitationSimulation(registry)
        val batch = PixelQuadBatch()
        val drops = GlassDrops(null)
        val around = if (shot.isAround) FallAround() else null
        drops.around = around
        val gravity = ScreenGravity(null).apply {
            isInFront = true
            isCompassOn = shot.isAround
            override = ScreenGravity.Pose(shot.lean, shot.pitch, 0f, shot.walk)
        }
        val condition = if (shot.isFog) WeatherCondition.FOG else if (shot.isSnow) WeatherCondition.SNOW else WeatherCondition.HEAVY_RAIN
        val frame = SkyFrame().apply {
            set(
                condition.toSceneState().copy(
                    precipIntensity = FallRate.share(shot.mm, shot.isSnow),
                    windMs = shot.windKmh / 3.6f, gustMs = shot.windKmh / 3.6f * 1.3f, windFromDeg = shot.windFrom,
                    tempC = shot.tempC, humidityPct = 90
                )
            )
        }
        val lean = FallLean()
        val frames = (seconds * 60).toInt()
        for (i in 1..frames) {
            val nanos = i * 16_666_667L
            around?.advance(nanos, frame, gravity)
            val down = gravity.read(nanos)
            lean.advance(nanos, down)
            drops.frame(nanos, down, IntSize(w, h), density, frame.precip)
            simulation.step(
                nanos, frame.precip, frame.isSnowing, frame.wind, 2f, shot.isSnow, false,
                w.toFloat(), h.toFloat(), px, density, 0f, 0f,
                lean.rainX, lean.rainY, lean.snowX, lean.snowY, drops.towards, drops, around, drops
            )
        }
        val columns = ceil(w / px).toInt()
        val rows = ceil(h / px).toInt()
        val raster = GlassDropRaster()
        raster.resize(columns, rows)
        raster.draw(drops.simulation, px / density, 0f, 0f, false, 0f, 1f)
        val wet = scene.copyOf()
        batch.begin(null)
        simulation.draw(batch)
        for (q in 0 until batch.quadCount) blend(wet, w, h, batch, q)
        // The water lies over the rain, as in the app, and shows the scene without it
        val water = paintDrops(scene, w, h, raster.map, columns, rows, px, density)
        for (i in wet.indices) {
            val cell = raster.map[(i / w / px).toInt() * columns + (i % w / px).toInt()]
            if (cell ushr 24 != 0) wet[i] = water[i]
        }
        return BufferedImage(w, h, BufferedImage.TYPE_INT_RGB).also { it.setRGB(0, 0, w, h, wet, 0, w) }
    }

    private fun blend(pixels: IntArray, w: Int, h: Int, batch: PixelQuadBatch, q: Int) {
        val x0 = batch.verts[q * 8].toInt().coerceIn(0, w)
        val y0 = batch.verts[q * 8 + 1].toInt().coerceIn(0, h)
        val x1 = batch.verts[q * 8 + 6].toInt().coerceIn(0, w)
        val y1 = batch.verts[q * 8 + 7].toInt().coerceIn(0, h)
        val color = batch.colors[q * 4]
        val a = (color ushr 24) / 255f
        for (y in y0 until y1) for (x in x0 until x1) {
            val old = pixels[y * w + x]
            fun mix(shift: Int) = ((old shr shift and 0xFF) * (1f - a) + (color shr shift and 0xFF) * a) / 255f
            pixels[y * w + x] = rgb(mix(16), mix(8), mix(0))
        }
    }

    private fun sheet(name: String, shots: List<Shot>, seconds: Float = 6f, divide: Int = 3) {
        assumeTrue(out != null && background != null && background.exists())
        assumeTrue(only == null || name in only)
        val image = ImageIO.read(background)
        val scene = IntArray(image.width * image.height).also { image.getRGB(0, 0, image.width, image.height, it, 0, image.width) }
        val pictures = shots.map { shoot(it, seconds, scene, image.width, image.height) }
        val w = image.width / divide
        val h = image.height / divide
        val result = BufferedImage(pictures.size * (w + 6), h + 26, BufferedImage.TYPE_INT_RGB)
        val g = result.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        pictures.forEachIndexed { i, picture ->
            g.drawImage(picture, i * (w + 6), 26, w, h, null)
            g.drawString(shots[i].name, i * (w + 6) + 6, 17)
        }
        g.dispose()
        out!!.mkdirs()
        ImageIO.write(result, "png", File(out, "$name-${px.toInt()}px.png"))
        ImageIO.write(pictures.last(), "png", File(out, "$name-last-${px.toInt()}px.png"))
    }

    @Test
    fun upright() = sheet(
        "upright",
        listOf(0.3f, 2.5f, 15f, 50f).flatMap {
            listOf(Shot("$it mm/h, as in 1.1.1", it, 0f, isAround = false), Shot("$it mm/h, around", it, 0f))
        }
    )

    @Test
    fun facing() = sheet("facing", rates("facing", 60f), seconds = 12f)

    @Test
    fun facingLight() = sheet("facing20", rates("facing", 20f))

    @Test
    fun side() = sheet("side", listOf(0.3f, 3f, 15f, 50f).map { Shot("side, $it mm/h, 30 km/h", it, 30f, windFrom = 270f) })

    @Test
    fun away() = sheet("away", listOf(0.3f, 3f, 15f, 50f).map { Shot("away, $it mm/h, 60 km/h", it, 60f, windFrom = 180f) })

    @Test
    fun overhead() = sheet("overhead", listOf(0.3f, 3f, 15f, 50f).map { Shot("overhead, $it mm/h, calm", it, 0f, pitch = 80f) }, seconds = 12f)

    @Test
    fun table() = sheet(
        "between",
        listOf(-90f, -45f, -20f, 20f, 45f, 65f).map { Shot("pitch $it, 5 mm/h, 20 km/h in the face", 5f, 20f, pitch = it) }
    )

    @Test
    fun snow() = sheet(
        "snow",
        listOf(
            Shot("1.1.1, 1 mm/h", 1f, 0f, isSnow = true, isAround = false),
            Shot("around, calm, 0.2 mm/h", 0.2f, 0f, isSnow = true),
            Shot("around, calm, 1 mm/h", 1f, 0f, isSnow = true),
            Shot("facing 20 km/h, dry", 1f, 20f, isSnow = true),
            Shot("facing 60 km/h, dry", 3f, 60f, isSnow = true),
            Shot("facing 20 km/h, wet", 3f, 20f, isSnow = true, tempC = 1.5f),
            Shot("overhead, calm, wet", 3f, 0f, pitch = 80f, isSnow = true, tempC = 1.5f),
            Shot("walking 1.4 m/s, dry", 1f, 0f, isSnow = true, walk = 1.4f)
        ),
        seconds = 8f
    )

    @Test
    fun snowfall() = sheet(
        "snowfall",
        listOf(
            Shot("1.1.1, 10 mm/h", 10f, 0f, isSnow = true, isAround = false),
            Shot("calm, 3 mm/h", 3f, 0f, isSnow = true),
            Shot("calm, 10 mm/h", 10f, 0f, isSnow = true),
            Shot("side, 20 km/h, 3 mm/h", 3f, 20f, windFrom = 270f, isSnow = true),
            Shot("away, 40 km/h, 3 mm/h", 3f, 40f, windFrom = 180f, isSnow = true),
            Shot("overhead, 10 mm/h, wet", 10f, 0f, pitch = 80f, isSnow = true, tempC = 1.5f)
        ),
        seconds = 8f
    )

    @Test
    fun fog() = sheet("fog", listOf(Shot("fog", 0f, 5f, isFog = true)), seconds = 40f, divide = 1)

    private fun rates(name: String, kmh: Float) =
        listOf(0.3f, 3f, 15f, 50f).map { Shot("$name, $it mm/h, ${kmh.toInt()} km/h", it, kmh) }
}
