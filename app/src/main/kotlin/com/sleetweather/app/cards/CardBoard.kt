package com.sleetweather.app.cards

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import com.sleetweather.core.shaders.GlassCardFrame
import com.sleetweather.core.shaders.SpringSpec
import com.sleetweather.core.shaders.SpringValue
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** Corners of the glass in dp: of square cards at every size, and of those that are always as wide as the page. */
internal object CardCorner {
    const val SQUARE = 28f
    const val WIDE = 30f
}

/** One card on the [CardBoard]: what it is laid out as, where it is and where it wants to be. */
@Stable
internal class BoardCard(val card: PageCard, size: CardSize, private val board: CardBoard) {
    /** Tells the glass where it is. */
    val frame = GlassCardFrame()

    /** The sizes it can have now. With only one there is nothing to resize. */
    var sizes by mutableStateOf(card.sizes)

    /** What the card is once everything has come to rest. */
    var size by mutableStateOf(size)

    /** The sizes whose contents are there. While the size changes these are the old and the new one. */
    var faces by mutableStateOf(setOf(size))

    /** True while the size changes: the card is laid out with room for all it can become. */
    var hasRoom by mutableStateOf(false)

    /** Where the card is drawn, in px of the board, and how much of it. */
    var left by mutableFloatStateOf(0f)
    var top by mutableFloatStateOf(0f)
    var alpha by mutableFloatStateOf(1f)

    /** The corner its handle is on. */
    var isHandleOnLeft by mutableStateOf(false)

    /** The card in hand lies on the others, and stays there until it has landed. */
    var isOnTop by mutableStateOf(false)

    /** The parts of the card that keep their touches for themselves, see [keepsTouches]. */
    val controls = mutableMapOf<Any, LayoutCoordinates>()

    // Everything from here on is plain: only the frame loop and the finger use it
    val x = SpringValue(0f)
    val y = SpringValue(0f)
    val width = SpringValue(0f)
    val height = SpringValue(0f)
    var goal = CardPlace(0f, 0f, 0f, 0f)

    /** The goal it sets out for once [wait] is over. */
    var next: CardPlace? = null
    var wait = 0f
    var spring: SpringSpec = CardMotion.Landing

    val lift = SpringValue(0f)
    val loose = SpringValue(0f)

    /** 0 = not there, 1 = there. */
    val presence = SpringValue(1f)
    var isLeaving = false

    /** Reduce Motion: 1 to 0 while it fades out at the old place, and then back to 1 at the new one. */
    var fade = 1f

    // How far something presses it, and from which side
    val pressX = SpringValue(0f)
    val pressY = SpringValue(0f)
    var sideX = 1f
    var sideY = 1f
    val pressed = PressedSides()

    fun jumpTo(place: CardPlace) {
        goal = place
        next = null
        x.jumpTo(place.left)
        y.jumpTo(place.top)
        width.jumpTo(place.width)
        height.jumpTo(place.height)
    }

    val isAtRest: Boolean
        get() = next == null && fade == 1f &&
            x.isAt(goal.left, CLOSE) && y.isAt(goal.top, CLOSE) && width.isAt(goal.width, CLOSE) && height.isAt(goal.height, CLOSE) &&
            presence.isAt(if (isLeaving) 0f else 1f) && pressX.isAt(0f, CLOSE) && pressY.isAt(0f, CLOSE)

    /** How much of the way from a small card to the full width it has. Read it only where it is drawn. */
    val wideness: Float
        get() = if (!frame.isLive) (if (size.columns == 2) 1f else 0f) else board.shareOf(frame.widthPx)

    /** The same for the height of a large card. */
    val tallness: Float
        get() = if (!frame.isLive) (if (size.rows == 2) 1f else 0f) else board.shareOf(frame.heightPx)

    /** The side of a small card and the width of the page's column, in px. Known once the board is measured. */
    val cellPx: Int get() = board.sizes?.cell?.roundToInt() ?: 0
    val fullPx: Int get() = board.sizes?.width?.roundToInt() ?: 0

    /** Not a small card that lies still: there is more to see, or soon will be. */
    val isMoreThanSmall: Boolean get() = hasRoom || size != CardSize.SMALL

