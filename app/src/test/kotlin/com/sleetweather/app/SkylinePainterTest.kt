package com.sleetweather.app

import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkylinePainterTest {
    private val skylines = Landmark.entries.map { CitySkyline(it) } + listOf(CitySkyline(null, 42), CitySkyline(null, 43))
    private val oneToOne = SkylineGrid(144, 40, 5, 1)

    private fun look(condition: WeatherCondition) = SkylineLook.of(condition.toSceneState())
    private fun CitySkyline.at(condition: WeatherCondition, grid: SkylineGrid = oneToOne) = SkylinePainter.paint(this, look(condition), grid)

    @Test
    fun handDrawnCellsStayAsTheyWereDrawn() {
        val look = look(WeatherCondition.CLEAR_DAY)
        val solid = mapOf('g' to look.light.gold, 'w' to look.light.stone, 't' to look.light.copper, 'r' to look.light.red, '*' to look.light.lamp, 'd' to look.light.ink)
        for (place in Landmark.entries) {
            val skyline = CitySkyline(place)
            val grid = SkylineGrid(170, 40, 5, 1)
            val art = SkylinePainter.paint(skyline, look, grid)
            val pivot = if (skyline.onRight) 170 * 2 / 3 else 170 / 3
            val top = 40 - (if (place == Landmark.GRIFFITH_OBSERVATORY) 11 else 1) - place.rows.size
            // Above the trees, whose crowns are at most 6 high
            for ((y, row) in place.rows.withIndex()) if (top + y < 40 - 12) for ((x, material) in row.withIndex()) {
                val color = art[(top + y) * 170 + pivot - row.length / 2 + x]
                solid[material]?.let { assertEquals("$place $x $y", it, color) }
            }
        }
    }

    @Test
    fun aWholeMultipleEnlargesEveryCellAlike() {
        for (skyline in skylines.filterIndexed { i, _ -> i % 9 == 0 } + skylines.takeLast(2)) for (scale in 2..3) {
            val small = SkylinePainter.paint(skyline, look(WeatherCondition.SNOW), oneToOne)
            val large = SkylinePainter.paint(skyline, look(WeatherCondition.SNOW), SkylineGrid(144 * scale, 40 * scale, 2, scale))
            // The trees are dithered anew in the final cells
            for (y in 0 until 28 * scale) for (x in 0 until 144 * scale) {
                assertEquals(small[y / scale * 144 + x / scale], large[y * 144 * scale + x])
            }
        }
    }

    @Test
    fun wallsAreOpaqueInEveryWeather() {
        for (city in skylines) for (condition in WeatherCondition.entries) {
            assertTrue("$city $condition", city.at(condition).all { it == 0 || it ushr 24 == 0xFF })
        }
    }

    @Test
    fun weatherAndLightKeepTheOutline() {
        for (city in skylines) {
            val day = city.at(WeatherCondition.CLEAR_DAY)
            assertArrayEquals(day, city.at(WeatherCondition.CLEAR_DAY))
            for (condition in WeatherCondition.entries) {
                val other = city.at(condition)
                assertTrue("$city $condition", day.indices.all { (day[it] == 0) == (other[it] == 0) })
            }
            assertFalse(day.contentEquals(city.at(WeatherCondition.CLEAR_NIGHT)))
        }
    }

    @Test
    fun picturesFitAtBothEdges() {
        for (seed in (-32..32).toList() + listOf(Int.MIN_VALUE, Int.MAX_VALUE)) {
            for (grid in listOf(SkylineGrid(86, 24, 8, 1, isReduced = true), SkylineGrid(282, 80, 2, 2), SkylineGrid(212, 40, 4, 1), SkylineGrid(103, 40, 5, 1))) {
                val art = SkylinePainter.paint(CitySkyline(null, seed), look(WeatherCondition.SNOW), grid)
                assertTrue(art.any { it != 0 })
                assertTrue((0 until grid.rows).all { art[it * grid.columns] == 0 && art[(it + 1) * grid.columns - 1] == 0 })
            }
        }
    }

    @Test
    fun snowLiesOnSlopesButNotOnTheSkyOrATip() {
        for (city in skylines) {
            val look = look(WeatherCondition.SNOW)
            val bare = SkylinePainter.paint(city, look, oneToOne, isSnowy = false)
            val snowy = SkylinePainter.paint(city, look, oneToOne)
            assertTrue(bare.indices.any { bare[it] != snowy[it] })
            assertTrue(bare.indices.all { (bare[it] == 0) == (snowy[it] == 0) })
        }
        // Both sides of a gable, and every step of the Empire State
        val rows = CitySkyline(Landmark.EMPIRE_STATE)
        val snowy = rows.at(WeatherCondition.SNOW)
        val snow = LandmarkLight.DAY.snow
        val white = (12 until 38).filter { y -> (48 - 8..48 + 8).any { snowy[y * 144 + it] == snow } }
        assertTrue(white.toString(), white.size >= 4)
        assertTrue((0 until 144 * 3).none { snowy[it] == snow })
    }

    @Test
    fun spiresSurviveCoarseCellsOnBothSidesOfTheSky() {
        for (rows in 24..39) for (place in listOf(Landmark.TOKYO_TOWER, Landmark.EIFFEL_TOWER)) {
            val grid = SkylineGrid((3.6f * rows).toInt(), rows, 8, 1, isReduced = true)
            val skyline = CitySkyline(place)
            val image = skyline.at(WeatherCondition.CLEAR_DAY, grid)
            val mast = image.take(grid.columns).indexOfFirst { it != 0 }
            assertTrue(if (skyline.onRight) mast in grid.columns / 2 until grid.columns else mast in 0 until grid.columns / 2)
            for (row in 0 until rows / 4) {
                val centre = row * grid.columns + mast
                if (place == Landmark.TOKYO_TOWER) assertTrue(image[centre] != 0)
                else assertTrue(image[centre] != 0 || (image[centre - 1] != 0 && image[centre + 1] != 0))
            }
        }
    }

    @Test
    fun cellsHaveTheSizeAndThePlaceOfAllOthers() {
        for (cell in 2..8) for (room in listOf(150, 187, 235, 318, 500)) {
            val grid = SkylineGrid.fit(912, room, room + 17, cell) ?: continue
            assertEquals(cell, grid.cell)
            assertTrue(grid.columns * cell <= 912 && grid.rows * cell <= room + 17)
            assertEquals(grid.isReduced, room + 17 < 40 * cell)
            if (!grid.isReduced) assertEquals(0, grid.columns % grid.scale)
            for (x in listOf(40, 55, 61)) for (foot in 1180..1190) {
                val frame = SkylineFrame.of(grid, x, 970, foot)
                assertEquals(0, (x + frame.left) % cell)
                assertEquals(0, frame.top % cell)
                assertTrue(frame.top + frame.height - foot in 0 until cell)
                assertTrue(frame.left >= 0 && frame.left + frame.width <= 970)
            }
        }
        // Never smaller cells for the sake of the picture
        assertNull(SkylineGrid.fit(912, 180, 190, 8))
        assertNull(SkylineGrid.fit(50, 340, 340, 5))
        // The nearest whole number of times, also a little larger than before
        assertEquals(3, SkylineGrid.fit(849, 235, 252, 2)?.scale)
        assertEquals(1, SkylineGrid.fit(849, 235, 252, 5)?.scale)
        assertEquals(2, SkylineGrid.fit(849, 235, 252, 3)?.scale)
        assertTrue(checkNotNull(SkylineGrid.fit(849, 235, 252, 8)).isReduced)
        // A 1440 px screen has room for the art twice as large at the usual Pixel Size, with fewer houses
        assertEquals(SkylineGrid(252, 80, 5, 2), SkylineGrid.fit(1260, 404, 425, 5))
        // but not where the text would be in its way
        assertEquals(1, SkylineGrid.fit(1260, 360, 381, 5)?.scale)
    }

    /** As before the page has its size, in a short window, or with very large text. */
    @Test
    fun whereThereIsNoRoomThereIsNoSkyline() {
        for (cell in 1..8) for (room in -60..0) for (most in listOf(0, room, room + 21, room + 42)) {
            assertNull(SkylineGrid.fit(912, room, most, cell))
        }
    }

    @Test
    fun lightGoesByTheSkysOwnSigns() {
        fun light(condition: WeatherCondition, elevation: Float) = LandmarkLight.of(WeatherSceneState(condition, elevation, 0.5f, 0f, 0.2f))
        // Orange sky up to a sun of 11 degrees and a little below the horizon
        assertEquals(LandmarkLight.DUSK, light(WeatherCondition.SUNSET, 10f))
        assertEquals(LandmarkLight.DUSK, light(WeatherCondition.SUNSET, -2f))
        // A low sun behind a closed sky colors nothing and lights no lamp
        assertEquals(LandmarkLight.DAY, light(WeatherCondition.CLEAR_DAY, 3f))
        assertEquals(LandmarkLight.DAY, light(WeatherCondition.HEAVY_RAIN, 3f))
        assertEquals(LandmarkLight.NIGHT, light(WeatherCondition.SNOW, -5f))
        assertEquals(LandmarkLight.NIGHT, light(WeatherCondition.CLEAR_NIGHT, 1f))
    }

    @Test
    fun whatDoesNotFallLeavesNoTrace() {
        fun look(condition: WeatherCondition, precip: Float) =
            SkylineLook.of(WeatherSceneState(condition, 20f, 0.9f, precip, 0.2f))
        assertFalse(look(WeatherCondition.SNOW, 0.02f).isSnowy)
        assertTrue(look(WeatherCondition.SNOW, 0.3f).isSnowy)
        assertEquals(LandmarkHaze.CLEAR, look(WeatherCondition.HEAVY_RAIN, 0.02f).haze)
        assertEquals(LandmarkHaze.RAIN, look(WeatherCondition.HEAVY_RAIN, 0.3f).haze)
        assertEquals(LandmarkHaze.FOG, look(WeatherCondition.FOG, 0f).haze)
    }

    @Test
    fun hazeTakesTheFurthestAndTheLowestMost() {
        assertTrue(LandmarkHaze.FOG.loss(3, 0.5f) > LandmarkHaze.FOG.loss(0, 0.5f))
        assertTrue(LandmarkHaze.FOG.loss(3, 0.5f) > LandmarkHaze.RAIN.loss(3, 0.5f))
        assertTrue(LandmarkHaze.FOG.loss(1, 0f) > LandmarkHaze.FOG.loss(1, 1f))
        assertEquals(0f, LandmarkHaze.CLEAR.loss(3, 0f), 0f)
        assertNotEquals(look(WeatherCondition.FOG).sky, look(WeatherCondition.CLEAR_NIGHT).sky)
    }

    @Test
    fun theFadeFollowsTheFingerWithoutSteps() {
        var last = 1f
        for (scroll in 0..400) {
            val way = HeaderCollapse.titleWay(scroll.toFloat(), 700f, 380f)
            assertTrue(HeaderCollapse.titleShift(scroll.toFloat(), 700f, 380f, 8f) in way - 8f..way)
            val alpha = landmarkAlpha(40f, scroll - way, 1f)
            assertTrue(alpha <= last && last - alpha < 0.02f)
            last = alpha
        }
        assertEquals(0f, last, 0f)
    }

    private val longOnes = listOf(
        SkylineGrid(394, 40, 5, 1, isLong = true, gap = 197, footing = 13),
        SkylineGrid(250, 40, 5, 1, isLong = true, gap = 80, footing = 13),
        SkylineGrid(620, 80, 2, 2, isLong = true, gap = 103, footing = 24),
        SkylineGrid(236, 25, 8, 1, isReduced = true, isLong = true, gap = 188, footing = 8),
        SkylineGrid(137, 40, 5, 1, isLong = true, footing = 13)
    )

    private fun CitySkyline.on(grid: SkylineGrid, condition: WeatherCondition = WeatherCondition.CLEAR_DAY) =
        SkylinePainter.paint(this, look(condition), grid)

    @Test
    fun aLongCityReachesFromEndToEnd() {
        for (grid in longOnes) for (city in skylines.filterIndexed { i, _ -> i % 11 == 0 } + skylines.takeLast(2)) {
            val art = city.on(grid)
            assertEquals(grid.columns * (grid.rows + grid.footing), art.size)
            assertTrue(art.all { it == 0 || it ushr 24 == 0xFF })
            // No hole in the ground, and nothing at the very edge
            val foot = (grid.rows - 1) * grid.columns
            assertTrue("$city $grid", (2 * grid.scale until grid.columns - 2 * grid.scale).all { art[foot + it] != 0 })
            assertTrue((0 until grid.rows).all { art[it * grid.columns] == 0 && art[(it + 1) * grid.columns - 1] == 0 })
        }
    }

    @Test
    fun itsWeatherKeepsTheOutlineToo() {
        for (grid in longOnes) for (city in skylines.takeLast(3)) {
            val day = city.on(grid)
            for (condition in WeatherCondition.entries) {
                val other = city.on(grid, condition)
                assertTrue("$city $condition", day.indices.all { (day[it] == 0) == (other[it] == 0) })
            }
        }
    }

    @Test
    fun theGroundFallsApartBehindTheCards() {
        for (grid in longOnes) {
            val art = skylines.last().on(grid)
            fun filled(down: Int): Float {
                val from = grid.footing + 1
                val row = (grid.rows + down) * grid.columns
                return (from until grid.columns - from).count { art[row + it] != 0 } / (grid.columns - 2f * from)
            }
            assertEquals(1f, filled(0), 0f)
            // One row has only every other threshold of the dither, two together say how much is left
            assertTrue(filled(grid.footing - 1) + filled(grid.footing - 2) < 0.7f)
            val half = grid.footing / 2
            assertTrue((0 until half).sumOf { filled(it).toDouble() } > (half until 2 * half).sumOf { filled(it).toDouble() } * 1.5)
        }
    }

    /** It is the phone's city with more houses on both sides, not another one and not a wider one. */
    @Test
    fun theMiddleOfALongCityIsThatOfAPhone() {
        val grid = longOnes[0]
        for (city in skylines) {
            val short = city.at(WeatherCondition.CLEAR_DAY)
            val long = city.on(grid)
            val shift = grid.pivot(city.onRight) - oneToOne.pivot(city.onRight)
            // Away from the phone's ends, where its houses get lower, and above the trees, whose dither goes by the screen
            for (y in 0 until 27) for (x in 30 until 112) assertEquals("$city $x $y", short[y * 144 + x], long[y * grid.columns + x + shift])
        }
    }

    @Test
    fun noPartOfALongCityComesAgain() {
        val grid = longOnes[0]
        for (city in skylines) {
            val art = city.on(grid)
            val heights = (0 until grid.columns).map { x -> (0 until grid.rows).firstOrNull { art[it * grid.columns + x] != 0 } ?: grid.rows }
            val middle = grid.pivot(city.onRight) - if (city.onRight) 96 else 48
            // The middle is what a phone shows, and as it was approved there
            fun isNew(at: Int) = at < middle || at + STRETCH > middle + 144
            val again = (30 until grid.columns - 30 - STRETCH).groupBy { heights.subList(it, it + STRETCH) }.values.filter { it.size > 1 && it.any(::isNew) }
            assertEquals("$city", emptyList<List<Int>>(), again)
        }
    }

    @Test
    fun theBuildingStandsOnACardAndNotOverTheGap() {
        for (columns in 200..640 step 7) for (gap in listOf(columns / 2, columns / 3, columns * 2 / 3)) for (onRight in listOf(false, true)) {
            val pivot = SkylineGrid(columns, 40, 5, 1, isLong = true, gap = gap).pivot(onRight)
            assertTrue("$columns $gap $pivot", kotlin.math.abs(pivot - gap) >= 28)
            assertTrue(pivot - 25 >= 0 && pivot + 25 <= columns)
        }
        // On a phone there is no gap to go by
        assertEquals(48, oneToOne.pivot(false))
        assertEquals(96, oneToOne.pivot(true))
    }

    /** With the font at its usual size, by the windows of real phones: unfolded with and without the sidebar, and folded. */
    @Test
    fun everyWindowOfAFoldableHasItsCity() {
        class Case(val width: Int, val height: Int, val density: Float)
        for (case in listOf(Case(2448, 1848, 2.75f), Case(2076, 2152, 2.4375f), Case(2208, 1840, 2.36f), Case(1223, 1780, 2.75f))) {
            for (isOpen in listOf(false, true)) for (cell in 2..8) {
                val d = case.density
                val layout = WindowLayout.of(case.width / d, case.height / d, isOpen, hasSkylines = true)
                val page = layout.page
                val hero = 217 * d
                val place = HeroGeometry.place(case.height.toFloat(), hero, 30 * d, 52 * d, 18 * d, page.cardTop, longSkylineRoom(d, cell.toFloat()))
                val width = ((page.columns * page.cell + (page.columns - 1) * WindowLayout.GAP) * d).toInt()
                val grid = checkNotNull(skylineGrid(layout, page, d, width, place.room(hero.toInt()), cell)) { "${case.width} $cell" }
                assertTrue(grid.rows * cell <= place.room(hero.toInt()))
                // From one end of the cards to the other, inside their corners
                assertTrue("${case.width} $cell", width - grid.columns * cell in (44 * d).toInt() - 1..(44 * d).toInt() + 3 * cell + 1)
                assertEquals(page.columns > 2, grid.gap >= 0)
            }
        }
    }

    private companion object {
        /** So many heights side by side that are the same twice would be seen. */
        const val STRETCH = 40
    }
}
