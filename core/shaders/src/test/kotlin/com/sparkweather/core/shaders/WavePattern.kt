package com.sparkweather.core.shaders

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How the surface of a sea moves over [seconds]: whether waves run through it or all of it only rocks,
 * and whether it ever does the same again. A tank that is too short for its waves rocks in its lowest
 * modes, a hump in the middle and then a dip, which looks like one picture shown over and over.
 */
internal class WavePattern(sea: WaveTank, seconds: Float) {
    private val rate = 30
    private val columns = sea.tank.columns
    private val moments = (seconds * rate).toInt()
    private val h = sea.tank.h

    /** How high the surface is over its mean, by moment and column, without the slope of a tilted tank. */
    private val heights: Array<FloatArray>

    /** Significant wave height, dp. */
    val significant: Float

    /** Of the motion in every mode of the tank the share of the two lowest, 0 to 1. */
    val rocking: Float

    /** 1 where all waves run to the left, up the beach, 0 where they stand, less where they run back. */
    val running: Float

    /** How alike the surface is to what it was some time before, at the time when it is most so: 1 repeats. */
    val repeats: Float

    /** After so many seconds. */
    val repeatsAfter: Float

    /** Dp from the lowest trough to the highest crest at any place, on average, and at the most. */
    val swing: Float
    val highest: Float

    init {
        val tank = sea.tank
        heights = Array(moments) {
            sea.advance(120 / rate)
            FloatArray(columns) { i ->
                var sum = 0f
                for (j in tank.topRow until tank.ny) sum += if (tank.isSolid(tank.at(i, j))) 1f else tank.dense[tank.at(i, j)]
                sum * h
            }.also(::level)
        }
        // What stays the whole time is the shape of the bed and no wave
        for (i in 0 until columns) {
            val mean = heights.sumOf { it[i].toDouble() }.toFloat() / moments
            for (row in heights) row[i] -= mean
        }
        val variance = heights.sumOf { row -> row.sumOf { (it * it).toDouble() } } / (moments * columns)
        significant = 4f * sqrt(variance).toFloat()
        val modes = DoubleArray(columns / 3)
        for (row in heights) for (n in 1..modes.size) {
            var sum = 0.0
            for (i in 0 until columns) sum += row[i] * cos(PI * n * (i + 0.5) / columns)
            modes[n - 1] += sum * sum
        }
        rocking = ((modes[0] + modes[1]) / modes.sum()).toFloat()
        var both = 0.0
        var byTime = 0.0
        var byPlace = 0.0
        for (m in 1 until moments - 1) for (i in columns / 4 until columns - 1) {
            val t = (heights[m + 1][i] - heights[m - 1][i]).toDouble()
            val x = (heights[m][i + 1] - heights[m][i - 1]).toDouble()
            both += t * x
            byTime += t * t
            byPlace += x * x
        }
        running = (both / sqrt(byTime * byPlace)).toFloat()
        var most = 0f
        var at = 0
        // From half a period of the quickest waves on
        for (lag in rate * 4 / 10..rate * 3) {
            var one = 0.0
            var other = 0.0
            var with = 0.0
            for (m in lag until moments) for (i in 0 until columns) {
                val a = heights[m][i]
                val b = heights[m - lag][i]
                with += a * b
                one += a * a
                other += b * b
            }
            val alike = (with / sqrt(one * other)).toFloat()
            if (alike > most) {
                most = alike
                at = lag
            }
        }
        repeats = most
        repeatsAfter = at / rate.toFloat()
        var sum = 0f
        var top = 0f
        for (i in 0 until columns) {
            val low = heights.minOf { it[i] }
            val high = heights.maxOf { it[i] }
            sum += high - low
            top = max(top, abs(high))
        }
        swing = sum / columns
        highest = top
    }

    private fun level(row: FloatArray) {
        val mean = row.average().toFloat()
        val middle = (columns - 1) / 2f
        var slope = 0f
        var spread = 0f
        for (i in row.indices) {
            slope += (i - middle) * (row[i] - mean)
            spread += (i - middle) * (i - middle)
        }
        slope /= spread
        for (i in row.indices) row[i] -= mean + slope * (i - middle)
    }

    override fun toString() = "Hs %4.1f dp  lowest two modes %3.0f%%  running %5.2f  alike %.2f after %.2f s  swing %3.0f dp"
        .format(significant, rocking * 100, running, repeats, repeatsAfter, swing)
}