    /** The width of the glass. Read it only where it is drawn. */
    val widthNow: Float get() = if (frame.isLive) frame.widthPx else if (size.columns == 2) fullPx.toFloat() else cellPx.toFloat()

    val isFixed: Boolean get() = board.isFixed

    /** The same for its height. */
    val heightNow: Float get() = if (frame.isLive) frame.heightPx else if (size.rows == 2) fullPx.toFloat() else cellPx.toFloat()

    fun resizeTo(size: CardSize) = board.resize(card, size)

    /** One step up (-1) or down (1). Gives the card's new place among how many, or null if there was no further to go. */
    fun moveBy(by: Int): Pair<Int, Int>? = board.step(card, by)

    /** For a card as high as what is on it, which has just been laid out at that height. */
    fun hasOwnHeight(px: Int) = board.ownHeight(card, px.toFloat())

    private companion object {
        /** Px from the goal that nobody sees. */
        const val CLOSE = 0.4f
    }
}

/**
 * The cards of one city's page. At rest they lie where the layout puts them and this costs nothing.
 * While one is moved or resized, or when a card comes or goes, every card has springs of its own for
 * its place and its size, which only layers and drawing read: nothing is composed or measured for it.
 */
@Stable
internal class CardBoard(rows: List<CardRow>, private val scroll: ScrollState) {
    private val all = PageCard.entries.associateWith { card ->
        BoardCard(card, rows.inOrder().firstOrNull { it.card == card }?.size ?: card.standardSize, this)
    }

    /** The cards as they are to lie. During a move this is what it would be if the hand let go. */
    var rows by mutableStateOf(rows)
        private set

    /** The cards that are there, with those that are just leaving. */
    var present by mutableStateOf(rows.inOrder().map { it.card })
        private set

    /** The cards are drawn where their springs are and not where the layout puts them. */
    var isLive by mutableStateOf(false)
        private set

    /** Cards can be picked up at once, and each shows its handle. */
    var isEditing by mutableStateOf(false)
        private set

    /** 0 = the page as always, 1 = the handles are there. */
    var marks by mutableFloatStateOf(0f)
        private set

    /** Height of all cards while [isLive]. */
    var heightPx by mutableIntStateOf(0)
        private set

    /** Null until the board is measured. */
    var sizes: GridSizes? = null
        private set

    /** Those of [sizes], for whoever has to hear of it when there are others. Never written on a phone, which has two. */
    private var columnsShown by mutableIntStateOf(2)
    private var density = 1f
    private val ownHeights = mutableMapOf<PageCard, Float>()

    /** The board's corner in the root, and in the page that scrolls. */
    private var origin = Offset.Zero
    var inPage = Offset.Zero
        private set

    var coordinates: LayoutCoordinates? = null

    /** The end of the pinned header as the cards were last placed, and what [stay] has to do. */
    private var line = 0f
    private var anchor: PageAnchor? = null
    private var anchoredAt = -1
    private var isElsewhere = false

    /** What is left of the window between the pinned header and the dock, in px. */
    var viewTop: () -> Float = { 0f }
    var viewBottom: () -> Float = { Float.MAX_VALUE }
    val scrolled: Int get() = scroll.value

    var reduceMotion = false
    var onLift: () -> Unit = {}
    var onStep: () -> Unit = {}

    /** The user has made these rows, and [moved] is the card that was in hand. */
    var onArranged: (List<SizedCard>, moved: PageCard) -> Unit = { _, _ -> }

    /** The page of a city that is only looked at: nothing on it changes the order of all cities. */
    var isFixed = false

    private var hand: Hand? = null
    private val marksValue = SpringValue(0f)
    private val height = SpringValue(0f)

    /** The layout has found another size for something. */
    private var isOutdated = false

    /** The last size given without a drag. */
    private var resized: Resized? = null

    /** What came while a card was in hand. */
    private var later: List<CardRow>? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    operator fun get(card: PageCard): BoardCard = all.getValue(card)

    val heldCard: PageCard? get() = hand?.card?.card

    fun shareOf(px: Float): Float = sizes?.let { (px - it.cell) / it.pitch } ?: 0f

    // --- Layout -------------------------------------------------------------------------------

