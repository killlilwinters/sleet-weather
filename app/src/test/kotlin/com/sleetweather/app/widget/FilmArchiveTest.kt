package com.sleetweather.app.widget

import com.sleetweather.core.model.SkyPlace
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Films outlive the app, the phone's sleep and whatever happens to their files. */
class FilmArchiveTest {
    @get:Rule
    val temp = TemporaryFolder()
    private val folder by lazy { File(temp.root, "films") }
    private val archive by lazy { FilmArchive(folder) }
    private val upright = WidgetDp(360f, 194f)
    private val nearly = WidgetDp(360f, 192.5f)
    private val turned = WidgetDp(612f, 116f)

    private fun bytes(seed: Int, size: Int = 40) = ByteArray(size) { (it * 7 + seed).toByte() }

    private fun roll(content: Int = 5, size: Int = 40) = FilmRoll(
        look = 3, content = content, isTinted = true, description = "Los Angeles. 1.15 m…",
        reels = listOf(
            FilmReel(
                listOf(FilmEdge(upright, 0, 1, 2, 3, 4, bytes(1), bytes(2), bytes(3)), FilmEdge(nearly, 1, 0, 0, 0, 0, bytes(4), bytes(5), null)),
                List(SeaWindow.FRAMES) { listOf(bytes(it, size), bytes(it + 100)) }
            )
        ),
        stills = listOf(StillSize(turned, bytes(6), null))
    )

    private fun assertSame(wanted: FilmRoll, found: FilmRoll?) = assertArrayEquals(FilmArchive.encode(wanted), FilmArchive.encode(checkNotNull(found)))

    @Test
    fun aFilmComesBackAsItWas() {
        assertNull(archive.read(7))
        archive.write(7, roll(), setOf(7))
        // By another run of the app
        assertSame(roll(), FilmArchive(folder).read(7))
        archive.write(7, roll(content = 6), setOf(7))
        assertEquals("one for each widget", 6, archive.read(7)?.content)
        assertEquals(listOf("7.film"), folder.list()?.toList())
    }

    @Test
    fun itFitsOnlyTheSizesItWasMadeFor() {
        assertTrue(roll().fits(listOf(setOf(nearly, upright)), setOf(turned)))
        assertFalse("resized", roll().fits(listOf(setOf(WidgetDp(268f, 194f))), setOf(turned)))
        assertFalse("another screen", roll().fits(listOf(setOf(upright), setOf(nearly)), setOf(turned)))
        assertFalse(roll().fits(listOf(setOf(upright, nearly)), emptySet()))
    }

    @Test
    fun newWordsStandOnTheOldWater() {
        val now = roll().with("0.98 m") { bytes(it.film + 50) }
        assertEquals("0.98 m", now.description)
        assertArrayEquals(bytes(51), now.reels.single().edges[1].content)
        assertArrayEquals("what is behind it stays", bytes(4), now.reels.single().edges[1].ground)
        assertTrue("a still picture would show old figures", now.stills.isEmpty())
        assertEquals("it is still that film", 5, now.content)
    }

    @Test
    fun aBrokenFileIsThrownAway() {
        archive.write(7, roll(), setOf(7))
        val file = File(folder, "7.film")
        val whole = file.readBytes()
        val damage = mapOf(
            "empty" to ByteArray(0),
            "cut off" to whole.copyOf(whole.size / 2),
            "one bit" to whole.copyOf().also { it[whole.size / 3] = (it[whole.size / 3] + 1).toByte() },
            "another version" to whole.copyOf().also { it[7] = 99 },
            "rubbish" to ByteArray(5000) { -1 }
        )
        damage.forEach { (what, bytes) ->
            file.writeBytes(bytes)
            assertNull(what, archive.read(7))
            assertFalse(what, file.exists())
        }
    }

    @Test
    fun deletedWidgetsLeaveNothingBehind() {
        archive.write(7, roll(), setOf(7, 8))
        archive.write(8, roll(), setOf(7, 8))
        archive.part(8, 1).add(0, listOf(bytes(1)))
        archive.delete(8)
        assertEquals(listOf("7.film"), folder.list()?.toList())
        // Nor those whose end nobody has told
        archive.write(9, roll(), setOf(9))
        assertEquals(listOf("9.film"), folder.list()?.toList())
    }

