package com.sparkweather.core.shaders

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * The arithmetic of GLASS_DROPS_AGSL on the CPU, for pictures without a phone: [scene] with the water
 * that [map] of a [GlassDropRaster] says is on it.
 */
internal fun paintDrops(scene: IntArray, w: Int, h: Int, map: IntArray, columns: Int, rows: Int, px: Float, density: Float): IntArray {
    val result = scene.copyOf()
    val unit = GlassDropRaster.SHIFT_STEP_DP * density
    for (row in 0 until rows) {
        for (column in 0 until columns) {
            val m = map[row * columns + column]
            if (m == 0) continue
            val r = m and 0xFF
            val g = m shr 8 and 0xFF
            val b = m shr 16 and 0xFF
            val a = m ushr 24
            val dither = bayer8(column.toFloat(), row.toFloat())
            val x0 = (column * px).toInt()
            val y0 = (row * px).toInt()
            val x1 = minOf(((column + 1) * px).toInt(), w)
            val y1 = minOf(((row + 1) * px).toInt(), h)
            if (a == 0) {
                val depth = floor(b / 255f * 2f + dither) / 2f * DROP_SHADOW
                for (y in y0 until y1) for (x in x0 until x1) {
                    result[y * w + x] = scale(result[y * w + x], 1f - depth)
                }
                continue
            }
            if (a >= 128) {
                val tone = (a - 128) / 127f
                val level = (floor(tone * 3f + dither) / 3f).coerceIn(0f, 1f)
                if (dither >= b / 255f * 1.02f) continue
                val color = rgb(
                    0.66f + (0.98f - 0.66f) * level,
                    0.78f + (0.99f - 0.78f) * level,
                    0.92f + (1.0f - 0.92f) * level
                )
                for (y in y0 until y1) for (x in x0 until x1) result[y * w + x] = color
                continue
            }
            val sx = (column + 0.5f) * px + (r - 128) * unit
            val sy = (row + 0.5f) * px + (g - 128) * unit
            val atX = ((floor(sx / px) + 0.5f) * px).toInt().coerceIn(0, w - 1)
            val atY = ((floor(sy / px) + 0.5f) * px).toInt().coerceIn(0, h - 1)
            val seen = scene[atY * w + atX]
            val through = floor(b / 255f * 4f + dither) / 4f
            val shade = DROP_DARKEST + (1f - DROP_DARKEST) * through.coerceIn(0f, 1f)
            var cr = (seen shr 16 and 0xFF) / 255f * shade
            var cg = (seen shr 8 and 0xFF) / 255f * shade
            var cb = (seen and 0xFF) / 255f * shade
            val isGlint = a == GlassDropRaster.GLINT
            val light = if (isGlint) 0f else (a - 1) / GlassDropRaster.LIGHT_STEPS
            val lit = (floor(light * 4f + dither) / 4f).coerceIn(0f, 1f) * DROP_LIGHT_MOST
            cr += (0.93f - cr) * lit
            cg += (0.97f - cg) * lit
            cb += (1.00f - cb) * lit
            if (isGlint) {
                cr = 1f; cg = 1f; cb = 1f
            }
            val color = rgb(cr, cg, cb)
            for (y in y0 until y1) for (x in x0 until x1) result[y * w + x] = color
        }
    }
    return result
}

internal fun rgb(r: Float, g: Float, b: Float): Int =
    (0xFF shl 24) or ((r.coerceIn(0f, 1f) * 255f).roundToInt() shl 16) or
        ((g.coerceIn(0f, 1f) * 255f).roundToInt() shl 8) or (b.coerceIn(0f, 1f) * 255f).roundToInt()

private fun scale(color: Int, by: Float): Int =
    rgb((color shr 16 and 0xFF) / 255f * by, (color shr 8 and 0xFF) / 255f * by, (color and 0xFF) / 255f * by)

private fun bayer2(x: Float, y: Float): Float {
    val ax = floor(x)
    val ay = floor(y)
    val v = ax * 0.5f + ay * ay * 0.75f
    return v - floor(v)
}

internal fun bayer8(x: Float, y: Float): Float =
    bayer2(x, y) + 0.25f * bayer2(0.5f * x, 0.5f * y) + 0.0625f * bayer2(0.25f * x, 0.25f * y)