    fun measured(columns: Int, cell: Int, gap: Int, density: Float) {
        this.density = density
        val now = sizes
        if (now != null && now.cell == cell.toFloat() && now.gap == gap.toFloat() && now.columns == columns) return
        if (now != null) Snapshot.withoutReadObservation {
            // Folded and unfolded again without a scroll between, the page is back where it was
            if (anchor == null || scroll.value != anchoredAt) anchor = PageView(inPage.y, line, now.density, rows.places(now)).anchorAt(scroll.value.toFloat())
            isElsewhere = true
        }
        sizes = GridSizes(cell.toFloat(), gap.toFloat(), columns, density) { card -> ownHeights[card] }
        if (Snapshot.withoutReadObservation { columnsShown } != columns) columnsShown = columns
        remeasured()
    }

    /**
     * Cards that are being moved are at once where the new columns have them, or the page would be as long as
     * before for one more frame and could not scroll to where it belongs. The one in hand is let go of in the next.
     */
    fun takeUpColumns() {
        if (!isElsewhere) return
        val grid = sizes ?: return
        Snapshot.withoutReadObservation {
            for ((key, place) in rows.places(grid)) {
                val card = this[key]
                if (card === hand?.card || card.isLeaving) continue
                card.jumpTo(place)
                publish(card)
            }
            height.jumpTo(goalHeight)
            heightPx = height.value.roundToInt()
        }
    }

    /**
     * The page has been measured, with its header, and is about to be placed. If its columns are others than
     * before it is scrolled to where the same card is in view, so that no frame shows anything else.
     */
    fun stay(cardsTop: Float) {
        if (!isElsewhere) return
        val grid = sizes ?: return
        val at = anchor ?: return
        isElsewhere = false
        Snapshot.withoutReadObservation {
            scroll.dispatchRawDelta(PageView(cardsTop, viewTop(), grid.density, rows.places(grid)).scrollFor(at) - scroll.value)
            anchoredAt = scroll.value
        }
    }

    /** The height a card has by itself, for those that are as high as what is on them. */
    fun ownHeight(card: PageCard, px: Float) {
        if (ownHeights.put(card, px) == px) return
        remeasured()
    }

    /** The cards take it up in the next frame: here, in the middle of a layout, the page can no longer scroll along. */
    private fun remeasured() {
        if (!Snapshot.withoutReadObservation { isLive }) return
        isOutdated = true
        wake.trySend(Unit)
    }

    fun placed(inRoot: Offset, inPage: Offset) {
        line = Snapshot.withoutReadObservation { viewTop() }
        if (origin == inRoot && this.inPage == inPage) return
        origin = inRoot
        this.inPage = inPage
        // The page has scrolled under cards that nothing else moves
        if (isLive) for (card in present) publish(this[card])
    }

    // --- What the page shows --------------------------------------------------------------------

    /** New cards, or another order: [moves] when somebody sees it. */
    fun update(new: List<CardRow>, moves: Boolean) {
        if (hand != null) {
            later = new
            return
        }
        if (new == rows) return
        if (!moves || sizes == null) {
            rows = new
            for (sized in new.inOrder()) this[sized.card].settle(sized.size)
            present = new.inOrder().map { it.card }
            if (isLive) settleDown()
            return
        }
        goLive()
        keepInView(new)
        goTo(new, from = null)
    }

    /**
     * When cards come or go above what the window shows, the page is scrolled by as much, and nothing
     * moves on the screen.
     */
    private fun keepInView(new: List<CardRow>) {
        val grid = sizes ?: return
        // With lanes only one of them changes, and the other would be carried off
        if (grid.hasLanes) return
        val line = viewTop() + scroll.value - inPage.y
        val first = present.map { this[it] }.filter { it.goal.bottom > line }.minByOrNull { it.goal.top } ?: return
        // Whatever changes in the window itself is to be seen
        if (first.goal.top - grid.gap > line) return
        val place = new.places(grid)[first.card] ?: return
        val from = first.goal.top
        // At the end of the page it may be less, and the cards go the rest of the way
        val by = scroll.dispatchRawDelta(place.top - from)
        if (by == 0f) return
        for (key in present) {
            val card = this[key]
            if (card.goal.top < from) continue
            card.goal = card.goal.copy(top = card.goal.top + by)
            card.y.value += by
            publish(card)
        }
        height.value += by
        heightPx = height.value.roundToInt()
    }

