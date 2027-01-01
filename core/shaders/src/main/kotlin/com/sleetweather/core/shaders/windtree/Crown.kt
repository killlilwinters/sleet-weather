package com.sleetweather.core.shaders.windtree

/**
 * How many leaves a [LivingTree] has in summer. Its wood, its motion and its seasons do not go by it, and it is the same
 * at every Pixel Size. Whatever [FIRST] has is in every other one too, leaf by leaf, and has only got company.
 */
class Crown internal constructor(
    /** Leaves on each twig. */
    internal val each: Int,
    /** How long a leaf is of what it was in [FIRST]. */
    internal val long: Float = 1f
) {
    companion object {
        internal const val FIRST_LEAVES = 20

        /** The crown that was approved first, with 21,600 leaves. It is kept to compare with. */
        val FIRST = Crown(FIRST_LEAVES)

        /**
         * 54,000 leaves, a little smaller. With fewer the sky is seen through the middle of every clump. With more of
         * them clumps close to smooth balls, and at the default Pixel Size nobody sees a difference.
         */
        val FULL = Crown(50, 0.76f)
    }
}
