package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.FastRandom
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * The snow that is blown off the tree: a veil of single flakes, each with a share of the snow that lay there.
 * They begin at the bough that is shaken, are carried by the air at their place, spread in its small eddies, sink
 * and are gone one by one. The wind decides all of that: a light one lets clumps sift down below the branch, a storm
 * breaks them into fine grains that shoot off flat. Each turns about itself, so it throws the light to the viewer for a moment now and then.
 */
internal class Flurry(private val wood: Wood, private val limbs: Limbs, seed: Int) {
    private val random = FastRandom(seed * 7841 + 101)
    val isThere = BooleanArray(MOST)
    val x = FloatArray(MOST)
    val y = FloatArray(MOST)
    val z = FloatArray(MOST)
    val velX = FloatArray(MOST)
    val velY = FloatArray(MOST)
    private val velZ = FloatArray(MOST)
    private val airX = FloatArray(MOST)
    private val airY = FloatArray(MOST)
    private val airZ = FloatArray(MOST)
    private val swirlX = FloatArray(MOST)
    private val swirlY = FloatArray(MOST)
    private val swirlZ = FloatArray(MOST)
    private val sinks = FloatArray(MOST)
    private val lives = FloatArray(MOST)
    private val age = FloatArray(MOST)

    /** How it is turned, 0..1, and how often it turns in a second. */
    val turn = FloatArray(MOST)
    private val spin = FloatArray(MOST)

    /** 0..1: how large and even its faces are. Few have a face that shines. */
    val lot = FloatArray(MOST)
    private val carries = FloatArray(MOST)
    private var next = 0
    private var beat = 0
    var flying = 0
        private set

    /** m³ that have been taken and have not left as a flake yet, that fly, and that are gone from sight. */
    private val owed = FloatArray(wood.pieces)

    /** How many flakes of each piece are due, of which less than one is left over. */
    private val due = FloatArray(wood.pieces)
    var melted = 0.0
        private set

    /** False under Reduce Motion: then snow only goes. */
    var isSeen = true

    fun carried(): Double {
        var sum = 0.0
        for (i in 0 until MOST) if (isThere[i]) sum += carries[i]
        for (o in owed) sum += o
        return sum
    }

    /** Takes [much] m³ from piece [i] into the air. */
    fun take(i: Int, much: Float) {
        if (!isSeen) {
            melted += much
            return
        }
        owed[i] += much
        // The fuller the air, the more snow each flake stands for: so nothing waits, and a bare bough gives nothing
        val room = 1f - flying.toFloat() / MOST
        due[i] += much / FLAKE_M3 * room * room
        val many = due[i].toInt().coerceAtMost(MOST - flying)
        if (many == 0) return
        due[i] -= many
        repeat(many) { loosen(i, owed[i] / many) }
        owed[i] = 0f
    }

    private fun loosen(piece: Int, share: Float) {
        while (isThere[next]) next = (next + 1) % MOST
        val i = next
        isThere[i] = true
        flying++
        carries[i] = share
        val d = random.next() * wood.length[piece]
        x[i] = (limbs.x[piece] + limbs.dirX[piece] * d).toFloat() + random.range(-0.3f, 0.3f)
        y[i] = (limbs.y[piece] + limbs.dirY[piece] * d).toFloat() + random.range(-0.05f, 0.35f)
        z[i] = (limbs.z[piece] + limbs.dirZ[piece] * d).toFloat() + random.range(-0.3f, 0.3f)
        airX[i] = limbs.windX[piece].toFloat()
        airY[i] = limbs.windY[piece].toFloat()
        airZ[i] = limbs.windZ[piece].toFloat()
        val air = hypot(airX[i], airZ[i])
        val fine = fine(air)
        val eddies = eddies(air)
        velX[i] = limbs.velX[piece].toFloat()
        velY[i] = limbs.velY[piece].toFloat() + random.range(0f, eddies)
        velZ[i] = limbs.velZ[piece].toFloat()
        swirlX[i] = normal() * eddies
        swirlY[i] = normal() * eddies * 0.7f
        swirlZ[i] = normal() * eddies
        sinks[i] = mix(CLUMPS_SINK, GRAINS_SINK, fine) * random.range(0.65f, 1.35f)
        // Some are gone soon and a few stay long: so the veil dies away softly. Clumps don't get far
        lives[i] = mix(mix(2.2f, 3f, fine), mix(5f, 9f, fine), random.next() * random.next())
        age[i] = 0f
        turn[i] = random.next()
        spin[i] = random.range(0.35f, 1.15f)
        lot[i] = random.next()
    }