    /** Sends every card to its place in [new], with a card in hand from there outwards. */
    private fun goTo(new: List<CardRow>, from: BoardCard?) {
        val grid = sizes ?: return
        goLive()
        val order = new.inOrder()
        val places = new.places(grid)
        for (sized in order) {
            val card = this[sized.card]
            if (sized.card !in present || card.isLeaving) {
                if (sized.card !in present) {
                    card.settle(sized.size)
                    card.jumpTo(places.getValue(sized.card))
                    card.presence.jumpTo(0f)
                }
                card.isLeaving = false
            } else if (card !== hand?.card && sized.size != card.size) {
                card.faces += sized.size
                card.hasRoom = true
            }
        }
        val gone = present.filter { card -> order.none { it.card == card } }
        gone.forEach { this[it].isLeaving = true }
        present = order.map { it.card } + gone
        rows = new
        send(places, from)
        wake.trySend(Unit)
    }

    private fun send(places: Map<PageCard, CardPlace>, from: BoardCard?) {
        val grid = sizes ?: return
        for (key in present) {
            val card = this[key]
            val place = places[key] ?: continue
            if (card === hand?.card) continue
            if (card.goal == place) {
                card.next = null
                continue
            }
            if (card.next == place) continue
            val squares = from?.let {
                hypot(
                    card.x.value + card.width.value / 2f - it.x.value - it.width.value / 2f,
                    card.y.value + card.height.value / 2f - it.y.value - it.height.value / 2f
                ) / grid.pitch
            } ?: 0f
            card.next = place
            card.wait = if (reduceMotion) 0f else CardMotion.delayAt(squares)
            card.spring = CardMotion.springAt(squares)
        }
    }

    private fun BoardCard.settle(size: CardSize) {
        this.size = size
        faces = setOf(size)
        hasRoom = false
    }

    // --- Editing ----------------------------------------------------------------------------------

    fun startEditing() {
        if (isEditing || sizes == null) return
        goLive()
        isEditing = true
        wake.trySend(Unit)
    }

    fun stopEditing() {
        if (!isEditing) return
        letGo()
        isEditing = false
        wake.trySend(Unit)
    }

    /** True for the cards at the top, which rain and snow come down on. */
    fun isInFirstRow(card: PageCard): Boolean {
        val grid = sizes.takeIf { columnsShown > 2 }
        if (grid == null || !grid.hasLanes) return rows.firstOrNull()?.let { row -> row.under?.card != card && row.cards.any { it.card == card } } == true
        return rows.places(grid)[card]?.top == 0f
    }

    /** What is under a finger at [at], in px of the board. */
    fun cardAt(at: Offset): BoardCard? {
        val grid = sizes ?: return null
        val places = if (isLive) null else rows.places(grid)
        fun holds(card: PageCard): Boolean {
            val place = places?.get(card)
            if (place != null) return at.x in place.left..place.right && at.y in place.top..place.bottom
            val it = this[card]
            return at.x in it.x.value..it.x.value + it.width.value && at.y in it.y.value..it.y.value + it.height.value
        }
        return present.map { this[it] }.sortedByDescending { it.isOnTop }.firstOrNull { !it.isLeaving && holds(it.card) }
    }

    /** The card whose handle is within reach of [at]. */
    fun handleAt(at: Offset): BoardCard? {
        if (!isEditing) return null
        val reach = HANDLE_TARGET / 2f * density
        return present.map { this[it] }.filter { it.sizes.size > 1 && !it.isLeaving }.map { card ->
            val inside = HANDLE_INSIDE * density
            val x = if (card.isHandleOnLeft) card.x.value + inside else card.x.value + card.width.value - inside
            card to maxOf(abs(at.x - x), abs(at.y - (card.y.value + card.height.value - inside)))
        }.filter { it.second <= reach }.minByOrNull { it.second }?.first
    }

