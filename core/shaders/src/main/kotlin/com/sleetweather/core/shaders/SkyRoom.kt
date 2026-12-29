package com.sleetweather.core.shaders

import androidx.compose.runtime.Immutable

/**
 * The part of the sky that a city's page stands in, as shares of the window. On a phone this is all of
 * it. Beside a sidebar, or beside a strip of buttons, the header is not in the window's middle, and in
 * a low window the cards begin higher up: the sun, the moon and lightning then keep the same distance
 * from the text as on a phone. The sky itself is always the whole window's.
 */
@Immutable
data class SkyRoom(
    val left: Float = 0f,
    val width: Float = 1f,
    /** How far down the first card begins, compared with a phone. */
    val depth: Float = 1f
) {
    val isWhole: Boolean get() = left == 0f && width == 1f && depth == 1f

    fun x(share: Float): Float = left + width * share
    fun y(share: Float): Float = depth * share

    internal val header: KeepClear
        get() = KeepClear.HEADER.let { if (isWhole) it else KeepClear(x(it.left), y(it.top), x(it.right), y(it.bottom)) }

    /** Moves the sun or moon of [frame] to its place in this room. */
    internal fun place(frame: SkyFrame) {
        if (isWhole) return
        frame.discX = x(frame.discX)
        frame.discY = y(frame.discY)
    }

    companion object {
        val Whole = SkyRoom()
    }
}
