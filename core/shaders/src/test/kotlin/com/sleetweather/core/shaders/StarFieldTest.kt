package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The map of the stars that the sky's shader reads. */
class StarFieldTest {
    /** The cells of a phone's screen at 1x, 2.5x and 4x. */
    private val screens = listOf(540 to 1200, 216 to 480, 135 to 300)
    private val losAngeles = SkyPlace.of(34.0522, -118.2437, 1798610400)
    private val places = listOf(
        losAngeles, SkyPlace.of(-33.8688, 151.2093, 1782048600), SkyPlace.of(69.6492, 18.9553, 2056561200),
        SkyPlace.of(1.3521, 103.8198, 1782048600), SkyPlace.NOWHERE
    )

    private fun StarField.level(x: Int, y: Int) = map[y * width + x] ushr 16 and 0xFF
    private fun StarField.lit() = map.indices.filter { map[it] ushr 16 and 0xFF > 0 }

    /** Cell of star [i], as the sky says. */
    private fun cell(place: SkyPlace, view: StarView, i: Int): Pair<Int, Int>? =
        StarSky(place, view).let { if (it.find(i) && it.column in 1f..view.columns - 2f && it.row in 1f..view.rows - 2f) it.column.toInt() to it.row.toInt() else null }

    @Test
    fun brightStarsStandExactlyWhereTheyAre() {
        for (place in places) for ((w, h) in screens) {
            val view = StarView.page(w, h)
            val field = StarField(place, view)
            var seen = 0
            for (i in 0 until 60) {
                val (x, y) = cell(place, view, i) ?: continue
                if (y > h / 2) continue
                assertTrue("star $i at $x, $y of $w", field.level(x, y) > 150)
                seen++
            }
            assertTrue("$seen", seen >= 5)
        }
    }

    /** The belt: three stars in a row, each with dark sky around it, at every pixel size. */
    @Test
    fun theBeltOfOrionIsThreeStars() {
        val belt = listOf(83.0017 to -0.2991, 84.0534 to -1.2019, 85.1897 to -1.9426).map { (a, d) ->
            val ascension = Math.toRadians(a)
            val declination = Math.toRadians(d)
            val v = doubleArrayOf(kotlin.math.cos(declination) * kotlin.math.cos(ascension), kotlin.math.cos(declination) * kotlin.math.sin(ascension), kotlin.math.sin(declination))
            (0 until 200).maxBy { StarCatalog.x[it] * v[0] + StarCatalog.y[it] * v[1] + StarCatalog.z[it] * v[2] }
        }
        for ((w, h) in screens) {
            val view = StarView.page(w, h)
            val field = StarField(losAngeles, view)
            val cells = belt.map { checkNotNull(cell(losAngeles, view, it)) }
            for ((a, b) in cells.zipWithNext()) {
                val steps = maxOf(abs(a.first - b.first), abs(a.second - b.second))
                assertTrue("$steps cells apart at $w", steps >= 2)
                val between = (1 until steps).minOf { k -> field.level(a.first + (b.first - a.first) * k / steps, a.second + (b.second - a.second) * k / steps) }
                assertTrue("$between between them at $w", between < 60)
            }
        }
    }

    @Test
    fun thePleiadesAreAGroupOfPoints() {
        for ((w, h) in screens) {
            val view = StarView.page(w, h)
            val field = StarField(losAngeles, view)
            // Alcyone, the brightest of them
            val v = doubleArrayOf(0.5045, 0.7632, 0.4078)
            val (x, y) = checkNotNull(cell(losAngeles, view, (0 until 400).maxBy { StarCatalog.x[it] * v[0] + StarCatalog.y[it] * v[1] + StarCatalog.z[it] * v[2] }))
            val points = (-6..6).sumOf { dy -> (-6..6).count { dx -> field.level(x + dx, y + dy) > 0 } }
            assertTrue("$points at $w", points >= 4)
        }
    }

    /** The shader reads the tint from a number, and a GPU may do so with half the precision. */
    @Test
    fun tintsAreSafelyWithinTheirRange() {
        val field = StarField(losAngeles, StarView.page(540, 1200))
        val tints = field.lit().map { (field.map[it] ushr 8 and 0xFF) / 255f * 17f % 1f }
        assertTrue(tints.all { t -> listOf(0f, 0.18f, 0.65f, 0.93f, 1f).all { abs(it - t) > 0.002f } })
        fun share(from: Float, to: Float) = tints.count { it > from && it < to } / tints.size.toFloat()
        assertTrue("blue ${share(0f, 0.18f)}", share(0f, 0.18f) in 0.1f..0.45f)
        assertTrue("orange ${share(0.93f, 1f)}", share(0.93f, 1f) in 0.05f..0.35f)
    }

    /** The shader goes on with them for ever where a screen has more cells than the map. */
    @Test
    fun theLastRowAndColumnAreEmpty() {
        for (place in places) for ((w, h) in screens) {
            val field = StarField(place, StarView.page(w, h))
            assertTrue((0 until h).all { field.level(w - 1, it) == 0 })
            assertTrue((0 until w).all { field.level(it, h - 1) == 0 && (field.usedRows >= h || field.level(it, field.usedRows) == 0) })
            assertTrue("the horizon ends the sky", field.usedRows < h * 0.65f)
        }
    }

    @Test
    fun cloudsTakeTheFaintStarsFirst() {
        val field = StarField(losAngeles, StarView.page(216, 480), more = 0.01f)
        val owners = checkNotNull(field.owners)
        val stars = field.lit().groupBy { owners[it] }.toSortedMap()
        val appears = stars.values.map { cells -> cells.maxOf { field.map[it] and 0xFF } }
        assertEquals("by brightness", appears.sorted(), appears)
        // Some eight to fifteen are out behind broken clouds
        assertTrue("${appears.count { it == 0 }}", appears.count { it == 0 } in 4..20)
    }

    @Test
    fun everyPlaceAndHourHasItsOwn() {
        val view = StarView.page(216, 480)
        val field = StarField(losAngeles, view)
        assertArrayEquals(field.map, StarField(losAngeles, view).map)
        assertNotEquals(field.map.toList(), StarField(losAngeles.at(losAngeles.epochSec + SkyPlace.STEP_SEC), view).map.toList())
        // A year later the same hour has the same sky
        val year = StarField(losAngeles.at(losAngeles.epochSec + 365 * 86_400L), view)
        val near = field.spots.cells.toList().chunked(2).count { (x, y) -> (-2..2).any { dy -> (-2..2).any { dx -> x + dx in 0 until 216 && y + dy >= 0 && year.level(x + dx, y + dy) > 100 } } }
        assertTrue("$near of ${field.spots.cells.size / 2}", near > 0.9f * field.spots.cells.size / 2)
    }

    /** A sky is as full as it was with scattered stars, wherever and whenever it is seen. */
    @Test
    fun thereAreNeitherTooFewNorTooMany() {
        for ((w, h) in screens) {
            val shares = places.map { StarField(it, StarView.page(w, h)).lit().count { i -> i / w < h * 0.55f } / (w * h * 0.55f) }
            assertTrue("$w: $shares", shares.all { it in 0.0015f..0.018f })
        }
    }
}