    private fun normal(): Float = sqrt(-2f * ln(1f - random.next() * 0.9999f)) * cos(2f * PI.toFloat() * random.next())

    fun step(wind: TreeWind, h: Float) {
        if (flying == 0) return
        beat = (beat + 1) % LOOKS
        for (i in 0 until MOST) {
            if (!isThere[i]) continue
            if (i % LOOKS == beat) {
                wind.at(x[i], y[i], z[i])
                airX[i] = wind.x
                airY[i] = wind.y
                airZ[i] = wind.z
                // Small eddies, that the wind of the tree is too coarse for: each flake's own path through them (Langevin)
                val dt = LOOKS * h
                val keeps = 1f - dt / SWIRL_S
                val kick = eddies(hypot(wind.x, wind.z)) * sqrt(1f - keeps * keeps)
                swirlX[i] = swirlX[i] * keeps + normal() * kick
                swirlY[i] = swirlY[i] * keeps + normal() * kick * 0.7f
                swirlZ[i] = swirlZ[i] * keeps + normal() * kick
            }
            val k = h * FOLLOWS
            val air = hypot(airX[i], airZ[i])
            val drifts = drifts(air)
            velX[i] += (airX[i] * drifts + swirlX[i] - velX[i]) * k
            velY[i] += (airY[i] * drifts + swirlY[i] + RISES * air * (1f - age[i] / lives[i]) - sinks[i] - velY[i]) * k
            velZ[i] += (airZ[i] * drifts + swirlZ[i] - velZ[i]) * k
            x[i] += velX[i] * h
            y[i] += velY[i] * h
            z[i] += velZ[i] * h
            age[i] += h
            val t = turn[i] + spin[i] * h
            turn[i] = t - t.toInt()
            if (age[i] > lives[i] || y[i] < 0.05f || x[i] < -AWAY || x[i] > AWAY || z[i] > NEAREST) {
                isThere[i] = false
                flying--
                melted += carries[i]
            }
        }
    }

    /** 0..1: how much of it is there. It thins out over the last part of its life. */
    fun shows(i: Int): Float {
        val t = age[i] / lives[i]
        return minOf(age[i] / 0.12f, 1f) * if (t < 0.6f) 1f else max(0f, 2.5f - 2.5f * t)
    }

    companion object {
        /** So many fly at most. A storm in a full tree takes about that many. */
        const val MOST = 5000

        /** m³ of loose snow to a flake: far more than a real one has, of which there would be millions. */
        const val FLAKE_M3 = 0.00016f

        /** Flakes look up their air in turns, every so many steps. */
        private const val LOOKS = 8
        private const val FOLLOWS = 7f

        /**
         * Of the wind's speed. Not to scale: at all of it the veil would be out of the card within a second, before anybody
         * has seen it. A light wind is slowed down more, so that a light and a strong one are told apart at sight.
         */
        fun drifts(air: Float): Float = mix(0.16f, 0.30f, smoothstep(4f, 20f, air))

        /** 0..1: how fine the wind breaks up what it takes. Drifting snow is fragments of flakes (Clifton and others 2006), a light wind only tips clumps over. */
        private fun fine(air: Float): Float = smoothstep(4f, 20f, air)

        /** m/s in still air: flakes that hang together fall at 0.4 to 1.2, and fragments slower. */
        private const val CLUMPS_SINK = 1.1f
        private const val GRAINS_SINK = 0.35f

        /** Behind a bough the air turns up, and takes fresh powder along for a while: so much of the wind's speed. By judgment. */
        private const val RISES = 0.02f

        /** The small eddies, m/s, which are as strong as the wind that makes them, and how long one lasts, s. */
        private fun eddies(air: Float): Float = 0.10f + 0.30f * air * drifts(air)
        private const val SWIRL_S = 0.8f
        private const val AWAY = 24f
        private const val NEAREST = 14f
    }
}