    /**
     * A small card in the right column has its handle on the left: there is no room for a finger on
     * its other side, and that way the glass follows the finger too.
     */
    private fun hasHandleOnLeft(card: BoardCard): Boolean {
        val grid = sizes ?: return false
        return (hand?.takeIf { it.card === card }?.isFromLeft) ?: (card.goal.width < grid.width && grid.isInRightColumn(card.goal.left))
    }

    /** Picks up [card] with a finger at [at] in the board and [seen] in the window of the page. */
    fun lift(card: BoardCard, at: Offset, seen: Offset) {
        val grid = sizes ?: return
        startEditing()
        val move = CardMove(rows, card.card, grid)
        take(Hand(card, rows, grid, at - Offset(card.x.value, card.y.value), seen, move, proposal = move.start))
        onLift()
    }

    /** Takes [card] by its handle. */
    fun grab(card: BoardCard, at: Offset, seen: Offset) {
        val isFromLeft = card.isHandleOnLeft
        val corner = Offset(if (isFromLeft) card.x.value else card.x.value + card.width.value, card.y.value + card.height.value)
        val grid = sizes ?: return
        take(Hand(card, rows, grid, at - corner, seen, null, isFromLeft, card.goal.right, Proposal(rows, rows.places(grid), 0f)))
        card.hasRoom = true
    }

    private fun take(new: Hand) {
        letGo()
        goLive()
        hand = new
        present.forEach { this[it].isOnTop = false }
        new.card.isOnTop = true
        new.card.next = null
        wake.trySend(Unit)
    }

    /** The finger is at [seen] now, in px of the page's window. */
    fun follow(seen: Offset) {
        hand?.seen = seen
    }

    /** Lets the card go where it is proposed, or puts it back where it was picked up. */
    fun letGo(keeps: Boolean = true) {
        val was = hand ?: return
        val grid = sizes ?: return
        val new = if (keeps) rows else was.base
        hand = null
        rows = new
        val card = was.card
        val places = new.places(grid)
        send(places, card)
        card.wait = 0f
        card.spring = CardMotion.Landing
        val place = places.getValue(card.card)
        if (reduceMotion) card.next = place else card.goal = place
        if (new != was.base) onArranged(new.inOrder(), card.card)
        val waiting = later
        later = null
        if (waiting != null && new == was.base) update(waiting, moves = true)
        wake.trySend(Unit)
    }

    /** Gives [card] the next size there is, for a tap on its handle. */
    fun nextSize(card: BoardCard) {
        val sizes = card.sizes
        val now = rows.inOrder().first { it.card == card.card }.size
        resize(card.card, sizes[(sizes.indexOf(now) + 1) % sizes.size])
    }

    fun resize(card: PageCard, size: CardSize) {
        val grid = sizes ?: return
        // From one size to the next and back again the others return to where they were
        val base = resized?.takeIf { it.card == card && it.rows == rows }?.base ?: rows
        val new = base.resized(card, size, grid).rows
        if (new == rows) return
        resized = Resized(card, base, new)
        goTo(new, this[card])
        onStep()
        onArranged(new.inOrder(), card)
    }

    fun step(card: PageCard, by: Int): Pair<Int, Int>? {
        val order = rows.inOrder().stepped(card, by, sizes) ?: return null
        goTo(order.inRows(), this[card])
        onStep()
        onArranged(order, card)
        return order.indexOfFirst { it.card == card } + 1 to order.size
    }

    // --- The frame loop -----------------------------------------------------------------------------

    /** Moves the cards for as long as anything does. Runs with the page. */
    suspend fun run() {
        while (true) {
            wake.receive()
            var last = 0L
            var moves = isLive
            while (moves) {
                withFrameNanos { now ->
                    if (isLive && isMoving) {
                        val seconds = if (last == 0L) FIRST_STEP else ((now - last) / 1e9f).coerceAtMost(CardMotion.LONGEST_STEP)
                        last = now
                        step(seconds)
                    } else {
                        // Inside the frame, so that the cards are composed anew before they are laid out for it
                        if (isLive) settleDown()
                        moves = false
                    }
                }
            }
        }
    }

