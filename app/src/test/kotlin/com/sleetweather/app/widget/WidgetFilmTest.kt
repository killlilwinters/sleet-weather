package com.sleetweather.app.widget

import com.sleetweather.app.TestAppStrings
import com.sleetweather.app.detail.UnitFormat
import com.sleetweather.core.shaders.SeaLight
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.util.zip.CRC32
import javax.imageio.ImageIO

class WidgetFilmTest {
    private fun read(png: ByteArray) = ImageIO.read(png.inputStream()).let { image ->
        IntArray(image.width * image.height) { image.getRGB(it % image.width, it / image.width) }
    }

    @Test
    fun cellsComeBackAsWholePixelsOfTheSameColor() {
        val columns = 9
        val rows = 7
        val cells = IntArray(columns * rows) { if (it % 5 == 0) 0 else 0xFF000000.toInt() or it * 0x020305 }
        // The last column and row are cut off, as where a widget is no whole number of cells wide
        val width = 5 * columns - 3
        val height = 5 * rows - 1
        val shown = read(PalettePng.encode(cells, columns, 5, RowSpans(width, height)))
        assertArrayEquals(IntArray(width * height) { cells[it / width / 5 * columns + it % width / 5] }, shown)
    }

    @Test
    fun outsideTheCornersThereIsNothing() {
        val shown = read(PalettePng.encode(IntArray(16) { -1 }, 4, 4, RowSpans(16, 16) { x, y -> x + y > 6 }))
        assertArrayEquals(IntArray(256) { if (it % 16 + it / 16 > 6) -1 else 0 }, shown)
        assertEquals(-1, shown[16 * 16 - 1])
    }

    @Test
    fun moreColorsThanAPaletteHoldsStayClose() {
        val cells = IntArray(40 * 40) { 0xFF000000.toInt() or (it % 40 * 6 shl 16) or (it / 40 * 6) }
        val shown = read(PalettePng.encode(cells, 40, 1, RowSpans(40, 40)))
        val worst = cells.indices.maxOf { i -> listOf(16, 8, 0).maxOf { kotlin.math.abs((cells[i] shr it and 255) - (shown[i] shr it and 255)) } }
        assertTrue("off by $worst", worst in 1..32)
    }

    @Test
    fun paddingChangesTheSizeAndNotThePicture() {
        val png = PalettePng.encode(IntArray(64) { 0xFF102030.toInt() + it }, 8, 3, RowSpans(24, 24))
        val padded = PalettePng.padded(png, 16 * 1024)
        assertTrue(padded.size >= 16 * 1024)
        assertArrayEquals(read(png), read(padded))
        assertSame("large enough already", png, PalettePng.padded(png, 10))
    }

    @Test
    fun aStampComesBackAndRubbishDoesNot() {
        val stamp = FilmStamp(-12, 345)
        assertEquals(stamp, FilmStamp.decode(stamp.encode()))
        listOf(null, "", "3", "a b", "1 2 3").forEach { assertNull(FilmStamp.decode(it)) }
    }

    @Test
    fun aFilmIsMadeAnewWhenItsLightHasChangedVisibly() {
        fun step(degrees: Float, strength: Float = 1f, isMoon: Boolean = false) = FilmStamp.lightStep(SeaLight(degrees, strength, isMoon))
        assertEquals("the middle of the day", step(61f), step(62f))
        assertNotEquals("at sunset", step(1f), step(4f))
        assertEquals("nothing changes in the dark", step(-20f), step(-50f))
        assertNotEquals("clouds", step(40f), step(40f, 0.2f))
        assertNotEquals("the moon", step(10f), step(10f, isMoon = true))
        // The sun crosses the sky in some fifty films and not in one for every half hour of updates and more
        assertTrue((-14..90).map { step(it.toFloat()) }.distinct().size in 10..30)
    }

    private val painter = WidgetPainter(WidgetGlyphs(Blocks), UnitFormat(TestAppStrings.english()), WidgetSurroundings(density = 2f, pixelSizePx = 5f))

    private fun draw(weather: WidgetSubject.Weather, material: WidgetMaterial, w: Int, h: Int, water: OldWater? = null) =
        painter.draw(WidgetKind.WAVES, weather, WidgetLook(material), emptyList(), w, h, isMoving = water == null, cutRight = if (w > h) 6 else 0, water = water)

    private val high = InventedWeather.content(InventedWeather.snapshot(InventedWeather.rio, LocalDateTime.of(2026, 7, 1, 17, 0), 24, listOf(61), listOf(2f)), light = SeaLight(5f, 0.6f, isMoon = false))

    private fun starry(code: Int = 0) = InventedWeather.content(
        InventedWeather.snapshot(InventedWeather.losAngeles, LocalDateTime.of(2026, 6, 18, 23, 0), 17, listOf(code)), light = SeaLight(-10f, 0f, isMoon = true)
    )

