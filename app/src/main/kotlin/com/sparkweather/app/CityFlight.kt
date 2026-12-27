package com.sparkweather.app

import kotlin.math.abs

/**
 * One value on its way to a goal: it goes on at the speed it has, slows down once, and is there after
 * a fixed time with no speed left. A spring is never quite there. The little that a city gives past its
 * goal is [FlightSwell]'s, so that this one stays quick and is done when the city can be used.
 *
 * With s from 0 to 1 it is `goal + (from - goal) (1 - s)^3 (1 + 3s) + speed s (1 - s)^3`: position and
 * speed at the start are given, speed and its change at the end are zero. Set anew for every flight
 * and only read while it runs.
 */
internal class FlightPath {
    private var from = 0f
    var goal = 0f
        private set
    private var speed = 0f
    var seconds = 0f
        private set

    /** [speed] is per second. [most] is how long it may take; something fast and near is there sooner. */
    fun start(from: Float, goal: Float, speed: Float, most: Float) =
        startFor(FlightMotion.secondsFor(from, goal, speed, most), from, goal, speed)

    /** Takes [seconds] in any case. Something fast goes past its goal and comes back meanwhile. */
    fun startFor(seconds: Float, from: Float, goal: Float, speed: Float) {
        this.from = from
        this.goal = goal
        this.speed = speed
        this.seconds = seconds
    }

    /**
     * Takes up all of [speed] however near the goal is, and gives way past it: for a page that the fingers
     * open again. The faster and nearer it is, the sooner it is still, so that it never gives much.
     */
    fun carryOn(from: Float, goal: Float, speed: Float, most: Float) {
        val way = goal - from
        startFor(if (speed * way > 0f) minOf(most, (3f * abs(way) + FlightMotion.GIVE) / abs(speed)) else most, from, goal, speed)
    }

    /** Only slows down, over the way that this takes. For what the fingers have let go of. */
    fun coast(from: Float, speed: Float, seconds: Float) {
        this.from = from
        this.speed = speed
        this.seconds = seconds
        goal = from + speed * seconds / 4f
    }

    fun at(time: Float): Float {
        if (time >= seconds) return goal
        val s = time.coerceAtLeast(0f) / seconds
        val left = 1f - s
        return goal + left * left * left * ((from - goal) * (1f + 3f * s) + speed * seconds * s)
    }

    /** Per second. */
    fun speedAt(time: Float): Float {
        if (time >= seconds) return 0f
        val s = time.coerceAtLeast(0f) / seconds
        val left = 1f - s
        return left * left * (12f * s * (goal - from) / seconds + speed * (1f - 4f * s))
    }
}

/**
 * The soft end of a flight: the city gets a little larger than its goal, or smaller for a card, and
 * comes back, once. It is a share of the size that is added to a pose about its middle.
 *
 * It sets in while the flight is still slowing down and has no speed of its own there, so the two are
 * one movement. With u from 0 to 1 it is `u^2 (1 - u)^3`: quick up, slowly back, and no second swing.
 */
internal class FlightSwell {
    /** What was left of the one before when another flight took over. */
    private val rest = FlightPath()
    private var amount = 0f
    private var onset = 0f

    /** From the start of the flight until all is still. */
    val seconds: Float get() = if (amount == 0f) rest.seconds else maxOf(rest.seconds, onset + SWELL_S)

    /** [amount] is the most it gives, [flight] how long the flight takes that it belongs to. */
    fun start(from: Float, speed: Float, amount: Float, flight: Float) {
        rest.start(from, 0f, speed, flight)
        this.amount = amount
        onset = flight - BEFORE_LANDING_S
    }

    fun at(time: Float): Float {
        val u = ((time - onset) / SWELL_S).coerceIn(0f, 1f)
        val left = 1f - u
        return rest.at(time) + amount * TO_ONE * u * u * left * left * left
    }

    /** Per second. */
    fun speedAt(time: Float): Float {
        val u = ((time - onset) / SWELL_S).coerceIn(0f, 1f)
        val left = 1f - u
        return rest.speedAt(time) + amount * TO_ONE * u * left * left * (2f - 5f * u) / SWELL_S
    }

    companion object {
        /** The most it gives is reached after 2/5 of this, just as the flight has landed. */
        const val SWELL_S = 0.42f
        const val BEFORE_LANDING_S = 0.15f

        /** `u^2 (1 - u)^3` at u = 2/5 is 108/3125. */
        private const val TO_ONE = 3125f / 108f
    }
}

/**
 * How a city's card grows into its page and back, for [WeatherTransitionState]. Everything on screen
 * follows from one number, t: 1 is the card in its place in the list, 0 is the page.
 */
internal object FlightMotion {
    /** From the card to the page or back. */
    const val FLIGHT_S = 0.3f

    /** From where the fingers let go, which is part of the way already. */
    const val AFTER_PINCH_S = 0.27f