    private val isMoving: Boolean
        get() = hand != null || isOutdated || !marksValue.isAt(if (isEditing) 1f else 0f) || !height.isAt(goalHeight, 0.4f) ||
            present.any { key -> this[key].let { !it.isAtRest || !it.lift.isAt(0f) || !it.loose.isAt(looseGoal) } }

    private val looseGoal: Float get() = if (isEditing && !reduceMotion) 1f else 0f
    private val goalHeight: Float get() = sizes?.let { rows.height(it) } ?: 0f

    private fun goLive() {
        if (isLive) return
        val grid = sizes ?: return
        val places = rows.places(grid)
        for (key in present) {
            val card = this[key]
            card.jumpTo(places.getValue(key))
            card.presence.jumpTo(1f)
            card.fade = 1f
            publish(card)
        }
        height.jumpTo(rows.height(grid))
        heightPx = height.value.roundToInt()
        isLive = true
    }

    /** Everything has arrived: the layout takes over again, unless the cards are still being arranged. */
    private fun settleDown() {
        val grid = sizes ?: return
        val gone = present.filter { this[it].isLeaving }
        if (gone.isNotEmpty()) {
            present = present - gone.toSet()
            gone.forEach { key -> this[key].also { it.isLeaving = false }.frame.rest() }
        }
        val places = rows.places(grid)
        for (sized in rows.inOrder()) {
            val card = this[sized.card]
            if (card.size != sized.size || card.hasRoom || card.faces.size > 1) card.settle(sized.size)
            card.isOnTop = false
            card.jumpTo(places.getValue(sized.card))
            card.lift.jumpTo(0f)
            card.loose.jumpTo(looseGoal)
            card.presence.jumpTo(1f)
            publish(card)
        }
        height.jumpTo(goalHeight)
        heightPx = height.value.roundToInt()
        marksValue.jumpTo(if (isEditing) 1f else 0f)
        marks = marksValue.value
        if (isEditing) return
        isLive = false
        for (key in present) this[key].frame.rest()
    }

    private fun step(seconds: Float) {
        val grid = sizes ?: return
        if (isOutdated) {
            isOutdated = false
            // The window has another size: what was in hand belonged to other places
            if (hand?.let { it.grid !== grid } == true) letGo(keeps = false)
            if (hand == null) keepInView(rows)
            send(rows.places(grid), hand?.card)
        }
        hand?.let { carry(it, grid, seconds) }
        val held = hand?.card
        for (key in present) {
            val card = this[key]
            if (card !== held) travel(card, seconds)
            card.lift.advance(if (card === held) 1f else 0f, CardMotion.Lifting, seconds)
            card.loose.advance(looseGoal, CardMotion.Lifting, seconds)
            card.presence.advance(if (card.isLeaving) 0f else 1f, CardMotion.Appearing, seconds)
        }
        for (key in present) {
            val card = this[key]
            press(card, held, seconds)
            publish(card)
        }
        height.advance(goalHeight, CardMotion.Height, seconds)
        heightPx = height.value.roundToInt()
        marksValue.advance(if (isEditing) 1f else 0f, CardMotion.Appearing, seconds)
        marks = marksValue.value.coerceIn(0f, 1f)
    }

    /** One frame of a card's own way. */
    private fun travel(card: BoardCard, seconds: Float) {
        card.next?.let {
            card.wait -= seconds
            if (card.wait <= 0f) {
                if (reduceMotion) {
                    // It goes out at the old place and comes back at the new one
                    card.fade -= seconds / CardMotion.FADE_SECONDS
                    if (card.fade <= 0f) {
                        card.fade = 0f
                        card.jumpTo(it)
                    }
                } else {
                    card.goal = it
                    card.next = null
                }
            }
        }
        if (reduceMotion) {
            if (card.next == null) card.fade = (card.fade + seconds / CardMotion.FADE_SECONDS).coerceAtMost(1f)
            return
        }
        card.x.advance(card.goal.left, card.spring, seconds)
        card.y.advance(card.goal.top, card.spring, seconds)
        card.width.advance(card.goal.width, card.spring, seconds)
        card.height.advance(card.goal.height, card.spring, seconds)
    }

