package com.sleetweather.core.shaders.wardrobe

/**
 * A cloth as physics sees it, in SI units.
 *
 * [density] is what a square meter weighs, lining and filling included. [bending] is the bending
 * rigidity in N m (moment per width and curvature). Kawabata's instruments give it in gf cm²/cm, which
 * is 9.81e-5 N m: about 0.01 to 0.05 for jersey and shirts, 0.07 to 0.15 for suits, 0.2 to 0.6 for denim.
 * Two cloths that are sewn or padded together are far stiffer than both apart, hence the coats.
 */
internal class Fabric(
    val density: Float,
    val bending: Float,
    /** Compliance against stretch, m/N for a square of cloth: a knit gives, a weave hardly. */
    val stretch: Float,
    /** And against being pushed out of square, which every weave does easily. */
    val shear: Float,
    /** Share of the difference in speed between neighbors that is lost in 1/480 s, by friction inside the cloth. */
    val damping: Float,
    /** Between it and wood. Textiles have 0.2 to 0.6. */
    val friction: Float,
    /** Half of the thickness, m. */
    val thickness: Float
) {
    companion object {
        /** Kawabata's unit of bending, in N m. */
        private const val KES = 9.81e-5f

        val JERSEY = Fabric(density = 0.17f, bending = 0.02f * KES, stretch = 2e-4f, shear = 2e-3f, damping = 0.010f, friction = 0.45f, thickness = 0.0006f)
        val KNIT = Fabric(density = 0.45f, bending = 0.35f * KES, stretch = 3e-4f, shear = 2e-3f, damping = 0.030f, friction = 0.6f, thickness = 0.0025f)
        val CANVAS = Fabric(density = 0.58f, bending = 2.2f * KES, stretch = 1e-5f, shear = 3e-4f, damping = 0.030f, friction = 0.4f, thickness = 0.0015f)
        val COATED = Fabric(density = 0.34f, bending = 1.0f * KES, stretch = 1e-5f, shear = 2e-4f, damping = 0.022f, friction = 0.3f, thickness = 0.0008f)
        val DOWN = Fabric(density = 0.85f, bending = 7f * KES, stretch = 1e-5f, shear = 4e-4f, damping = 0.05f, friction = 0.4f, thickness = 0.004f)
        val CHINO = Fabric(density = 0.30f, bending = 0.3f * KES, stretch = 1e-5f, shear = 5e-4f, damping = 0.018f, friction = 0.4f, thickness = 0.0008f)
        val SCARF = Fabric(density = 0.50f, bending = 0.12f * KES, stretch = 5e-4f, shear = 3e-3f, damping = 0.02f, friction = 0.6f, thickness = 0.003f)
    }
}
