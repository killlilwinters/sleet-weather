package com.sleetweather.core.shaders

import com.sleetweather.core.shaders.windtree.SnowFall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TreeInCardTest {
    private val breeze = TreeWeather(6f, 10f, 270f, 34f, 200)

    @Test
    fun anotherWindIsTheSameTree() {
        assertTrue(breeze.isSameTree(breeze.copy(speedMs = 12f, gustMs = null, fromDeg = 90f)))
        assertFalse(breeze.isSameWind(breeze.copy(speedMs = 12f)))
        assertFalse(breeze.isSameTree(breeze.copy(dayOfYear = 201)))
        assertFalse(breeze.isSameTree(breeze.copy(snow = SnowFall(1f))))
        assertTrue(breeze.isSameTree(breeze.copy(snow = SnowFall())))
        assertFalse(breeze.isSameTree(null))
    }

    @Test
    fun nothingFliesOverTheRoundCornersOfTheGlass() {
        val side = 60
        val cells = IntArray(side * side) { 1 }
        TreeMaker.roundCorners(cells, side, 12)
        for (corner in listOf(0, side - 1, side * (side - 1), side * side - 1)) assertEquals(0, cells[corner])
        // The same at all four, and only there
        for (r in 0 until side) for (c in 0 until side) {
            assertEquals(cells[r * side + c], cells[(side - 1 - r) * side + side - 1 - c])
            if (r in 12 until side - 12 || c in 12 until side - 12) assertEquals(1, cells[r * side + c])
        }
    }

    @Test
    fun aGlintKeepsItsColorAsItGetsBrighter() {
        assertEquals(1f, GlintsAboveWhite.lit(255, 1f), 0.001f)
        assertEquals(0.5f, GlintsAboveWhite.lit(128, 1f), 0.003f)
        // Twice the light is 1.35 times the value, as sRGB goes on above white
        assertEquals(1.353f, GlintsAboveWhite.lit(255, 2f), 0.002f)
        assertTrue(GlintsAboveWhite.lit(200, 2f) < GlintsAboveWhite.lit(255, 2f))
    }
}