    /** One frame of the card in hand, and what the others make of it. */
    private fun carry(hand: Hand, grid: GridSizes, seconds: Float) {
        val card = hand.card
        val pull = CardMotion.scrollPull(hand.seen.y, viewTop(), viewBottom(), CardMotion.SCROLL_ZONE * density)
        if (pull != 0f && hand.hasMoved) scroll.dispatchRawDelta(pull * CardMotion.SCROLL_SPEED * density * seconds)
        // Where the finger is on the board now that the page may have scrolled
        val at = Offset(hand.seen.x - inPage.x, hand.seen.y + scroll.value - inPage.y) - hand.grip
        val most = CardMotion.STRETCH * density

        if (hand.move != null) {
            card.x.follow(CardMotion.elastic(at.x, 0f, grid.boardWidth - card.width.value, most), seconds)
            card.y.follow(CardMotion.elastic(at.y, 0f, goalHeight - card.height.value, most * 2f), seconds)
            card.width.advance(card.goal.width, CardMotion.Landing, seconds)
            card.height.advance(card.goal.height, CardMotion.Landing, seconds)
            val proposal = hand.move.near(card.x.value + card.width.value / 2f, card.y.value + card.height.value / 2f, hand.proposal)
            if (proposal === hand.proposal) return
            hand.proposal = proposal
            take(proposal, card)
            return
        }

        // Each size the card can take has its contents ready, one of them a frame
        if (hand.hasMoved) card.sizes.firstOrNull { it !in card.faces }?.let { card.faces += it }
        val sized = hand.base.inOrder().first { it.card == card.card }
        val lowest = card.sizes.minOf { grid.heightOf(sized.copy(size = it)) }
        val rawWidth = if (hand.isFromLeft) hand.right - at.x else at.x - card.x.value
        val rawHeight = at.y - card.y.value
        val width = CardMotion.elastic(rawWidth, grid.cell, grid.width, most)
        val height = CardMotion.elastic(rawHeight, lowest, grid.width, most)
        val overWidth = width - rawWidth.coerceIn(grid.cell, grid.width)
        val overHeight = height - rawHeight.coerceIn(lowest, grid.width)
        card.width.follow(width - overHeight * CardMotion.SQUEEZE, seconds)
        card.height.follow(height - overWidth * CardMotion.SQUEEZE, seconds)
        if (hand.isFromLeft) card.x.follow(hand.right - card.width.value, seconds)
        // One that has to go over to the other lane for its new size does so once it is let go
        val place = hand.proposal.places.getValue(card.card).takeIf { !grid.hasLanes || hand.isFromLeft || it.left == hand.start.left } ?: hand.start
        card.y.advance(place.top, CardMotion.Landing, seconds)
        if (!hand.isFromLeft) card.x.advance(place.left, CardMotion.Landing, seconds)

        val size = CardSizing.nearest(sized, rawWidth, rawHeight, hand.size, grid)
        if (size == hand.size) return
        hand.size = size
        hand.proposal = hand.base.resized(card.card, size, grid)
        take(hand.proposal, card)
    }

    private fun take(proposal: Proposal, from: BoardCard) {
        rows = proposal.rows
        from.goal = proposal.places.getValue(from.card)
        send(proposal.places, from)
        onStep()
    }

    /** What the card in hand does to one it comes near: the side towards it gives way. */
    private fun press(card: BoardCard, held: BoardCard?, seconds: Float) {
        var depthX = 0f
        var depthY = 0f
        var sideX = card.sideX
        var sideY = card.sideY
        if (held != null && held !== card && !reduceMotion) {
            val reach = (CardMotion.REACH + CardMotion.LIFT * held.lift.value) * density
            val acrossX = min(held.x.value + held.width.value + reach - card.x.value, card.x.value + card.width.value + reach - held.x.value)
            val acrossY = min(held.y.value + held.height.value + reach - card.y.value, card.y.value + card.height.value + reach - held.y.value)
            // The side it comes from is the one it is not yet far beyond
            if (acrossX > 0f && acrossY > 0f) {
                if (acrossX < acrossY) {
                    depthX = acrossX
                    sideX = if (held.x.value + held.width.value / 2f < card.x.value + card.width.value / 2f) 1f else -1f
                } else {
                    depthY = acrossY
                    sideY = if (held.y.value + held.height.value / 2f < card.y.value + card.height.value / 2f) 1f else -1f
                }
            }
        }
        val most = CardMotion.MOST_PRESSED * density
        // A side swings back before the opposite one can give way
        if (sideX != card.sideX && abs(card.pressX.value) < density) card.sideX = sideX
        if (sideY != card.sideY && abs(card.pressY.value) < density) card.sideY = sideY
        card.pressX.advance(if (sideX == card.sideX) CardMotion.soft(depthX, most) else 0f, CardMotion.Pressing, seconds)
        card.pressY.advance(if (sideY == card.sideY) CardMotion.soft(depthY, most) else 0f, CardMotion.Pressing, seconds)
        card.pressed.set(card.pressX.value * card.sideX, card.pressY.value * card.sideY)
    }

