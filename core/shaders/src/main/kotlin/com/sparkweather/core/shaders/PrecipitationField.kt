package com.sparkweather.core.shaders

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What the drops and flakes of [PrecipitationField] meet on the screen: the cards, and the glass itself. */
internal interface FieldGround {
    /** Behind a card at this place of the screen. */
    fun isHidden(x: Float, y: Float): Boolean

    /**
     * Something falls down the picture past [x], from [fromY] to [toY], [slope] sideways to a step
     * down. True if it ends there, on top of a card. [size] is the size of a flake, 0..1, or below 0
     * for a drop.
     */
    fun lands(x: Float, fromY: Float, toY: Float, slope: Float, size: Float): Boolean
}

/** Where what flies at the back of the glass arrives. Positions in screen pixels. */
internal interface GlassLanding {
    /** 1 on a dry glass, 0 on one that takes no more. */
    val room: Float

    /** A drop of [mm] at [speed] m/s straight on. */
    fun drop(x: Float, y: Float, mm: Float, speed: Float)

    /** A flake of [mm] that stays. */
    fun flake(x: Float, y: Float, mm: Float)

    /** One of those that leave nothing behind, too many to put them all on the glass. */
    fun graze(x: Float, y: Float)
}

/**
 * The rain or snow of [FallAround] in the air, drawn on the pixel grid through the window that the
 * screen is.
 *
 * Every drop has a place in the world, in meters, and never one on the screen. It only falls; that a
 * turn of the phone carries it past, that it comes out of one point overhead or shrinks away with the
 * wind in one's back, is what the view makes of it. To fill the world with few of them, they live in
 * three cubes of growing size around what is in view. What leaves a cube on one side comes in on the
 * other, always out of sight, so there is no birth and no death to be seen, however fast the phone
 * is turned. A cube twice as large has eight times the room for the same number, so the near ones,
 * which matter most, are never missing.
 *
 * What lands on the glass is not left to chance: [FallAround.arrivals] says how many, and for each a
 * drop is sent on its way so that it hits the window at a place drawn by lot. The last meters of its
 * flight are seen like those of any other.
 *
 * [step] and [draw] allocate nothing.
 */
internal class PrecipitationField {
    private val rng = FastRandom(0x3DFA11)
    private val rain = Swarm(RAIN_DEPTHS, RAIN_IN_VIEW, MOST_RAIN_TIMES, shape = 4)
    private val snow = Swarm(SNOW_DEPTHS, SNOW_IN_VIEW, MOST_SNOW_TIMES, shape = 3)
    private val flights = Flights()
    private var around: FallAround? = null

    // The screen
    private var w = 0f
    private var h = 0f
    private var px = 2f
    private var density = 1f
    private var focal = 1f
    private var glassAt = 0.13f

    /** Anything is in the air. */
    var isBusy = false
        private set

    /** Moves everything on by the time of the last [FallAround.advance]. */
    fun step(around: FallAround, viewportW: Float, viewportH: Float, pixelSizePx: Float, density: Float, ground: FieldGround, glass: GlassLanding?) {
        this.around = around
        w = viewportW
        h = viewportH
        px = pixelSizePx
        this.density = density
        focal = WindowView.focalPx(h)
        glassAt = WindowView.glassAt(h, density)
        val dt = around.dt
        val isRaining = around.share > 0f && !around.isSnowing
        val isSnowing = around.share > 0f && around.isSnowing
        var busy = rain.step(around, around.rain, dt, if (isRaining) rainAmount(around.share) else 0f, RAIN_APPEARS_S, ground)
        busy = snow.step(around, around.snow, dt, if (isSnowing) snowAmount(around.share) else 0f, SNOW_APPEARS_S, ground) or busy
        if (glass != null) busy = flights.step(around, dt, glass) or busy
        isBusy = busy
    }

    fun draw(out: PixelQuadBatch, ground: FieldGround) {
        val around = around ?: return
        rain.drawRain(out, around, ground)
        snow.drawSnow(out, around, ground)
        flights.draw(out, around, ground)
    }

    fun clear() {
        rain.clear()
        snow.clear()
        flights.clear()
        isBusy = false
    }

    /** Things in the air that the screen shows right now. For tests. */
    internal val inView: Int get() = rain.seen + snow.seen

