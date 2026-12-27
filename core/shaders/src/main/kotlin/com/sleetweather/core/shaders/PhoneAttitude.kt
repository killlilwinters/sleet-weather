package com.sleetweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How the phone is turned in the world, and how fast it is carried, from three of Android's sensors.
 * No sensor is asked here: [ScreenGravity] hands on what they say.
 *
 * Two of them know the rotation. The gyroscope's follows every movement at once but does not know
 * where north is, and the compass's knows, but wavers and now and then corrects itself by many
 * degrees. So every movement is the gyroscope's, and north is only how far its world is turned
 * against the real one: a single angle, which goes to what the compass says so slowly
 * ([MOST_CORRECTION]) that nothing on the screen leaps. That angle is well defined however the phone
 * is held; nothing here takes a heading and a pitch apart.
 */
internal class PhoneAttitude {
    val view = WindowView()
    val pace = WalkingPace()

    /** 0..1: how far the direction of the wind may be believed. Without north there is none. */
    var trust = 0f
        private set

    /** True once both rotations are known. */
    val isKnown: Boolean get() = hasGyro && hasNorth

    /** How far magnetic north is east of true north where the phone is, degrees. 0 if nobody knows. */
    var declinationDeg = 0f

    // The gyroscope's rotation, as it was last heard and smoothed
    private var gx = 0f; private var gy = 0f; private var gz = 0f; private var gw = 1f
    private var sx = 0f; private var sy = 0f; private var sz = 0f; private var sw = 1f
    private var hasGyro = false
    private var gyroAt = 0L
    private var turning = 0f

    /** The gyroscope's world is turned by this against the real one, counterclockwise, radians. */
    private var north = 0f
    private var heardNorth = 0f
    private var hasNorth = false
    private var isSure = false
    private var wasSure = false
    private var unsureFor = 0f
    private var pushAt = 0L
    private var quarterTurns = 0

    /** Forgets it all, after a pause: the phone may be anywhere. */
    fun reset() {
        hasGyro = false
        hasNorth = false
        wasSure = false
        unsureFor = 0f
        trust = 0f
        gyroAt = 0L
        pushAt = 0L
        turning = 0f
        pace.reset()
    }

    /** The rotation without north, at [nanos] of the sensors' clock. */
    fun hearGyro(x: Float, y: Float, z: Float, w: Float, nanos: Long, quarterTurns: Int) {
        this.quarterTurns = quarterTurns
        val same = x * gx + y * gy + z * gz + w * gw
        if (hasGyro && nanos > gyroAt) {
            // Twice the angle between two rotations is what their product says
            val half = sqrt((1f - same * same).coerceAtLeast(0f))
            turning = 2f * half / ((nanos - gyroAt) / 1e9f)
        }
        gyroAt = nanos
        // A rotation has two names. The one nearer to the last is taken, so that smoothing goes the short way
        val sign = if (same < 0f) -1f else 1f
        gx = x * sign; gy = y * sign; gz = z * sign; gw = w * sign
        if (!hasGyro) {
            hasGyro = true
            sx = gx; sy = gy; sz = gz; sw = gw
        }
    }

    /** The rotation with magnetic north. [isSure] is false while the compass says it is not. */
    fun hearCompass(x: Float, y: Float, z: Float, w: Float, isSure: Boolean) {
        if (!hasGyro) return
        this.isSure = isSure
        // What turns the gyroscope's world into the real one is a turn about the vertical and nothing else
        val dz = -w * gz - x * gy + y * gx + z * gw
        val dw = w * gw + x * gx + y * gy + z * gz
        heardNorth = 2f * atan2(dz, dw)
        if (hasNorth) return
        hasNorth = true
        north = goal()
    }

    /** Where magnetic north is east of the true one, the true heading is that much more, and this turns the other way. */
    private fun goal() = heardNorth - declinationDeg * RAD

    /** What pushes the phone along its own axes, m/s² without gravity. */
    fun hearPush(x: Float, y: Float, z: Float, nanos: Long) {
        val dt = if (pushAt == 0L) 0f else (nanos - pushAt) / 1e9f
        pushAt = nanos
        if (!hasGyro) return
        val up = x * 2f * (gx * gz - gw * gy) + y * 2f * (gy * gz + gw * gx) + z * (1f - 2f * (gx * gx + gy * gy))
        val side = sqrt((x * x + y * y + z * z - up * up).coerceAtLeast(0f))
        pace.hear(dt, up, side, turning)
    }

    /** Brings [view], [trust] and [pace] to the present, [dt] seconds after the last time. */
    fun advance(dt: Float) {
        pace.advance(dt)
        unsureFor = if (isSure) 0f else unsureFor + dt
        if (isSure && hasNorth) wasSure = true
        val belief = when {
            !isKnown -> 0f
            isSure || wasSure && unsureFor < REMEMBERS_S -> 1f
            else -> UNSURE_TRUST
        }
        trust += (belief - trust) * (1f - exp(-dt / TRUST_S))
        if (!hasGyro) return

        val near = 1f - exp(-dt / HAND_S)
        val same = gx * sx + gy * sy + gz * sz + gw * sw
        val sign = if (same < 0f) -1f else 1f
        sx += (gx * sign - sx) * near
        sy += (gy * sign - sy) * near
        sz += (gz * sign - sz) * near
        sw += (gw * sign - sw) * near
        val length = sqrt(sx * sx + sy * sy + sz * sz + sw * sw)
        sx /= length; sy /= length; sz /= length; sw /= length

        if (hasNorth) {
            val off = wrap(goal() - north)
            val most = MOST_CORRECTION * RAD * dt
            north = wrap(north + (off * (1f - exp(-dt / CORRECTS_S))).coerceIn(-most, most))
        }
        // Turned about the vertical first, then as the gyroscope has it
        val hz = sin(north * 0.5f)
        val hw = cos(north * 0.5f)
        view.set(
            hw * sx - hz * sy, hw * sy + hz * sx, hw * sz + hz * sw, hw * sw - hz * sz,
            quarterTurns
        )
    }

    companion object {
        /** Long enough to even out the steps between two words of the sensor, too short to be seen as lag. */
        private const val HAND_S = 0.025f

        /** The compass gets its way in this time, and never turns the world faster than so many degrees a second. */
        private const val CORRECTS_S = 2.5f
        const val MOST_CORRECTION = 8f

        /** Once north was sure, the gyroscope keeps it for so long. */
        private const val REMEMBERS_S = 30f
        private const val UNSURE_TRUST = 0.6f
        private const val TRUST_S = 0.5f

        private const val RAD = (PI / 180.0).toFloat()
        private const val TURN = (2 * PI).toFloat()

        /** The same angle between -π and π. */
        fun wrap(angle: Float): Float {
            var a = angle % TURN
            if (a > TURN / 2) a -= TURN
            if (a < -TURN / 2) a += TURN
            return if (abs(a) <= TURN) a else 0f
        }
    }
}
