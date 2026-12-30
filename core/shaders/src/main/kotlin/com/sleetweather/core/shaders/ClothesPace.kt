package com.sleetweather.core.shaders

/**
 * How many frames of the screen there are from one picture of the clothes to the next. A phone that has not
 * the time for one in every frame makes one for every second, but never now two and now three: a swing that
 * goes on evenly looks smoother than one that is sometimes quicker. So it goes by how long the last ones
 * took, needs some room to spare before it gets quicker, and thinks it over before it does.
 */
internal class ClothesPace {
    /** Frames from one picture to the next. */
    var each = 2
        private set

    /** How long a frame of this screen is, ms: the shortest of the last ones, since the others were late. */
    var frameMs = USUAL_MS
        private set
    private var shortest = Float.MAX_VALUE
    private var seen = 0
    private var stepMs = 0f
    private var paintMs = 0f
    private var hasRoomFor = 0

    fun frame(ms: Float) {
        if (ms < SHORTEST_MS) return
        if (ms < shortest) shortest = ms
        if (ms < frameMs) frameMs = ms
        if (++seen < LOOKS_AT) return
        frameMs = shortest.coerceAtMost(LONGEST_MS)
        shortest = Float.MAX_VALUE
        seen = 0
    }

    /** A picture was made: [steps] steps of motion and the painting took so long. */
    fun worked(steps: Int, motionMs: Float, paintMs: Float) {
        if (steps <= 0) return
        val now = motionMs / steps
        if (this.paintMs == 0f) {
            stepMs = now
            this.paintMs = paintMs
        }
        stepMs += (now - stepMs) * AVERAGED
        this.paintMs += (paintMs - this.paintMs) * AVERAGED
        if (share(each) > MOST) {
            if (each < SLOWEST) each++
            hasRoomFor = 0
        } else if (each > 1 && share(each - 1) < WITH_ROOM) {
            if (++hasRoomFor < THINKS) return
            each--
            hasRoomFor = 0
        } else hasRoomFor = 0
    }

    /** Which part of the time from picture to picture they are worked at, with so many frames for each. */
    private fun share(frames: Int): Float {
        val ms = frames * frameMs
        return (stepMs * ms / STEP_MS + paintMs) / ms
    }

    private companion object {
        const val USUAL_MS = 1000f / 60f
        const val SHORTEST_MS = 1000f / 250f
        const val LONGEST_MS = 1000f / 29f
        const val STEP_MS = 1000f / 120f
        const val LOOKS_AT = 60
        const val AVERAGED = 0.1f
        const val SLOWEST = 6
        const val MOST = 0.95f
        const val WITH_ROOM = 0.75f
        const val THINKS = 20
    }
}
