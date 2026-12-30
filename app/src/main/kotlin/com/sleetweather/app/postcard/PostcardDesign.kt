package com.sleetweather.app.postcard

import com.sleetweather.core.model.PostcardShape
import com.sleetweather.core.model.PostcardStyle

/**
 * One postcard, laid out. Everything on it stands on one grid of cells and is worked out without Android, so
 * it can be made on any thread and looked at and tested on a computer.
 */
internal abstract class PostcardDesign(protected val content: PostcardContent, protected val type: PostcardType, val shape: PostcardShape) {
    /** The city and its sky. */
    abstract val view: PostcardView

    /** The card with [picture] on it. [lit] is the hour, counted from this one, that a film has come to. */
    abstract fun paint(picture: PostcardCanvas, lit: Int = -1): PostcardCanvas

    open fun still(): PostcardCanvas = paint(view.still())

    /** How many hours a film of it goes through. */
    open val filmedHours: Int get() = 0

    /** The same card moving, as a loop of a few seconds. */
    open fun film(): PostcardFilm = TimeLapse(this, content)

    companion object {
        fun of(style: PostcardStyle, content: PostcardContent, type: PostcardType, shape: PostcardShape): PostcardDesign = when (style) {
            PostcardStyle.STAMPS -> StampCard(content, type, shape)
            PostcardStyle.GLASS -> GlassPoster(content, type, shape)
            PostcardStyle.HOURS -> HoursPanorama(content, type, shape)
        }

        /** From line to line of a name in two. */
        const val NAME_LINE = 24

        const val WHITE = 0xFFF6FAFF.toInt()
        const val PALE = 0xFFDDE7F2.toInt()

        /** The chance of rain, as in the hourly card. */
        const val WET = 0xFF8FD3F7.toInt()

        /** The hour that a film has come to, on glass and on a sky. */
        const val GOLD = 0xFFFFCB6C.toInt()

        /** The step of shade under white letters on a sky. */
        const val DROP = 0x8C0A1118.toInt()
    }
}
