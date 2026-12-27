package com.sparkweather.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.collectLatest

/**
 * Insets that stay as they are while [isHeld]. A keyboard on its way changes them in every frame, and
 * whatever keeps clear of it is measured and painted in every frame too.
 */
@Stable
internal class HeldInsets(private val live: WindowInsets, private val isHeld: () -> Boolean) : WindowInsets {
    private val sides = IntArray(4) { UNKNOWN }

    private inline fun side(index: Int, read: () -> Int): Int {
        if (!isHeld() || sides[index] == UNKNOWN) sides[index] = read()
        return sides[index]
    }

    override fun getLeft(density: Density, layoutDirection: LayoutDirection) = side(0) { live.getLeft(density, layoutDirection) }
    override fun getTop(density: Density) = side(1) { live.getTop(density) }
    override fun getRight(density: Density, layoutDirection: LayoutDirection) = side(2) { live.getRight(density, layoutDirection) }
    override fun getBottom(density: Density) = side(3) { live.getBottom(density) }

    private companion object {
        const val UNKNOWN = -1
    }
}

/**
 * The keyboard's room, held while [isHeld] and for two frames after that: what follows it is painted anew
 * when it is let go, and that is not to fall into the last frame of what it waited for. [isSeen] ends it at once.
 */
@Composable
internal fun rememberHeldKeyboard(isHeld: () -> Boolean, isSeen: () -> Boolean): WindowInsets {
    val live = WindowInsets.ime
    val currentlyHeld by rememberUpdatedState(isHeld)
    val currentlySeen by rememberUpdatedState(isSeen)
    var lingers by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow { currentlyHeld() }.collectLatest { holds ->
            if (!holds) repeat(2) { withFrameNanos { } }
            lingers = holds
        }
    }
    return remember(live) { HeldInsets(live) { currentlyHeld() || lingers && !currentlySeen() } }
}