    @Test
    fun aFilmThatGoesOnIsTheSameToTheLastBit() = goesOn(high)

    @Test
    fun soIsOneWithStars() = goesOn(starry())

    private fun goesOn(weather: WidgetSubject.Weather) {
        val film = checkNotNull(draw(weather, WidgetMaterial.SKY, 320, 180).film)
        val whole = film.frames().toList()
        assertEquals(SeaWindow.FRAMES, whole.size)
        for (from in listOf(1, 47, 79)) {
            val rest = WidgetFilm.together(listOf(film), from) { if (from == 47) 3 else 1 }.map { it.single() }.toList()
            assertEquals(SeaWindow.FRAMES - from, rest.size)
            rest.forEachIndexed { i, picture -> assertArrayEquals("picture ${from + i} after a stop at $from", whole[from + i], picture) }
        }
    }

    @Test
    fun wordsOnOldWaterStandAsInANewFilm() {
        for (weather in listOf(high, starry())) for (material in WidgetMaterial.entries) for ((w, h) in listOf(320 to 180, 300 to 90, 90 to 90, 90 to 120)) {
            val new = draw(weather, material, w, h)
            val words = draw(weather, material, w, h, OldWater(checkNotNull(new.film).light))
            assertArrayEquals("$material $w x $h", new.content, words.content)
            assertNull(words.film)
        }
    }

    /** Which pixels of the widget change during the film, above the middle where the sea begins. */
    private fun changingSky(picture: WidgetPicture): Set<Int> {
        val film = checkNotNull(picture.film)
        val first = film.pictures().first()
        val changing = HashSet<Int>()
        film.pictures().forEach { now ->
            for (i in 0 until ((picture.height * 0.45f).toInt() - film.top).coerceAtLeast(0) * film.width) if (now[i] != first[i]) changing += i
        }
        return changing
    }

    @Test
    fun starsMoveInEveryLookAndLayoutAndTheRestOfTheSkyStandsStill() {
        for (material in WidgetMaterial.entries) for ((w, h) in listOf(320 to 180, 320 to 326, 300 to 150, 156 to 156)) {
            val picture = draw(starry(), material, w, h)
            val changing = changingSky(picture)
            assertTrue("$material $w x $h: ${changing.size}", changing.size in 1..w * h / 12)
        }
    }

    /** With all stars at their brightest it would be a sky that no film ever shows. */
    @Test
    fun aWidgetThatStandsStillShowsTheFirstPictureOfItsFilm() {
        for ((w, h) in listOf(320 to 180, 320 to 326, 300 to 90, 156 to 156)) for (weather in listOf(starry(), starry(2), high)) {
            val still = painter.draw(WidgetKind.WAVES, weather, WidgetLook(), emptyList(), w, h)
            assertNull(still.film)
            assertNull("one picture and no more", still.content)
            val moving = painter.draw(WidgetKind.WAVES, weather, WidgetLook(), emptyList(), w, h, isMoving = true)
            val film = checkNotNull(moving.film)
            fun differing(moment: IntArray) = (0 until w * h).count { i ->
                val x = i % w - film.left
                val y = i / w - film.top
                val under = if (x in 0 until film.width && y in 0 until film.height) WidgetCanvas.over(moving.ground[i], moment[y * film.width + x]) else moving.ground[i]
                val shown = WidgetCanvas.over(under, checkNotNull(moving.content)[i])
                listOf(16, 8, 0).any { kotlin.math.abs((shown shr it and 255) - (still.ground[i] shr it and 255)) > 2 }
            }
            val off = differing(film.pictures().first())
            assertTrue("$w x $h: $off pixels differ", off < w * h / 200)
        }
    }

    /** By day, under clouds and in the rain a film is as small as ever. */
    @Test
    fun aSkyWithoutStarsCostsNothing() {
        val day = InventedWeather.content(InventedWeather.clear)
        for (weather in listOf(day, InventedWeather.content(InventedWeather.dusk), InventedWeather.content(InventedWeather.cloudy), starry(3))) {
            val picture = draw(weather, WidgetMaterial.SKY, 320, 326)
            assertTrue("only the sea", checkNotNull(picture.film).top > 100)
        }
        assertEquals(0, checkNotNull(draw(starry(), WidgetMaterial.SKY, 320, 326).film).top)
        // What falls needs the whole window, and hangs before no stars
        val rain = draw(InventedWeather.content(InventedWeather.rain), WidgetMaterial.SKY, 320, 326)
        assertTrue(checkNotNull(rain.film).pictures().first().take(320 * 5).drop(100).take(100).all { it ushr 24 == 255 })
    }

