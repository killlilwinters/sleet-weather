package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** A scarf laid around the neck of a coat, its two ends down the front. A part of the same cloth as the coat it lies on. */
internal class Scarf(maker: ClothMaker, cut: TopCut) {
    class Around(val point: Int, val arm: Int, val along: Float, val slack: Float)

    val panel: Panel
    val around = ArrayList<Around>()
    val over: List<Int>

    init {
        val rows = ((LEFT + RIGHT + LOOP) / STEP).toInt() + 1
        val node = IntArray(COLUMNS * rows)
        val px = FloatArray(COLUMNS * rows)
        val py = FloatArray(COLUMNS * rows)
        val lid = cut.body / 2f + cut.fabric.loft + 0.030f
        val front = ArrayList<Int>()
        for (r in 0 until rows) for (c in 0 until COLUMNS) {
            val s = r * STEP
            val across = (c / (COLUMNS - 1f) - 0.5f) * WIDE
            val i = r * COLUMNS + c
            px[i] = across
            py[i] = s
            // Up the left side, behind the neck and down on the right
            node[i] = when {
                s < LEFT -> maker.point(-SIDE + across * 0.8f, 0.03f + LEFT - s, lid + 0.004f * sin(c * 2f)).also { front += it }
                s > LEFT + LOOP -> maker.point(SIDE - across * 0.8f, 0.03f + s - LEFT - LOOP, lid + 0.010f + 0.004f * sin(c * 2f)).also { front += it }
                else -> {
                    val a = (s - LEFT) / LOOP * PI.toFloat()
                    val arm = if (a < PI.toFloat() / 2f) -1 else 1
                    // From lying flat in front to standing on its edge behind
                    val flat = square(square(cos(a)))
                    val x = -cos(a) * (SIDE + 0.010f * sin(a)) + across * 0.8f * flat * -arm
                    maker.point(x, 0.03f - 0.085f * sin(a) + across * 0.55f * (1f - flat), lid * flat - 0.060f * sin(a) + 0.045f * (1f - flat) * abs(cos(a))).also {
                        if (cos(a) > IN_FRONT || cos(a) < -IN_FRONT) front += it
                        around += Around(it, arm, (abs(cos(a)) * SIDE / cut.hangerWidth).coerceIn(0.05f, 1f), 0f)
                    }
                }
            }
        }
        panel = maker.panel(COLUMNS, rows, false, px, py, node, Fabric.SCARF)
        over = front
        val end = (LEFT / STEP).toInt()
        maker.cross(panel, 0..end, ((LEFT + LOOP) / STEP).toInt() + 1 until rows, APART)
        // As far from the hanger as it was laid, and not much further
        val slope = cut.shoulderDrop / (cut.shoulder - cut.neck)
        for (i in around.indices) {
            val a = around[i]
            val p = maker.start(a.point)
            val ax = a.arm * a.along * cut.hangerWidth
            val ay = slope * (kotlin.math.abs(ax) - cut.neck)
            around[i] = Around(a.point, a.arm, a.along, kotlin.math.sqrt(square(p[0] - ax) + square(p[1] - ay) + square(p[2])) + 0.006f)
        }
    }

    fun sheet(finer: Int): Sheet {
        val long = panel.py.max()
        return Sheet(panel, finer, Art(-WIDE / 2f - 0.006f, -0.006f, WIDE + 0.012f, long + 0.012f) { x, y ->
            val end = minOf(y, long - y)
            dye = Dyes.WOOL
            val rib = x / 0.016f
            val at = abs(rib - floor(rib) - 0.5f) * 2f
            height = 0.004f * (1f - at * at)
            tone = 0.06f * (0.4f - at)
            if (end in 0.075f..0.095f || end in 0.115f..0.150f || end in 0.170f..0.190f) dye = Dyes.WOOL_LIGHT
            // Fringes: threads with dark between them
            if (end < 0.045f) {
                val f = x / 0.012f
                tone = if (abs(f - floor(f) - 0.5f) < 0.28f) 0.02f else -0.30f
            }
        }, null)
    }

    companion object {
        const val NAME = "scarf"
        private const val COLUMNS = 6
        private const val STEP = 0.027f
        private const val WIDE = 0.15f
        private const val LEFT = 0.50f
        private const val RIGHT = 0.40f
        private const val LOOP = 0.30f
        private const val SIDE = 0.085f

        /** Its wool with the ribs of both sides, m: so far one end is from the other, and from what it lies on. */
        const val APART = 0.012f

        /** So far around the neck it still lies on the front of the coat, as a cosine. */
        private const val IN_FRONT = 0.5f

        /** Up to here along it is one end, and from there on the other, m. */
        const val ONE_END = LEFT
        const val OTHER_END = LEFT + LOOP
    }
}
