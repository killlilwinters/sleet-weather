package com.sleetweather.core.shaders

import com.sleetweather.core.model.SkyPlace
import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Average wait between two falling stars. The waits are random (exponential), never regular. */
const val FALLING_STAR_MEAN_INTERVAL_S = 45f

/** Average wait between two star flares, which now and then come as a pair. */
const val STAR_FLARE_MEAN_INTERVAL_S = 4.5f

private const val FALLING_STAR_MIN_GAP_S = 8f
private const val STAR_FLARE_MIN_GAP_S = 0.9f
private const val STAR_FLARE_PAIR_CHANCE = 0.3f

/**
 * How dark and starry the sky is: 1 on a clear night, 0 by day, in twilight or under broken cloud,
 * where the night sky keeps its usual slate blue. Follows cloud cover and the sun without steps.
 */
fun nightClarity(scene: WeatherSceneState): Float =
    if (SkyDisc.isCalledNight(scene)) nightClarity(1f, scene.solarElevationDeg, scene.cloudCover) else 0f

/** The same from values, for a sky between two scenes. [canBeClear] is 1 where the forecast says night. */
internal fun nightClarity(canBeClear: Float, elevation: Float, cover: Float): Float {
    val night = 1f - smoothstep(-14f, -5f, elevation)
    val open = 1f - smoothstep(0.22f, 0.66f, cover)
    return canBeClear * (night * open)
}

/** Where in a sky of [width] by [height] cells stars are bright enough to flare: [cells] as x, y pairs. */
class StarSpots(val width: Int, val height: Int, val cells: IntArray)

/**
 * The real stars over [place] in a sky of [view] cells, each at its own place and as bright as it is.
 *
 * [map] holds one opaque ARGB pixel per cell for the sky shader:
 *  - red: brightness
 *  - green: a number the star's cells share, for its tint and twinkle
 *  - blue: the [nightClarity] at which the star starts to appear; 0 is always out
 *
 * How many there are goes by the size of a cell and not by the part of the sky: the milky way is richer, and
 * a star does not go out because another one has risen. Coarse cells have room for fewer faint ones.
 *
 * @param more stars on top of the usual ones, as a share of them, for [LivingStars]. The usual ones stay where they are.
 */
class StarField internal constructor(place: SkyPlace, view: StarView, more: Float = 0f) {
    val width: Int = view.columns
    val height: Int = view.rows
    val map = IntArray(width * height) { OPAQUE }

    /** Which star of the [StarCatalog] each cell belongs to, only for a field with [more]. */
    internal val owners: IntArray? = if (more > 0f) IntArray(width * height) else null

    /** The stars before this one are the few that also shine through gaps between clouds. */
    internal val crosses: Int

    /** The stars bright enough to flare. */
    val spots: StarSpots

    /** Below this row there are none: the horizon, or the end of the picture. */
    internal val usedRows: Int

    // The stars in view, the brightest first
    private var count = 0
    private val stars: IntArray
    private val columns: FloatArray
    private val rows: FloatArray

    init {
        val area = width.toFloat() * height
        // As many to a cell as fit there, spread over all of the sky around the Earth
        val usual = area / (650f * sqrt(area / (540f * 1080f)))
        crosses = around(view, 6900f).toInt()
        val last = (crosses + around(view, usual) * (1f + more)).toInt().coerceAtMost(StarCatalog.size)
        stars = IntArray(last)
        columns = FloatArray(last)
        rows = FloatArray(last)
        val low = FloatArray(last)

        val sky = StarSky(place, view)
        for (i in 0 until last) {
            // The last column and row stay empty, as they go on for ever in the shader
            if (!sky.find(i) || sky.column < 0f || sky.column >= width - 1 || sky.row < 0f || sky.row >= height - 1) continue
            stars[count] = i
            columns[count] = sky.column
            rows[count] = sky.row
            low[count++] = smoothstep(0f, HAZE, sky.height)
        }

        val bright = ArrayList<Int>()
        val faintest = if (last > 0) StarCatalog.magnitude[last - 1] else 0f
        // Fine cells need more of them to show a star, and coarse ones fewer
        val larger = 0.35f + (0.9f * ln(view.focal / USUAL_FOCAL) / ln(2f)).coerceIn(-0.6f, 1.2f) + if (more > 0f) RICHER else 0f
        var lowest = 0
        for (k in 0 until count) {
            val i = stars[k]
            val magnitude = StarCatalog.magnitude[i]
            val dim = ((magnitude - BRIGHTEST) / (faintest - BRIGHTEST).coerceAtLeast(1f)).coerceIn(0f, 1f)
            // The many in between keep some light, or only a handful would be seen at a glance
            val level = mix(0.98f, if (more > 0f) 0.36f else 0.28f, dim.pow(if (more > 0f) 2.2f else 1.4f)) * low[k]
            if (level < 0.06f) continue
            val clarity = if (i < crosses) 0f else 0.04f + 0.80f * (i - crosses) / (last - crosses)
            val at = plant(k, shapeOf(magnitude - larger, roomAround(k)), level, clarity)
            if (at < 0) continue
            lowest = max(lowest, at / width + 3)
            if (level > 0.62f) { bright += at % width; bright += at / width }
        }
        spots = StarSpots(width, height, bright.toIntArray())
        usedRows = min(height, lowest)
    }

