package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Whether the stars stand where they really do. */
class StarSkyTest {
    private class Star(val ascension: Double, val declination: Double)

    private val sirius = Star(101.2872, -16.7161)
    private val polaris = Star(37.9529, 89.2641)
    private val betelgeuse = Star(88.7929, 7.4071)
    private val rigel = Star(78.6345, -8.2016)
    private val acrux = Star(186.6496, -63.0991)
    private val vega = Star(279.2347, 38.7837)

    private val losAngeles = 34.0522 to -118.2437
    private val sydney = -33.8688 to 151.2093
    private val tromso = 69.6492 to 18.9553
    private val singapore = 1.3521 to 103.8198

    // Not in steps of a quarter of an hour and of a tenth of a degree, as the app has them
    private fun skyOf(place: Pair<Double, Double>, epochSec: Long, view: StarView? = null) =
        StarSky(SkyPlace(place.first.toFloat(), place.second.toFloat(), epochSec), view)

    private fun vector(star: Star): DoubleArray {
        val a = Math.toRadians(star.ascension)
        val d = Math.toRadians(star.declination)
        return doubleArrayOf(cos(d) * cos(a), cos(d) * sin(a), sin(d))
    }

    /** Heights and directions by Skyfield and the ephemeris DE421, without the bending of light in the air. */
    @Test
    fun itAgreesWithAnEphemeris() {
        fun check(place: Pair<Double, Double>, epochSec: Long, star: Star, altitude: Double, azimuth: Double) {
            val v = vector(star)
            val (east, north, up) = skyOf(place, epochSec).ground(v[0], v[1], v[2])
            assertEquals(altitude, asin(up) * 180 / PI, 0.02)
            val off = ((atan2(east, north) * 180 / PI - azimuth + 540) % 360 - 180) * cos(Math.toRadians(altitude))
            assertEquals(0.0, off, 0.02)
        }
        check(losAngeles, 1798610400, sirius, 31.184, 144.637)
        check(losAngeles, 1798610400, betelgeuse, 58.260, 142.807)
        check(losAngeles, 1798610400, polaris, 34.622, 359.697)
        check(losAngeles, 1798610400, acrux, -41.824, 147.303)
        check(losAngeles, 2056561200, vega, 51.059, 291.556)
        check(sydney, 1782048600, acrux, 35.817, 212.662)
        check(sydney, 1782048600, vega, 15.830, 12.889)
        check(tromso, 2056561200, betelgeuse, 26.889, 197.930)
        check(tromso, 1798610400, vega, 42.236, 90.787)
        check(singapore, 1782048600, acrux, 21.857, 193.627)
        check(singapore, 2056561200, vega, 1.375, 51.198)
    }

    @Test
    fun theCatalogIsInOrderAndHasTheStarsEveryoneKnows() {
        assertTrue(StarCatalog.size in 4_900..5_200)
        assertTrue((1 until StarCatalog.size).all { StarCatalog.magnitude[it] >= StarCatalog.magnitude[it - 1] })
        fun nearest(star: Star): Int = vector(star).let { v -> (0 until StarCatalog.size).maxBy { StarCatalog.x[it] * v[0] + StarCatalog.y[it] * v[1] + StarCatalog.z[it] * v[2] } }
        assertEquals("Sirius is the brightest", 0, nearest(sirius))
        assertTrue("Betelgeuse is orange", StarCatalog.color[nearest(betelgeuse)] > 1.3f)
        assertTrue("Rigel is blue", StarCatalog.color[nearest(rigel)] < 0.1f)
        for (i in 0 until StarCatalog.size) {
            assertEquals(1f, StarCatalog.x[i] * StarCatalog.x[i] + StarCatalog.y[i] * StarCatalog.y[i] + StarCatalog.z[i] * StarCatalog.z[i], 1e-4f)
        }
    }

