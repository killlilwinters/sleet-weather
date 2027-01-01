package com.sleetweather.core.shaders

/**
 * How many frames of the screen there are from one picture of the tree to the next. A tree painted by the processor goes by
 * how long that takes, as the clothes do ([ClothesPace]). One painted by the GPU has one for every frame, and only what
 * comes late says that it is too much: how long the work took does not, since a phone with little to do is slow on purpose.
 * If most of them are late, there is one for every other frame, and every one is tried again after a while, each time a longer one.
 */
internal class TreePace {
    private val work = ClothesPace()
    private var late = 0f
    private var slowUntil = 0L
    private var rest = FIRST_REST_NS
    private var now = 0L
    var isOnGpu = false

    val frameMs: Float get() = work.frameMs
    val each: Int get() = if (!isOnGpu) work.each else if (now < slowUntil) 2 else 1

    fun frame(nanos: Long, ms: Float) {
        now = nanos
        work.frame(ms)
    }

    fun worked(steps: Int, motionMs: Float, paintMs: Float) = work.worked(steps, motionMs, paintMs)

    /** For the GPU: a picture should be on the screen in this frame, or the next one begun, and [isInTime] or not. */
    fun due(isInTime: Boolean) {
        late += ((if (isInTime) 0f else 1f) - late) * AVERAGED
        if (late < MOSTLY || now < slowUntil) return
        late = 0f
        slowUntil = now + rest
        rest = minOf(rest * 2, LONGEST_REST_NS)
    }

    private companion object {
        const val AVERAGED = 0.03f
        const val MOSTLY = 0.5f
        const val FIRST_REST_NS = 10_000_000_000L
        const val LONGEST_REST_NS = 160_000_000_000L
    }
}
