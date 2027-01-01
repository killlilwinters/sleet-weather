package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Leaves that the wind has torn off. In autumn a breeze is enough, green ones hold on until twigs break
 * (Beaufort 8). How many go is decided at each twig by how hard the air pulls there at that moment, so they come off in
 * bursts, where a gust has just arrived and where a bough is whipped against it, and mostly several at once.
 *
 * They fly with the air at their place, which they follow within a moment, and sink. Behind the crown that air turns
 * in [Wake]s, which carry them round before they are blown away. Each tumbles about its own length and turns slowly
 * about itself, the quicker the harder it blows, so it shows its face, its edge and its underside.
 *
 * The crown does not get thinner by them, which is not to scale: in a minute of gusts of 45 m/s thousands fly off, and a
 * tree would be half bare before its user has read the card.
 */
internal class Adrift(private val twigs: Twigs, private val foliage: Foliage, seed: Int) {
    private val random = FastRandom(seed * 977 + 41)
    private val wakes = Wakes(random)
    val isThere = BooleanArray(MOST)
    val x = FloatArray(MOST)
    val y = FloatArray(MOST)
    val z = FloatArray(MOST)
    val velX = FloatArray(MOST)
    val velY = FloatArray(MOST)
    val velZ = FloatArray(MOST)

    /** How far each has turned: about its own length, about the line of sight, and how far it is tipped to the viewer. 0..1 for all the way round. */
    val turn = FloatArray(MOST)
    val heading = FloatArray(MOST)
    val lot = FloatArray(MOST)

    /** How long each is, m: as long as the leaf of its twig that it was. */
    val long = FloatArray(MOST)
    private val spin = FloatArray(MOST)
    private val veers = FloatArray(MOST)
    private var next = 0
    var any = false
        private set
    val flying: Int get() = isThere.count { it }

    fun step(wind: TreeWind, h: Float) {
        if (foliage.loose <= 0f) return
        // A few twigs are asked, by lot, whether they lose some
        for (n in 0 until ASKED) {
            val t = (random.next() * twigs.count).toInt().coerceAtMost(twigs.count - 1)
            val over = ((twigs.air[t] - foliage.holds) / foliage.holds).coerceIn(0f, MOST_OVER)
            if (over <= 0f) continue
            // What has held on in a gale goes too when it blows twice as hard
            val loose = mix(foliage.loose, min(1f, foliage.leaves * 2f), smoothstep(1f, 2.6f, over))
            if (random.next() < h / ASKED * loose * A_SECOND * over * over) repeat(1 + (random.next() * min(over, 2.9f)).toInt()) { tear(t) }
        }
        wakes.step(wind, h)
        any = false
        for (i in 0 until MOST) if (isThere[i]) {
            wind.at(x[i], y[i], z[i])
            wakes.stir(wind, x[i], y[i], z[i])
            val speed = sqrt(wakes.x * wakes.x + wakes.z * wakes.z)
            // Tumbling, it slips to one side and to the other
            val p = sin(turn[i] * TURN)
            val dx = wakes.x + p * (0.7f + 0.05f * speed) * (lot[i] - 0.5f) * 2f - velX[i]
            val dy = wakes.y * 1.6f - SINKS * (0.8f + 0.4f * p) + p * 0.05f * speed - velY[i]
            val dz = wakes.z + p * 0.5f - velZ[i]
            // Its drag grows with the square of the speed
            val k = min(h * (FOLLOWS + QUICKER * sqrt(dx * dx + dy * dy + dz * dz)), 0.5f)
            velX[i] += dx * k
            velY[i] += dy * k
            velZ[i] += dz * k
            x[i] += velX[i] * h
            y[i] += velY[i] * h
            z[i] += velZ[i] * h
            val quick = quick(speed)
            turn[i] = on(turn[i] + spin[i] * quick * h)
            heading[i] = on(heading[i] + veers[i] * quick * h)
            if (y[i] < 0f || x[i] < -AWAY || x[i] > AWAY || z[i] > NEAREST || z[i] < -2f * AWAY) isThere[i] = false else any = true
        }
    }

