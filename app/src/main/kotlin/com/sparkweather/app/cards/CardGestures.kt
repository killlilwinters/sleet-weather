package com.sparkweather.app.cards

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onPlaced

/**
 * Whether the cards are being arranged, and on which city's page. One for the whole screen: the dock
 * then has other buttons, and the pages stay where they are.
 */
@Stable
internal class CardEditing {
    var board by mutableStateOf<CardBoard?>(null)
        private set
    val isActive: Boolean get() = board != null

    /** False while the page moves, or is on its way to the city list. */
    var mayStart: () -> Boolean = { true }

    fun start(board: CardBoard) {
        if (this.board === board) return
        stop()
        this.board = board
        board.startEditing()
    }

    fun stop() {
        board?.stopEditing()
        board = null
    }
}

/**
 * Holding a card picks it up and begins to arrange them all. From then on a short hold is enough, a
 * handle answers at once, and a tap beside the cards ends it. Whatever is quicker than a hold is
 * left to the page, so it scrolls as always.
 *
 * It goes around everything on the page and comes first at every touch (the initial pass): once a
 * card is in hand, nothing on it and nothing that scrolls gets to see the finger any more.
 */
internal fun Modifier.arrangesCards(board: CardBoard, editing: CardEditing): Modifier =
    pointerInput(board, editing) {
        fun Offset.onBoard() = this - board.inPage
        fun Offset.inWindow() = Offset(x, y - board.scrolled)

        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val at = down.position.onBoard()
            val isArranging = editing.board === board
            // Cards under the pinned header are out of reach
            val isBelowHeader = down.position.inWindow().y >= board.viewTop()
            val card = if (isBelowHeader) board.cardAt(at) else null
            val handle = if (isBelowHeader) board.handleAt(at) else null

            if (!isArranging) {
                if (card == null || !editing.mayStart() || board.keepsTouch(card, at)) return@awaitEachGesture
                if (holdsStill(down, viewConfiguration.longPressTimeoutMillis) != Hold.HELD || !editing.mayStart()) return@awaitEachGesture
                editing.start(board)
                board.lift(card, at, down.position.inWindow())
                carry(down, board, mayBeTap = false) { it.position.inWindow() }
                return@awaitEachGesture
            }

            if (handle != null) {
                down.consume()
                board.grab(handle, at, down.position.inWindow())
                val wasTap = carry(down, board, mayBeTap = true) { it.position.inWindow() }
                if (wasTap) board.nextSize(handle)
                return@awaitEachGesture
            }
            if (card != null && board.keepsTouch(card, at)) return@awaitEachGesture
            // Nothing under the finger may take this for a tap
            down.consume()
            if (card == null) {
                if (holdsStill(down, Long.MAX_VALUE) == Hold.TAPPED) editing.stop()
                return@awaitEachGesture
            }
            if (holdsStill(down, HOLD_MS) == Hold.HELD) {
                board.lift(card, at, down.position.inWindow())
                carry(down, board, mayBeTap = false) { it.position.inWindow() }
            }
        }
    }

private enum class Hold { HELD, TAPPED, OTHER }

/** Whether the finger stays where it came down for [millis], alone. */
private suspend fun AwaitPointerEventScope.holdsStill(down: PointerInputChange, millis: Long): Hold {
    val slop = viewConfiguration.touchSlop
    suspend fun AwaitPointerEventScope.watch(): Hold {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id }
            if (change == null || event.changes.size > 1) return Hold.OTHER
            if ((change.position - down.position).getDistance() > slop) return Hold.OTHER
            if (!change.pressed) {
                return if (change.isConsumed) Hold.OTHER else Hold.TAPPED
            }
        }
    }
    return if (millis == Long.MAX_VALUE) watch() else withTimeoutOrNull(millis) { watch() } ?: Hold.HELD
}

/** Leads the card in hand until the finger is gone. True if it never moved further than a tap does. */
private suspend fun AwaitPointerEventScope.carry(
    down: PointerInputChange,
    board: CardBoard,
    mayBeTap: Boolean,
    seen: (PointerInputChange) -> Offset
): Boolean {
    var wasTap = mayBeTap
    var isDone = false
    val start = seen(down)
    val since = down.uptimeMillis
    try {
        while (true) {
            val event: PointerEvent = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { if (it.id != down.id) it.consume() }
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val at = seen(change)
            if ((at - start).getDistance() > viewConfiguration.touchSlop || change.uptimeMillis - since > TAP_MS) wasTap = false
            if (change.positionChanged() && !wasTap) board.follow(at)
            change.consume()
            if (!change.pressed) {
                isDone = true
                break
            }
        }
    } finally {
        // Taken away by the system it goes back
        board.letGo(keeps = isDone)
    }
    return wasTap && isDone
}

private fun CardBoard.keepsTouch(card: BoardCard, at: Offset): Boolean {
    val board = coordinates?.takeIf { it.isAttached } ?: return false
    return card.controls.values.any { it.isAttached && board.localBoundingBoxOf(it, clipBounds = false).contains(at) }
}

/** Picking up a card while they are being arranged. As long as a menu is held to open. */
private const val HOLD_MS = 120L

/** A handle held for longer than this is not a tap. */
private const val TAP_MS = 350L

/** Marks a control on a card that is held or dragged itself, so that holding it does not pick up the card. */
@Composable
internal fun Modifier.keepsTouches(card: BoardCard?): Modifier {
    if (card == null) return this
    val control = remember { Any() }
    DisposableEffect(card) { onDispose { card.controls.remove(control) } }
    return onPlaced { card.controls[control] = it }
}
