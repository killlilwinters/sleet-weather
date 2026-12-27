package com.sleetweather.core.shaders

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep

/** A sheet of small waves that is the same again after every whole number, about -1 to 1. */
internal object WaterRipples {
    const val SIZE = 64
    const val LAST = SIZE - 1
    private const val KNOTS = 8
    internal val sheet = FloatArray(SIZE * SIZE)

    /** How steep the sheet is, for a step of 1. */
    @JvmField val across: FloatArray
    @JvmField val along: FloatArray

    init {
        val random = SeaRandom(23)
        for ((knots, part) in listOf(KNOTS to 0.65f, KNOTS * 2 to 0.35f)) {
            val lots = FloatArray(knots * knots) { random.next() * 2f - 1f }
            for (y in 0 until SIZE) for (x in 0 until SIZE) {
                val u = x * knots / SIZE.toFloat()
                val v = y * knots / SIZE.toFloat()
                val i = u.toInt()
                val j = v.toInt()
                val tx = smoothstep(0f, 1f, u - i)
                val ty = smoothstep(0f, 1f, v - j)
                fun lot(a: Int, b: Int) = lots[(b % knots) * knots + a % knots]
                sheet[y * SIZE + x] += part * mix(mix(lot(i, j), lot(i + 1, j), tx), mix(lot(i, j + 1), lot(i + 1, j + 1), tx), ty)
            }
        }
        fun place(x: Int, y: Int) = sheet[(y and LAST) * SIZE + (x and LAST)]
        across = FloatArray(SIZE * SIZE) { (place(it % SIZE + 1, it / SIZE) - place(it % SIZE - 1, it / SIZE)) * SIZE / 2f }
        along = FloatArray(SIZE * SIZE) { (place(it % SIZE, it / SIZE + 1) - place(it % SIZE, it / SIZE - 1)) * SIZE / 2f }
    }

    fun at(x: Float, y: Float): Float = read(sheet, x, y)

    fun read(of: FloatArray, x: Float, y: Float): Float {
        // Not floor(): it is far away from being one instruction on a phone
        val u = (x + FAR) * SIZE
        val v = (y + FAR) * SIZE
        val i = u.toInt()
        val j = v.toInt()
        val tx = u - i
        val ty = v - j
        val a = (j and LAST) * SIZE
        val b = (j + 1 and LAST) * SIZE
        val upper = of[a + (i and LAST)] * (1f - tx) + of[a + (i + 1 and LAST)] * tx
        val lower = of[b + (i and LAST)] * (1f - tx) + of[b + (i + 1 and LAST)] * tx
        return upper + (lower - upper) * ty
    }

    private const val FAR = 64f
}
