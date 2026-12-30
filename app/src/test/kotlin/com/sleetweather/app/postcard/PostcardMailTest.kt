package com.sleetweather.app.postcard

import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PostcardMailTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun oldCardsAreThrownAwayAndRecentOnesStay() {
        var now = System.currentTimeMillis()
        val tray = PostcardTray(folder.root) { now }
        val first = tray.next("postcard.png").apply { writeText("a") }
        val second = tray.next("postcard.png").apply { writeText("b") }
        // All are called the same, and none is written over
        assertEquals(first.name, second.name)
        assertNotEquals(first, second)
        assertTrue(first.isFile && second.isFile)

        now += PostcardTray.KEPT_MS + 60_000
        tray.tidy()
        assertFalse(first.exists() || second.exists())
    }

    @Test
    fun thereAreNeverMany() {
        val tray = PostcardTray(folder.root)
        repeat(PostcardTray.MOST + 8) { tray.next("postcard.mp4").writeText("$it") }
        assertTrue(folder.root.listFiles().orEmpty().size <= PostcardTray.MOST + 1)
    }

    @Test
    fun nothingToTidyIsNoProblem() = PostcardTray(File(folder.root, "not there")).tidy()

    @Test
    fun cellsOfThePreviewAreWholeAndTheNextCardIsInSight() {
        // Widths and densities of phones, a phone folded across, and the sheet of an unfolded one
        for ((width, height, density) in listOf(Triple(360f, 640f, 3f), Triple(393f, 800f, 2.75f), Triple(411f, 860f, 2.625f), Triple(412f, 870f, 3.5f), Triple(480f, 420f, 2.5f), Triple(640f, 760f, 2.4f))) {
            val stage = PostcardStage(width * density, (height - 390f) * density, density)
            for (shape in PostcardShape.entries) {
                val cell = stage.cellOf(shape)
                assertTrue(shape.rows * cell <= stage.heightPx)
                assertTrue("$width $shape", shape.columns * cell < (width - 2 * PostcardStage.GAP_DP) * density)
                // Large enough to be judged
                assertTrue("$width $shape", shape.rows * cell >= 130 * density)
            }
        }
    }

    @Test
    fun videoHasTheRangeOfVideo() {
        fun value(byte: Byte) = byte.toInt() and 0xFF
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        assertEquals(235, value(PostcardVideo.luma(white)))
        assertEquals(16, value(PostcardVideo.luma(black)))
        for (gray in listOf(white, black, 0xFF808080.toInt())) {
            assertEquals(128, value(PostcardVideo.chromaBlue(gray)))
            assertEquals(128, value(PostcardVideo.chromaRed(gray)))
        }
        assertEquals(240, value(PostcardVideo.chromaBlue(0xFF0000FF.toInt())))
        assertEquals(240, value(PostcardVideo.chromaRed(0xFFFF0000.toInt())))
    }

    @Test
    fun whatIsStoredIsKnownAgain() {
        for (style in PostcardStyle.entries) assertEquals(style, PostcardStyle.of(style.id))
        for (shape in PostcardShape.entries) assertEquals(shape, PostcardShape.of(shape.id))
        assertEquals(PostcardStyle.STAMPS, PostcardStyle.of("of a later version"))
        assertEquals(PostcardShape.PORTRAIT, PostcardShape.of(null))
    }
}
