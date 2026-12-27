package com.sparkweather.core.shaders

import com.sparkweather.core.model.FallRate
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * One kind of what falls, rain or snow, in [SIZES] steps of size, each some 40% larger than the last.
 * A step has one speed in still air and one way to follow the wind; whatever is between two steps moves
 * between them. So a thousand drops need ten velocities, and as it rains harder a drop can grow
 * without a jump.
 */
internal class FallKind(private val leastMm: Float, mostMm: Float) {
    /** ln of the way from one step to the next. */
    private val stepLn = ln(mostMm / leastMm) / (SIZES - 1)
    val mm = FloatArray(SIZES) { leastMm * exp(stepLn * it) }

    /** Terminal speed of each step, m/s. */
    val fall = FloatArray(SIZES)

    /** The wind each step moves with by now: gusts reach it late, see [FallPhysics.followsAfter]. */
    private val airE = FloatArray(SIZES)
    private val airN = FloatArray(SIZES)

    /** The velocity of each step as seen by whoever holds the phone, m/s, x east, y north, z up. */
    val e = FloatArray(SIZES)
    val n = FloatArray(SIZES)
    val u = FloatArray(SIZES)

    /** How many of each step are in a m³. */
    val perM3 = FloatArray(SIZES)
    private var isBlown = false

    /** Where among the steps a size is whose logarithm is [lnMm]; whole numbers are the steps. */
    fun placeOf(lnMm: Float): Float = ((lnMm - lnLeast) / stepLn).coerceIn(0f, SIZES - 1.001f)
    private val lnLeast = ln(leastMm)

    /** [values] at a [place] between two steps. */
    fun at(values: FloatArray, place: Float): Float {
        val i = place.toInt()
        return values[i] + (values[i + 1] - values[i]) * (place - i)
    }

    /** Sets [perM3] for `n0 e^(-slope D)` of each step, whose size counts as [sizeOf] it. */
    inline fun count(n0: Float, slope: Float, sizeOf: (Float) -> Float) {
        val half = exp(stepLn * 0.5f)
        for (i in 0 until SIZES) {
            perM3[i] = n0 / slope * (exp(-slope * sizeOf(mm[i] / half)) - exp(-slope * sizeOf(mm[i] * half)))
        }
    }

    /**
     * Lets the wind ([windE], [windN]) blow for [dt] seconds. Only [trust] of it counts, and the way
     * of whoever walks ([walkE], [walkN]) comes to meet everything alike.
     */
    fun blow(dt: Float, windE: Float, windN: Float, trust: Float, walkE: Float, walkN: Float) {
        for (i in 0 until SIZES) {
            val near = if (isBlown) 1f - exp(-dt / max(FallPhysics.followsAfter(fall[i]), 0.01f)) else 1f
            airE[i] += (windE - airE[i]) * near
            airN[i] += (windN - airN[i]) * near
            e[i] = airE[i] * trust - walkE
            n[i] = airN[i] * trust - walkN
            u[i] = -fall[i]
        }
        isBlown = true
    }

    /** The next wind counts at once. */
    fun forget() {
        isBlown = false
    }

    companion object {
        const val SIZES = 10
    }
}

/**
 * The rain and snow around whoever holds the phone: one world, fixed to the ground, of which the
 * screen shows the part it is pointed at. It is there while Compass Effects are on, and then all that
 * falls on the city screen comes from here: [PrecipitationField] draws it, and asks here what lands.
 *
 * There are no cases in it. A drop has one velocity, its fall plus the wind it can follow minus the
 * walk of the viewer, and the phone has three directions ([WindowView]). Rain in the face, from the
 * side, from behind and from overhead are that one velocity seen from four sides.
 */
internal class FallAround {
    val rain = FallKind(0.3f, FallPhysics.LARGEST_DROP_MM)
    val snow = FallKind(0.7f, 16f)

    /** Where the phone looks. Straight ahead to the north until its sensors speak. */
    var view = WindowView()
        private set

    /** mm of water an hour, 0 when dry. */
    var mmPerHour = 0f
        private set
    var share = 0f
        private set
    var isSnowing = false
        private set
    var fog = 0f
        private set

    /** 0 dry to 1 wet, see [FallPhysics.wetness]. */
    var wetness = 0f
        private set
    var clumping = 1f
        private set