    /** Where the first few of them are on the screen, for tests: x, y and depth of each. */
    internal fun places(): List<Triple<Float, Float, Float>> =
        listOf(rain, snow).flatMap { s -> (0 until s.seen).map { Triple(s.seenX[it], s.seenY[it], s.seenZ[it]) } }

    // ------------------------------------------------------------------------------------ Swarm

    /**
     * Drops or flakes in cubes that hold [inView] each at medium rates, as far as the screen shows
     * them to [depths] m, and up to [mostTimes] as many. Sizes are spread as x^([shape] - 1) e^-x.
     */
    private inner class Swarm(private val depths: FloatArray, private val inView: FloatArray, mostTimes: Float, shape: Int) {
        private val perCube = IntArray(depths.size) { ceil(inView[it] * mostTimes / IN_VIEW_OF_CUBE).toInt() }
        private val starts = IntArray(depths.size + 1).also { for (i in depths.indices) it[i + 1] = it[i] + perCube[i] }
        private val count = starts.last()

        // Where each is, in the world and from the eyes
        private val e = FloatArray(count)
        private val n = FloatArray(count)
        private val u = FloatArray(count)

        /** The logarithm of its size, before it is known how hard it rains. */
        private val lnSize = FloatArray(count)
        private val chance = FloatArray(count) { rng.next() }
        private val phase = FloatArray(count) { rng.next() * TWO_PI }
        private val swayE = FloatArray(count) { cos(TWO_PI * golden(it)) * SWAY_M }
        private val swayN = FloatArray(count) { sin(TWO_PI * golden(it)) * SWAY_M }

        /** How much of it is there: it comes and goes as the rain changes, and is gone after it has landed. */
        private val there = FloatArray(count)

        // Those in view: which, where on the screen, how deep, and how large
        private val seenWhich = IntArray(count)
        val seenX = FloatArray(count)
        val seenY = FloatArray(count)
        val seenZ = FloatArray(count)
        private val seenPlace = FloatArray(count)
        var seen = 0
            private set
        private var isAny = false

        init {
            val quantiles = sizeQuantiles(shape)
            for (cube in depths.indices) {
                val side = depths[cube] * CUBE_PER_DEPTH
                for (i in starts[cube] until starts[cube + 1]) {
                    e[i] = rng.range(-0.5f, 0.5f) * side
                    n[i] = rng.range(-0.5f, 0.5f) * side
                    u[i] = rng.range(-0.5f, 0.5f) * side
                    // Spread over all sizes in every cube, whatever part of it is there
                    val at = golden(i - starts[cube]) * (quantiles.size - 1)
                    val k = at.toInt().coerceAtMost(quantiles.size - 2)
                    lnSize[i] = quantiles[k] + (quantiles[k + 1] - quantiles[k]) * (at - k)
                }
            }
        }

        fun clear() {
            there.fill(0f)
            seen = 0
            isAny = false
        }

        fun step(around: FallAround, kind: FallKind, dt: Float, amount: Float, appearsS: Float, ground: FieldGround): Boolean {
            seen = 0
            if (amount <= 0f && !isAny) return false
            isAny = false
            val view = around.view
            val isSnow = kind === around.snow
            val lnSlope = ln(around.slope)
            val lnClumps = if (isSnow) ln(around.clumping) else 0f
            val change = dt / appearsS
            for (cube in depths.indices) {
                val depth = depths[cube]
                val side = depth * CUBE_PER_DEPTH
                val half = side * 0.5f
                val per = 1f / side
                val middle = depth * 0.5f * CUBE_PER_DEPTH
                val cE = view.intoE * middle
                val cN = view.intoN * middle
                val cU = view.intoU * middle
                val wanted = inView[cube] * amount / IN_VIEW_OF_CUBE
                val from = starts[cube]
                for (i in from until starts[cube + 1]) {
                    val goal = (wanted - (i - from)).coerceIn(0f, 1f)
                    var now = there[i]
                    if (goal > now) now = min(now + change, goal) else if (goal < now) now = max(now - change, goal)
                    there[i] = now
                    if (now <= 0f) continue
                    isAny = true
                    val ln = lnSize[i] - lnSlope
                    val place = kind.placeOf(if (isSnow) FallAround.lnFlakeOf(ln) + lnClumps else ln)
                    var x = e[i] + kind.at(kind.e, place) * dt
                    var y = n[i] + kind.at(kind.n, place) * dt
                    var z = u[i] + kind.at(kind.u, place) * dt
                    // Out on one side of the cube, in on the other
                    x -= side * floor((x - cE + half) * per)
                    y -= side * floor((y - cN + half) * per)
                    z -= side * floor((z - cU + half) * per)
                    e[i] = x
                    n[i] = y
                    u[i] = z
                    if (isSnow) {
                        // A slow sway to one side and back, each flake in its own direction and time
                        val turn = phase[i] + (SWAY_SLOW + (SWAY_FAST - SWAY_SLOW) * chance[i]) * dt
                        phase[i] = if (turn > TWO_PI) turn - TWO_PI else turn
                        val sway = sin(phase[i])
                        x += swayE[i] * sway
                        y += swayN[i] * sway
                    }
                    val into = view.into(x, y, z)
                    if (into < NEAREST || into > depth) continue
                    val scale = focal / into
                    val sx = w * 0.5f + view.right(x, y, z) * scale
                    val sy = h * 0.5f + view.down(x, y, z) * scale
                    val margin = MARGIN_M * scale
                    if (sx < -margin || sx > w + margin || sy < -margin || sy > h + margin) continue
                    if (meetsCard(around, kind, place, x, y, z, into, sx, sy, dt, isSnow, ground)) {
                        there[i] = 0f
                        continue
                    }
                    val s = seen++
                    seenWhich[s] = i
                    seenX[s] = sx
                    seenY[s] = sy
                    seenZ[s] = into
                    seenPlace[s] = place
                }
            }
            return isAny
        }

        /** What falls down the picture at a middling depth may end on top of a card, as it does with a phone that knows no north. */
        private fun meetsCard(
            around: FallAround, kind: FallKind, place: Float, x: Float, y: Float, z: Float,
            into: Float, sx: Float, sy: Float, dt: Float, isSnow: Boolean, ground: FieldGround
        ): Boolean {
            if (into < LANDS_FROM_M || dt <= 0f || sx < 0f || sx > w || sy < 0f || sy > h) return false
            val view = around.view
            val vE = kind.at(kind.e, place) * dt
            val vN = kind.at(kind.n, place) * dt
            val vU = kind.at(kind.u, place) * dt
            val before = view.into(x - vE, y - vN, z - vU)
            if (before < NEAREST) return false
            val scale = focal / before
            val fromY = h * 0.5f + view.down(x - vE, y - vN, z - vU) * scale
            if (sy <= fromY) return false
            val fromX = w * 0.5f + view.right(x - vE, y - vN, z - vU) * scale
            val slope = (sx - fromX) / (sy - fromY)
            if (abs(slope) > MOST_LANDING_SLOPE) return false
            val size = if (isSnow) (kind.at(kind.mm, place) / 9f).coerceIn(0f, 1f) else -1f
            return ground.lands(sx, fromY, sy, slope, size)
        }

        fun drawRain(out: PixelQuadBatch, around: FallAround, ground: FieldGround) {
            val kind = around.rain
            for (s in 0 until seen) {
                val i = seenWhich[s]
                val place = seenPlace[s]
                val seconds = SkyMath.mix(FallScales.STREAK_SHORT_S, FallScales.STREAK_LONG_S, chance[i])
                val far = 1f - SkyMath.smoothstep(FADES_FROM, 1f, seenZ[s] / depthOf(i))
                val dry = 1f - shelter(around, kind, place, e[i], n[i], u[i])
                drawDrop(
                    out, around.view, ground, kind.at(kind.mm, place), kind.at(kind.e, place), kind.at(kind.n, place), kind.at(kind.u, place),
                    e[i], n[i], u[i], seenX[s], seenY[s], seenZ[s], seconds,
                    there[i] * far * dry * SkyMath.mix(0.75f, 1.25f, phase[i] / TWO_PI)
                )
            }
        }

        fun drawSnow(out: PixelQuadBatch, around: FallAround, ground: FieldGround) {
            val kind = around.snow
            for (s in 0 until seen) {
                val i = seenWhich[s]
                val far = 1f - SkyMath.smoothstep(FADES_FROM, 1f, seenZ[s] / depthOf(i))
                val dry = 1f - shelter(around, kind, seenPlace[s], e[i], n[i], u[i])
                drawFlake(
                    out, ground, kind.at(kind.mm, seenPlace[s]), seenX[s], seenY[s], seenZ[s],
                    there[i] * far * dry * SkyMath.mix(0.85f, 1.1f, chance[i])
                )
            }
        }

        private fun depthOf(i: Int): Float {
            var cube = 0
            while (i >= starts[cube + 1]) cube++
            return depths[cube]
        }
    }