    /** From the north Orion stands on its feet and the sky moves to the right; from the south both are the other way round. */
    @Test
    fun orionStandsOnItsHeadInTheSouth() {
        val view = StarView.page(216, 480)
        fun place(sky: StarSky, star: Star): Pair<Float, Float> {
            val v = vector(star)
            assertTrue(sky.find(v[0].toFloat(), v[1].toFloat(), v[2].toFloat()))
            return sky.column to sky.row
        }
        val north = skyOf(losAngeles, 1798610400, view)
        assertTrue(place(north, betelgeuse).second < place(north, rigel).second)
        assertTrue(place(skyOf(losAngeles, 1798610400 + 3600, view), rigel).first > place(north, rigel).first)
        val evening = 1798587000L
        val south = skyOf(sydney, evening + 4 * 3600 - 10 * 3600, view)
        val later = skyOf(sydney, evening + 5 * 3600 - 10 * 3600, view)
        assertTrue(place(south, betelgeuse).second > place(south, rigel).second)
        assertTrue(place(later, rigel).first < place(south, rigel).first)
    }

    @Test
    fun aLargerWindowShowsMoreSkyAndNotLargerFigures() {
        val card = StarView.window(200, 146, 146)
        for (visible in listOf(200, 400, 900)) {
            val large = StillSkyView(200, visible, starSkyRows = 146).stars
            assertEquals("$visible rows", card.focal, large.focal, 0.001f)
            assertEquals("there is room for the stars of all rows", visible, large.rows)
        }
    }

    @Test
    fun aCityNeverTurnsRound() {
        // Everything between the poles looks either way, and a found position's last digits change nothing
        assertTrue(listOf(0f, 1.35f, -1.3f, -6.2f, 34f, 69.6f, 90f).all(StarView::looksSouth))
        assertFalse(listOf(-12f, -23.5f, -33.9f, -90f).any(StarView::looksSouth))
    }

    @Test
    fun aViewLooksAboveTheHorizonEverywhere() {
        for (latitude in -90..90) {
            assertEquals(45f, StarView.page(216, 480).altitudeAt(latitude.toFloat()), 0f)
            for ((columns, skyRows, visible) in listOf(Triple(203, 146, 66), Triple(184, 140, 46), Triple(166, 266, 176), Triple(40, 140, 25), Triple(330, 266, 326))) {
                val view = StarView.window(columns, skyRows, visible)
                val half = 2f * kotlin.math.atan(visible / 4f / view.focal) * 180f / PI.toFloat()
                assertTrue("$latitude", view.altitudeAt(latitude.toFloat()) in minOf(half, 70f)..70f)
            }
        }
    }

    /** A constellation keeps its shape wherever it stands: small distances are the same in all directions. */
    @Test
    fun shapesAreKept() {
        val view = StarView.page(216, 480)
        val sky = StarSky(SkyPlace.of(34.0522, -118.2437, 1798610400), view)
        fun at(x: Double, y: Double, z: Double): Pair<Float, Float>? = if (sky.find(x.toFloat(), y.toFloat(), z.toFloat())) sky.column to sky.row else null
        var checked = 0
        for (ascension in 0 until 360 step 15) for (declination in -60..60 step 15) {
            val a = Math.toRadians(ascension.toDouble())
            val d = Math.toRadians(declination.toDouble())
            val step = Math.toRadians(1.0)
            fun near(da: Double, dd: Double) = at(cos(d + dd) * cos(a + da), cos(d + dd) * sin(a + da), sin(d + dd))
            val here = near(0.0, 0.0) ?: continue
            if (here.first !in 0f..216f || here.second !in 0f..288f) continue
            val along = near(step / cos(d), 0.0) ?: continue
            val up = near(0.0, step) ?: continue
            val one = hypot(along.first - here.first, along.second - here.second)
            val other = hypot(up.first - here.first, up.second - here.second)
            assertTrue("$one $other", abs(one / other - 1f) < 0.05f)
            checked++
        }
        assertTrue("$checked", checked > 20)
    }
}