    /** Λ of what falls right now, for the sizes seen in the air. */
    var slope = 1f
        private set

    /** The wind at this moment as it counts for the viewer, m/s, gusts and all, without the walk. */
    var windE = 0f
        private set
    var windN = 0f
        private set
    val wind: Float get() = hypot(windE, windN)

    /** What the viewer feels in the face: the wind and the walk together. */
    var airSpeed = 0f
        private set

    /** Rain comes in waves with the gusts, 1 on average. */
    var thickness = 1f
        private set

    private val rng = FastRandom(0x6A057)
    private val gusts = Gusts(rng)
    private val turns = Gusts(rng)
    private val waves = Gusts(rng)
    private var at = 0L
    private var countedShare = -1f
    private var countedSnow = false
    private var countedWetness = -1f
    private var countedClumping = -1f

    /** Seconds that the last call of [advance] was about. */
    var dt = 0f
        private set

    /** Everything at [frameNanos]. May be asked for several times in a frame; only the first counts. */
    fun advance(frameNanos: Long, sky: SkyFrame, gravity: ScreenGravity) {
        if (frameNanos <= at) return
        val since = if (at == 0L) 1f / 60f else (frameNanos - at) / 1_000_000_000f
        val isPause = since > LONGEST_STEP_S
        dt = min(since, LONGEST_STEP_S)
        at = frameNanos

        gravity.read(frameNanos)
        view = gravity.attitude.view
        fog = sky.fog
        isSnowing = sky.isSnowing
        share = if (sky.precip > SkyDirector.PRECIP_SEEN) sky.precip else 0f
        wetness = sky.snowWetness
        clumping = sky.snowClumping
        mmPerHour = FallRate.mmPerHour(share, isSnowing)
        if (share > 0f) countAll()

        val trust = gravity.northTrust
        val mean = hypot(sky.airE, sky.airN)
        // Gusts go above the mean and lulls below it. The direction wavers with them
        val gust = (gusts.advance(dt) - 1f) / GUST_SPAN
        val turn = (turns.advance(dt) - 1f) / GUST_SPAN * WAVERS
        val above = if (mean > 0.1f) (sky.gustsAbove / mean).coerceIn(0f, 0.9f) else 0f
        val force = 1f + above * gust
        val c = cos(turn) * force
        val s = sin(turn) * force
        val e = sky.airE * c - sky.airN * s
        val n = sky.airE * s + sky.airN * c
        windE = e * trust
        windN = n * trust
        thickness = 0.55f + 0.45f * waves.advance(dt)

        val walk = gravity.walkingSpeed
        val walkE = view.aheadE * walk
        val walkN = view.aheadN * walk
        airSpeed = hypot(windE - walkE, windN - walkN)
        if (isPause) {
            rain.forget()
            snow.forget()
        }
        rain.blow(dt, e, n, trust, walkE, walkN)
        snow.blow(dt, e, n, trust, walkE, walkN)
    }

    private fun countAll() {
        if (share == countedShare && isSnowing == countedSnow && wetness == countedWetness && clumping == countedClumping) return
        countedShare = share
        countedSnow = isSnowing
        countedWetness = wetness
        countedClumping = clumping
        if (isSnowing) {
            slope = FallPhysics.snowSlope(mmPerHour)
            val clumps = clumping
            snow.count(FallPhysics.snowN0(mmPerHour), slope) { FallPhysics.meltedMm(it / clumps) }
            for (i in 0 until FallKind.SIZES) snow.fall[i] = FallPhysics.snowFallSpeed(snow.mm[i], wetness)
        } else {
            slope = FallPhysics.rainSlope(mmPerHour)
            rain.count(FallPhysics.rainN0(mmPerHour), slope) { it }
        }
    }

    init {
        for (i in 0 until FallKind.SIZES) {
            rain.fall[i] = FallPhysics.rainFallSpeed(rain.mm[i])
            snow.fall[i] = FallPhysics.snowFallSpeed(snow.mm[i], 0f)
        }
    }

    // ------------------------------------------------------------------------------- What lands

    /** For [arrivals]: how many of each size, and how fast straight at the glass. */
    private val arriving = FloatArray(FallKind.SIZES)
    private var swirling = 0f

