package com.sleetweather.app.cards

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.ui.geometry.Offset
import com.sleetweather.core.model.CardLayout
import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.PageCard
import com.sleetweather.core.model.SizedCard
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CardMotionTest {
    private val sizes = GridSizes(cell = 175f, gap = 10f)

    @Test
    fun `glass gives way ever less and never beyond its limit`() {
        assertEquals(100f, CardMotion.elastic(100f, 0f, 200f, 34f), 0f)
        var last = 200f
        for (pull in 201..900) {
            val now = CardMotion.elastic(pull.toFloat(), 0f, 200f, 34f)
            assertTrue(now > last - 1e-3f && now - last < 1f && now < 234.01f)
            last = now
        }
        assertEquals(CardMotion.elastic(-50f, 0f, 200f, 34f), -(CardMotion.elastic(250f, 0f, 200f, 34f) - 200f), 1e-3f)
    }

    @Test
    fun `the page scrolls only near its ends, and faster further out`() {
        assertEquals(0f, CardMotion.scrollPull(400f, 100f, 800f, 88f), 0f)
        assertTrue(CardMotion.scrollPull(150f, 100f, 800f, 88f) < 0f)
        assertTrue(CardMotion.scrollPull(790f, 100f, 800f, 88f) > CardMotion.scrollPull(730f, 100f, 800f, 88f))
        assertEquals(-1f, CardMotion.scrollPull(-40f, 100f, 800f, 88f), 0f)
    }

    @Test
    fun `room is made near the hand first`() {
        assertTrue(CardMotion.delayAt(1f) < CardMotion.delayAt(3f))
        assertTrue(CardMotion.springAt(1f).frequency > CardMotion.springAt(3f).frequency)
        assertEquals(CardMotion.delayAt(20f), CardMotion.delayAt(40f), 0f)
    }

    @Test
    fun `a size stays until another one is clearly nearer`() {
        val card = SizedCard(PageCard.UV, CardSize.SMALL)
        fun next(way: Float, now: CardSize, card: SizedCard) =
            CardSizing.nearest(card, sizes.cell + sizes.pitch * way, sizes.cell, now, sizes)
        // A third of the way both stay what they are, and a little earlier or later they do not
        assertEquals(CardSize.SMALL, next(0.33f, CardSize.SMALL, card))
        assertEquals(CardSize.WIDE, next(0.33f, CardSize.WIDE, card))
        assertEquals(CardSize.WIDE, next(0.42f, CardSize.SMALL, card))
        assertEquals(CardSize.SMALL, next(0.24f, CardSize.WIDE, card))
        // From the other end it is the same way
        val wide = card.copy(size = CardSize.WIDE)
        assertEquals(CardSize.WIDE, next(0.67f, CardSize.WIDE, wide))
        assertEquals(CardSize.SMALL, next(0.58f, CardSize.WIDE, wide))
        assertEquals(CardSize.WIDE, next(0.76f, CardSize.SMALL, wide))
        assertEquals(CardSize.LARGE, CardSizing.nearest(card, sizes.width, sizes.width, CardSize.WIDE, sizes))
    }

    @Test
    fun `a pressed card gets shorter in one direction and wider in the other`() {
        val sides = PressedSides()
        sides.set(12f, 0f)
        assertTrue(sides.left > 0f && sides.right < 0f)
        assertTrue(sides.left + sides.right > 0f)
        assertTrue(sides.top < 0f && sides.bottom < 0f)
        sides.set(0f, 0f)
        assertEquals(0f, sides.left + sides.right + sides.top + sides.bottom, 0f)
    }

    /** 120 frames a second, as fast as they are asked for. */
    private class Frames : MonotonicFrameClock {
        var count = 0
        var onDone: () -> Unit = {}
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            yield()
            return onFrame(++count * 8_333_333L).also { onDone() }
        }
    }

    private class Seen(val board: CardBoard) {
        private var before = emptyMap<PageCard, FloatArray>()
        var largestStep = 0f
            private set

        fun look() {
            val now = board.present.associateWith { key ->
                board[key].let { floatArrayOf(it.x.value, it.y.value, it.width.value, it.height.value) }
            }
            for ((card, place) in now) {
                if (card == board.heldCard) continue
                before[card]?.let { old -> for (i in place.indices) largestStep = maxOf(largestStep, abs(place[i] - old[i])) }
            }
            before = now
        }
    }

    private fun withBoard(scrolled: Int = 0, act: suspend (CardBoard, Seen, suspend (Int) -> Unit) -> Unit) = runBlocking {
        val clock = Frames()
        val board = CardBoard(CardLayout().cards.filter { it.card != PageCard.WAVES }.inRows(), ScrollState(scrolled))
        board.measured(columns = 2, cell = 175, gap = 10, density = 1f)
        board.ownHeight(PageCard.AIR_QUALITY, 150f)
        board.ownHeight(PageCard.HOURS, 200f)
        board.ownHeight(PageCard.DAYS, 520f)
        board.ownHeight(PageCard.MAP, 330f)
        val loop = launch(clock, start = CoroutineStart.UNDISPATCHED) { board.run() }
        val seen = Seen(board)
        fun forms() = board.isLive to board.present.map { listOf(it, board[it].size, board[it].hasRoom, board[it].faces) }
        var atEndOfFrame = forms()
        clock.onDone = { atEndOfFrame = forms() }
        act(board, seen) { frames ->
            val until = clock.count + frames
            var idle = 0
            while (clock.count < until && idle < 50) {
                val at = clock.count
                yield()
                if (clock.count == at) idle++ else {
                    idle = 0
                    seen.look()
                    // What comes later is laid out in this frame and only composed in the next, which has crashed
                    assertEquals(atEndOfFrame, forms())
                }
            }
        }
        loop.cancelAndJoin()
    }

    private fun CardBoard.assertAtRest() {
        val places = rows.places(sizes!!)
        for (card in present) with(this[card]) {
            val place = places.getValue(card)
            assertEquals("$card left", place.left, x.value, 0.5f)
            assertEquals("$card top", place.top, y.value, 0.5f)
            assertEquals("$card width", place.width, width.value, 0.5f)
            assertEquals("$card height", place.height, height.value, 0.5f)
            assertFalse(hasRoom)
        }
    }

    @Test
    fun `cards never jump, also when they are sent elsewhere on their way`() = withBoard { board, seen, frames ->
        val card = board[PageCard.PRESSURE]
        board.startEditing()
        frames(30)
        val from = Offset(card.x.value + 80f, card.y.value + 80f)
        board.lift(card, from, from)
        // Up past half of the page, down again and up once more before anything has settled
        for (step in 0..120) {
            val y = from.y - 900f * abs(kotlin.math.sin(step / 24f))
            board.follow(Offset(from.x - step, y))
            frames(1)
        }
        board.letGo()
        frames(400)
        // 120 frames a second: 60 px in one of them would be a leap across a third of a square
        assertTrue("largest step ${seen.largestStep}", seen.largestStep < 60f)
        assertTrue(seen.largestStep > 1f)
        board.assertAtRest()
        board.stopEditing()
        frames(200)
        assertFalse(board.isLive)
    }

    @Test
    fun `a card pulled by its corner grows, the others make room, and all come to rest`() = withBoard { board, seen, frames ->
        // In the left column. On the right the grip is at the other corner
        val card = board[PageCard.MOON]
        var arranged = emptyList<SizedCard>()
        board.onArranged = { cards, _ -> arranged = cards }
        board.startEditing()
        frames(30)
        val corner = Offset(card.x.value + 165f, card.y.value + 165f)
        board.grab(card, corner, corner)
        for (step in 1..40) {
            board.follow(corner + Offset(step * 4.6f, step * 4.6f))
            frames(1)
        }
        assertEquals(CardSize.LARGE, board.rows.inOrder().first { it.card == PageCard.MOON }.size)
        board.letGo()
        frames(400)
        board.assertAtRest()
        assertEquals(CardSize.LARGE, arranged.first { it.card == PageCard.MOON }.size)
        assertEquals(setOf(CardSize.LARGE), card.faces)
        assertTrue("largest step ${seen.largestStep}", seen.largestStep < 60f)
    }

    @Test
    fun `going through all sizes of a card brings its neighbors back`() = withBoard { board, _, frames ->
        val before = board.rows
        board.startEditing()
        for (key in PageCard.entries.filter { it.isResizable && it in board.present }) {
            val card = board[key]
            repeat(key.sizes.size) {
                board.nextSize(card)
                frames(200)
                board.assertAtRest()
            }
            assertEquals("$key", before, board.rows)
        }
    }

    @Test
    fun `cards that change columns take their handles to the other corner, with and without motion`() = withBoard { board, _, frames ->
        for (isCalm in listOf(false, true)) {
            board.reduceMotion = isCalm
            board.startEditing()
            frames(30)
            val (left, right) = board.rows.first { it.right != null }.let { board[it.left.card] to board[it.right!!.card] }
            assertFalse(left.isHandleOnLeft)
            assertTrue(right.isHandleOnLeft)
            val at = Offset(left.x.value + 50f, left.y.value + 50f)
            board.lift(left, at, at)
            for (step in 1..40) {
                board.follow(at + Offset(step * 4.6f, 0f))
                frames(1)
            }
            // The neighbor has its place while the hand still holds the other
            frames(100)
            assertFalse(right.isHandleOnLeft)
            board.letGo()
            frames(300)
            assertTrue(left.isHandleOnLeft)
            board.assertAtRest()
        }
    }

    @Test
    fun `a gesture that is taken away leaves the cards as they were`() = withBoard { board, _, frames ->
        val before = board.rows
        var isArranged = false
        board.onArranged = { _, _ -> isArranged = true }
        val card = board[PageCard.MOON]
        board.startEditing()
        frames(30)
        val at = Offset(card.x.value + 50f, card.y.value + 50f)
        board.lift(card, at, at)
        for (step in 1..30) {
            board.follow(at - Offset(0f, step * 15f))
            frames(1)
        }
        assertFalse(board.rows == before)
        board.letGo(keeps = false)
        frames(400)
        assertEquals(before, board.rows)
        assertFalse(isArranged)
        board.assertAtRest()
    }

    @Test
    fun `a card that comes with new data opens a gap, and one that goes closes it`() = withBoard { board, seen, frames ->
        val without = board.rows
        val with = CardLayout().cards.inRows()
        board.update(with, moves = true)
        frames(300)
        assertTrue(PageCard.WAVES in board.present)
        assertFalse(board.isLive)
        board.update(without, moves = true)
        frames(300)
        assertFalse(PageCard.WAVES in board.present)
        assertFalse(board.isLive)
        assertTrue(seen.largestStep in 0.5f..60f)
    }

    @Test
    fun `cards that come and go above the window move nothing in it`() = withBoard(scrolled = 1400) { board, _, frames ->
        val seen = board.present.filter { board.rows.places(board.sizes!!).getValue(it).bottom > 1400f }
        fun onScreen() = seen.map { board[it].y.value - board.scrolled }
        val without = board.rows
        val before = without.places(board.sizes!!).let { places -> seen.map { places.getValue(it).top - 1400f } }
        for (rows in listOf(CardLayout().cards.inRows(), without)) {
            board.update(rows, moves = true)
            repeat(60) { frame ->
                // The layout tells how high the card is once it is there
                if (frame == 2) board.ownHeight(PageCard.WAVES, 96f)
                onScreen().zip(before).forEach { (now, then) -> assertEquals(then, now, 0.6f) }
                frames(1)
            }
            frames(300)
            assertFalse(board.isLive)
        }
        assertEquals(1400, board.scrolled)
    }

    @Test
    fun `without anybody to see it a change is there at once`() = withBoard { board, _, _ ->
        board.update(CardLayout().cards.inRows(), moves = false)
        assertFalse(board.isLive)
        assertTrue(PageCard.WAVES in board.present)
    }
}

class CardFacesTest {
    @Test
    fun `every size shows only its own at rest`() {
        val at = mapOf(CardSize.SMALL to (0f to 0f), CardSize.WIDE to (1f to 0f), CardSize.LARGE to (1f to 1f))
        for ((rest, place) in at) for (size in CardSize.entries) {
            assertEquals("$size on $rest", if (size == rest) 1f else 0f, CardFaces.shown(size, place.first, place.second), 0f)
        }
    }

    @Test
    fun `one size takes over from another without a mess and without a gap`() {
        for (tall in 0..20) {
            val both = CardFaces.shown(CardSize.WIDE, 1f, tall / 20f) + CardFaces.shown(CardSize.LARGE, 1f, tall / 20f)
            assertTrue("$both at $tall", both in 0.55f..1.05f)
        }
    }
}
