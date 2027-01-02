package com.sleetweather.core.shaders

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMenuAtlasTest {
    private val stages = listOf(IntSize(776, 1170), IntSize(300, 420), IntSize(1400, 900))
    private val menus = listOf(IntSize(690, 760), IntSize(210, 300), IntSize(688, 400))
    private val glyphs = listOf(IntSize(132, 132), IntSize(48, 48), IntSize(900, 60))

    private fun everyAtlas(check: (IntSize, IntSize, IntSize, GlassMenuAtlas) -> Unit) {
        for (i in stages.indices) for (density in listOf(1f, 2.75f, 3.5f)) for (tint in listOf(0f, 0.22f, 1f)) {
            val frost = GlassPanelStyle.frost(tint).value * density
            check(stages[i], menus[i], glyphs[i], GlassMenuAtlas(stages[i], menus[i], glyphs[i], frost, 5f * density))
        }
    }

    private fun at(corner: IntOffset, size: IntSize) =
        Rect(Offset(corner.x.toFloat(), corner.y.toFloat()), Size(size.width.toFloat(), size.height.toFloat()))

    @Test
    fun noPictureTouchesAnother() = everyAtlas { stage, menu, glyph, atlas ->
        val pictures = listOf(
            at(IntOffset.Zero, stage), at(atlas.rowsAt, menu), at(atlas.frostAt, atlas.frost), at(atlas.softAt, atlas.soft), at(atlas.glyphAt, glyph)
        )
        for (i in pictures.indices) for (j in 0 until i) {
            assertFalse("$i and $j on $stage", pictures[i].inflate(0.5f).overlaps(pictures[j].inflate(0.5f)))
        }
        for (picture in pictures) {
            assertTrue("$picture in ${atlas.size}", picture.right <= atlas.size.width && picture.bottom <= atlas.size.height)
        }
    }

    @Test
    fun blurredPicturesAreAsSmallAsTheyWereBlurred() = everyAtlas { stage, menu, _, atlas ->
        // What is sampled lies inside the copy, and no more than one pixel of it is left over
        for ((whole, small, shrunk) in listOf(Triple(stage, atlas.frost, atlas.frostShrunk), Triple(menu, atlas.soft, atlas.softShrunk))) {
            assertTrue(small.width * shrunk >= whole.width && (small.width - 1) * shrunk < whole.width)
            assertTrue(small.height * shrunk >= whole.height && (small.height - 1) * shrunk < whole.height)
        }
    }

    @Test
    fun aMenuNeedsLessThanHalfOfFiveWholePictures() {
        val atlas = GlassMenuAtlas(stages[0], menus[0], glyphs[0], GlassPanelStyle.frost(0.22f).value * 2.75f, 5f * 2.75f)
        assertEquals(776, atlas.size.width)
        assertTrue("${atlas.size}", atlas.size.height < 0.5f * (4 * 1170 + 132))
    }
}
