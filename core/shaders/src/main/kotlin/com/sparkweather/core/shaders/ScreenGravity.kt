package com.sparkweather.core.shaders

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * How the phone is held, as seen by whoever looks at the screen: the one place that asks the motion
 * sensors. It says where down is, and with [isCompassOn] also which way the phone looks and how fast
 * it is carried, see [attitude].
 *
 * Whoever needs it calls [listen] with itself, and again with false as soon as it does not: the
 * sensors run only while somebody listens and the app is in front. Then, once a frame, [read] gives
 * the smoothed direction. There is no snapshot state, so a sensor event composes and draws nothing.
 *
 * Main thread only. Made by [rememberScreenGravity].
 */
class ScreenGravity internal constructor(
    private val sensor: Source?,
    /** Speaks to [attitude] instead of [sensor] while [isCompassOn]. Null where the phone has not all of its sensors. */
    private val compass: Source? = null,
    /** Speaks to [hearPush], whichever of the others is on. */
    private val pusher: Source? = null
) {
    /** What speaks to [hear] while it is on. */
    internal interface Source {
        fun turn(on: Boolean, to: ScreenGravity)
    }

    /** The pull of gravity along the axes of the screen, about 1 long. Filled anew by every [read]. */
    class Down internal constructor() {
        /** To the right edge of the picture, however it is turned on the phone. */
        var x = 0f
            internal set

        /** To its lower edge: 1 for a phone held upright. */
        var y = 1f
            internal set

        /** Out of the glass towards the viewer: -1 lying on its back, 1 with the screen facing the ground. */
        var z = 0f
            internal set
    }

    /** How the phone is being moved besides being turned: its acceleration along the axes of the picture, in g. */
    class Push internal constructor() {
        /** To the right edge of the picture. */
        var x = 0f
            internal set

        /** To its lower edge. */
        var y = 0f
            internal set
    }

    /** A movement made up in the Display Lab: [pushAt] is the acceleration to the right, in g, at each second until [lasts]. */
    class Jolt(val lasts: Float, val pushAt: (seconds: Float) -> Float)

    /**
     * How the phone is held, in place of the sensors, for the Display Lab. In degrees: [lean] is how
     * far it is tilted sideways, the right edge down, whatever the [pitch]; that tips it from upright,
     * 0, until the screen faces the ground, 90, or the ceiling, -90. [heading] is where its back
     * looks, clockwise from north, and [walk] how fast it is carried that way, m/s.
     */
    data class Pose(val lean: Float, val pitch: Float, val heading: Float = 0f, val walk: Float = 0f)

    var override: Pose? = null
        set(value) {
            field = value
            update()
        }

    /** False while the user wants none of it: the sensor stays off, a [Pose] counts for nothing and [read] knows nothing. */
    var isEnabled = true
        set(value) {
            if (field == value) return
            field = value
            update()
        }

    /** Whether the phone has what [isCompassOn] needs: a gyroscope and a compass that Android joins to rotations. */
    val hasCompass: Boolean get() = compass != null

    /**
     * True to know where in the world the phone looks and not only where down is. Without [hasCompass]
     * only a [Pose] can say so.
     */
    var isCompassOn = false
        set(value) {
            if (field == value) return
            field = value
            update()
        }

    /** The phone in the world. Brought to the present by [read], and only then to be looked at. */
    internal val attitude = PhoneAttitude()

    /** m/s, straight [WindowView.aheadE] and [WindowView.aheadN]. */
    internal val walkingSpeed: Float get() = override?.walk ?: attitude.pace.speed

    /** 0..1: how far the direction of the wind may be believed. */
    internal val northTrust: Float get() = if (override != null) 1f else attitude.trust

    /** How far east of true north a compass points where the phone is, degrees. 0 where nobody knows. */
    var declinationDeg: Float
        get() = attitude.declinationDeg
        set(value) {
            attitude.declinationDeg = value
        }

    internal var isInFront = false
        set(value) {
            field = value
            update()
        }

    private val listeners = ArrayList<Any>(2)
    private val northListeners = ArrayList<Any>(2)
    private val pushListeners = ArrayList<Any>(1)
    private var isPusherOn = false
    private val push = Push()
    private var pushedX = 0f
    private var pushedY = 0f
    private var pushedAt = 0L
    private var jolt: Jolt? = null
    private var joltedAt = 0L
    private var isOn = false
    private var isCompassTurnedOn = false
    private var hasTurned = false

    private val down = Down()
    private var heardX = 0f
    private var heardY = 1f
    private var heardZ = 0f
    private var hasHeard = false
    private var silence = 0f
    private var at = 0L

    /**
     * Says whether [who] needs [read] to work. May be repeated on every frame. Only who falls through
     * the air [needsNorth]: the compass has more sensors running than the way down alone.
     */
    fun listen(who: Any, on: Boolean, needsNorth: Boolean = false) {
        if (on == who in listeners && (on && needsNorth) == who in northListeners) return
        listeners -= who
        northListeners -= who
        if (on) listeners += who
        if (on && needsNorth) northListeners += who
        update()
    }

    /** The same for [readPush]. Only this turns on the sensor for it. */
    fun listenToPush(who: Any, on: Boolean) {
        if (on == who in pushListeners) return
        if (on) pushListeners += who else pushListeners -= who
        update()
    }

    /** Moves the phone from the next [readPush] on, without anybody touching it. */
    fun jolt(with: Jolt) {
        jolt = with
        joltedAt = 0L
    }

    /** What moves the phone at [frameNanos]; the same object every time. Null if nobody knows, and nothing if it lies still. */
    fun readPush(frameNanos: Long): Push? {
        if (!isEnabled) return null
        jolt?.let {
            if (joltedAt == 0L) joltedAt = frameNanos
            val seconds = (frameNanos - joltedAt) / 1_000_000_000f
            push.x = if (seconds < it.lasts) it.pushAt(seconds) else 0f
            push.y = 0f
            if (seconds >= it.lasts) jolt = null
            return push
        }
        if (!isPusherOn) return null
        // A sensor that says no more has not stopped in the middle of a movement
        val isFresh = pushedAt != 0L && frameNanos - pushedAt < PUSH_LASTS_NS
        push.x = if (isFresh) pushedX else 0f
        push.y = if (isFresh) pushedY else 0f
        return push
    }

    private fun update() {
        val withPush = isEnabled && pushListeners.isNotEmpty() && isInFront && override == null && pusher != null
        if (withPush != isPusherOn) {
            isPusherOn = withPush
            pushedAt = 0L
            pusher?.turn(withPush, this)
        }
        val any = isEnabled && listeners.isNotEmpty() && isInFront && override == null
        val withCompass = any && isCompassOn && compass != null && northListeners.isNotEmpty()
        val on = any && !withCompass
        if (on == isOn && withCompass == isCompassTurnedOn) return
        // Whatever was heard before may no longer be so, unless one sensor only takes over from the other
        if (!any || !isOn && !isCompassTurnedOn) hasHeard = false
        silence = 0f
        if (on != isOn) {
            isOn = on
            sensor?.turn(on, this)
        }
        if (withCompass != isCompassTurnedOn) {
            isCompassTurnedOn = withCompass
            attitude.reset()
            hasTurned = false
            compass?.turn(withCompass, this)
        }
    }

    /**
     * The direction at [frameNanos], the time of a frame; the same object every time. Null if nobody
     * knows: there is no sensor, it has not spoken yet or no more, or nobody listens.
     */
    fun read(frameNanos: Long): Down? {
        val dt = if (at == 0L) 0f else ((frameNanos - at) / 1_000_000_000f).coerceAtLeast(0f)
        at = maxOf(at, frameNanos)
        if (!isEnabled) {
            hasHeard = false
            return null
        }
        val pose = override
        if (pose != null) {
            val lean = pose.lean / DEGREES
            val pitch = pose.pitch / DEGREES
            hear(sin(lean), cos(lean) * cos(pitch), cos(lean) * sin(pitch))
            if (isCompassOn) attitude.view.set(pose, pose.heading)
        } else if (isCompassTurnedOn) {
            attitude.advance(min(dt, LONGEST_STEP_S))
            if (hasTurned) {
                hasTurned = false
                val view = attitude.view
                hear(-view.rightU, view.upU, view.intoU)
            }
        }
        silence += dt
        if (silence > LOST_AFTER_S) hasHeard = false
        if (!hasHeard) return null
        // Cannot overshoot. A trembling hand is gone after it, a turn of the phone is not held up
        val near = 1f - exp(-min(dt, LONGEST_STEP_S) / HAND_S)
        down.x += (heardX - down.x) * near
        down.y += (heardY - down.y) * near
        down.z += (heardZ - down.z) * near
        return down
    }

    /**
     * What the sensors say, in the degrees of a [Pose], for the Display Lab to show. Without a compass
     * there is no [heading]; [northTrust] is how sure it is, 0..1.
     */
    class Reading internal constructor(val lean: Float, val pitch: Float, val heading: Float?, val walk: Float, val northTrust: Float)

    /** Null while nobody listens or nothing was heard. Makes an object, so not for every frame. */
    fun reading(): Reading? {
        if (override != null || !hasHeard) return null
        val view = attitude.view
        return Reading(
            lean = asin(down.x.coerceIn(-1f, 1f)) * DEGREES,
            pitch = atan2(down.z, down.y) * DEGREES,
            heading = if (isCompassTurnedOn && attitude.isKnown) (atan2(view.aheadE, view.aheadN) * DEGREES + 360f) % 360f else null,
            walk = walkingSpeed,
            northTrust = northTrust
        )
    }

    /** One word of the sensor, in the axes of [Down]. The first counts at once, with nothing to turn from. */
    internal fun hear(x: Float, y: Float, z: Float) {
        heardX = x
        heardY = y
        heardZ = z
        silence = 0f
        if (hasHeard) return
        hasHeard = true
        down.x = x
        down.y = y
        down.z = z
    }

    /**
     * The same from a motion sensor, in m/s²: the push against gravity along the phone's own axes, x
     * to the right, y up and z out of the glass. [quarterTurns] is how the picture is turned on the
     * phone, as in [android.view.Display.getRotation].
     */
    internal fun hearSensor(x: Float, y: Float, z: Float, quarterTurns: Int) {
        val right = when (quarterTurns) { 1 -> -y; 2 -> -x; 3 -> y; else -> x }
        val up = when (quarterTurns) { 1 -> x; 2 -> -y; 3 -> -x; else -> y }
        hear(-right / G, up / G, -z / G)
    }

    /** The acceleration of the phone without gravity, m/s² along its own axes as in [hearSensor], at [nanos] of the clock of the frames. */
    internal fun hearPush(x: Float, y: Float, nanos: Long, quarterTurns: Int) {
        val right = when (quarterTurns) { 1 -> -y; 2 -> -x; 3 -> y; else -> x }
        val up = when (quarterTurns) { 1 -> x; 2 -> -y; 3 -> -x; else -> y }
        pushedX = right / G
        pushedY = -up / G
        pushedAt = nanos
    }

    /** The rotation of the phone without north, from the gyroscope, see [PhoneAttitude.hearGyro]. */
    internal fun hearGyro(x: Float, y: Float, z: Float, w: Float, nanos: Long, quarterTurns: Int) {
        hasTurned = true
        attitude.hearGyro(x, y, z, w, nanos, quarterTurns)
    }

    internal companion object {
        const val G = SensorManager.STANDARD_GRAVITY
        private const val HAND_S = 0.14f
        private const val LOST_AFTER_S = 1f
        private const val LONGEST_STEP_S = 0.1f
        private const val PUSH_LASTS_NS = 250_000_000L
        private const val DEGREES = (180.0 / PI).toFloat()
    }
}