    /** How fast that of the last [arrivals] comes straight at the glass, on average, m/s. */
    var landingSpeed = 0f
        private set

    /**
     * mm of water an hour that go into the glass of the last [arrivals], as [mmPerHour] go into level
     * ground: held into a storm it is a cloudburst for the glass when it is not one for the street.
     */
    var caughtMm = 0f
        private set

    /** The air behind the viewer turns round at this speed, m/s, and brings what swirls in it. */
    val swirlSpeed: Float get() = max(wind * FallScales.SWIRL, 0.4f)

    /**
     * How many drops or flakes reach a glass of [area] m² a second, of the sizes that count there.
     * [arrival] then draws one of them by lot.
     *
     * What flies at its back reaches it, by the flux through a plane. What comes from behind the
     * viewer meets the viewer first: that side of the glass gets nothing. Only what is light enough to
     * be drawn into the swirl behind a body ([FallPhysics.crispness]) comes back against the wind.
     */
    fun arrivals(area: Float, halfWidth: Float): Float {
        val kind = if (isSnowing) snow else rain
        val least = if (isSnowing) FallScales.LEAST_FLAKE_MM else FallScales.LEAST_DROP_MM
        // How much of the wind blows from behind the viewer
        val away = (windE * view.intoE + windN * view.intoN).coerceAtLeast(0f)
        var all = 0f
        var swirl = 0f
        var pushed = 0f
        var water = 0f
        var caught = 0f
        for (i in 0 until FallKind.SIZES) {
            arriving[i] = 0f
            if (share <= 0f) continue
            val counts = SkyMath.smoothstep(least * 0.7f, least * 1.1f, kind.mm[i])
            val straight = -view.into(kind.e[i], kind.n[i], kind.u[i])
            val speed = WindowView.length(kind.e[i], kind.n[i], kind.u[i])
            var flux = 0f
            if (straight > 0f) {
                flux += straight * FallPhysics.collected(kind.fall[i], speed, halfWidth)
                pushed += flux * straight * counts * kind.perM3[i] * area
            }
            if (away > 0f) {
                val back = away * FallScales.SWIRL * FallPhysics.swirls(kind.fall[i], away)
                flux += back
                swirl += back * counts * kind.perM3[i] * area
                pushed += back * swirlSpeed * counts * kind.perM3[i] * area
            }
            arriving[i] = flux * counts * kind.perM3[i] * area
            val volume = kind.perM3[i] * kind.mm[i] * kind.mm[i] * kind.mm[i]
            water += kind.fall[i] * volume
            caught += flux * volume
            all += arriving[i]
        }
        swirling = if (all > 0f) swirl / all else 0f
        landingSpeed = if (all > 0f) pushed / all else 0f
        caughtMm = if (water > 0f) mmPerHour * caught / water else 0f
        return all
    }

    /** The place among the sizes of something that lands, by lot from the last [arrivals]. */
    fun arrival(rng: FastRandom): Float {
        var all = 0f
        for (a in arriving) all += a
        var left = rng.next() * all
        for (i in 0 until FallKind.SIZES) {
            left -= arriving[i]
            if (left <= 0f && arriving[i] > 0f) return (i + rng.range(-0.5f, 0.5f)).coerceIn(0f, FallKind.SIZES - 1.001f)
        }
        return 0f
    }

    /** Whether that comes with the swirl behind the viewer and not straight. */
    fun isSwirling(rng: FastRandom): Boolean = swirling > 0f && rng.next() < swirling

    companion object {
        private const val LONGEST_STEP_S = 0.1f

        /** [Gusts] go this far to either side of 1. */
        private const val GUST_SPAN = Gusts.THICKEST - 1f

        /** The wind's direction wavers by up to this, radians, about 10 degrees. */
        private const val WAVERS = 0.18f

        /** So that of many that arrive no more than [most] land, and of few nearly all. */
        fun kept(arrivals: Float, most: Float): Float = arrivals / sqrt(1f + arrivals * arrivals / (most * most))

        /** A snowflake's size from that of its drop, in logarithms: [FallPhysics.meltedMm] the other way round. */
        fun lnFlakeOf(lnMelted: Float): Float = (lnMelted + 0.5754f) * 1.443f
    }
}
