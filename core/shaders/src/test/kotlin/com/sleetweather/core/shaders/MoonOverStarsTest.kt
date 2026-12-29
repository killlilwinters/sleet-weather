package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherCondition
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

/** The light around the moon covers the stars behind it, also the brightest. Nothing of a real sky may change that. */
class MoonOverStarsTest {
    private val columns = 216
    private val rows = 480
    private val aspect = columns / rows.toFloat()
    private fun nightAt(epochSec: Long) = WeatherCondition.CLEAR_NIGHT.toSceneState(moonPhase = 0.5f).copy(seenFrom = SkyPlace.of(34.0522, -118.2437, epochSec))
    private val view = StillSkyView(columns, rows).also { it.stars = StarView.page(columns, rows) }

    private fun distance(x: Int, y: Int) = hypot(((x + 0.5f) / columns - SkyDisc.MOON_X) * aspect, (y + 0.5f) / rows - SkyDisc.MOON_Y)

    /** Hour by hour Sirius and the others pass behind the moon, and none is seen there. */
    @Test
    fun noStarIsSeenRightBesideTheMoon() {
        var hidden = 0
        var brightest = Int.MAX_VALUE
        for (hour in 0 until 24 * 4) {
            val scene = nightAt(1798610400L + hour * 900L)
            val calm = IntArray(columns * rows)
            val picture = StillSky.paint(scene, view, calm)
            val field = StarField(checkNotNull(scene.seenFrom), view.stars, more = 0.0001f)
            for (i in picture.indices) {
                if (distance(i % columns, i / columns) >= 0.09f || field.map[i] ushr 16 and 0xFF == 0) continue
                assertEquals("a star shines through the moon's light", calm[i], picture[i])
                hidden++
                brightest = minOf(brightest, checkNotNull(field.owners)[i])
            }
        }
        assertTrue("$hidden", hidden > 100)
        assertTrue("star $brightest is the brightest that was hidden", brightest < 20)
    }

    /** The share of a star's light that is left grows with the way from the moon, and is the one it always was. */
    @Test
    fun theGlowDimsThemAsItAlwaysDid() {
        val shader = WEATHER_SKY_AGSL.replace(Regex("\\s+"), " ")
        assertTrue(shader.contains("smoothstep(0.55, 0.08, dens) * smoothstep(mix(0.08, 0.10, clear), mix(0.18, 0.20, clear), distCel);"))
        // Bright stars outside of it are all there
        val scene = nightAt(1798610400L)
        val calm = IntArray(columns * rows)
        val picture = StillSky.paint(scene, view, calm)
        val spots = StarField(checkNotNull(scene.seenFrom), view.stars).spots.cells.toList().chunked(2).filter { (x, y) -> distance(x, y) > 0.21f && y < rows * 0.4f }
        assertTrue(spots.size > 10 && spots.all { (x, y) -> picture[y * columns + x] != calm[y * columns + x] })
    }

    /** Real stars only ever change the shader by the light that all of them have together. */
    @Test
    fun withoutStarsTheMoonIsTheSame() {
        val calm = List(2) { IntArray(columns * rows) }
        StillSky.paint(nightAt(1798610400L), view, calm[0])
        StillSky.paint(nightAt(1782048600L), view, calm[1])
        assertArrayEquals(calm[0], calm[1])
    }

    @Test
    fun noStarFlaresBesideTheMoon() {
        val events = NightSkyEvents(Random(3))
        val fields = List(8) { StarField(SkyPlace.of(34.0522, -118.2437, 1798610400L + it * 10_800L), view.stars).spots }
        var flares = 0
        for (field in fields) for (i in 0 until 24 * 900) {
            events.advance(i / 24f, field, isStill = false)
            for (flare in events.flares) if (flare.light > 0f) {
                assertTrue("at ${flare.x}, ${flare.y}", distance(flare.x.toInt(), flare.y.toInt()) > 0.1f)
                flares++
            }
        }
        assertTrue(flares > 1000)
    }
}
