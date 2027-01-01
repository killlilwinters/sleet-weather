package com.sleetweather.core.shaders

/**
 * How many frames of the screen there are from one picture of the tree to the next: one wherever that can be held. By how
 * long the work on the processor takes it goes as the clothes do ([ClothesPace]). A GPU is only seen to be late: if its
 * pictures are mostly not done in time, there is one for every other frame, and it is asked again after a while, each time a longer one.
 */
internal class TreePace {
    private val work = ClothesPace()
    private var late = 0f
    private var slowUntil = 0L
    private var rest = FIRST_REST_NS
    private var now = 0L

    val frameMs: Float get() = work.frameMs
    val each: Int get() = maxOf(work.each, if (now < slowUntil) 2 else 1)

    fun frame(nanos: Long, ms: Float) {
        now = nanos
        work.frame(ms)
    }

    fun worked(steps: Int, motionMs: Float, paintMs: Float) = work.worked(steps, motionMs, paintMs)

    /** A picture should be on the screen in this frame, and is [isReady] or not. */
    fun due(isReady: Boolean) {
        late += ((if (isReady) 0f else 1f) - late) * AVERAGED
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
