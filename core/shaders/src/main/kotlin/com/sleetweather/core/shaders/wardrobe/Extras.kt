package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What goes with the clothes, in meters. Things that hang have their peg at 0, 0, 0. */
internal object Extras {
    private const val TAU = 2f * PI.toFloat()

    private fun bands(x: Float) = abs(x - floor(x) - 0.5f) * 2f

    /** A knitted hat as it hangs: its top, with the bobble, below the loop, or lying on its side for the folded pile. */
    fun warmHat(): Solid {
        val high = 0.205f
        fun profile(b: Float): Pair<Float, Float> {
            // b from the top to the edge of the cuff
            val y = b * high
            val r = 0.100f * sqrt(max(0f, 1f - square(max(0f, 1f - y / 0.115f))))
            return y to r * (if (y > 0.13f) 0.97f else 1f)
        }
        val cap = Form(36, 14, 0.62f, high, Dyes.WOOL_IN, { a, b, to ->
            val (y, r) = profile(b)
            val w = a * TAU
            to.set(cos(w) * r, y + TOP, sin(w) * r * 0.80f)
        }) { a, b, at ->
            dye = Dyes.WOOL
            val y = at.y - TOP
            val rib = bands(a * 26f)
            height = 0.0030f * (1f - rib * rib)
            tone = 0.06f * (0.4f - rib)
            // Gathered at the top
            if (y < 0.05f) tone -= 0.10f * rib * (1f - y / 0.05f)
            if (y in 0.090f..0.096f || y in 0.108f..0.114f) dye = Dyes.WOOL_LIGHT
        }
        val cuff = Form(36, 5, 0.66f, 0.075f, null, { a, b, to ->
            val w = a * TAU
            val r = 0.103f + 0.006f * sin(b * PI.toFloat())
            to.set(cos(w) * r, high - 0.066f + b * 0.072f + TOP, sin(w) * r * 0.80f)
        }) { a, _, _ ->
            dye = Dyes.WOOL_LIGHT
            val rib = bands(a * 26f)
            height = 0.0045f * (1f - rib * rib)
            tone = 0.09f * (0.35f - rib)
        }
        return Solid(listOf(cap, cuff, ball(0f, TOP - 0.016f, 0f, 0.034f)))
    }

    private const val TOP = 0.045f

    private fun ball(x: Float, y: Float, z: Float, r: Float) = Form(20, 10, 0.2f, 0.1f, null, { a, b, to ->
        val w = a * TAU
        val t = b * PI.toFloat()
        to.set(x + cos(w) * sin(t) * r, y - cos(t) * r, z + sin(w) * sin(t) * r)
    }) { a, b, _ ->
        dye = Dyes.WOOL_LIGHT
        val n = sin(a * 60f + 4f * sin(b * 22f)) * sin(b * 34f + 3f * sin(a * 31f))
        tone = 0.14f * n
        height = 0.005f * n
    }

    /** A straw hat seen from above, hung up by its crown. */
    fun sunHat(): Solid {
        fun straw(spot: Spot, x: Float, y: Float, r: Float) = with(spot) {
            dye = Dyes.STRAW
            val ring = bands(r / 0.0095f)
            val around = kotlin.math.atan2(y, x) * r / 0.014f + floor(r / 0.0095f) * 0.5f
            height = 0.0020f * (1f - ring * ring)
            tone = 0.05f * (0.5f - ring) + 0.045f * (if (bands(around) > 0.5f) 1f else -1f)
        }
        val brim = Form(48, 8, 1f, 0.12f, Dyes.STRAW, { a, b, to ->
            val w = a * TAU
            val r = mixed(0.084f, 0.142f, b)
            // Turned up a little at the edge, uneven as straw is
            val lift = 0.018f * b * b + 0.006f * b * sin(w * 2f + 0.6f)
            to.set(cos(w) * r, sin(w) * r, lift)
        }, isInsideOut = true) { _, b, at ->
            straw(this, at.x, at.y, hypot(at.x, at.y))
            if (b > 0.94f) { tone -= 0.10f; height += 0.002f }
        }
        val crown = Form(48, 12, 0.6f, 0.18f, null, { a, b, to ->
            val w = a * TAU
            // From the middle of the top out and down to the brim
            val r = if (b < 0.6f) 0.078f * b / 0.6f else mixed(0.078f, 0.092f, (b - 0.6f) / 0.4f)
            val z = if (b < 0.6f) 0.105f - 0.014f * square(b / 0.6f) * square(b / 0.6f) - 0.010f * ridge(b * cos(w), 0.5f) else mixed(0.091f, 0.002f, (b - 0.6f) / 0.4f)
            to.set(cos(w) * r, sin(w) * r, z)
        }) { _, _, at ->
            straw(this, at.x, at.y, if (at.z > 0.09f) hypot(at.x, at.y) else at.z)
            if (at.z in 0.004f..0.046f) { dye = Dyes.BAND; tone = 0f; height = 0.003f }
        }
        return Solid(listOf(brim, crown).onEach { f -> for (i in f.mesh.y.indices) f.mesh.y[i] += SUN_HAT_Y })
    }

