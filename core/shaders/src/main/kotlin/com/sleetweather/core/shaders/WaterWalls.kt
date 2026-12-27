package com.sleetweather.core.shaders

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tanh

/**
 * Where the card around a [WaterTank] is, dp on its page. Where both of its sides move alike it is
 * [carried], and what one of them does more than the other is a wall that moves.
 */
class WaterPlace {
    /** How far it has been carried in all, across and down. */
    var carriedX = 0f
        private set
    var carriedY = 0f
        private set

    /** Where its left side is without that. */
    var left = 0f
        private set
    var width = 0f
        private set
    var height = 0f
        private set
    private var atLeft = 0f
    private var atBottom = 0f
    var isKnown = false
        private set

    // How it was at the last [advance], and how fast its sides go, dp/s
    private var wasLeft = 0f
    private var wasWidth = 0f
    private var wasHeight = 0f
    private var leftSpeed = 0f
    private var widthSpeed = 0f
    private var heightSpeed = 0f
    private var isWatched = false
    private var isOnBoard = false

    /**
     * The card is here now. One that rests ([isOnBoard] is false) knows only its size and not its place
     * among the others: the first place it then tells is where it has been all the time, and no way it was
     * carried.
     */
    fun follow(left: Float, top: Float, width: Float, height: Float, isOnBoard: Boolean = true) {
        if (isOnBoard && !this.isOnBoard) isKnown = false
        this.isOnBoard = isOnBoard
        if (isKnown) {
            val byLeft = left - atLeft
            val byRight = byLeft + width - this.width
            val both = if (byLeft * byRight <= 0f) 0f else if (abs(byLeft) < abs(byRight)) byLeft else byRight
            carriedX += both
            this.left += byLeft - both
            carriedY += top + height - atBottom
        }
        isKnown = true
        atLeft = left
        atBottom = top + height
        this.width = width
        this.height = height
    }

    fun set(other: WaterPlace) {
        carriedX = other.carriedX
        carriedY = other.carriedY
        left = other.left
        width = other.width
        height = other.height
        isKnown = other.isKnown
        leftSpeed = other.leftSpeed
        widthSpeed = other.widthSpeed
        heightSpeed = other.heightSpeed
    }

    /** Once a frame, [dt] seconds after the last one. */
    fun advance(dt: Float) {
        if (!isKnown) return
        if (dt > 0f && isWatched) {
            val near = min(1f, dt / LOOKS_S)
            leftSpeed += ((left - wasLeft) / dt - leftSpeed) * near
            widthSpeed += ((width - wasWidth) / dt - widthSpeed) * near
            heightSpeed += ((height - wasHeight) / dt - heightSpeed) * near
        }
        isWatched = true
        wasLeft = left
        wasWidth = width
        wasHeight = height
    }

    /**
     * Where [other] will be in [seconds]. A picture of water takes a moment to be made, and then has to
     * fit a card that has gone on meanwhile.
     */
    fun foresee(other: WaterPlace, seconds: Float) {
        set(other)
        if (!isResizing) return
        left += leftSpeed * seconds
        width = max(LEAST, width + widthSpeed * seconds)
        height = max(LEAST, height + heightSpeed * seconds)
    }

    /** One of its sides moves, and the other one stays or goes elsewhere. */
    val isResizing: Boolean
        get() = max(abs(leftSpeed), max(abs(widthSpeed), abs(heightSpeed))) > STILL

    private companion object {
        /** Seconds over which speeds are looked at. */
        const val LOOKS_S = 0.03f

        /** dp/s that nobody sees. */
        const val STILL = 2f
        const val LEAST = 40f
    }
}

/**
 * Makes the sides of a card the walls of its [WaterTank]. Say where the card is with [aim], and its
 * walls are there after so many steps.
 *
 * A side that goes out makes room, and the water runs into it by itself. One that comes in pushes the
 * water before it, no faster than water can get out of its way. A tank that is carried is not pushed
 * at all: its water feels no more of that than [pushX] and [pushY].
 *
 * A larger tank also needs more water, or it would only become shallow. So it rises like the tide until
 * it stands at the usual share of the height, and falls when there is less room.
 */
class WaterWalls(private val tank: WaterTank, private val level: Float) {
    // Where the card is, and where it will be after the next steps
    private val now = Sides()
    private val goal = Sides()
    private var stepsLeft = 0
    private var isPlaced = false

    /** The left side of the card, dp from the left wall: a wall that comes in is a little late. */
    var cardLeft = 0f
        private set
    private var lateRight = 0f
    private var lateTop = 0f

    // How fast each of them comes in, dp/s
    private var leftIn = 0f
    private var rightIn = 0f
    private var topIn = 0f

    /** What being carried adds to the pull, in units of [WaterTank.GRAVITY]. */
    var pushX = 0f
        private set
    var pushY = 0f
        private set
    private var speedX = 0f
    private var speedY = 0f

    /** Parcels there should be, and how many have come and gone. */
    private var parcels = tank.count
    private var shape = tank.shape
    private var owed = 0f
    var poured = 0
        private set
    val drained: Int get() = ran + tank.spilled
    private var ran = 0

    /** True until the walls are where the card's sides are. */
    val isMoving: Boolean get() = stepsLeft > 0 || cardLeft != 0f || lateRight != 0f || lateTop != 0f

