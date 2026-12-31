package com.sleetweather.app

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import com.sleetweather.app.cards.CardRow
import com.sleetweather.app.cards.GridSizes
import com.sleetweather.app.cards.inRows
import com.sleetweather.app.cards.shape
import com.sleetweather.app.cards.smallCards
import com.sleetweather.app.cards.spots
import com.sleetweather.app.wear.LabWear
import com.sleetweather.app.wind.LabTree
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.ForecastTab
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SavedLocation
import com.sleetweather.core.model.SizedCard
import com.sleetweather.core.model.WeatherCondition
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.model.WeatherSnapshot
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * The parts of a [CityPage] in the order in which they are built, for cards in any order and size. A
 * page with n parts has the first n of them.
 *
 * First comes what a page needs to fill the screen while it is not scrolled, then what such a page
 * does not show, from top to bottom. The hours and the days are two parts: the first has only what
 * shows before the strip or the page is scrolled (see [FirstPicture]), in a card of its full size.
 *
 * With lanes "from top to bottom" goes across both of them.
 */
internal class PagePlan(private val rows: List<CardRow>, windowHeightDp: Float, page: PageRoom = PHONE_PAGE) {
    private sealed interface Part {
        data object Header : Part
        data class Row(val index: Int) : Part
        data class Rest(val card: PageCard) : Part
        data object Footer : Part
    }

    private val parts: List<Part>

    /** How many parts fill the screen. */
    val fillsScreen: Int
    val size: Int get() = parts.size

    /** Dp from the first card's upper edge to that of each row, rather too low than too high. */
    private val tops: List<Float> = if (page.columns == 2) {
        rows.runningFold(0f) { top, row -> top + CardHeights.of(row.form.big ?: row.left) }
    } else {
        val sizes = GridSizes(page.cell, WindowLayout.GAP, page.columns) { CardHeights.own(it) }
        rows.shape().spots(sizes, rows.smallCards).map { it.top }
    }

    init {
        val room = windowHeightDp * (1f - page.cardTop)
        val order = rows.indices.sortedBy { tops[it] }
        val first = order.takeWhile { tops[it] < room }.size
        fun rest(row: CardRow) = listOfNotNull(row.left.card.takeIf { it == PageCard.HOURS || it == PageCard.DAYS }?.let { Part.Rest(it) })
        parts = buildList {
            add(Part.Header)
            for (index in order.take(first)) add(Part.Row(index))
            for (index in order.take(first)) addAll(rest(rows[index]))
            for (index in order.drop(first)) {
                add(Part.Row(index))
                addAll(rest(rows[index]))
            }
            add(Part.Footer)
        }
        fillsScreen = first + 1
    }

    /** Whether [card] is there with [built] parts. A card that is not among the rows is just leaving. */
    fun has(card: PageCard, built: Int): Boolean {
        val row = rows.indexOfFirst { row -> row.cards.any { it.card == card } }
        return if (row < 0) built >= size else parts.indexOf(Part.Row(row)) < built
    }

    fun isWhole(card: PageCard, built: Int): Boolean = parts.indexOf(Part.Rest(card)) < built

    fun hasFooter(built: Int): Boolean = built >= size

    /** Dp of cards that lie above [card]. */
    fun above(card: PageCard): Float = tops[rows.indexOfFirst { row -> row.cards.any { it.card == card } }.let { if (it < 0) rows.size else it }]

    companion object {
        /** Only the header: a city whose weather is not known yet. */
        const val HEADER = 1
    }
}

/** A phone's page, for whoever does not say. */
internal val PHONE_PAGE = WindowLayout.of(width = 393f, height = 852f).page

/** About how high the cards are with the gap below them, in dp. Rather too low, or the first picture has a hole. */
private object CardHeights {
    private const val SQUARE = 150f

    fun of(card: SizedCard): Float = own(card.card) ?: if (card.size.rows == 2) SQUARE * 2 else SQUARE

    /** Of the cards that always have the same height. */
    fun own(card: PageCard): Float? = when (card) {
        PageCard.HOURS -> 190f
        PageCard.DAYS -> 500f
        PageCard.MAP -> 330f
        else -> null
    }
}