/** The phone's gravity sensor, or else its accelerometer with the shaking taken out. */
private class PhoneSensor(
    private val manager: SensorManager,
    private val sensor: Sensor,
    private val quarterTurns: () -> Int
) : ScreenGravity.Source, SensorEventListener {
    private var to: ScreenGravity? = null
    private var x = 0f
    private var y = 0f
    private var z = 0f
    private var at = 0L

    override fun turn(on: Boolean, to: ScreenGravity) {
        this.to = to.takeIf { on }
        at = 0L
        if (on) manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME) else manager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val to = to ?: return
        val isPure = sensor.type == Sensor.TYPE_GRAVITY
        val part = if (isPure || at == 0L) 1f else 1f - exp(-(event.timestamp - at) / 1e9f / SHAKING_S)
        at = event.timestamp
        x += (event.values[0] - x) * part
        y += (event.values[1] - y) * part
        z += (event.values[2] - z) * part
        to.hearSensor(x, y, z, quarterTurns())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        /** Steps and taps are shorter than this, turning a phone takes longer. */
        const val SHAKING_S = 0.35f
    }
}

/** What moves the phone, with gravity already taken out by Android. */
private class PhonePush(
    private val manager: SensorManager,
    private val sensor: Sensor,
    private val quarterTurns: () -> Int
) : ScreenGravity.Source, SensorEventListener {
    private var to: ScreenGravity? = null

    override fun turn(on: Boolean, to: ScreenGravity) {
        this.to = to.takeIf { on }
        if (on) manager.registerListener(this, sensor, EVERY_US) else manager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        // The event has another clock than the frames
        to?.hearPush(event.values[0], event.values[1], System.nanoTime(), quarterTurns())
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        /** Once a frame: a swerve is over in a quarter of a second. */
        const val EVERY_US = 16_000
    }
}