    // How a leaf lay in the air at a moment, see [pose]
    var longX = 0f
        private set
    var longY = 0f
        private set
    var wideX = 0f
        private set
    var wideY = 0f
        private set

    /** How much of its face is seen: 1 all of it, 0 its edge and -1 its underside. */
    var face = 0f
        private set

    /** Where the side of it that is seen looks, to the right and up. The rest is towards the viewer: [face] without its sign. */
    var normX = 0f
        private set
    var normY = 0f
        private set

    /** How many times quicker it turns in the wind. */
    private fun quick(speed: Float) = min(1f + speed * SPINS, MOST_SPINS)

    /** Where leaf [i] pointed [ago] s ago, as seen from the front: a vector of length 1 along it and one across it, both shorter as they point at the viewer. */
    fun pose(i: Int, ago: Float) {
        val quick = quick(sqrt(velX[i] * velX[i] + velY[i] * velY[i] + velZ[i] * velZ[i]))
        val a = (heading[i] - veers[i] * quick * ago) * TURN
        val b = (turn[i] - spin[i] * quick * ago) * TURN
        // It is tipped to the viewer and back as well
        val tipped = TIPS * sin(b * 0.37f + lot[i] * TURN)
        longX = cos(a) * cos(tipped)
        longY = sin(a) * cos(tipped)
        wideX = -sin(a) * cos(b) - cos(a) * sin(tipped) * sin(b)
        wideY = cos(a) * cos(b) - sin(a) * sin(tipped) * sin(b)
        face = longX * wideY - longY * wideX
        // Square to both, and on the side that is seen
        val side = if (face < 0f) -1f else 1f
        normX = side * (longY * cos(tipped) * sin(b) - sin(tipped) * wideY)
        normY = side * (sin(tipped) * wideX - longX * cos(tipped) * sin(b))
    }

    private fun on(turned: Float): Float = turned - kotlin.math.floor(turned)

    private fun tear(t: Int) {
        val i = next
        next = (next + 1) % MOST
        isThere[i] = true
        val along = random.range(0.4f, 1.1f)
        x[i] = twigs.x[t] + twigs.dirX[t] * along + random.range(-0.4f, 0.4f)
        y[i] = twigs.y[t] + twigs.dirY[t] * along + random.range(-0.4f, 0.4f)
        z[i] = twigs.z[t] + twigs.dirZ[t] * along + random.range(-0.4f, 0.4f)
        velX[i] = 0f
        velY[i] = 0f
        velZ[i] = 0f
        turn[i] = random.next()
        heading[i] = random.next()
        spin[i] = random.range(0.7f, 1.5f)
        veers[i] = random.range(-0.5f, 0.5f)
        lot[i] = random.next()
        long[i] = twigs.long[t * twigs.each + (lot[i] * twigs.each).toInt().coerceAtMost(twigs.each - 1)] * foliage.long(false)
    }

    companion object {
        const val MOST = 420
        const val TURN = 2f * PI.toFloat()
        private const val ASKED = 4

        /** Leaves in a second where the air pulls twice as hard as they hold, and how many times as hard counts at most. */
        private const val A_SECOND = 36f
        private const val MOST_OVER = 3.2f

        /** A leaf falls at about 1.2 m/s, and has the speed of the air within a tenth of a second, the sooner the more it is pulled. */
        private const val SINKS = 1.2f
        private const val FOLLOWS = 5f
        private const val QUICKER = 0.35f

        /** So much quicker it turns for each m/s, up to some four times a second. A real one turns quicker in a storm, but then nobody would see that it does. */
        private const val SPINS = 0.1f
        private const val MOST_SPINS = 3f
        private const val TIPS = 1f
        private const val AWAY = 19f
        private const val NEAREST = 8f
    }
}

/**
 * The eddies that roll off the crown in a strong wind and drift away behind it: round ones, each as large as a man or
 * two, that turn as fast at their rim as about half of the wind. They only carry leaves; the crown has [Buffets] of its own.
 */
