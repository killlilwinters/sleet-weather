package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.LifeMesh

/**
 * What some numbers of each of many things were at every step while the shutter was open: [rough] ones and [exact]
 * ones. So a picture knows where everything has been, however often one is made.
 */
internal class Past(private val rough: Array<FloatArray> = emptyArray(), private val exact: Array<DoubleArray> = emptyArray()) {
    /** How many things there are: value v of thing i is at [oldest] + v * [stride] + i of [all]. */
    val stride = if (rough.isNotEmpty()) rough[0].size else exact[0].size
    private val each = stride * (rough.size + exact.size)
    val all = FloatArray(each * STEPS)
    private var next = 0
    private var isNew = true

    val oldest: Int get() = next * each

    /** And those of half as long ago: what whips may have come back since, so its way is two stretches. */
    val middle: Int get() = (next + STEPS / 2) % STEPS * each

    /** Value [v] of all things as it is now, of the rough ones. */
    fun now(v: Int): FloatArray = rough[v]

    fun keep() {
        // Before the first step everything stood where it stands
        do {
            var to = next * each
            for (one in rough) {
                one.copyInto(all, to)
                to += stride
            }
            for (one in exact) for (value in one) all[to++] = value.toFloat()
            next = (next + 1) % STEPS
        } while (isNew && next != 0)
        isNew = false
    }

    companion object {
        /** For how many steps of the simulation the shutter is open: a twelfth of a second. */
        const val STEPS = 10
        const val SECONDS = (STEPS * Limbs.STEP).toFloat()
    }
}

/** The way that a stick has come while the shutter was open: how its lower end has gone and how it has turned, in the later half of that time and in the first. */
internal class Goes {
    private var x = 0f
    private var y = 0f
    private var turnX = 0f
    private var turnY = 0f
    private var beforeX = 0f
    private var beforeY = 0f
    private var beforeTurnX = 0f
    private var beforeTurnY = 0f

    fun stand() {
        x = 0f
        y = 0f
        turnX = 0f
        turnY = 0f
        beforeX = 0f
        beforeY = 0f
        beforeTurnX = 0f
        beforeTurnY = 0f
    }

    /** From what [past] has of number [i], whose lower end is at ([atX], [atY]) now and which points to ([dirX], [dirY]). */
    fun find(past: Past, i: Int, atX: Float, atY: Float, dirX: Float, dirY: Float) {
        val n = past.stride
        val m = past.middle + i
        val o = past.oldest + i
        val all = past.all
        x = atX - all[m]
        y = atY - all[m + n]
        turnX = dirX - all[m + 3 * n]
        turnY = dirY - all[m + 4 * n]
        beforeX = all[m] - all[o]
        beforeY = all[m + n] - all[o + n]
        beforeTurnX = all[m + 3 * n] - all[o + 3 * n]
        beforeTurnY = all[m + 4 * n] - all[o + 4 * n]
    }

    /** Tells [mesh] that for the place [along] it, m. [scale] is the canvas' size of a meter there. */
    fun tell(mesh: LifeMesh, vertex: Int, along: Float, scale: Float) =
        mesh.went(vertex, (x + turnX * along) * scale, -(y + turnY * along) * scale, (beforeX + beforeTurnX * along) * scale, -(beforeY + beforeTurnY * along) * scale)
}