/** What a page shows of the things that change by themselves or from another page. */
internal data class PageContent(
    val location: SavedLocation,
    val snapshot: WeatherSnapshot,
    val demoOverride: WeatherCondition?,
    val forecastTab: ForecastTab,
    val note: String?,
    val cards: CardLayout = CardLayout(),
    val windowHeightDp: Float = 0f,
    val page: PageRoom = PHONE_PAGE,
    /** The sky over it. */
    val scene: WeatherSceneState = snapshot.toSceneState(),
    /** See [HeaderSkyline.place]. */
    val skylineOf: SavedLocation = location,
    /** Which day the card of what to wear is for. Only the Display Lab ever names another than the forecast's. */
    val wear: LabWear = LabWear.FORECAST,
    /** The same for the tree of the wind card, null for the forecast's. */
    val tree: LabTree? = null
) {
    /** False until the city's first forecast: there are no figures to show then, only its sky. */
    val hasWeather: Boolean get() = demoOverride != null || snapshot.isLive

    /** The cards this city has something to show on, as they lie. */
    val rows: List<CardRow> by lazy(LazyThreadSafetyMode.NONE) { cards.cards.filter { shows(it.card) }.map(::asShown).inRows() }

    /** The same while the cards are arranged: the waves have a place there even without a card, see [WaveHeightCard]. */
    val rowsToArrange: List<CardRow> by lazy(LazyThreadSafetyMode.NONE) {
        cards.cards.filter { it.card == PageCard.WAVES || shows(it.card) }.map(::asShown).inRows()
    }

    /** Whether there is a wave card that can be resized, and not only an empty place, which has one size. */
    val hasWaveCard: Boolean get() = cards.keepsWaves || hasWaves

    private fun asShown(card: SizedCard): SizedCard =
        if (card.card == PageCard.WAVES && !hasWaveCard) card.copy(size = card.card.standardSize) else card

    /** What to store of [shown], cards as they lie on this page: the wave card keeps its size while it is not there. */
    fun toStore(shown: List<SizedCard>): List<SizedCard> =
        if (hasWaveCard) shown else shown.map { if (it.card == PageCard.WAVES) it.copy(size = cards.sizeOf(it.card)) else it }

    val waveCard: WaveCardState get() = WaveCardState.of(snapshot.waves.takeIf { demoOverride == null }, hasWaves)
    val plan: PagePlan by lazy(LazyThreadSafetyMode.NONE) { PagePlan(rows, windowHeightDp, page) }

    /**
     * Asked of the first hour there is and not of the clock: a card comes and goes with the data only,
     * which waits for the end of a swipe.
     */
    fun shows(card: PageCard): Boolean = when (card) {
        PageCard.WAVES -> hasWaveCard
        PageCard.AIR_QUALITY -> snapshot.airQuality != null
        else -> true
    }

    val hasWaves: Boolean
        get() = demoOverride == null &&
            snapshot.waves?.coversHour(snapshot.hourly.firstOrNull()?.epochSec ?: (System.currentTimeMillis() / 1000)) == true
}

/** How far one city's page is built, and what it shows. */
@Stable
internal class PageAssembly(startsInView: Boolean, first: PageContent, private val isInView: () -> Boolean) {
    private var built by mutableIntStateOf(if (startsInView) first.plan.fillsScreen else 0)
    private var shown by mutableStateOf(first)
    private var latest by mutableStateOf(first)

    /** Once it is, it stays so: a card that is new on it later does not take the page apart. */
    val isComplete: Boolean get() = built == COMPLETE
    val fillsScreen: Boolean get() = built >= shown.plan.fillsScreen
    val isOutdated: Boolean get() = shown != latest
    val isSeen: Boolean get() = isInView()
    val hasWork: Boolean get() = !isComplete || isOutdated

    /** One frame's worth of work. */
    fun advance() {
        if (isOutdated) shown = latest else if (!isComplete) built = if (built + 1 >= shown.plan.size) COMPLETE else built + 1
    }

    /** How many parts to show. A page that comes into view early gets at once what fills the screen. */
    fun parts(isScrolled: () -> Boolean): Int = when {
        isComplete || !isInView() -> built
        isScrolled() -> COMPLETE
        else -> maxOf(built, shown.plan.fillsScreen)
    }

