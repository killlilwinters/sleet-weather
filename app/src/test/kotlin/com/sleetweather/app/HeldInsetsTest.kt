package com.sleetweather.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** The keyboard's room while a sheet comes up over the search. */
class HeldInsetsTest {
    private val density = Density(1f)
    private var keyboard = 0
    private var isHeld = false
    private val live = object : WindowInsets {
        override fun getLeft(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getTop(density: Density) = 0
        override fun getRight(density: Density, layoutDirection: LayoutDirection) = 0
        override fun getBottom(density: Density) = keyboard
    }
    private val insets = HeldInsets(live) { isHeld }

    @Test
    fun followsTheKeyboardAndKeepsItsRoomWhileHeld() {
        keyboard = 800
        assertEquals(800, insets.getBottom(density))
        isHeld = true
        keyboard = 300
        assertEquals(800, insets.getBottom(density))
        isHeld = false
        assertEquals(300, insets.getBottom(density))
    }

    @Test
    fun readsOnceIfItIsHeldFromTheStart() {
        isHeld = true
        keyboard = 500
        assertEquals(500, insets.getBottom(density))
        keyboard = 0
        assertEquals(500, insets.getBottom(density))
    }
}