    /**
     * How far star [k] may reach to each side, so that it does not run into another one that counts beside
     * it: the belt of Orion is three stars and not a bar.
     */
    private fun roomAround(k: Int): Int {
        val magnitude = StarCatalog.magnitude[stars[k]]
        if (magnitude > SMALL) return 0
        var nearest = Float.MAX_VALUE
        for (other in 0 until count) {
            val its = StarCatalog.magnitude[stars[other]]
            if (its > SMALL || its > magnitude + 1.5f) break
            if (other != k) nearest = min(nearest, max(abs(floor(columns[other]) - floor(columns[k])), abs(floor(rows[other]) - floor(rows[k]))))
        }
        return if (nearest > 9f) 4 else (nearest.toInt() - 1) / 2
    }

    /** Returns the cell of its middle, or -1 if there is no room for it. */
    private fun plant(k: Int, wanted: FloatArray, level: Float, clarity: Float): Int {
        val star = stars[k]
        val at = freeCell(k)
        if (at < 0) return -1
        val x = at % width
        val y = at / width
        // Whole, or only its middle: half a star would look like dirt
        val shape = if (fits(wanted, x, y)) wanted else POINT
        val id = TINTS[tintOf(StarCatalog.color[star])].let { it[(star * 31 + 7) % it.size] }
        val threshold = (clarity * 255f).toInt()
        for (i in shape.indices step SHAPE_STRIDE) {
            val cx = x + shape[i].toInt()
            val cy = y + shape[i + 1].toInt()
            if (cx < 0 || cy < 0 || cx >= width - 1 || cy >= height - 1) continue
            val cell = cy * width + cx
            val value = (level * shape[i + 2] * 255f).toInt().coerceIn(0, 255)
            map[cell] = OPAQUE or (value shl 16) or (id shl 8) or threshold
            owners?.set(cell, star)
        }
        return at
    }

    /**
     * The star's own cell. One that has another star right beside it makes room by a cell or two, so that a
     * close group such as the Pleiades stays a group of points. Bright ones come first and never have to, and
     * the faintest are left out there.
     */
    private fun freeCell(k: Int): Int {
        val x = columns[k]
        val y = rows[k]
        if (isAlone(x.toInt(), y.toInt())) return y.toInt() * width + x.toInt()
        val magnitude = StarCatalog.magnitude[stars[k]]
        if (magnitude > CROWDED) return -1
        val reach = 2
        var best = -1
        var least = Float.MAX_VALUE
        for (cy in max(0, y.toInt() - reach)..min(height - 2, y.toInt() + reach)) for (cx in max(0, x.toInt() - reach)..min(width - 2, x.toInt() + reach)) {
            val way = hypot(cx + 0.5f - x, cy + 0.5f - y)
            if (way < least && isAlone(cx, cy)) {
                least = way
                best = cy * width + cx
            }
        }
        return best
    }

    /** No star in the cell itself or at its four sides. */
    private fun isAlone(x: Int, y: Int): Boolean =
        isFree(x, y) && isFree(x - 1, y) && isFree(x + 1, y) && isFree(x, y - 1) && isFree(x, y + 1)

    private fun isFree(x: Int, y: Int): Boolean = x < 0 || y < 0 || x >= width || y >= height || map[y * width + x] == OPAQUE

    private fun fits(shape: FloatArray, x: Int, y: Int): Boolean =
        (0 until shape.size step SHAPE_STRIDE).all { isFree(x + shape[it].toInt(), y + shape[it + 1].toInt()) }