    /** Hands a card's place on to its layer and its glass. */
    private fun publish(card: BoardCard) {
        val grown = (CardMotion.LIFT * card.lift.value * (if (reduceMotion) 0f else 1f) - CardMotion.LOOSE * card.loose.value) * density
        val shrunk = if (reduceMotion) 0f else (1f - CardMotion.BORN) / 2f * (1f - card.presence.value)
        val left = (card.x.value - grown + card.pressed.left + card.width.value * shrunk).roundToInt().toFloat()
        val top = (card.y.value - grown + card.pressed.top + card.height.value * shrunk).roundToInt().toFloat()
        val right = (card.x.value + card.width.value + grown - card.pressed.right - card.width.value * shrunk).roundToInt().toFloat()
        val bottom = (card.y.value + card.height.value + grown - card.pressed.bottom - card.height.value * shrunk).roundToInt().toFloat()
        card.left = left
        card.top = top
        card.alpha = (card.fade * card.presence.value).coerceIn(0f, 1f)
        card.isHandleOnLeft = hasHandleOnLeft(card)
        card.frame.lift = card.lift.value.coerceIn(0f, 1.2f)
        card.frame.moveTo(
            corner = origin + Offset(left, top),
            topInPage = inPage.y + top,
            width = (right - left).coerceAtLeast(1f),
            height = (bottom - top).coerceAtLeast(1f),
            contentX = (right - left - card.width.value) / 2f,
            contentY = (bottom - top - card.height.value) / 2f,
            onBoard = Offset(left, top)
        )
        // The one card that can be resized and is rounder in the form it has always had
        if (card.card == PageCard.AIR_QUALITY) {
            val wide = CardFaces.shown(CardSize.WIDE, card.wideness, card.tallness)
            card.frame.radiusPx = (CardCorner.SQUARE + (CardCorner.WIDE - CardCorner.SQUARE) * wide) * density
        }
    }

    /** Is where the finger is, and has its speed for when it is let go. */
    private fun SpringValue.follow(to: Float, seconds: Float) {
        val now = (to - value) / seconds.coerceAtLeast(0.001f)
        velocity += (now - velocity) * (1f - exp(-seconds / CardMotion.SPEED_SECONDS))
        value = to
    }

    /** A finger on a card, or on its handle if there is no [move]. */
    private class Hand(
        val card: BoardCard,
        val base: List<CardRow>,
        val grid: GridSizes,
        /** From the card's corner to the finger. */
        val grip: Offset,
        seen: Offset,
        val move: CardMove?,
        val isFromLeft: Boolean = false,
        /** The side that stays when the left one is pulled. */
        val right: Float = 0f,
        var proposal: Proposal
    ) {
        /** Where the card lay when it was taken. */
        val start: CardPlace = proposal.places.getValue(card.card)
        var hasMoved = false
            private set
        var seen = seen
            set(value) {
                if (value != field) hasMoved = true
                field = value
            }
        var size = base.inOrder().first { it.card == card.card }.size
    }

    /** [card] got another size, which made [rows] of [base]. */
    private class Resized(val card: PageCard, val base: List<CardRow>, val rows: List<CardRow>)

    companion object {
        /** Dp across the area that takes hold of a handle, whose middle is this far inside the card's corner. */
        const val HANDLE_TARGET = 48f
        const val HANDLE_INSIDE = 10f
        private const val FIRST_STEP = 1f / 120f
    }
}