    /**
     * A pinched city is smaller than its card, so it has been taken back already. It goes on at the speed of
     * the fingers, turns once, and comes forward into its place, all within this. A dip as after a tap would
     * be a second turn: the growing and the dip then cancel out, and the city stands still in between.
     */
    const val FORWARD_S = 0.46f

    /** With no way left, [FlightPath.carryOn] goes about a tenth of this past its goal. */
    const val GIVE = 0.25f

    /** A curve of [FlightPath] with speed v and length T goes at most this share of v T further back. */
    private const val MOST_BACK = 27f / 256f

    /** The smallest that a city may get by the speed of the fingers, as a share of its card. */
    private const val LEAST_WIDTH = 0.12f

    /** True where the fingers take a city further back than the dip after a tap would. [width] is a share of the card's. */
    fun comesForward(width: Float, speed: Float): Boolean = width - 1f + speed * FORWARD_S * MOST_BACK < CARD_SWELL

    /** The speed of the fingers, unless the city would vanish by it. */
    fun backSpeed(width: Float, speed: Float): Float = maxOf(speed, -(width - LEAST_WIDTH).coerceAtLeast(0f) / (FORWARD_S * MOST_BACK))

    /**
     * A tap is answered at this share of the way per flight's length, so it is a third of the way in the
     * first 60 ms. More looks like a cut at 60 Hz, less like a late start.
     */
    const val PUSH = 1.7f

    /** The page grows this much past the screen, whose edges cut it: some 3 dp at each side and 5 at the ends. */
    const val PAGE_SWELL = 0.014f

    /** The card gets this much smaller than its place in the list. It is small, so it takes more to be felt. */
    const val CARD_SWELL = -0.025f

    /** [way] is the share of the whole way that is still to go: who turns round near the goal hardly swells. */
    fun swellOf(toCard: Boolean, way: Float): Float = (if (toCard) CARD_SWELL else PAGE_SWELL) * way.coerceIn(0f, 1f)

    /** Whatever is fast and nearly there still needs this long to stop, and goes a little past the goal. */
    private const val LEAST_S = 0.12f

    /** The speed that [FlightPath] can take up without going past its goal is 4 times the way per its length. */
    fun secondsFor(from: Float, goal: Float, speed: Float, most: Float): Float {
        val way = goal - from
        if (speed * way <= 0f) return most
        return minOf(most, maxOf(4f * way / speed, LEAST_S))
    }

    /** The speed of a flight that starts from rest. */
    fun pushFrom(from: Float, goal: Float): Float = (goal - from) * PUSH / FLIGHT_S

    // The card's sky and text lie on the page, which is there all the time: nothing behind shows through
    /** The text of the card is gone before the page's own comes out from under its sky. */
    fun cardTextAlpha(t: Float): Float = smoothStep(0.70f, 0.96f, t)

    /**
     * How far the sky is from what the card shows of it to what the page does. It is there by the time the
     * page can be seen through it: both then have the same clouds and the same sun in the same place, and
     * only the page's text and cards seem to come out.
     */
    fun skyShare(t: Float): Float = 1f - smoothStep(0.60f, 1f, t)

    /** Hides the page for the first frames, in which its sky is painted. */
    fun cardSkyAlpha(t: Float): Float = smoothStep(0.30f, 0.72f, t)

    fun borderAlpha(t: Float): Float = smoothStep(0.55f, 1f, t)

    /** The corners keep their share of [card] all the way: they are square just as the page fills the screen. */
    fun corner(pinched: Float, card: Float, t: Float): Float {
        val share = t.coerceIn(0f, 1f).let { it * (2f - it) }
        return pinched + (card - pinched) * share
    }

    fun lerp(from: Float, to: Float, t: Float): Float = from + (to - from) * t
}

/**
 * The time of a flight. It is right by the clock at any refresh rate, with two exceptions: the first
 * frame moves already, and frames that come late do not make it leap. A tap composes a page, and
 * without that the fastest part of the way would be over before the second frame.
 */
internal class FlightClock {
    private var lastNanos = NEVER
    private var frames = 0
    var seconds = 0f
        private set

    /** [movedAtNanos]: when what flies now was last moved, by a finger or a flight before this one. */
    fun start(movedAtNanos: Long = NEVER) {
        lastNanos = movedAtNanos
        frames = 0
        seconds = 0f
    }

    fun advance(frameNanos: Long): Float {
        val since = if (lastNanos == NEVER) Float.MAX_VALUE else (frameNanos - lastNanos) / 1_000_000_000f
        val most = if (frames < SLOW_FRAMES) FRAME_S else LONGEST_STEP_S
        // After a longer rest there is nothing to go on from
        seconds += if (frames == 0 && abs(since) > LONGEST_STEP_S) FRAME_S else since.coerceIn(0f, most)
        lastNanos = frameNanos
        frames++
        return seconds
    }

    companion object {
        const val NEVER = Long.MIN_VALUE
        const val FRAME_S = 1f / 60f
        const val LONGEST_STEP_S = 0.034f

        /** The frames that carry what the tap has set off. */
        private const val SLOW_FRAMES = 3
    }
}
