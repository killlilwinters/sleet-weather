package com.sleetweather.app.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile

class SeaReelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val columns = 7
    private val rows = 3

    /** One row of sky above them that is not kept. */
    private fun picture(i: Int) = IntArray(columns * (rows + 1)) { k -> if ((k + i) % 5 == 0) 0 else (0xFF shl 24) or (k + i) % 11 }
    private fun kept(i: Int) = picture(i).copyOfRange(columns, columns * (rows + 1))

    private val glints = intArrayOf((0xFF shl 24) or 3, (0xFF shl 24) or 7, 0xFF102030.toInt())

    private fun SeaReel.picture(i: Int) = IntArray(columns * rows).also { read(i, it) }

    @Test
    fun `gives back what was put in, also when it was stopped on the way`() {
        val file = folder.root.resolve("sea")
        SeaReel.Maker.open(file, 5, columns, rows).use { film -> repeat(3) { film.add(picture(it), 1, glints) } }
        SeaReel.Maker.open(file, 5, columns, rows).use { film ->
            assertEquals(3, film.pictures)
            for (i in 3 until 6) film.add(picture(i), 1, glints)
        }
        SeaReel.open(file)!!.use { reel ->
            assertEquals(5, reel.key)
            assertEquals(6, reel.pictures)
            for (i in 0 until 6) assertArrayEquals("picture $i", kept(i), reel.picture(i))
            assertArrayEquals("and round again", kept(1), reel.picture(7))
        }
    }

    @Test
    fun `another sea begins anew`() {
        val file = folder.root.resolve("sea")
        SeaReel.Maker.open(file, 5, columns, rows).use { it.add(picture(0), 1, glints) }
        SeaReel.Maker.open(file, 6, columns, rows).use { assertEquals(0, it.pictures) }
        assertNull("no picture yet", SeaReel.open(file))
    }

    @Test
    fun `a file that is broken, cut off or missing is none`() {
        val file = folder.root.resolve("sea")
        assertNull(SeaReel.open(file))
        file.writeBytes(ByteArray(200) { 3 })
        assertNull(SeaReel.open(file))
        SeaReel.Maker.open(file, 5, columns, rows).use { film -> repeat(4) { film.add(picture(it), 1, glints) } }
        RandomAccessFile(file, "rw").use { it.setLength(it.length() - 1) }
        assertNull(SeaReel.open(file))
    }

    @Test
    fun `a picture that was half written does not count`() {
        val file = folder.root.resolve("sea")
        SeaReel.Maker.open(file, 5, columns, rows).use { film -> repeat(2) { film.add(picture(it), 1, glints) } }
        file.appendBytes(ByteArray(4) { 7 })
        SeaReel.Maker.open(file, 5, columns, rows).use { it.add(picture(2), 1, glints) }
        SeaReel.open(file)!!.use { reel -> for (i in 0 until 3) assertArrayEquals(kept(i), reel.picture(i)) }
    }

    @Test
    fun `glints go out and nothing else does`() {
        val file = folder.root.resolve("sea")
        SeaReel.Maker.open(file, 5, columns, rows).use { it.add(picture(0), 1, glints) }
        val still = SeaPicture(5, columns, kept(0), glints)
        SeaReel.open(file)!!.use { reel ->
            for (film in listOf(reel, still)) {
                assertEquals(rows, film.rows)
                val whole = IntArray(columns * rows).also { film.read(0, it) }
                val dark = IntArray(columns * rows).also { film.read(0, it, shine = 0f) }
                val half = IntArray(columns * rows).also { film.read(0, it, shine = 0.5f) }
                assertArrayEquals(kept(0), whole)
                assertTrue(whole.any { it == glints[0] } && whole.any { it == glints[1] })
                for (k in whole.indices) when (whole[k]) {
                    glints[0], glints[1] -> {
                        assertEquals(glints[2], dark[k])
                        assertTrue(half[k] != whole[k] && half[k] != dark[k])
                    }
                    else -> assertTrue(whole[k] == dark[k] && whole[k] == half[k])
                }
            }
        }
    }
}