    /** [now] for a page in view; one out of sight keeps what it had until its turn comes. */
    fun content(now: PageContent): PageContent = if (isInView()) now else shown

    fun update(now: PageContent) {
        latest = now
        if (isInView()) shown = now
    }

    companion object {
        /** More parts than any page has. */
        const val COMPLETE = Int.MAX_VALUE
    }
}

/**
 * Builds and updates the cities' pages. All of a page takes several frames' time, which was a hitch
 * in every swipe. So the pages beside the one in view are put together one part per frame while the
 * pager rests, the nearest first, and stand ready before anybody swipes to them.
 */
@Stable
internal class PageAssemblies(
    private val pager: PagerState,
    /** True while a page flies out of its card or back: it shows only what fills the screen, and needs all of the time. */
    private val isInFlight: () -> Boolean = { false },
    /** True while the current page is made ready and cannot be seen yet, so that it too has its time. */
    val isBehindScenes: () -> Boolean = { false }
) {
    private val pages = mutableStateMapOf<Int, PageAssembly>()

    fun add(page: Int, assembly: PageAssembly) {
        pages[page] = assembly
    }

    fun remove(page: Int, assembly: PageAssembly) {
        if (pages[page] === assembly) pages.remove(page)
    }

    private fun next(): PageAssembly? = nextPage(pages, pager.currentPage, isMoving())

    private fun isMoving(): Boolean = pager.isScrollInProgress || isInFlight()

    /** Returns once there is nothing left to build and the pages stand still. */
    suspend fun awaitDone() {
        snapshotFlow { !isMoving() && next() == null }.first { it }
    }

    /** Returns once [page] has all that its first picture shows. */
    suspend fun awaitFirstPicture(page: Int) {
        snapshotFlow { pages[page]?.let { it.fillsScreen && !it.isOutdated } == true }.first { it }
    }

    suspend fun run() {
        while (true) {
            snapshotFlow { next() != null }.first { it }
            withFrameNanos { }
            next()?.advance()
        }
    }

    companion object {
        /** Pages kept on each side: enough for a few flings in a row, before there is time to build more. */
        const val READY_BESIDE = 3

        /**
         * Whose turn it is. During a swipe only a neighbour that could not yet fill the screen: building
         * it now costs less than all at once when it comes into view. A page further away gets only
         * what a fling past it shows; its lower cards wait until it is next door. Building those as
         * well took half of the time after a start, most of it for pages nobody goes to.
         */
        fun nextPage(pages: Map<Int, PageAssembly>, current: Int, isScrolling: Boolean): PageAssembly? = pages.entries
            .filter { (page, assembly) ->
                val isBeside = abs(page - current) <= 1
                when {
                    isScrolling -> isBeside && !assembly.fillsScreen
                    isBeside -> assembly.hasWork
                    else -> !assembly.fillsScreen || assembly.isOutdated
                }
            }
            .minByOrNull { (page, _) -> abs(page - current) }
            ?.value
    }
}

@Composable
internal fun rememberPageAssemblies(
    pager: PagerState,
    isInFlight: () -> Boolean,
    isBehindScenes: () -> Boolean
): PageAssemblies {
    val assemblies = remember(pager) { PageAssemblies(pager, isInFlight, isBehindScenes) }
    LaunchedEffect(assemblies) { assemblies.run() }
    return assemblies
}

/** The assembly of [page], which is to show [content]. */
@Composable
internal fun PageAssemblies.rememberPage(page: Int, pager: PagerState, content: PageContent): PageAssembly {
    // Its cards come with the first forecast, one after another like those of a new page
    val assembly = remember(page, pager, content.hasWeather) {
        val isInView by derivedStateOf { !isBehindScenes() && pager.layoutInfo.visiblePagesInfo.any { it.index == page } }
        PageAssembly(
            startsInView = Snapshot.withoutReadObservation { pager.currentPage == page && !isBehindScenes() },
            first = content
        ) { isInView }
    }
    DisposableEffect(this, assembly) {
        add(page, assembly)
        onDispose { remove(page, assembly) }
    }
    SideEffect { assembly.update(content) }
    return assembly
}

/** Waits for the end of a swipe, so that new data does not redraw a page while it moves. */
internal suspend fun PagerState.awaitRest() {
    snapshotFlow { isScrollInProgress }.first { !it }
}