    @Test
    fun aWidgetThatIsToStandStillLosesItsFilmAndTheOneInTheMaking() {
        archive.write(7, roll(), setOf(7, 8))
        archive.write(8, roll(), setOf(7, 8))
        val part = archive.part(7, 1)
        part.add(0, listOf(bytes(0)))
        archive.delete(7)
        // The picture that was just being painted comes too late
        part.add(1, listOf(bytes(1)))
        assertEquals("that of the other one stays", listOf("8.film"), folder.list()?.toList())
        // Switched on again, it is like a new one
        assertNull(archive.read(7))
        assertTrue(archive.part(7, 1).frames.isEmpty())
    }

    @Test
    fun allFilmsTogetherHaveALimit() {
        val large = roll(size = FilmArchive.MOST_BYTES / SeaWindow.FRAMES / 2)
        (1..3).forEach { id ->
            archive.write(id, large, setOf(1, 2, 3))
            File(folder, "$id.film").setLastModified(id * 100_000L)
        }
        assertFalse("made longest ago", archive.has(1))
        assertTrue(archive.has(3))
        assertTrue(checkNotNull(folder.listFiles()).sumOf { it.length() } <= FilmArchive.MOST_BYTES)
        archive.write(3, roll(size = FilmArchive.MOST_BYTES / SeaWindow.FRAMES + 1), setOf(3))
        assertFalse("too large for any place", archive.has(3))
    }

    @Test
    fun aFilmGoesOnWhereTheAppWasEnded() {
        val part = archive.part(7, 1)
        assertTrue(part.frames.isEmpty())
        repeat(3) { part.add(it, listOf(bytes(it), bytes(it + 10))) }
        // Android has ended it in the middle of a picture
        val file = checkNotNull(folder.listFiles()).single()
        file.appendBytes(bytes(1, 9))
        val next = FilmArchive(folder).part(7, 1)
        assertEquals(3, next.frames.size)
        assertArrayEquals(bytes(12), next.frames[2][1])
        next.add(3, listOf(bytes(3), bytes(13)))
        assertEquals(4, archive.part(7, 1).frames.size)
    }

    /** Hours may lie between two runs of the app, and the sky has turned: a film goes on under the stars it began with. */
    @Test
    fun aFilmKeepsTheStarsItBeganWith() {
        val evening = SkyPlace.of(34.0522, -118.2437, 1_798_610_400L)
        val later = evening.at(evening.epochSec + 3 * 3600)
        archive.part(7, 1, evening).add(0, listOf(bytes(0)))
        assertEquals(evening, FilmArchive(folder).part(7, 1, later).seenFrom)
        assertEquals(1, archive.part(7, 1, later).frames.size)
        assertEquals("another film has its own", later, archive.part(7, 2, later).seenFrom)
        folder.deleteRecursively()
        assertEquals(later, archive.part(7, 1, later).seenFrom)
    }

    @Test
    fun theCacheMayBeEmptiedAtAnyMoment() {
        archive.write(1, roll(), setOf(1))
        val part = archive.part(1, key = 7)
        part.add(0, listOf(bytes(0)))
        folder.deleteRecursively()
        assertFalse(archive.has(1))
        assertNull(archive.read(1))
        part.add(1, listOf(bytes(1)))
        assertEquals(0, archive.part(1, key = 7).frames.size)
        archive.write(1, roll(content = 6), setOf(1))
        assertSame(roll(content = 6), archive.read(1))

        // Only the file, while the film is being made
        val next = archive.part(1, key = 8)
        next.add(0, listOf(bytes(0)))
        folder.listFiles().orEmpty().filter { it.name.startsWith("1-") }.forEach(File::delete)
        next.add(1, listOf(bytes(1)))
        assertEquals(0, archive.part(1, key = 8).frames.size)
    }

    @Test
    fun partsOfTwoFilmsNeverMix() {
        archive.part(7, 1).add(0, listOf(bytes(0)))
        assertTrue("other weather", archive.part(7, 2).frames.isEmpty())
        archive.dropPartsBut(7, listOf(2))
        assertTrue(archive.part(7, 1).frames.isEmpty())
        // Somebody who was at the fifth picture when the file was begun anew
        archive.part(7, 1).add(5, listOf(bytes(5)))
        assertTrue(archive.part(7, 1).frames.isEmpty())
        // The film is finished
        archive.write(7, roll(), setOf(7))
        assertEquals(listOf("7.film"), folder.list()?.toList())
        assertNotNull(archive.read(7))
    }
}
