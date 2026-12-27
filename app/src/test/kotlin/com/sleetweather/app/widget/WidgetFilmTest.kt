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

    @Test
    fun aFilmThatGoesOnIsTheSameToTheLastBit() {
        val film = checkNotNull(draw(high, WidgetMaterial.SKY, 320, 180).film)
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
        for (material in WidgetMaterial.entries) for ((w, h) in listOf(320 to 180, 300 to 90, 90 to 90, 90 to 120)) {
            val new = draw(high, material, w, h)
            val words = draw(high, material, w, h, OldWater(checkNotNull(new.film).light))
            assertArrayEquals("$material $w x $h", new.content, words.content)
            assertNull(words.film)
        }
    }

    /**
     * Films are kept through an update of the app, so it has to be told when it would make them otherwise.
     * If this fails and the change is meant: raise [WidgetFilm.EDITION] and write down the new sum.
     */
    @Test
    fun whoeverChangesThePictureRaisesTheEdition() {
        val sum = CRC32()
        for (material in WidgetMaterial.entries) {
            val picture = draw(high, material, 320, 180)
            val film = checkNotNull(picture.film)
            (listOf(picture.ground, checkNotNull(picture.content)) + film.pictures().take(3)).forEach { pixels ->
                pixels.forEach { argb -> repeat(4) { sum.update(argb ushr 8 * it) } }
            }
        }
        assertEquals("1 b0be640b", "${WidgetFilm.EDITION} ${sum.value.toString(16)}")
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
