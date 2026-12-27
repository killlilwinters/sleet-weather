package com.sparkweather.core.shaders

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Where the screen is in the world, as the three directions of its picture: to its right edge, to its
 * upper edge, and through it to what lies behind. With them anything in the world has a place on the
 * screen and a depth.
 *
 * Directions and never angles: straight up, straight down and across north they are as well behaved
 * as anywhere else. The world is that of [FallPhysics], x east, y north and z up.
 */
internal class WindowView {
    var rightE = 1f; private set
    var rightN = 0f; private set
    var rightU = 0f; private set
    var upE = 0f; private set
    var upN = 0f; private set
    var upU = 1f; private set
    var intoE = 0f; private set
    var intoN = 1f; private set
    var intoU = 0f; private set

    /** Level with the ground and one long: the way whoever holds the phone faces, and walks. */
    var aheadE = 0f; private set
    var aheadN = 1f; private set

    /** Right and up of the picture, each one long and square to the other. */
    fun set(rightE: Float, rightN: Float, rightU: Float, upE: Float, upN: Float, upU: Float) {
        this.rightE = rightE
        this.rightN = rightN
        this.rightU = rightU
        this.upE = upE
        this.upN = upN
        this.upU = upU
        intoE = upN * rightU - upU * rightN
        intoN = upU * rightE - upE * rightU
        intoU = upE * rightN - upN * rightE
        // Upright one looks ahead through the glass; the flatter the phone lies, the more its upper edge
        // says where ahead is. Held straight overhead neither does, and the last answer stands
        val byEdge = (-intoU).coerceAtLeast(0f)
        val e = intoE + upE * byEdge
        val n = intoN + upN * byEdge
        val length = hypot(e, n)
        if (length > LEAST_AHEAD) {
            aheadE = e / length
            aheadN = n / length
        }
    }

    /**
     * From a rotation as Android's rotation sensors give it, which turns the phone's axes into the
     * world's. [quarterTurns] is how the picture is turned on the phone.
     */
    fun set(x: Float, y: Float, z: Float, w: Float, quarterTurns: Int) {
        val xE = 1f - 2f * (y * y + z * z)
        val xN = 2f * (x * y + w * z)
        val xU = 2f * (x * z - w * y)
        val yE = 2f * (x * y - w * z)
        val yN = 1f - 2f * (x * x + z * z)
        val yU = 2f * (y * z + w * x)
        when (quarterTurns) {
            1 -> set(-yE, -yN, -yU, xE, xN, xU)
            2 -> set(-xE, -xN, -xU, -yE, -yN, -yU)
            3 -> set(yE, yN, yU, -xE, -xN, -xU)
            else -> set(xE, xN, xU, yE, yN, yU)
        }
    }

    /**
     * From a [pose] in degrees, whose back looks to [headingDeg], clockwise from north. First the
     * phone is tipped, then leaned about the level line ahead, then turned.
     */
    fun set(pose: ScreenGravity.Pose, headingDeg: Float) {
        val lean = pose.lean * RAD
        val pitch = pose.pitch * RAD
        val turn = headingDeg * RAD
        val c = cos(turn)
        val s = sin(turn)
        val upBeside = sin(lean) * cos(pitch)
        val upAlong = -sin(pitch)
        set(
            cos(lean) * c, -cos(lean) * s, -sin(lean),
            upBeside * c + upAlong * s, -upBeside * s + upAlong * c, cos(lean) * cos(pitch)
        )
    }

    /** How far something at (e, n, u) of the eyes is to the right, down and into the picture. */
    fun right(e: Float, n: Float, u: Float): Float = e * rightE + n * rightN + u * rightU
    fun down(e: Float, n: Float, u: Float): Float = -(e * upE + n * upN + u * upU)
    fun into(e: Float, n: Float, u: Float): Float = e * intoE + n * intoN + u * intoU

    companion object {
        private const val RAD = (PI / 180.0).toFloat()
        private const val LEAST_AHEAD = 0.05f

        /** Screen pixels to a meter at a depth of one meter, for a screen [heightPx] high. */
        fun focalPx(heightPx: Float): Float = heightPx * 0.5f / tan(FallScales.VIEW_DEG * 0.5f * RAD)

        /** How far behind the eyes the glass is, m, so that it covers just that view. */
        fun glassAt(heightPx: Float, density: Float): Float = focalPx(heightPx) / density * FallScales.M_PER_DP

        fun length(x: Float, y: Float, z: Float): Float = sqrt(x * x + y * y + z * z)
    }
}