    /** How far below its peg its middle hangs. */
    const val SUN_HAT_Y = 0.125f

    /** A flat soft thing with a given outline: [reach] is how far it goes from its middle in each direction. */
    private fun pillow(reach: (Float) -> Float, thick: Float, x: Float, y: Float, z: Float, paint: Spot.(x: Float, y: Float) -> Unit): List<Form> = listOf(1f, -1f).map { side ->
        Form(56, 10, 0.4f, 0.12f, null, { a, b, to ->
            val w = a * TAU
            val r = reach(w) * b
            to.set(x + cos(w) * r, y + sin(w) * r, z + side * thick * sqrt(max(0f, 1f - b * b * b)))
        }, isInsideOut = side > 0f) { _, _, at -> paint(at.x - x, at.y - y) }
    }

    /** Distance from the middle to the last point inside of [inside] in a direction. */
    private fun reach(inside: (Float, Float) -> Boolean): (Float) -> Float {
        val table = FloatArray(361) { i ->
            val w = i / 360f * TAU
            var r = 0.30f
            while (r > 0.004f && !inside(cos(w) * r, sin(w) * r)) r -= 0.0015f
            r
        }
        return { w ->
            val at = ((w / TAU) % 1f + 1f) % 1f * 360f
            val i = min(at.toInt(), 359)
            mixed(table[i], table[i + 1], at - i)
        }
    }

