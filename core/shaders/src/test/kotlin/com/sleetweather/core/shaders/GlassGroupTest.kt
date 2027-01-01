package com.sleetweather.core.shaders

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassGroupTest {
    private val look = RestingLook(40f, 0.5f, 1f, Color.White)

    private fun piece(bounds: Rect?, seen: Rect? = bounds, isAtRest: Boolean = true) = GlassPiece().also {
        it.bounds = bounds
        it.seen = seen ?: Rect.Zero
        it.look = look
        it.isAtRest = { isAtRest }
    }

    @Test
    fun onlyWhatRestsAndIsSeenIsDrawnTogether() {
        val shown = piece(Rect(0f, 0f, 100f, 40f))
        val touched = piece(Rect(110f, 0f, 200f, 40f), isAtRest = false)
        val outOfSight = piece(Rect(0f, 900f, 100f, 940f), seen = Rect.Zero)
        val notPlacedYet = piece(null)
        assertEquals(listOf(listOf(shown)), restingPieces(listOf(shown, touched, outOfSight, notPlacedYet)))
        assertTrue(restingPieces(listOf(touched, outOfSight)).isEmpty())
    }

    @Test
    fun noneIsLostWhenThereAreMoreThanFitInOnePass() {
        val many = List(2 * RESTING_GLASS_PIECES + 1) { piece(Rect(0f, it * 50f, 100f, it * 50f + 40f)) }
        val passes = restingPieces(many)
        assertEquals(listOf(RESTING_GLASS_PIECES, RESTING_GLASS_PIECES, 1), passes.map { it.size })
        assertEquals(many, passes.flatten())
    }

    @Test
    fun everyPieceHasASlotOfItsOwn() {
        val pieces = listOf(IntSize(40, 18), IntSize(7, 7), IntSize(120, 24), IntSize(33, 18), IntSize(7, 30), IntSize(64, 18), IntSize(1, 1))
        val atlas = GlassAtlas.of(pieces)
        val slots = pieces.mapIndexed { i, size -> IntRect(atlas.slots[i], size) }
        slots.forEachIndexed { i, slot ->
            assertTrue(slot.left >= 0 && slot.top >= 0 && slot.right <= atlas.size.width && slot.bottom <= atlas.size.height)
            // Not even side by side
            slots.drop(i + 1).forEach { assertFalse(slot.inflate(1).overlaps(it)) }
        }
        assertEquals(IntSize.Zero, GlassAtlas.of(emptyList()).size)
    }

    @Test
    fun aScreenFullOfChipsIsPackedTightly() {
        val chips = List(RESTING_GLASS_PIECES) { IntSize(20 + it * 7 % 31, 18) }
        val atlas = GlassAtlas.of(chips)
        assertTrue(atlas.size.width * atlas.size.height < 1.4f * chips.sumOf { it.width * it.height })
    }

    @Test
    fun piecesDrawnAtOnceKeepTheirPlaces() {
        val whole = Rect(10.4f, 20.6f, 110.4f, 60.6f)
        val cutByItsRow = Rect(120f, 20.6f, 220.2f, 61f)
        val places = GlassPlaces.of(listOf(whole to whole, cutByItsRow to cutByItsRow.copy(right = 170.3f)))
        assertEquals(Offset(10f, 21f), places.corner)
        assertEquals(listOf(Offset.Zero, Offset(110f, 0f)), places.corners)
        assertEquals(listOf(Rect(0f, 0f, 100f, 40f), Rect(110f, 0f, 160f, 41f)), places.seen)
        assertEquals(IntSize(160, 41), places.size)
    }

    @Test
    fun aFrostWorkedOutSmallIsAsWideAsAsked() {
        for (radius in listOf(0.5f, 4f, 6.9f, 9.9f, 13.75f, 20.6f, 35.75f, 80f)) {
            val halvings = FrostSteps.halvings(radius)
            val small = FrostSteps.sigma(FrostSteps.radius(radius, halvings))
            assertEquals("radius $radius", FrostSteps.sigma(radius), small * (1 shl halvings), 0.001f)
            assertTrue("radius $radius", small <= FrostSteps.MOST_SIGMA)
            // As Android does: never halved more often than it has to be
            if (halvings > 0) assertTrue("radius $radius", small * 2f > FrostSteps.MOST_SIGMA)
        }
        assertEquals(IntSize(51, 20), FrostSteps.halved(IntSize(101, 40)))
    }

    @Test
    fun theFrostedAreaKeepsToTheSameStepsAsItsControlsScroll() {
        val source = Rect(0f, 0f, 1080f, 2160f)
        for (y in 0..40) {
            val area = frostedSteps(Rect(33f, 500f + y, 700f, 900f + y), source)!!
            assertEquals(0f, area.left % 16f, 0f)
            assertEquals(0f, area.top % 16f, 0f)
            assertTrue(area.left <= 33f && area.top <= 500f + y && area.right >= 700f && area.bottom >= 900f + y)
        }
        assertEquals(source, frostedSteps(source.inflate(50f), source))
        assertNull(frostedSteps(Rect(0f, 3000f, 100f, 3100f), source))
    }

    @Test
    fun lowGlassBendsLessOfItself() {
        assertEquals(0.24f * 80f, glassBevel(300f, 80f, 40f, density = 2.75f), 0.001f)
        assertEquals(0.6f * 88f, glassBevel(900f, 1500f, 88f, density = 2.75f), 0.001f)
        assertEquals(1f, glassBevel(4f, 2f, 1f, density = 2.75f), 0f)
    }

    /** A group and its single pieces change places unseen only as long as they are one shader. */
    @Test
    fun restingGlassIsTheSameShader() {
        val body = PIXEL_LIQUID_GLASS_AGSL.substringAfter("float2 fragCoord = layerCoord * uStep;").substringBefore("return half4(half3(col * cov)")
        assertTrue(body.length > 1000)
        assertTrue(RESTING_GLASS_AGSL.contains(body.replace("behind(", "behindPiece(uOrigin, ")))
        assertFalse(RESTING_GLASS_AGSL.contains("behind("))
    }

    @Test
    fun theRestingLensReadsNoIcons() {
        assertFalse(RESTING_LENS_AGSL.contains("uIcons"))
        assertFalse(colorManagedAgsl(RESTING_LENS_AGSL).contains("uniform shader"))
    }
}