    /** The card is at [place] after the next [steps]. The first time its left side simply is there. */
    fun aim(place: WaterPlace, steps: Int) {
        // A card that is pulled past its largest size only stretches
        goal.left = place.left
        goal.right = place.left + min(place.width, tank.nx * tank.h)
        goal.height = min(place.height, tank.floor)
        goal.x = place.carriedX
        goal.y = place.carriedY
        if (!isPlaced) {
            isPlaced = true
            now.set(goal)
            // The tank may have been made for a card of another size
            now.right = goal.left + tank.width
            now.height = tank.height
        }
        if (steps > 0) stepsLeft = steps
    }

    /** Before each step of the tank. */
    fun step() {
        val dt = WaterTank.STEP_S
        var byX = 0f
        var byY = 0f
        if (stepsLeft > 0) {
            val share = 1f / stepsLeft
            byX = (goal.x - now.x) * share
            byY = (goal.y - now.y) * share
            val left = now.left
            val right = now.right
            val height = now.height
            if (stepsLeft == 1) now.set(goal) else now.near(goal, share)
            stepsLeft--
            cardLeft += now.left - left
            lateRight += now.right - right
            lateTop -= now.height - height
        }
        carry(byX, byY, dt)
        leftIn = comesIn(cardLeft, leftIn, dt)
        rightIn = comesIn(-lateRight, rightIn, dt)
        topIn = comesIn(lateTop, topIn, dt)
        val goesLeft = limited(cardLeft, -OUT * dt, leftIn * dt)
        val goesRight = limited(lateRight, -rightIn * dt, OUT * dt)
        val goesTop = limited(lateTop, -OUT * dt, topIn * dt)
        cardLeft -= goesLeft
        lateRight -= goesRight
        lateTop -= goesTop
        water(dt)
        tank.push(goesLeft / dt, goesRight / dt, goesTop / dt, max(0, tank.count - parcels))
    }

    /**
     * How fast a side comes in that is [late] by so much. It gathers speed as if on a spring: a finger that
     * takes a grip lets the card jump by the slop of the touch, and a wall that did the same would hit the
     * water like a hammer.
     */
    private fun comesIn(late: Float, speed: Float, dt: Float): Float =
        if (late <= NEAR) 0f else clamp(speed + (late * SPRING * SPRING - 2f * SPRING * speed) * dt, 0f, IN)

    private fun limited(way: Float, least: Float, most: Float): Float = if (abs(way) < NEAR) way else clamp(way, least, most)

    private fun carry(across: Float, down: Float, dt: Float) {
        val near = dt / FEELS_S
        val byX = (across / dt - speedX) * near
        val byY = (down / dt - speedY) * near
        speedX += byX
        speedY += byY
        pushX = -soft(byX / dt / WaterTank.GRAVITY, MOST_ACROSS)
        pushY = -soft(byY / dt / WaterTank.GRAVITY, MOST_ALONG)
    }

    private fun soft(push: Float, most: Float): Float = if (abs(push) < 0.01f) 0f else most * tanh(push * SHARE / most)

    /** Lets water in and out, so that it stands where it should in a tank of the present size. */
    private fun water(dt: Float) {
        if (tank.shape != shape) {
            shape = tank.shape
            parcels = tank.parcelsBelow(tank.top + tank.height * level)
        }
        val lacks = parcels - tank.count
        if (lacks == 0) return
        // The last of it does not take for ever
        owed += if (lacks > 0) max(lacks / RISES_S, SLOWEST) * dt else min(lacks / FALLS_S, -SLOWEST) * dt
        var some = owed.toInt()
        some = if (lacks > 0) clamp(some, 0, lacks) else clamp(some, lacks, 0)
        owed = clamp(owed - some, -1f, 1f)
        // Never so full that a wave has no room
        val most = (tank.holds * FULLEST).toInt()
        if (lacks < 0 && tank.count + some > most) some = most - tank.count
        if (some == 0) return
        val before = tank.count
        tank.pour(some)
        val came = tank.count - before
        if (came > 0) poured += came else ran -= came
    }

    private class Sides {
        var left = 0f
        var right = 0f
        var height = 0f
        var x = 0f
        var y = 0f

        fun set(other: Sides) = near(other, 1f)

        fun near(other: Sides, share: Float) {
            left = if (share == 1f) other.left else left + (other.left - left) * share
            right = if (share == 1f) other.right else right + (other.right - right) * share
            height = if (share == 1f) other.height else height + (other.height - height) * share
            x = if (share == 1f) other.x else x + (other.x - x) * share
            y = if (share == 1f) other.y else y + (other.y - y) * share
        }
    }

    private companion object {
        /** dp/s: how fast a wall may come in, and go out. */
        const val IN = 900f
        const val OUT = 6000f

        /** A side that is pulled steadily is behind the finger by its way in 2 / SPRING seconds. */
        const val SPRING = 40f
        const val NEAR = 0.01f

        /** Being carried counts for so much, and never more than this, in g: a card is moved much faster than any tank. */
        const val SHARE = 0.25f
        const val MOST_ACROSS = 0.42f
        const val MOST_ALONG = 0.25f
        const val FEELS_S = 0.05f

        /** Seconds in which most of the water that lacks comes in, and of what is too much goes. */
        const val RISES_S = 0.45f
        const val FALLS_S = 0.14f

        /** Parcels a second, at least. */
        const val SLOWEST = 240f
        const val FULLEST = 0.72f
    }
}
