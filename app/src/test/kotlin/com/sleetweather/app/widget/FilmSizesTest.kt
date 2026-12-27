package com.sleetweather.app.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class FilmSizesTest {
    private fun films(vararg sizes: WidgetDp, density: Float = 3.5f, isLarge: Boolean = false) =
        FilmSizes.of(sizes.toList(), density, isLarge).map { it.toSet() }

    /** What Android's `RemoteViews` shows in a cell of this size: the nearest of those that fit, else the smallest. */
    private fun shownIn(cell: WidgetDp, sizes: List<WidgetDp>): WidgetDp = sizes
        .filter { ceil(cell.width) + 1 > it.width && ceil(cell.height) + 1 > it.height }
        .minByOrNull { (it.width - cell.width) * (it.width - cell.width) + (it.height - cell.height) * (it.height - cell.height) }
        ?: sizes.minBy { it.width * it.height }

    private val lower = WidgetDp(1342 / 3.5f, 964 / 3.5f)
    private val higher = WidgetDp(1342 / 3.5f, 968 / 3.5f)
    private val sideways = WidgetDp(2506 / 3.5f, 440 / 3.5f)

    @Test
    fun twoUprightSizesThatAreNearlyAlikeShareAFilmAndSidewaysHasNone() {
        assertEquals(listOf(setOf(lower, higher)), films(lower, higher, sideways))
    }

    @Test
    fun aWidgetMovesWhicheverOfThemTheLauncherShows() {
        val sizes = listOf(lower, higher, sideways)
        val moving = films(*sizes.toTypedArray()).flatten()
        val shown = (-8..8).map { shownIn(WidgetDp(lower.width, 966 / 3.5f + it / 7f), sizes) }.toSet()
        assertEquals("the launcher can show either", setOf(lower, higher), shown)
        assertTrue(moving.containsAll(shown))
    }

    @Test
    fun oneSizeAlwaysMoves() {
        listOf(lower, sideways, WidgetDp(78f, 88f), WidgetDp(700f, 60f)).forEach { assertEquals(listOf(setOf(it)), films(it)) }
        assertEquals(emptyList<Set<WidgetDp>>(), films())
    }

    @Test
    fun uprightMovesAndSidewaysDoesNotAtAnySizeOfAWidget() {
        // One, two and four columns, one and two rows, on a tall phone and on an old one of 16:9
        listOf(
            WidgetDp(78f, 104f) to WidgetDp(160f, 56f), WidgetDp(166f, 104f) to WidgetDp(338f, 56f),
            WidgetDp(166f, 220f) to WidgetDp(338f, 124f), WidgetDp(350f, 104f) to WidgetDp(716f, 56f),
            WidgetDp(320f, 180f) to WidgetDp(560f, 125f)
        ).forEach { (upright, turned) -> assertEquals("$upright", listOf(setOf(upright)), films(upright, turned)) }
    }

    @Test
    fun aTabletLiesAsOftenAsItStands() {
        val stands = WidgetDp(420f, 260f)
        val lies = WidgetDp(600f, 180f)
        assertEquals(listOf(setOf(stands), setOf(lies)), films(lies, stands, isLarge = true))
    }

    @Test
    fun twoUprightScreensThatReallyDifferHaveAFilmEach() {
        val outer = WidgetDp(372f, 204f)
        val inner = WidgetDp(430f, 178f)
        val outerTurned = WidgetDp(790f, 96f)
        assertEquals(listOf(setOf(outer), setOf(inner)), films(inner, outer))
        assertEquals("the same, whichever screen is in use", films(inner, outer, outerTurned), films(inner, outer))
        // Both screens with a higher and a lower edge, and the inner one turned: as many as there is room for, the upright ones first
        val innerTurned = WidgetDp(500f, 150f)
        val all = arrayOf(innerTurned, outerTurned, inner, inner.copy(height = 179.5f), outer, outer.copy(height = 205f))
        for (isLarge in listOf(false, true)) assertEquals(listOf(4), listOf(films(*all, isLarge = isLarge).onEach { assertEquals(2, it.size) }.sumOf { it.size }))
    }

    @Test
    fun theOrderInWhichTheyAreReportedDoesNotMatter() {
        val sizes = listOf(lower, higher, sideways, WidgetDp(430f, 240f))
        val usual = films(*sizes.toTypedArray())
        assertEquals(2, usual.size)
        fun <T> orders(of: List<T>): List<List<T>> = if (of.isEmpty()) listOf(of) else of.flatMap { first -> orders(of - first).map { listOf(first) + it } }
        orders(sizes).forEach { assertEquals("$it", usual, films(*it.toTypedArray())) }
        assertEquals("nor that one is there twice", usual, films(*(sizes + sizes).toTypedArray()))
    }

    @Test
    fun whatIsLaidOutInAnotherWayDoesNotShare() {
        assertEquals("a pill and a card", 2, films(WidgetDp(166f, 110f), WidgetDp(166f, 113f)).size)
        // A bead is round, so it can stand higher or lower in its cell but not be cut off
        assertEquals(1, films(WidgetDp(78f, 100f), WidgetDp(78f, 102f)).size)
        assertEquals(2, films(WidgetDp(110f, 100f), WidgetDp(110f, 102f)).size)
    }
}
