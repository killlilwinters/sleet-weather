package com.sleetweather.core.shaders.windtree

/** From where the tree is seen: to the north, by somebody who stands in the meadow. */
class TreeView(
    /** Dp from the left and the top of the card to the foot of the trunk. */
    val footX: Float,
    val footY: Float,
    /** Dp for a meter at the trunk. */
    val scale: Float
) {
    internal companion object {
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