    internal companion object {
        private const val OPAQUE = 0xFF shl 24
        private const val SHAPE_STRIDE = 3

        /** All around, in square radians, and a little more: towards the edges of a picture stars stand further apart. */
        private const val SPHERE = 4f * PI.toFloat() * 1.55f

        /** How many stars the whole sky has when there is one to so many cells of [view]. */
        fun around(view: StarView, cells: Float): Float = SPHERE * view.focal * view.focal / cells

        /** [StarView.focal] of a phone's screen at 2.5x, which the shapes are tuned at. */
        private const val USUAL_FOCAL = 137f

        /** Magnitudes: the light grows no further from here on, no star is more than a point from there on, and */
        private const val BRIGHTEST = 0.6f
        private const val SMALL = 4.2f

        /** fainter ones than this do not crowd in beside others. */
        private const val CROWDED = 4.5f

        /** With more faint ones between them, the usual stars need to be this much larger to stand out. */
        private const val RICHER = 1.1f

        /** Sine of some 9 degrees: near the horizon the air takes the light of the stars. */
        private const val HAZE = 0.16f

        /** What of [shapeOf] fits when a star may reach so far to every side. */
        private fun shapeOf(magnitude: Float, room: Int): FloatArray = when {
            room == 0 -> POINT
            magnitude < 0.6f && room > 1 -> HERO
            magnitude < 1.7f -> PLUS
            magnitude < 2.6f -> SOFT_PLUS
            magnitude < 3.5f -> BLOCK
            magnitude < 4.2f -> PAIR
            else -> POINT
        }

        /** Blue, white, yellowish and orange, as the sky's shader has them. */
        private fun tintOf(color: Float): Int = when {
            color < -0.02f -> 0
            color < 0.4f -> 1
            color < 1.15f -> 2
            else -> 3
        }

        /** The ends of the shader's four tints, by the fraction of 17 times a star's number. */
        private val TINT_ENDS = floatArrayOf(0f, 0.18f, 0.65f, 0.93f, 1f)

        /**
         * For each tint the numbers that give it. A GPU may read them with half the precision, so the fraction
         * keeps away from the ends. Orange has a single one, just above its end, which small numbers hold exactly enough.
         */
        private val TINTS = Array(4) { tint ->
            val apart = if (tint == 3) 0.003f else 0.015f
            (1..if (tint == 3) 127 else 255).filter { id ->
                (id / 255f * 17f % 1f).let { it > TINT_ENDS[tint] + apart && it < TINT_ENDS[tint + 1] - apart }
            }.toIntArray()
        }

        // dx, dy, share of the star's brightness
        private val POINT = floatArrayOf(0f, 0f, 1f)
        private val PAIR = floatArrayOf(0f, 0f, 1f, 1f, 0f, 0.55f)
        private val BLOCK = floatArrayOf(0f, 0f, 1f, 1f, 0f, 0.62f, 0f, 1f, 0.62f, 1f, 1f, 0.34f)
        private val SOFT_PLUS = cross(0.34f)
        private val PLUS = cross(0.56f)
        private val HERO = cross(0.76f, 0.36f)

        private fun cross(vararg arms: Float): FloatArray {
            val cells = arrayListOf(0f, 0f, 1f)
            arms.forEachIndexed { i, share ->
                val d = i + 1f
                cells += listOf(d, 0f, share, -d, 0f, share, 0f, d, share, 0f, -d, share)
            }
            return cells.toFloatArray()
        }
    }
}

/** A star that shines for a moment. [light] runs from 0 to 1 and back. */
class StarFlare {
    var x = 0f
        private set
    var y = 0f
        private set
    var light = 0f
        private set
    private var start = 0f
    private var length = 0f

    internal val isOver: Boolean get() = length == 0f

    internal fun begin(x: Int, y: Int, start: Float, length: Float) {
        this.x = x.toFloat()
        this.y = y.toFloat()
        this.start = start
        this.length = length
    }

    /** A fast rise and a slower fall. */
    internal fun advance(t: Float) {
        if (length == 0f) return
        val p = (t - start) / length
        light = when {
            p < 0f -> 0f
            p < 0.22f -> smoothstep(0f, 0.22f, p)
            p < 1f -> { val d = 1f - (p - 0.22f) / 0.78f; d * d }
            else -> 0f
        }
        if (p >= 1f) length = 0f
    }

    internal fun clear() {
        light = 0f
        length = 0f
    }
}

