package com.sleetweather.app.cards

import com.sleetweather.core.model.CardSize
import com.sleetweather.core.model.SizedCard
import com.sleetweather.core.shaders.SpringSpec
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot

/**
 * Every number behind cards that move and change size, in dp and seconds. The springs are those of
 * Material 3 Expressive for things that move through space: stiffness 380 at a damping of 0.8.
 */
internal object CardMotion {
    /** How a card right beside the one in hand goes to its place. */
    private const val NEAR = 21f

    /** A card further away is slower by this for every square between them ... */
    private const val SLOWER = 1.6f
    private const val SLOWEST = 14f

    /** ... and starts later by this, so that room is made like a wave that runs away from the hand. */
    private const val LATER = 0.018f
    private const val LATEST = 0.11f

    private val Neighbours = List(8) { SpringSpec((NEAR - SLOWER * it / 2f).coerceAtLeast(SLOWEST), 0.8f) }

    fun springAt(squares: Float): SpringSpec = Neighbours[(squares * 2f).toInt().coerceIn(0, Neighbours.lastIndex)]
    fun delayAt(squares: Float): Float = ((squares - 1f) * LATER).coerceIn(0f, LATEST)

    /** The card that was let go. It has the speed of the finger and swings a little further. */
    val Landing = SpringSpec(20f, 0.74f)
    val Lifting = SpringSpec(26f, 0.62f)
    val Pressing = SpringSpec(30f, 0.55f)
    val Appearing = SpringSpec(17f, 0.85f)
    val Height = SpringSpec(20f, 1f)

    /** A card in hand is larger by this at every side. */
    const val LIFT = 5f

    /** While cards are arranged each stands back by this at every side, so all look loose. */
    const val LOOSE = 2.5f

    /** A card in hand presses the others from this far away, which is the gap between two cards. */
    const val REACH = 10f

    /** The most a card gives way at one side before it has to go. */
    const val MOST_PRESSED = 20f

    /** Of what a card gives way at one side: how far the opposite side moves, and how much wider the card gets. */
    const val PUSHED = 0.22f
    const val BULGE = 0.10f

    /** How far a card can be pulled past the page's side or past its largest size, at the most. */
    const val STRETCH = 34f

    /** The other side of a stretched card gives way by this part of the stretch: glass keeps its volume. */
    const val SQUEEZE = 0.45f

    /** Within this distance of the page's upper or lower end a card in hand scrolls the page. */
    const val SCROLL_ZONE = 88f
    const val SCROLL_SPEED = 760f

    /** Seconds over which the speed of the hand is averaged. */
    const val SPEED_SECONDS = 0.035f

    /** What a card starts from when it comes and shrinks to when it goes, as a share of its size. */
    const val BORN = 0.86f

    /** Reduce Motion: seconds for a card to fade out at one place, and again to fade in at the other. */
    const val FADE_SECONDS = 0.12f

    /** The longest step of the clock, or a late frame would throw the cards. */
    const val LONGEST_STEP = 1f / 30f

    /** [value] beyond the range gives way ever less, and never by more than [most]. */
    fun elastic(value: Float, low: Float, high: Float, most: Float): Float = when {
        value > high -> high + soft(value - high, most)
        value < low -> low - soft(low - value, most)
        else -> value
    }

    /** Starts like [depth] and never gets beyond [most]. */
    fun soft(depth: Float, most: Float): Float = if (depth <= 0f) 0f else most * (1f - exp(-depth / most))

    /** How fast to scroll, from -1 to 1, for a finger at [y] between [top] and [bottom]. */
    fun scrollPull(y: Float, top: Float, bottom: Float, zone: Float): Float {
        val up = ((top + zone - y) / zone).coerceIn(0f, 1f)
        val down = ((y - (bottom - zone)) / zone).coerceIn(0f, 1f)
        return down * down - up * up
    }
}

/** Which size a card gets that is being pulled by its corner. */
internal object CardSizing {
    /** In squares: so much nearer another size has to be than the present one. */
    const val STAY = 0.14f

    /**
     * In squares: the size [card] had when the hand took it counts as so much further away. So another
     * one is taken after some 40% of the way, before the card covers half of its neighbour.
     */
    const val EAGER = 0.34f

    /** The size of [card], which it was when the hand came, nearest to [width] by [height] px. [current] stays while in doubt. */
    fun nearest(card: SizedCard, width: Float, height: Float, current: CardSize, sizes: GridSizes): CardSize {
        fun away(size: CardSize): Float =
            hypot(sizes.widthOf(size) - width, sizes.heightOf(card.copy(size = size)) - height) / sizes.pitch +
                if (size == card.size) EAGER else 0f
        val best = card.card.sizes.minBy(::away)
        return if (best != current && away(best) < away(current) - STAY) best else current
    }
}

/**
 * One card between others. While something presses it at one side, that side gives way and the glass
 * keeps its volume, see [CardMotion.PUSHED].
 */
internal class PressedSides {
    var left = 0f
        private set
    var top = 0f
        private set
    var right = 0f
        private set
    var bottom = 0f
        private set

    /** [acrossX] px at the left side, or at the right if negative, and [acrossY] at the top or the bottom. */
    fun set(acrossX: Float, acrossY: Float) {
        val x = abs(acrossX)
        val y = abs(acrossY)
        val wider = y * CardMotion.BULGE
        val taller = x * CardMotion.BULGE
        left = (if (acrossX > 0f) x else -x * CardMotion.PUSHED) - wider
        right = (if (acrossX > 0f) -x * CardMotion.PUSHED else x) - wider
        top = (if (acrossY > 0f) y else -y * CardMotion.PUSHED) - taller
        bottom = (if (acrossY > 0f) -y * CardMotion.PUSHED else y) - taller
    }
}
