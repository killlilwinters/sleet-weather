package com.sleetweather.app.wallpaper

import com.sleetweather.core.shaders.DiscSpot

/** All that is on the screen together: a sky with its light and weather, and the sea that belongs under it. */
internal class WallpaperLook(val content: WallpaperContent, val layout: WallpaperLayout, val isStill: Boolean) {
    val scape: SeaScape? = content.sea?.let { SeaScape(layout, it, content.scene) }

    /** Which film of the sea, or null without a sea. */
    val key: Int? = content.sea?.let { SeaKey.of(content, it, layout) }

    /** Where the sun or moon stands over the sea; without one it stands where a page has it. */
    val disc: DiscSpot? get() = scape?.disc

    /** Nobody would see the difference. */
    fun isLike(other: WallpaperLook): Boolean = content.scene == other.content.scene && key == other.key && layout == other.layout &&
        isStill == other.isStill && content.skyline == other.content.skyline && disc?.x == other.disc?.x && disc?.y == other.disc?.y && disc?.light == other.disc?.light
}

/** How much of a sea is painted. */
internal enum class SeaStock {
    NONE, PICTURE, FILM,

    /** It cannot be made into a film. There may be a picture of it, and there will be no more. */
    NO_MORE
}

/** What [WallpaperTurns] has to know of the seas. */
internal interface SeaShelf {
    fun stockOf(look: WallpaperLook): SeaStock

    /** The sea that is on the screen moves. */
    val isFlowing: Boolean
}

/**
 * Decides when a wallpaper changes from one look to another. A sky never comes before its sea: until the film of that
 * is made, the old sky goes on over the old sea with its sun or moon and its rain, and then all of it changes together.
 * Only the newest look is waited for, and a change that has begun is brought to its end before the next one.
 */
internal class WallpaperTurns {
    /** What is on the screen, or on its way there while [isTurning]. */
    var shown: WallpaperLook? = null
        private set
    var wanted: WallpaperLook? = null
        private set
    var isTurning = false
        private set

    fun ask(look: WallpaperLook) {
        wanted = look
    }

    /** Whether the change to [wanted] begins now; then that is [shown], and [isTurning] until [end]. */
    fun begin(seas: SeaShelf): Boolean {
        val to = wanted ?: return false
        if (isTurning || to === shown || !mayBegin(to, seas)) return false
        val from = shown
        shown = to
        isTurning = from == null || !from.isLike(to)
        return isTurning
    }

    private fun mayBegin(to: WallpaperLook, seas: SeaShelf): Boolean {
        val from = shown
        // Without a sea there is nothing to wait for, and without anything on the screen nobody waits
        if (to.key == null || from == null || from.layout != to.layout || from.key == to.key) return true
        return when (seas.stockOf(to)) {
            SeaStock.NONE -> false
            // Its film follows. Only then would a sea stand still that was moving, so that has to be worth it
            SeaStock.PICTURE -> to.isStill || !seas.isFlowing || from.content.place.id != to.content.place.id
            SeaStock.FILM, SeaStock.NO_MORE -> true
        }
    }

    fun end() {
        isTurning = false
    }

    /** Nothing is on the screen any more. */
    fun forget() {
        shown = null
        isTurning = false
    }
}
