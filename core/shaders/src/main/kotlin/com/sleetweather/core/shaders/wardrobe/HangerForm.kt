package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** What the hanger looks like: two arms of wood and a hook of steel, or a bar with two clips for pants. */
internal class HangerForm(private val hanger: Hanger, halfWidth: Float, drop: Float, private val neck: Float, thick: Float, isBar: Boolean) {
    private val solid: Solid
    private val turn = FloatArray(9)

    init {
        val forms = ArrayList<Form>()
        val metal = 0.0046f
        // The wire, from the wood up and around the peg
        val straight = neck - HOOK
        forms += tube(24, 0.4f, Dyes.STEEL, metal) { t, to ->
            val s = t * 1.5f
            if (s < 0.5f) to.set(0f, neck - straight * s / 0.5f, 0f) else {
                val a = (s - 0.5f) * 4.1f
                to.set(HOOK * sin(a) * 0.95f, HOOK - HOOK - HOOK * cos(a) + HOOK - 0.004f, 0f)
            }
        }
        if (isBar) {
            forms += tube(8, 2 * halfWidth, Dyes.STEEL, 0.004f) { t, to -> to.set((t * 2f - 1f) * halfWidth, neck + drop, 0f) }
            for (side in intArrayOf(-1, 1)) forms += Form(12, 2, 0.06f, 0.03f, null, { a, b, to ->
                val w = a * 2f * PI.toFloat()
                to.set(side * halfWidth * CLIPS - cos(w) * 0.012f, neck + drop - 0.008f + b * 0.034f, sin(w) * 0.008f + 0.004f)
            }, isInsideOut = true) { _, _, _ -> dye = Dyes.STEEL }
        } else for (side in intArrayOf(-1, 1)) {
            forms += Form(10, 10, 0.09f, halfWidth, null, { a, b, to ->
                val w = a * 2f * PI.toFloat() * side
                val t = b
                // Bent like shoulders, thicker towards the ends
                // Beyond the neck it is drawn a little lower and further back, or it would come through the shoulders
                val under = ramp(0.055f, 0.085f, halfWidth * t)
                val y = neck + drop * (t * 0.86f + 0.14f * t * t) - 0.004f * sin(t * PI.toFloat()) + 0.009f * under
                val end = sqrt((1f - ((t - 0.93f).coerceAtLeast(0f) / 0.07f).let { it * it }).coerceAtLeast(0f))
                to.set(side * halfWidth * 1.02f * t, y + cos(w) * thick * 0.55f * end, sin(w) * thick * 0.7f * end - 0.030f * under)
            }) { _, b, _ ->
                dye = Dyes.WOOD
                tone = 0.05f * sin(b * 40f + sin(b * 9f) * 3f)
            }
        }
        solid = Solid(forms).named("hanger")
    }

    private fun tube(steps: Int, long: Float, dye: Dye, radius: Float, path: (Float, Place) -> Unit): Form {
        val p = Place()
        val q = Place()
        return Form(8, steps, 2f * PI.toFloat() * radius, long, null, { a, b, to ->
            path(b, p)
            path(if (b < 0.99f) b + 0.01f else b - 0.01f, q)
            val sign = if (b < 0.99f) 1f else -1f
            val dx = (q.x - p.x) * sign
            val dy = (q.y - p.y) * sign
            val l = sqrt(dx * dx + dy * dy) + 1e-9f
            val w = a * 2f * PI.toFloat()
            to.set(p.x - dy / l * cos(w) * radius, p.y + dx / l * cos(w) * radius, p.z + sin(w) * radius)
        }, isInsideOut = true) { _, _, _ -> this.dye = dye }
    }

    fun draw(on: LifeCanvas) = solid.draw(on)

    fun follow(c: Cloth) {
        val h = hanger
        var ax = c.x[h.tipR] - c.x[h.tipL]
        var ay = c.y[h.tipR] - c.y[h.tipL]
        var az = c.z[h.tipR] - c.z[h.tipL]
        val al = sqrt(ax * ax + ay * ay + az * az)
        ax /= al; ay /= al; az /= al
        var bx = c.x[h.stem] - c.x[h.hook]
        var by = c.y[h.stem] - c.y[h.hook]
        var bz = c.z[h.stem] - c.z[h.hook]
        val d = ax * bx + ay * by + az * bz
        bx -= ax * d; by -= ay * d; bz -= az * d
        val bl = sqrt(bx * bx + by * by + bz * bz)
        bx /= bl; by /= bl; bz /= bl
        turn[0] = ax; turn[3] = ay; turn[6] = az
        turn[1] = bx; turn[4] = by; turn[7] = bz
        turn[2] = ay * bz - az * by; turn[5] = az * bx - ax * bz; turn[8] = ax * by - ay * bx
        // From where its arms meet: in a hard shake that is not quite as far from the peg as it is long
        solid.turn(turn, c.x[h.stem] - bx * neck, c.y[h.stem] - by * neck, c.z[h.stem] - bz * neck, c.top + c.padding - WIRE)
    }

    companion object {
        const val HOOK = 0.018f

        /** How far the wire reaches up to the shelf, m. In a hard shake the arms would be drawn beyond it, which is a line of words. */
        private const val WIRE = 0.012f

        /** Where on the bar the clips are, as a share of its half. */
        const val CLIPS = 0.86f
    }
}
