package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.smoothstep
import kotlin.math.max
import kotlin.math.roundToInt

/** From where the tree is seen: to the north, by somebody who stands in the meadow. */
class TreeView(
    /** Dp from the left and the top of the card to the foot of the trunk. */
    val footX: Float,
    val footY: Float,
    /** Dp for a meter at the trunk. */
    val scale: Float
) {
    /**
     * The same tree where there is room for it in this [wind]: a crown that is blown to one side needs the other,
     * so the whole tree stands a few cells aside. In a calm it is where it was, and its form is never touched.
     */
    fun inWind(wind: TreeWind, cellDp: Float): TreeView {
        val blows = smoothstep(4f, 25f, wind.hardest)
        // One that blows towards the viewer makes the crown larger to both sides, and to the right it has less room
        val nears = smoothstep(3f, 16f, wind.hardest)
        // Boughs that a storm throws about come back against it, mostly farther to the right than there is room
        val lashes = smoothstep(17f, 28f, wind.hardest) * max(1f + 1.4f * (max(-wind.toX, 0f) - 0.86f * max(wind.toZ, 0f) - max(wind.toX, 0f)), -0.5f)
        val aside = blows * (EAST * max(-wind.toX, 0f) - WEST * max(wind.toX, 0f)) - nears * NORTH * max(wind.toZ, 0f) - lashes * LASHES
        return TreeView(footX + (aside / cellDp).roundToInt() * cellDp, footY, scale)
    }

    internal companion object {
        /** How far it steps aside in a storm from each side, dp. From the south it needs no more room than in a calm. */
        const val WEST = 28f
        const val EAST = 24f
        const val NORTH = 17f
        const val LASHES = 14f

        /** m to the trunk and above the meadow. */
        const val AWAY = 27f
        const val EYE = 3.4f

        /**
         * The canvas of the clothes takes meters of their size. The tree stands in it as a model of that size,
         * but flatter than it is, so that it lies on the glass like they do and throws no longer a shade.
         */
        const val DP = 0.0046f
        const val FLAT = 0.17f
        const val OFF_THE_GLASS = 0.035f
        const val DEEPEST = -9f

        /** How far off the glass it is laid in, m of the tree. */
        fun deep(z: Float): Float = (z - DEEPEST) * FLAT

        fun near(z: Float): Float = AWAY / (AWAY - z)
    }
}