    /** Glass over glass would be darker, and glass that is missing a hole. */
    @Test
    fun aStarsGlassIsInTheFilmOrBehindItAndNeverInBoth() {
        val picture = draw(starry(), WidgetMaterial.GLASS, 320, 326)
        val film = checkNotNull(picture.film)
        for (now in film.pictures().filterIndexed { i, _ -> i % 13 == 0 }) for (y in 40 until 300) for (x in 40 until 280) {
            val moving = now[(y - film.top) * film.width + x] ushr 24 != 0
            assertEquals("$x, $y", moving, picture.ground[y * 320 + x] ushr 24 == 0)
        }
    }

    @Test
    fun noStarStandsAmongTheWords() {
        // Letters are blocks here: whatever moves keeps its distance from them
        val picture = draw(starry(), WidgetMaterial.SKY, 320, 326)
        val front = checkNotNull(picture.content)
        for (at in changingSky(picture)) for (dx in -8..8) {
            val x = at % 320 + dx
            if (x in 4 until 316 && at / 320 > 4) assertTrue("at $x, ${at / 320}", front[at / 320 * 320 + x] ushr 24 < 0x60)
        }
    }

    @Test
    fun sizesThatShareAFilmShareItsStars() {
        val picture = draw(starry(), WidgetMaterial.SKY, 320, 180)
        val narrow = checkNotNull(picture.film)
        val wide = checkNotNull(painter.draw(WidgetKind.WAVES, starry(), WidgetLook(), emptyList(), 326, 180, isMoving = true).film)
        val pairs = WidgetFilm.together(listOf(wide, narrow)) { 1 }.take(3).toList()
        pairs.forEach { (a, b) ->
            val one = read(a)
            val other = read(b)
            for (y in 60 until 120) for (x in 0 until 300) assertEquals(one[y * 326 + x], other[y * 320 + x])
        }
    }

    /** A film of the edition before goes on moving after an update, with its own water and the words of now, until the new one is there. */
    @Test
    fun anOldEditionKeepsItsWaterUntilTheNewFilmIsThere() {
        val old = FilmStamp(place = 1, content = FilmStamp.numberOf(WidgetFilm.EDITION - 1, "weather"))
        val new = FilmStamp(place = 2, content = FilmStamp.numberOf(WidgetFilm.EDITION, "weather"))
        assertNotEquals(old.content, new.content)
        assertEquals("the update empties the widget", FilmPlan.OLD_WATER, FilmPlan.of(old, new, isReady = false, hasWater = true))
        val meanwhile = FilmStamp(new.place, old.content)
        assertEquals(FilmPlan.GO_ON, FilmPlan.of(meanwhile, new, isReady = false, hasWater = true))
        assertEquals(FilmPlan.SHOW, FilmPlan.of(meanwhile, new, isReady = true, hasWater = true))
    }

    @Test
    fun aFilmIsMadeAnewWhenTheCloudsLeaveTheStarsAndNeverForThatByDay() {
        fun step(cover: Float, elevation: Float = -30f) = FilmStamp.starStep(
            com.sleetweather.core.model.WeatherSceneState(
                condition = if (elevation < 0f) com.sleetweather.core.model.WeatherCondition.CLEAR_NIGHT else com.sleetweather.core.model.WeatherCondition.CLEAR_DAY,
                solarElevationDeg = elevation, cloudCover = cover, precipIntensity = 0f, windSpeed = 2f
            )
        )
        assertEquals(listOf(3, 3, 2, 0, 0), listOf(0f, 0.2f, 0.4f, 0.65f, 1f).map { step(it) })
        assertEquals(step(0f, 40f), step(1f, 40f))
    }

    /**
     * Films are kept through an update of the app, so it has to be told when it would make them otherwise.
     * If this fails and the change is meant: raise [WidgetFilm.EDITION] and write down the new sum.
     */
    @Test
    fun whoeverChangesThePictureRaisesTheEdition() {
        val sum = CRC32()
        for (weather in listOf(high, starry())) for (material in WidgetMaterial.entries) {
            val picture = draw(weather, material, 320, 180)
            val film = checkNotNull(picture.film)
            (listOf(picture.ground, checkNotNull(picture.content)) + film.pictures().take(3)).forEach { pixels ->
                pixels.forEach { argb -> repeat(4) { sum.update(argb ushr 8 * it) } }
            }
        }
        assertEquals("3 9099a2ab", "${WidgetFilm.EDITION} ${sum.value.toString(16)}")
    }

    /** Letters that are the same on every computer. */
    private object Blocks : WidgetOutlines {
        override fun advance(text: String, face: WidgetFace, px: Float) = text.length * px / 2f
        override fun fill(text: String, face: WidgetFace, px: Float, x: Float): TextMask {
            val width = (text.length * px / 2f).toInt() + 4
            val height = (px * 1.4f).toInt()
            return TextMask(width, height, (px * 1.05f).toInt(), ByteArray(width * height) { if (it % width % 4 < 2) -1 else 0 })
        }
    }
}