/**
 * The phone's rotation in the world and what pushes it, from the sensors Android makes of gyroscope,
 * accelerometer and compass. What each of them is good for is told in [PhoneAttitude].
 */
private class PhoneCompass(
    private val manager: SensorManager,
    private val gyro: Sensor,
    private val north: Sensor,
    /** Without it nobody walks. */
    private val push: Sensor?,
    private val quarterTurns: () -> Int
) : ScreenGravity.Source, SensorEventListener {
    private var to: ScreenGravity? = null

    override fun turn(on: Boolean, to: ScreenGravity) {
        this.to = to.takeIf { on }
        if (!on) return manager.unregisterListener(this)
        // More often than frames come, so that the world stays put as the phone turns. No permission is needed up to here
        manager.registerListener(this, gyro, GYRO_EVERY_US)
        manager.registerListener(this, north, SensorManager.SENSOR_DELAY_UI)
        push?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val to = to ?: return
        val v = event.values
        when (event.sensor.type) {
            Sensor.TYPE_GAME_ROTATION_VECTOR -> to.hearGyro(v[0], v[1], v[2], v[3], event.timestamp, quarterTurns())
            Sensor.TYPE_ROTATION_VECTOR -> {
                // What the compass thinks of itself: a grade, and where Android has it an angle
                val isSure = if (v.size > 4 && v[4] >= 0f) v[4] < SURE_WITHIN
                    else event.accuracy >= SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
                to.attitude.hearCompass(v[0], v[1], v[2], v[3], isSure)
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> to.attitude.hearPush(v[0], v[1], v[2], event.timestamp)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    companion object {
        private const val GYRO_EVERY_US = 10_000

        /** Radians, 40 degrees: further off, the wind would come from another side. */
        private const val SURE_WITHIN = 0.7f

        /** Null unless Android reports all of it. */
        fun of(manager: SensorManager?, quarterTurns: () -> Int): PhoneCompass? {
            val gyro = manager?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) ?: return null
            val north = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return null
            // Some build a rotation without either; it lags behind the hand or does not know north
            if (manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) == null || manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD) == null) return null
            return PhoneCompass(manager, gyro, north, manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION), quarterTurns)
        }
    }
}

/** Whether this phone can tell which way it looks as it turns, see [ScreenGravity.hasCompass]. */
fun hasCompassSensors(context: Context): Boolean =
    PhoneCompass.of(context.getSystemService(SensorManager::class.java)) { 0 } != null

/** One for a whole screen, to be shared by all that falls or runs on it. */
@Composable
fun rememberScreenGravity(): ScreenGravity {
    val context = LocalContext.current
    val view = LocalView.current
    val gravity = remember(context, view) {
        val manager = context.getSystemService(SensorManager::class.java)
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val quarterTurns = { view.display?.rotation ?: 0 }
        val push = manager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        ScreenGravity(
            sensor?.let { PhoneSensor(manager, it, quarterTurns) },
            PhoneCompass.of(manager, quarterTurns),
            push?.let { PhonePush(manager, it, quarterTurns) }
        )
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, gravity) {
        // Added to a resumed app, it is told of ON_RESUME at once
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) gravity.isInFront = true
            if (event == Lifecycle.Event.ON_PAUSE) gravity.isInFront = false
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            gravity.isInFront = false
        }
    }
    return gravity
}