internal class Wakes(private val random: FastRandom) {
    private val px = FloatArray(MANY)
    private val py = FloatArray(MANY)
    private val pz = FloatArray(MANY)
    private val wide = FloatArray(MANY)
    private val strong = FloatArray(MANY)
    private val age = FloatArray(MANY) { LASTS_S }

    /** True for one that turns about an upright line, false for one that rolls over the crown. */
    private val stands = BooleanArray(MANY)
    private var next = 0
    private var until = 0f
    var x = 0f
        private set
    var y = 0f
        private set
    var z = 0f
        private set

    fun step(wind: TreeWind, h: Float) {
        wind.at(0f, 10f, 0f)
        val speed = sqrt(wind.x * wind.x + wind.z * wind.z)
        for (i in 0 until MANY) if (age[i] < LASTS_S) {
            age[i] += h
            px[i] += wind.x * DRIFTS * h
            pz[i] += wind.z * DRIFTS * h
        }
        if (speed < FROM) return
        until -= h * speed
        if (until > 0f) return
        until = EVERY_M * random.wait()
        val i = next
        next = (next + 1) % MANY
        age[i] = 0f
        stands[i] = random.next() < 0.35f
        wide[i] = random.range(0.9f, 2.3f)
        // They turn inwards: the air outside goes on and the one behind the crown does not
        val isUpper = random.next() < 0.6f
        val side = if (isUpper) 1f else -1f
        strong[i] = side * speed * random.range(0.5f, 0.95f)
        val out = random.range(1.5f, 6.5f)
        val across = if (stands[i]) side * random.range(4f, 7f) else random.range(-5f, 5f)
        px[i] = wind.toX * out - wind.toZ * across
        pz[i] = wind.toZ * out + wind.toX * across
        py[i] = if (stands[i]) random.range(5f, 14f) else if (isUpper) random.range(12f, 17f) else random.range(3f, 7f)
    }

    /** What [wind] has found last, as it is there behind the crown, into [x], [y] and [z]. */
    fun stir(wind: TreeWind, atX: Float, atY: Float, atZ: Float) {
        // The crown holds the air up right behind it
        val down = atX * wind.toX + atZ * wind.toZ
        val side = -atX * wind.toZ + atZ * wind.toX
        val lee = smoothstep(-5f, 3f, down) * (1f - smoothstep(6f, 18f, down)) * (1f - smoothstep(4f, 9f, kotlin.math.abs(side))) * (1f - smoothstep(13f, 19f, atY))
        val held = 1f - HOLDS * lee
        x = wind.x * held
        y = wind.y
        z = wind.z * held
        for (i in 0 until MANY) {
            val old = age[i]
            if (old >= LASTS_S) continue
            val dx = atX - px[i]
            val dy = atY - py[i]
            val dz = atZ - pz[i]
            val ahead = dx * wind.toX + dz * wind.toZ
            val beside = -dx * wind.toZ + dz * wind.toX
            val up = if (stands[i]) beside else dy
            val along = if (stands[i]) dy else beside
            val r2 = (ahead * ahead + up * up) / (wide[i] * wide[i])
            if (r2 > 9f || along > LONG || along < -LONG) continue
            // Turns as one piece inside and dies away outside
            val t = strong[i] * kotlin.math.exp(0.5f * (1f - r2)) / wide[i] * smoothstep(0f, 0.15f, old) * (1f - old / LASTS_S) * (1f - max(along, -along) / LONG)
            val go = t * up
            val rise = -t * ahead
            x += wind.toX * go
            z += wind.toZ * go
            if (stands[i]) {
                x -= wind.toZ * rise
                z += wind.toX * rise
            } else {
                y += rise * 0.45f
            }
        }
    }

    private companion object {
        const val MANY = 14

        /** From this speed on they are quick enough to be seen, m/s, and one rolls off for so many m of wind on average. */
        const val FROM = 12f
        const val EVERY_M = 5f
        const val LASTS_S = 2f
        const val DRIFTS = 0.5f
        const val LONG = 4f
        const val HOLDS = 0.75f
    }
}