/** One star falling in a straight line. Positions are cells, [light] runs from 0 to 1 and back. */
class FallingStar {
    var x = 0f
        private set
    var y = 0f
        private set
    var dirX = 1f
        private set
    var dirY = 0f
        private set
    var tail = 0f
        private set
    var light = 0f
        private set
    private var fromX = 0f
    private var fromY = 0f
    private var start = 0f
    private var length = 0f
    private var travel = 0f
    private var fullTail = 0f

    internal val isOver: Boolean get() = length == 0f

    internal fun begin(random: Random, width: Int, height: Int, start: Float) {
        // Mostly sideways and down, to either side, from anywhere in the open upper sky
        val angle = (18f + 44f * random.nextFloat()) * (PI.toFloat() / 180f)
        val side = if (random.nextBoolean()) 1f else -1f
        dirX = cos(angle) * side
        dirY = sin(angle)
        travel = width * (0.42f + 0.45f * random.nextFloat())
        val middle = width * (0.15f + 0.70f * random.nextFloat())
        fromX = middle - dirX * travel * 0.5f
        fromY = height * (0.03f + 0.26f * random.nextFloat())
        fullTail = travel * (0.24f + 0.16f * random.nextFloat())
        length = 0.65f + 0.55f * random.nextFloat()
        this.start = start
    }

    internal fun advance(t: Float) {
        if (length == 0f) return
        val p = (t - start) / length
        if (p >= 1f || p < 0f) {
            light = 0f
            if (p >= 1f) length = 0f
            return
        }
        x = fromX + dirX * travel * p
        y = fromY + dirY * travel * p
        tail = fullTail * min(1f, p * 3.5f)
        light = smoothstep(0f, 0.18f, p) * (1f - smoothstep(0.62f, 1f, p))
    }

    internal fun clear() {
        light = 0f
        length = 0f
    }
}

/**
 * Decides when stars flare and fall, on the sky's own clock. A pause just stops the clock, so
 * nothing is missed or caught up on. Call [advance] before drawing.
 */
class NightSkyEvents(private val random: Random = Random.Default) {
    val flares = arrayOf(StarFlare(), StarFlare())
    val fallingStar = FallingStar()
    private var now = -1f
    private var nextFlare = 0f
    private var nextFall = 0f

    private var stars: StarSpots? = null

    fun advance(t: Float, field: StarSpots, isStill: Boolean) {
        // A star that flares is no longer there in the sky of another place
        if (stars !== field) flares.forEach { it.clear() }
        stars = field
        if (isStill) {
            flares.forEach { it.clear() }
            fallingStar.clear()
            now = -1f
            return
        }
        // First call, or the clock went back
        if (now < 0f || t < now) {
            flares.forEach { it.clear() }
            fallingStar.clear()
            nextFlare = t + flareGap()
            nextFall = t + fallGap()
        }
        now = t

        if (t >= nextFlare) {
            if (flares.all { it.isOver }) {
                flare(flares[0], field, t)
                if (random.nextFloat() < STAR_FLARE_PAIR_CHANCE) {
                    flare(flares[1], field, t + 0.1f + 0.5f * random.nextFloat())
                }
            }
            nextFlare = t + flareGap()
        }
        if (t >= nextFall && fallingStar.isOver) {
            fallingStar.begin(random, field.width, field.height, t)
            nextFall = t + fallGap()
        }
        flares.forEach { it.advance(t) }
        fallingStar.advance(t)
    }

    private fun flare(flare: StarFlare, field: StarSpots, start: Float) {
        val stars = field.cells
        if (stars.isEmpty()) return
        // Prefer a star high enough to be seen above the cards
        repeat(12) {
            val i = random.nextInt(stars.size / 2) * 2
            if (stars[i + 1] < field.height * 0.52f && !isNearMoon(field, stars[i], stars[i + 1])) {
                flare.begin(stars[i], stars[i + 1], start, 0.5f + 0.8f * random.nextFloat())
                return
            }
        }
    }

    private fun isNearMoon(field: StarSpots, x: Int, y: Int): Boolean =
        hypot(x - SkyDisc.MOON_X * field.width, y - SkyDisc.MOON_Y * field.height) < 0.14f * field.height

    private fun flareGap() = wait(STAR_FLARE_MEAN_INTERVAL_S, STAR_FLARE_MIN_GAP_S)
    private fun fallGap() = wait(FALLING_STAR_MEAN_INTERVAL_S, FALLING_STAR_MIN_GAP_S)

    /** Exponential waits: any moment is as likely as the next, which is what looks random. */
    private fun wait(mean: Float, shortest: Float): Float =
        shortest - (mean - shortest) * ln(1f - random.nextFloat())
}