    private fun capsule(x: Float, y: Float, ax: Float, ay: Float, bx: Float, by: Float, ra: Float, rb: Float): Boolean {
        val dx = bx - ax
        val dy = by - ay
        val t = (((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        return hypot(x - ax - dx * t, y - ay - dy * t) < mixed(ra, rb, t)
    }

    /** One mitten, fingers down, held at its cuff. [side] is where its thumb is. */
    private fun mitten(side: Int, x: Float, y: Float, z: Float): List<Form> {
        val shape = reach { u, v ->
            capsule(u, v, 0f, -0.01f, 0f, 0.075f, 0.046f, 0.038f) ||
                capsule(u, v, side * 0.02f, 0.0f, side * 0.066f, 0.038f, 0.020f, 0.016f) ||
                (abs(u) < 0.040f && v < 0f && v > -0.105f)
        }
        return pillow(shape, 0.020f, x, y, z) { u, v ->
            dye = Dyes.WOOL
            if (v < -0.045f) {
                val rib = bands(u / 0.012f)
                height = 0.0035f * (1f - rib * rib)
                tone = 0.07f * (0.4f - rib)
                if (v < -0.075f) dye = Dyes.WOOL_LIGHT
            } else {
                val rib = bands(u / 0.010f)
                val row = v / 0.010f + rib * 0.5f
                height = 0.0012f * (1f - rib)
                tone = 0.05f * (0.5f - rib) + 0.03f * (row - floor(row) - 0.5f)
                if (abs(v - 0.02f) < 0.006f && abs(u) < 0.05f) dye = Dyes.WOOL_LIGHT
            }
        }
    }

    /** Two mittens on a string. */
    fun gloves(): Solid = Solid(
        mitten(1, 0.022f, 0.145f, 0.018f).map { turned(it, -0.12f) } + mitten(-1, -0.040f, 0.150f, -0.004f).map { turned(it, 0.16f) } + string(0.05f)
    )

    /** And lying beside each other. */
    fun glovesLying(): Solid = Solid(mitten(1, 0.05f, 0f, 0f).map { turned(it, 0.10f) } + mitten(-1, -0.05f, 0f, 0f).map { turned(it, -0.10f) })

    private fun string(long: Float) = tube(6, long, Dyes.WOOL_LIGHT, 0.003f) { t, to -> to.set(-0.004f * t, t * long, 0f) }

    private fun turned(form: Form, by: Float): Form {
        val m = form.mesh
        val c = cos(by)
        val s = sin(by)
        for (i in m.x.indices) {
            val x = m.x[i]
            m.x[i] = x * c - m.y[i] * s
            m.y[i] = x * s + m.y[i] * c
            val nx = m.nx[i]
            m.nx[i] = nx * c - m.ny[i] * s
            m.ny[i] = nx * s + m.ny[i] * c
        }
        return form
    }

    /** A pair of socks, one on the other, as they come out of the drawer. */
    fun socks(): Solid {
        val shape = reach { u, v -> capsule(u, v, -0.005f, -0.115f, 0f, 0.03f, 0.040f, 0.042f) && v > -0.135f || capsule(u, v, 0f, 0.03f, 0.105f, 0.062f, 0.043f, 0.036f) }
        fun one(x: Float, y: Float, z: Float) = pillow(shape, 0.011f, x, y, z) { u, v ->
            dye = Dyes.WOOL_LIGHT
            val rib = bands(u / 0.0115f)
            if (v < 0.0f) {
                height = 0.0026f * (1f - rib * rib)
                tone = 0.06f * (0.4f - rib)
            }
            if (v in -0.118f..-0.106f || v in -0.098f..-0.090f) dye = Dyes.WOOL
            // Heel and toe are knitted in another color
            if (hypot(u + 0.030f, v - 0.066f) < 0.042f || u > 0.098f) dye = Dyes.WOOL
        }
        return Solid(one(0.012f, 0.012f, -0.012f) + one(-0.006f, -0.004f, 0.010f))
    }

    /** The same pair on a clip of wood, its toes to the right. */
    fun socksOnClip(): Solid {
        val pair = socks()
        for (form in pair.forms) for (i in form.mesh.y.indices) form.mesh.y[i] += 0.165f
        val clip = Form(10, 4, 0.05f, 0.05f, null, { a, b, to ->
            val w = a * TAU
            to.set(cos(w) * 0.008f, 0.006f + b * 0.052f, sin(w) * 0.016f)
        }) { _, b, _ ->
            dye = Dyes.WOOD
            if (b in 0.45f..0.6f) dye = Dyes.STEEL
        }
        return Solid(pair.forms + clip)
    }

    private fun tube(steps: Int, long: Float, dye: Dye, radius: Float, path: (Float, Place) -> Unit): Form {
        val p = Place()
        val q = Place()
        return Form(8, steps, TAU * radius, long, null, { a, b, to ->
            val c = b.coerceIn(0f, 1f)
            path(max(0f, c - 0.01f), p)
            path(min(1f, c + 0.01f), q)
            val dx = q.x - p.x
            val dy = q.y - p.y
            val l = sqrt(dx * dx + dy * dy) + 1e-9f
            path(c, p)
            val w = a * TAU
            to.set(p.x - dy / l * cos(w) * radius, p.y + dx / l * cos(w) * radius, p.z + sin(w) * radius)
        }) { _, _, _ -> this.dye = dye }
    }

    /** The measures of a closed umbrella, m: of its [crook], where its canopy begins below the peg, how long that is, how thick and how much of that it loses to its end, and its [tip]. */
    private class Rolled(val crook: Float, val top: Float, val long: Float, val radius: Float, val tapers: Float, val tip: Float, val grip: Float) {
        val high = top + long - 0.01f + tip
    }

    private val SHORT = Rolled(0.021f, 0.085f, 0.20f, 0.040f, 0.80f, 0.05f, 0.0907f)

    /** 88 cm with its crook, as a walking umbrella is. */
    private val LONG = Rolled(0.030f, 0.160f, 0.61f, 0.032f, 0.72f, 0.08f, 0.150f)

    /** How much of the handle's points are on its straight part. */
    private const val STRAIGHT = 0.567f

    /** Both lengths have the same points in the same order, so that one can become the other. */
    private fun rolled(by: Rolled): Solid = with(by) {
        val handle = tube(26, 0.32f, Dyes.WOOD, 0.0095f) { t, to ->
            if (t < STRAIGHT) to.set(crook, grip * (1f - t / STRAIGHT), 0f) else {
                val a = (t - STRAIGHT) / (1f - STRAIGHT) * 1.05f * PI.toFloat()
                to.set(cos(a) * crook, -sin(a) * crook, 0f)
            }
        }
        val canopy = Form(40, 16, 0.24f, long, null, { a, b, to ->
            val w = a * TAU
            val r = mixed(0.012f, radius, ramp(0f, 0.10f, b)) * (1f - tapers * ramp(0.15f, 1f, b))
            // Rolled up: each of its folds lies over the next
            val roll = a * 5f + b * 0.8f
            val lap = roll - floor(roll)
            to.set(crook + cos(w) * r * (0.86f + 0.20f * lap), top + b * long, sin(w) * r * (0.86f + 0.20f * lap))
        }) { a, b, _ ->
            dye = Dyes.CANOPY
            val roll = a * 5f + b * 0.8f
            if (roll - floor(roll) > 0.90f) tone -= 0.20f
            if (b in 0.26f..0.30f) { tone += 0.06f; height += 0.003f }
            if (b < 0.02f) tone -= 0.15f
        }
        val shaft = tube(6, 0.24f, Dyes.STEEL, 0.005f) { t, to -> to.set(crook, top - 0.03f + t * 0.06f, 0f) }
        val end = tube(4, 0.05f, Dyes.STEEL, 0.006f) { t, to -> to.set(crook, top + long - 0.01f + t * tip, 0f) }
        Solid(listOf(handle, shaft, canopy, end))
    }

    /**
     * An umbrella on its crook. On the rail it has its whole length. The lower the card, the further its shaft
     * slides together, and its canopy gets shorter and thicker: in the pile it is one that goes into a bag.
     * It only ever swings at its whole length, so that is what has weight here.
     */
    fun umbrella(): Loose {
        val middle = floatArrayOf(LONG.crook, 0.40f, 0f)
        // A ball at least for every width of it: a boot is not to get in between
        val from = 0.11f
        val count = 13
        val balls = FloatArray(count * 4) { i ->
            val y = mixed(from, LONG.high - 0.008f, (i / 4) / (count - 1f))
            when (i % 4) {
                0 -> LONG.crook
                1 -> y
                2 -> 0f
                else -> if (y < LONG.top) 0.012f else max(0.008f, LONG.radius * (1f - LONG.tapers * ramp(0.15f, 1f, (y - LONG.top) / LONG.long)))
            }
        }
        val short = rolled(SHORT).moved(-SHORT_MIDDLE[0], -SHORT_MIDDLE[1], -SHORT_MIDDLE[2])
        return hanging("umbrella", rolled(LONG), 0.50f, middle, floatArrayOf(0.06f, LONG.high, 0.06f), balls, balls, 0.2f, short, LONG_LOOP)
    }

    private val SHORT_MIDDLE = floatArrayOf(0.022f, 0.19f, 0f)

    /** Sunglasses, folded, seen from the front. */
    fun sunglasses(): Solid {
        val forms = ArrayList<Form>()
        for (side in intArrayOf(-1, 1)) {
            fun outline(a: Float, wider: Float, to: Place) {
                val w = a * TAU
                val c = cos(w)
                val s = sin(w)
                val x = (if (c < 0f) -1f else 1f) * sqrt(abs(c)) * (0.027f + wider)
                val y = (if (s < 0f) -1f else 1f) * sqrt(abs(s)) * (0.022f + wider)
                to.set(side * (0.036f + x * 1f) , y - 0.004f * x / 0.027f, 0f)
            }
            forms += Form(24, 4, 0.14f, 0.03f, null, { a, b, to ->
                outline(a, -0.001f, to)
                to.set(mixed(side * 0.036f, to.x, b), to.y * b, 0.003f * (1f - b * b))
            }, isInsideOut = side > 0) { _, _, at ->
                dye = Dyes.GLASS
                tone = 0.28f * ramp(0.006f, -0.004f, abs(at.x * side - 0.036f + at.y * 0.8f + 0.012f) - 0.006f)
            }
            forms += Form(28, 6, 0.16f, 0.03f, null, { a, b, to ->
                val t = b * TAU
                outline(a, 0.003f + 0.0045f * cos(t), to)
                to.z = 0.003f + 0.004f * sin(t)
            }) { _, _, _ -> dye = Dyes.AMBER }
        }
        forms += tube(4, 0.03f, Dyes.AMBER, 0.0038f) { t, to -> to.set((t - 0.5f) * 0.026f, -0.007f - 0.003f * sin(t * PI.toFloat()), 0.003f) }
        return Solid(forms)
    }

    /**
     * The same as they hang from the edge of a shirt at 0, 0, 0 by one temple: x is down along them and z away
     * from the cloth. Of that temple one sees how it goes over the edge. The other is folded behind the lenses.
     */
    fun hungSunglasses(): Solid {
        val forms = ArrayList(sunglasses().forms)
        for (form in forms) for (i in form.mesh.x.indices) {
            form.mesh.x[i] += 0.069f
            form.mesh.z[i] += 0.006f
        }
        // A flat bar, bent over the edge: out of the frame, up, back and down inside
        forms += Form(8, 14, 0.024f, 0.06f, null, { a, b, to ->
            val w = a * TAU
            val t = (b.coerceIn(0f, 1f) * 1.8f - 0.4f).coerceIn(0f, 1f) * PI.toFloat()
            val beyond = max(0f, abs(b.coerceIn(0f, 1f) - 0.5f) - 0.278f) * (if (b < 0.5f) 0.01f else 0.10f)
            val r = 0.0085f + 0.0022f * cos(w)
            to.set(0.002f - r * sin(t) + beyond, -0.004f + 0.0055f * sin(w), 0.0005f + r * cos(t))
        }) { _, _, _ -> dye = Dyes.AMBER }
        return Solid(forms)
    }

    /** The grip of what hangs: wool on smooth wood slides, or it would stick to the wall wherever a shake has left it. */
    private const val SLIDES = 0.06f

    /** Its crook holds a long umbrella straight as the loop of a hat holds that, only that there is far more to turn. */
    private const val LONG_LOOP = 2f

    /**
     * A [solid] whose peg is at 0, 0, 0, as something that swings from it. [middle] is its center of mass and
     * [high] what meets the shelf. [folded] is what becomes of it in the pile, already around its own middle.
     */
    fun hanging(
        name: String, solid: Solid, kg: Float, middle: FloatArray, size: FloatArray, balls: FloatArray, high: FloatArray, bounce: Float, folded: Solid? = null, loop: Float = Loose.LOOP
    ): Loose {
        solid.moved(-middle[0], -middle[1], -middle[2])
        fun around(balls: FloatArray) = FloatArray(balls.size) { if (it % 4 == 3) balls[it] else balls[it] - middle[it % 4] }
        return Loose(solid.foldingTo(folded).named(name), around(balls), kg, size, bounce, SLIDES, floatArrayOf(-middle[0], -middle[1], -middle[2]), around(high), isLong = folded != null, loop = loop)
    }

    /** The pole of the wardrobe from [left] to [right] at [y], [z]: wood, with a holder of steel at each end. */
    fun rod(left: Float, right: Float, y: Float, z: Float): Solid {
        val pole = Form(12, 24, 0.07f, right - left, null, { a, b, to ->
            val w = a * TAU
            to.set(mixed(left, right, b), y + cos(w) * ROD, z + sin(w) * ROD)
        }) { a, b, _ ->
            dye = Dyes.WOOD
            tone = 0.05f * sin(a * 40f + sin(b * 14f) * 2.5f)
        }
        val ends = floatArrayOf(left, right).map { x ->
            Form(14, 5, 0.09f, 0.03f, null, { a, b, to ->
                val w = a * TAU
                val r = (ROD + 0.006f) * sqrt(max(0f, 1f - square(square(b * 2f - 1f))))
                to.set(x + (b - 0.5f) * 0.030f, y + cos(w) * r, z + sin(w) * r)
            }) { _, _, _ -> dye = Dyes.STEEL }
        }
        return Solid(listOf(pole) + ends)
    }

    const val ROD = 0.0105f
}
