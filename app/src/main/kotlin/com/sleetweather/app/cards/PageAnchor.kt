package com.sleetweather.app.cards

import com.sleetweather.core.model.PageCard
import kotlin.math.abs

/*
 * What stays in view when a page gets other columns, because a phone is folded or unfolded, turned, or
 * the sidebar comes. The same offset would show something else entirely: two lanes are half as long as one.
 */

/**
 * What stood at the pinned header. Without a [card] the header was still on its way there, and had come as
 * far as [share] says.
 */
internal class PageAnchor(
    val card: PageCard?,
    /** Of the card's height, or below 0 how many dp it was still away from the header. */
    val share: Float
)

/** A page as it lies in the window. All in px. */
internal class PageView(
    /** Where the cards begin below the window's top while nothing is scrolled, and where the pinned header ends. */
    private val cardsTop: Float,
    private val line: Float,
    private val density: Float,
    private val places: Map<PageCard, CardPlace>
) {
    /** How far the page is scrolled as its header is pinned. */
    private val pinnedAt: Float get() = (cardsTop - line).coerceAtLeast(1f)

    fun anchorAt(scroll: Float): PageAnchor {
        if (scroll < pinnedAt || places.isEmpty()) return PageAnchor(null, (scroll / pinnedAt).coerceIn(0f, 1f))
        val at = scroll - pinnedAt
        // One that is mostly under the header has been read
        val (card, place) = places.entries.filter { it.value.centerY > at }.minByOrNull { abs(it.value.top - at) } ?: places.entries.last()
        return PageAnchor(card, if (place.top <= at) ((at - place.top) / place.height).coerceAtMost(1f) else (at - place.top) / density)
    }

    /** The upper and lower edge of [card] below the pinned header. */
    fun edgesOf(card: PageCard, scroll: Float): Pair<Float, Float> =
        places.getValue(card).let { it.top + pinnedAt - scroll to it.bottom + pinnedAt - scroll }

    fun scrollFor(anchor: PageAnchor): Float {
        val place = anchor.card?.let { places[it] } ?: return anchor.share * pinnedAt
        // The header stays pinned, also over the first card of a lane that stood further down before
        return pinnedAt + (place.top + anchor.share * (if (anchor.share < 0f) density else place.height)).coerceAtLeast(0f)
    }
}