    /** How much of something close by the viewer's body keeps away. Little of what is light, see [FallPhysics.crispness]. */
    private fun shelter(around: FallAround, kind: FallKind, place: Float, e: Float, n: Float, u: Float): Float {
        val view = around.view
        val ahead = e * view.aheadE + n * view.aheadN
        if (ahead > SHELTER_REACH) return 0f
        val vE = kind.at(kind.e, place)
        val vN = kind.at(kind.n, place)
        val vAhead = vE * view.aheadE + vN * view.aheadN
        if (vAhead <= 0f) return 0f
        val lee = FallPhysics.inLee(
            right = e * view.aheadN - n * view.aheadE, up = u, ahead = ahead,
            vRight = vE * view.aheadN - vN * view.aheadE, vUp = kind.at(kind.u, place), vAhead = vAhead
        )
        return if (lee <= 0f) 0f else lee * FallPhysics.crispness(kind.at(kind.fall, place), around.wind)
    }

    // ---------------------------------------------------------------------------------- Flights

    /** Drops and flakes on their way to the glass. */
    private inner class Flights {
        private val state = IntArray(MOST_FLIGHTS)
        private val isSnow = BooleanArray(MOST_FLIGHTS)
        private val e = FloatArray(MOST_FLIGHTS)
        private val n = FloatArray(MOST_FLIGHTS)
        private val u = FloatArray(MOST_FLIGHTS)
        private val place = FloatArray(MOST_FLIGHTS)

        /** Its velocity, the same all the way: a gust in between would blow every one of them past so small a pane. */
        private val vE = FloatArray(MOST_FLIGHTS)
        private val vN = FloatArray(MOST_FLIGHTS)
        private val vU = FloatArray(MOST_FLIGHTS)

        /** Where it was aimed at, and for one that bounced off, where it did. */
        private val x = FloatArray(MOST_FLIGHTS)
        private val y = FloatArray(MOST_FLIGHTS)
        private val vx = FloatArray(MOST_FLIGHTS)
        private val vy = FloatArray(MOST_FLIGHTS)
        private val age = FloatArray(MOST_FLIGHTS)
        private val isSwirl = BooleanArray(MOST_FLIGHTS)

        /** Whether it stays where it lands. Every drop does. */
        private val stays = BooleanArray(MOST_FLIGHTS)
        private var owed = 0f
        private var due = rng.wait()
        private var grazeOwed = 0f
        private var grazeDue = rng.wait()

        fun clear() {
            state.fill(NONE)
            owed = 0f
        }

        fun step(around: FallAround, dt: Float, glass: GlassLanding): Boolean {
            val dp = density
            val area = (w / dp * FallScales.M_PER_DP) * (h / dp * FallScales.M_PER_DP)
            val arrivals = around.arrivals(area, w / dp * FallScales.M_PER_DP * 0.5f)
            val sticking = if (around.isSnowing) arrivals * FallPhysics.sticks(around.landingSpeed, around.wetness) else arrivals
            val most = if (around.isSnowing) FallScales.MOST_FLAKES_PER_S else FallScales.MOST_DROPS_PER_S
            val kept = FallAround.kept(sticking, most) * around.thickness * glass.room
            val off = FallAround.kept(arrivals - sticking, FallScales.MOST_BOUNCES_PER_S) * around.thickness
            owed = min(owed + (kept + off) * dt, due + 1f)
            while (owed >= due) {
                owed -= due
                due = rng.wait()
                send(around, stays = rng.next() * (kept + off) < kept)
            }
            if (!around.isSnowing) {
                val others = (arrivals * around.thickness - kept).coerceAtLeast(0f)
                grazeOwed = min(grazeOwed + FallAround.kept(others, FallScales.MOST_GRAZES_PER_S) * dt, grazeDue + 1f)
                while (grazeOwed >= grazeDue) {
                    grazeOwed -= grazeDue
                    grazeDue = rng.wait()
                    glass.graze(rng.next() * w, rng.next() * h)
                }
            }
            var any = false
            for (i in 0 until MOST_FLIGHTS) {
                when (state[i]) {
                    NONE -> continue
                    FLIES -> fly(i, around, dt, glass)
                    else -> {
                        // Blown along the glass and off it
                        age[i] += dt
                        x[i] += vx[i] * dt
                        y[i] += vy[i] * dt
                        if (age[i] > BOUNCES_S) state[i] = NONE
                    }
                }
                any = any || state[i] != NONE
            }
            return any
        }

        /** Starts one so that it reaches a place of the glass drawn by lot, if nothing changes on the way. */
        private fun send(around: FallAround, stays: Boolean) {
            var i = 0
            while (i < MOST_FLIGHTS && state[i] != NONE) i++
            if (i == MOST_FLIGHTS) return
            val view = around.view
            state[i] = FLIES
            isSnow[i] = around.isSnowing
            age[i] = 0f
            place[i] = around.arrival(rng)
            isSwirl[i] = around.isSwirling(rng)
            this.stays[i] = stays
            x[i] = rng.next() * w
            y[i] = rng.next() * h
            val right = (x[i] - w * 0.5f) / focal * glassAt
            val down = (y[i] - h * 0.5f) / focal * glassAt
            val kind = if (isSnow[i]) around.snow else around.rain
            if (isSwirl[i]) {
                // In the swirl behind a body the wind turns round, and what it carries comes slowly at the glass
                vE[i] = -view.intoE * around.swirlSpeed
                vN[i] = -view.intoN * around.swirlSpeed
                vU[i] = -view.intoU * around.swirlSpeed - kind.at(kind.fall, place[i]) * 0.3f
            } else {
                vE[i] = kind.at(kind.e, place[i])
                vN[i] = kind.at(kind.n, place[i])
                vU[i] = kind.at(kind.u, place[i])
            }
            val before = min(if (isSnow[i]) SNOW_AHEAD_S else RAIN_AHEAD_S, AHEAD_M / max(WindowView.length(vE[i], vN[i], vU[i]), 0.1f))
            e[i] = view.intoE * glassAt + view.rightE * right - view.upE * down - vE[i] * before
            n[i] = view.intoN * glassAt + view.rightN * right - view.upN * down - vN[i] * before
            u[i] = view.intoU * glassAt + view.rightU * right - view.upU * down - vU[i] * before
        }

        private fun fly(i: Int, around: FallAround, dt: Float, glass: GlassLanding) {
            val view = around.view
            val vE = vE[i]
            val vN = vN[i]
            val vU = vU[i]
            val before = view.into(e[i], n[i], u[i]) - glassAt
            e[i] += vE * dt
            n[i] += vN * dt
            u[i] += vU * dt
            age[i] += dt
            val after = view.into(e[i], n[i], u[i]) - glassAt
            if (after > 0f) {
                if (age[i] > LONGEST_FLIGHT_S) state[i] = NONE
                return
            }
            state[i] = NONE
            if (before <= 0f) return
            // Where it went through the glass
            val back = dt * -after / (before - after)
            val hitE = e[i] - vE * back
            val hitN = n[i] - vN * back
            val hitU = u[i] - vU * back
            val scale = focal / glassAt
            val hitX = w * 0.5f + view.right(hitE, hitN, hitU) * scale
            val hitY = h * 0.5f + view.down(hitE, hitN, hitU) * scale
            if (hitX < 0f || hitX >= w || hitY < 0f || hitY >= h) return
            val kind = if (isSnow[i]) around.snow else around.rain
            val mm = kind.at(kind.mm, place[i])
            val straight = -view.into(vE, vN, vU)
            if (!isSnow[i]) return glass.drop(hitX, hitY, mm, straight)
            if (stays[i]) return glass.flake(hitX, hitY, mm)
            // Off the glass again, and away with the air that parts around the phone
            state[i] = BOUNCES
            age[i] = 0f
            x[i] = hitX
            y[i] = hitY
            val alongX = view.right(vE, vN, vU) / glassAt * focal * 0.04f
            val alongY = view.down(vE, vN, vU) / glassAt * focal * 0.04f
            vx[i] = alongX + (hitX / w - 0.5f) * straight * PARTS_DP * density
            vy[i] = alongY + (hitY / h - 0.5f) * straight * PARTS_DP * density
        }

        fun draw(out: PixelQuadBatch, around: FallAround, ground: FieldGround) {
            for (i in 0 until MOST_FLIGHTS) {
                if (state[i] == NONE) continue
                val kind = if (isSnow[i]) around.snow else around.rain
                if (state[i] == BOUNCES) {
                    val left = 1f - age[i] / BOUNCES_S
                    // It moves away from the glass, so it gets smaller too
                    drawFlake(out, ground, kind.at(kind.mm, place[i]), x[i], y[i], glassAt * (1.3f + 2f * (1f - left)), left * 0.9f)
                    continue
                }
                val view = around.view
                val into = view.into(e[i], n[i], u[i])
                if (into <= glassAt) continue
                val scale = focal / into
                val sx = w * 0.5f + view.right(e[i], n[i], u[i]) * scale
                val sy = h * 0.5f + view.down(e[i], n[i], u[i]) * scale
                val fadesIn = min(age[i] / (if (isSnow[i]) 0.5f else 0.06f), 1f)
                if (isSnow[i]) {
                    drawFlake(out, ground, kind.at(kind.mm, place[i]), sx, sy, into, fadesIn)
                } else {
                    drawDrop(
                        out, around.view, ground, kind.at(kind.mm, place[i]), vE[i], vN[i], vU[i], e[i], n[i], u[i],
                        sx, sy, into, FallScales.STREAK_LONG_S, fadesIn
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------- Drawing

    /**
     * One raindrop, [seconds] of its way as a streak behind it: long across the view, a point when it
     * comes straight at the glass. There it grows, as anything does that comes nearer.
     */
    private fun drawDrop(
        out: PixelQuadBatch, view: WindowView, ground: FieldGround, mm: Float, vE: Float, vN: Float, vU: Float,
        e: Float, n: Float, u: Float, x: Float, y: Float, into: Float, seconds: Float, light: Float
    ) {
        if (light <= 0f) return
        val tE = e - vE * seconds
        val tN = n - vN * seconds
        val tU = u - vU * seconds
        val tInto = view.into(tE, tN, tU)
        // A tail behind the eyes: only as far back as there is a view
        val part = if (tInto >= NEAREST) 1f else (into - NEAREST) / (into - tInto)
        val zT = max(tInto, NEAREST)
        val scale = focal / zT
        val tx = w * 0.5f + view.right(e + (tE - e) * part, n + (tN - n) * part, u + (tU - u) * part) * scale
        val ty = h * 0.5f + view.down(e + (tE - e) * part, n + (tN - n) * part, u + (tU - u) * part) * scale
        val headCells = focal * mm * 0.001f / into / px
        val tailCells = focal * mm * 0.001f / zT / px
        val length = sqrt((x - tx) * (x - tx) + (y - ty) * (y - ty))
        // Its light is spread along the streak: the longer it is, the fainter. Far away it is only a part of a pixel
        val spread = sqrt(BRIGHT_LENGTH_DP * density / max(length, BRIGHT_LENGTH_DP * density))
        val near = (BRIGHT_AT_M / into).coerceAtMost(1.35f)
        val alpha = min(RAIN_LIGHT * near.pow(1.3f) * (mm / 1.2f).pow(0.6f), MOST_RAIN_LIGHT) * spread * light
        drawStreak(out, ground, x, y, tx, ty, headCells, tailCells, alpha)
    }

    private fun widthOf(cells: Float): Int = cells.roundToInt().coerceIn(1, WIDEST_STREAK)

    /** A line of whole cells from the tail to the head, brighter towards the head. */
    private fun drawStreak(
        out: PixelQuadBatch, ground: FieldGround, hx: Float, hy: Float, tx: Float, ty: Float,
        headCells: Float, tailCells: Float, alpha: Float
    ) {
        if (alpha < LEAST_ALPHA) return
        val dx = hx - tx
        val dy = hy - ty
        val isSteep = abs(dy) >= abs(dx)
        val along = if (isSteep) dy else dx
        val head = if (isSteep) hy else hx
        val tail = if (isSteep) ty else tx
        val across = if (isSteep) hx else hy
        val slope = if (abs(along) < 0.01f) 0f else (if (isSteep) dx else dy) / along
        val limit = if (isSteep) h else w
        val otherLimit = if (isSteep) w else h
        val headWidth = widthOf(headCells)
        // Its own width at least, so that a drop seen end on is as high as it is wide
        val reach = max(abs(along), headWidth * px)
        val step = if (along >= 0f) 1f else -1f
        val end = head
        val start = head - step * reach
        val first = max(floor(min(start, end) / px).toInt(), 0)
        val last = min(ceil(max(start, end) / px).toInt() - 1, floor((limit - 1f) / px).toInt())
        if (last < first) return

        var runFrom = first
        var runCell = Int.MIN_VALUE
        var runWidth = 0
        for (cell in first..last + 1) {
            var at = Int.MIN_VALUE
            var width = 0
            if (cell <= last) {
                val c = (cell + 0.5f) * px
                val t = (1f - abs(head - c) / reach).coerceIn(0f, 1f)
                width = widthOf(SkyMath.mix(tailCells, headCells, t))
                val o = across + (c - head) * slope
                val x = if (isSteep) o else c
                val y = if (isSteep) c else o
                if (o >= 0f && o < otherLimit && !ground.isHidden(x, y)) at = floor(o / px - (width - 1) * 0.5f).toInt()
            }
            if (at != runCell || width != runWidth || cell - runFrom >= LONGEST_RUN) {
                if (runCell != Int.MIN_VALUE) {
                    val mid = (runFrom + cell) * 0.5f * px
                    val t = (1f - abs(head - mid) / reach).coerceIn(0f, 1f)
                    val color = argb(RAIN_RGB, alpha * (0.12f + 0.88f * t * sqrt(t)))
                    if (isSteep) {
                        out.quad(runCell * px, runFrom * px, (runCell + runWidth) * px, cell * px, color)
                    } else {
                        out.quad(runFrom * px, runCell * px, cell * px, (runCell + runWidth) * px, color)
                    }
                }
                runFrom = cell
                runCell = at
                runWidth = width
            }
        }
    }

    /** A flake of [mm] at a depth of [into] m: a cell, a block, a plus, and close by a chunky star. */
    private fun drawFlake(out: PixelQuadBatch, ground: FieldGround, mm: Float, x: Float, y: Float, into: Float, light: Float) {
        if (light <= 0f || x < -w * 0.1f || y < -h * 0.1f || ground.isHidden(x, y)) return
        val wider = SkyMath.mix(1f, FallScales.FLAKE_LOOKS_WIDER, SkyMath.smoothstep(glassAt, FLAKE_WIDER_FROM_M, into))
        val wide = min(focal * mm * 0.001f * wider / into, MOST_FLAKE_DP * density)
        val cells = (wide / px).roundToInt().coerceAtLeast(1)
        val alpha = light * (FLAKE_LIGHT * sqrt(FLAKE_BRIGHT_AT_M / max(into, FLAKE_BRIGHT_AT_M))) *
            // What is close by is out of focus, and must not hide what is written behind it
            SkyMath.mix(NEAR_FLAKE_LIGHT, 1f, SkyMath.smoothstep(0.3f, 1.2f, into))
        if (alpha < LEAST_ALPHA) return
        val color = argb(FLAKE_RGB, alpha)
        val left = floor(x / px - (cells - 1) * 0.5f)
        val top = floor(y / px - (cells - 1) * 0.5f)
        fun block(x0: Int, y0: Int, x1: Int, y1: Int) =
            out.quad((left + x0) * px, (top + y0) * px, (left + x1) * px, (top + y1) * px, color)
        when {
            cells <= 2 -> block(0, 0, cells, cells)
            cells <= 6 -> {
                val inset = max(cells / 3, 1)
                block(inset, 0, cells - inset, inset)
                block(0, inset, cells, cells - inset)
                block(inset, cells - inset, cells - inset, cells)
            }
            else -> {
                // Two bars and the arms between them, in steps of the thickness
                val thick = max(cells / 6, 1)
                val a = (cells - thick) / 2
                val b = a + thick
                block(a, 0, b, cells)
                block(0, a, a, b)
                block(b, a, cells, b)
                var k = 1
                while (a - k * thick >= cells / 6) {
                    val lo = a - k * thick
                    val hi = b + (k - 1) * thick
                    block(lo, lo, lo + thick, lo + thick)
                    block(hi, lo, hi + thick, lo + thick)
                    block(lo, hi, lo + thick, hi + thick)
                    block(hi, hi, hi + thick, hi + thick)
                    k++
                }
            }
        }
    }

    companion object {
        /**
         * How deep the three cubes of rain and of snow are seen into, m, and how many of each are in
         * view in weather of medium strength. Rain that falls down an upright picture crosses it from
         * 2.4 m to 4.5 m as fast as it ever did here; most of it is there.
         */
        private val RAIN_DEPTHS = floatArrayOf(1.3f, 2.8f, 5.2f)
        private val RAIN_IN_VIEW = floatArrayOf(4f, 14f, 46f)
        private val SNOW_DEPTHS = floatArrayOf(1.6f, 4f, 10f)
        private val SNOW_IN_VIEW = floatArrayOf(7f, 32f, 120f)

        /** And as a share of those: by [FallAround.share], 1 at a half. */
        fun rainAmount(share: Float): Float = (0.10f + 1.30f * share + 1.0f * share * share).coerceAtMost(MOST_RAIN_TIMES)
        fun snowAmount(share: Float): Float = (0.06f + 1.76f * share + 0.24f * share * share).coerceAtMost(MOST_SNOW_TIMES)
        private const val MOST_RAIN_TIMES = 2.4f
        private const val MOST_SNOW_TIMES = 2.06f

        /**
         * A cube around a view of that depth, however it is turned in it, and the share of the cube
         * that is in view: the smallest ball around the far corners and the eyes must fit.
         */
        private const val CUBE_PER_DEPTH = 1.42f
        private const val IN_VIEW_OF_CUBE = 0.073f

        /** Closer than this nothing is drawn, m: the glass is there, and what is not on its way to it passes. */
        private const val NEAREST = 0.12f

        /** The furthest part of each cube, where things come into view out of nothing. */
        private const val FADES_FROM = 0.8f

        /** Streaks reach into the picture from this far outside, m. */
        private const val MARGIN_M = 0.25f

        private const val RAIN_APPEARS_S = 0.35f
        private const val SNOW_APPEARS_S = 0.9f

        /** Beyond the wake of a body there is no shelter, m. */
        private const val SHELTER_REACH = 1.4f

        // A slow sway: less than one arc on the way down the picture, or snow seems to dance
        private const val SWAY_SLOW = 0.40f
        private const val SWAY_FAST = 1.0f
        private const val SWAY_M = 0.16f

        /** Only what falls from here on lands on a card's edge, and nothing that flies by more level than this. */
        private const val LANDS_FROM_M = 1.2f
        private const val MOST_LANDING_SLOPE = 2.5f

        // Light. A drop of 1.2 mm at the depth where most rain is has the light it always had
        private const val RAIN_LIGHT = 0.36f
        private const val MOST_RAIN_LIGHT = 0.62f
        private const val BRIGHT_AT_M = 2.8f
        private const val BRIGHT_LENGTH_DP = 26f
        private const val WIDEST_STREAK = 5
        private const val LONGEST_RUN = 6
        private const val LEAST_ALPHA = 1f / 32f
        private const val FLAKE_LIGHT = 0.92f
        private const val FLAKE_BRIGHT_AT_M = 3.5f
        private const val NEAR_FLAKE_LIGHT = 0.6f
        private const val FLAKE_WIDER_FROM_M = 3f

        /** As wide as the largest flake lying on the glass. */
        private const val MOST_FLAKE_DP = 30f

        // Flights
        private const val MOST_FLIGHTS = 32
        private const val NONE = 0
        private const val FLIES = 1
        private const val BOUNCES = 2
        private const val RAIN_AHEAD_S = 0.4f
        private const val SNOW_AHEAD_S = 2.4f
        private const val AHEAD_M = 5f
        private const val LONGEST_FLIGHT_S = 4f
        private const val BOUNCES_S = 0.35f

        /** How fast a flake that bounced off is carried outwards at the edge of the glass, dp a second for each m/s it came with. */
        private const val PARTS_DP = 60f

        private const val TWO_PI = 6.2831855f

        /** The i-th of points that fill 0..1 evenly from the first few on. */
        private fun golden(i: Int): Float {
            val a = (i + 0.5f) * 0.618034f
            return a - floor(a)
        }

        /**
         * ln of the sizes below which 0, 1/16, 2/16 … of all are, where sizes are spread as
         * x^(k - 1) e^-x. The larger k, the rarer the small ones, which nobody sees.
         */
        private fun sizeQuantiles(k: Int): FloatArray {
            fun below(x: Double): Double {
                var term = 1.0
                var sum = 1.0
                for (i in 1 until k) {
                    term *= x / i
                    sum += term
                }
                return 1.0 - sum * kotlin.math.exp(-x)
            }
            return FloatArray(17) { q ->
                val goal = (q / 16.0).coerceIn(0.02, 0.985)
                var lo = 0.0
                var hi = 30.0
                repeat(40) {
                    val mid = (lo + hi) / 2
                    if (below(mid) < goal) lo = mid else hi = mid
                }
                ln(lo.toFloat())
            }
        }
    }
}
