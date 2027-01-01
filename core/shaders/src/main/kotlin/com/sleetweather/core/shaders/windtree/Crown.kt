package com.sleetweather.core.shaders.windtree

/** What light does in a crown and on its wood, beyond what it did in the first one. Each part can be left out, to see what it gives. */
internal enum class Shading {
    /** Leaves are in the shade of those between them and the sun or moon. */
    SUN,

    /** Inside the crown and below it less of the sky is seen: by leaves, wood and grass. */
    SKY,

    /** The sun shines through leaves that hang before it. */
    THROUGH,

    /** Clumps differ a little in their green, young leaves are yellower, and those in the shade bluer. */
    TINTS,

    /** Ridges of the bark stand out. */
    BARK
}

/**
 * How many leaves a [LivingTree] has in summer, and how it is lit. Its wood, its motion and its seasons do not go by
 * it, and it is the same at every Pixel Size. Whatever [FIRST] has is in every other one too, leaf by leaf, and has only got company.
 */
class Crown internal constructor(
    /** Leaves on each twig. */
    internal val each: Int,
    /** How long a leaf is of what it was in [FIRST]. */
    internal val long: Float = 1f,
    internal val shading: Set<Shading> = emptySet()
) {
    companion object {
        internal const val FIRST_LEAVES = 20

        /** To see what each of the two gives: all leaves or those of [FIRST], and the light of [FULL] or that of [FIRST]. */
        fun of(isFull: Boolean, isShaded: Boolean): Crown {
            val shading = if (isShaded) Shading.entries.toSet() else emptySet()
            return if (isFull) Crown(50, 0.76f, shading) else Crown(FIRST_LEAVES, shading = shading)
        }

        /** The crown that was approved first, with 21,600 leaves. It is kept to compare with. */
        val FIRST = of(isFull = false, isShaded = false)

        /**
         * 54,000 leaves, a little smaller. With fewer the sky is seen through the middle of every clump. With more of
         * them clumps close to smooth balls, and at the default Pixel Size nobody sees a difference.
         */
        val FULL = of(isFull = true, isShaded = true)
    }
}
