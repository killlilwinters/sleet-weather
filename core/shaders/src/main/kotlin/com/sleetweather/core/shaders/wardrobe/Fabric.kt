package com.sleetweather.core.shaders.wardrobe

/**
 * A cloth as physics sees it, in SI units.
 *
 * [density] is what a square meter weighs, lining and filling included. [bending] is the bending
 * rigidity in N m (moment per width and curvature). Kawabata's instruments give it in gf cm²/cm, which
 * is 9.81e-5 N m: about 0.01 to 0.05 for jersey and shirts, 0.07 to 0.15 for suits, 0.2 to 0.6 for denim.
 * Two cloths that are sewn or padded together are far stiffer than both apart, hence the coats.
 *
 * What makes a thick garment thick is its filling: it has a [loft], and it presses the garment open from
 * within, so that a sleeve is a round tube and a body has a depth, see [Cloth.Rings]. A shirt has neither.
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
    val thickness: Float,
    /** How far the outside stands off from the cloth that carries it, between two seams, m. */
    val loft: Float = 0f,
    /** Pa: how hard it presses back when a garment has lost all of its room. 0 is limp. */
    val fill: Float = 0f,
    /** 1/s: the share of a swing that is lost in the garment itself and on its peg. The thicker it is, the sooner it hangs still. */
    val tires: Float = 0.35f
) {
    companion object {
        /** Kawabata's unit of bending, in N m. */
        private const val KES = 9.81e-5f

        val JERSEY = Fabric(density = 0.17f, bending = 0.02f * KES, stretch = 2e-4f, shear = 2e-3f, damping = 0.010f, friction = 0.45f, thickness = 0.0006f)

        /** Cotton of twice the weight, for sleeves that hang down to the hands. */
        val INTERLOCK = Fabric(density = 0.24f, bending = 0.05f * KES, stretch = 2e-4f, shear = 2e-3f, damping = 0.014f, friction = 0.45f, thickness = 0.0008f, loft = 0.002f, fill = 14f, tires = 0.4f)

        /** Brushed on its inside: soft, and thicker than it is heavy. */
        val FLEECE = Fabric(density = 0.42f, bending = 0.45f * KES, stretch = 2.5e-4f, shear = 1.5e-3f, damping = 0.03f, friction = 0.55f, thickness = 0.002f, loft = 0.008f, fill = 45f, tires = 0.55f)
        val KNIT = Fabric(density = 0.55f, bending = 0.8f * KES, stretch = 3e-4f, shear = 2e-3f, damping = 0.035f, friction = 0.6f, thickness = 0.0025f, loft = 0.006f, fill = 40f, tires = 0.6f)

        /** Canvas, a padding and a lining, quilted together. */
        val CANVAS = Fabric(density = 0.95f, bending = 14f * KES, stretch = 1e-5f, shear = 3e-4f, damping = 0.05f, friction = 0.4f, thickness = 0.003f, loft = 0.017f, fill = 420f, tires = 0.9f)

        /** Half a kilo a square meter and tightly woven, so it stands in few hard folds. */
        val DENIM = Fabric(density = 0.50f, bending = 1.6f * KES, stretch = 1e-5f, shear = 2.5e-4f, damping = 0.03f, friction = 0.45f, thickness = 0.0012f, loft = 0.004f, fill = 80f, tires = 0.5f)

        /** Thin, but it stands: a coating closes the weave, so the threads cannot slide. */
        val COATED = Fabric(density = 0.40f, bending = 4.0f * KES, stretch = 1e-5f, shear = 1.5e-4f, damping = 0.025f, friction = 0.3f, thickness = 0.0008f, loft = 0.003f, fill = 90f, tires = 0.45f)
        /** Two thin shells full of down: the thickest of all, and light for that. */
        val DOWN = Fabric(density = 0.72f, bending = 24f * KES, stretch = 1e-5f, shear = 4e-4f, damping = 0.06f, friction = 0.4f, thickness = 0.004f, loft = 0.028f, fill = 520f, tires = 1.1f)
        /** Down again, more of it, under a shell of thick canvas: the heaviest of all. */
        val EXPEDITION = Fabric(density = 1.05f, bending = 26f * KES, stretch = 1e-5f, shear = 4e-4f, damping = 0.06f, friction = 0.4f, thickness = 0.004f, loft = 0.026f, fill = 540f, tires = 1.2f)
        val CHINO = Fabric(density = 0.30f, bending = 0.3f * KES, stretch = 1e-5f, shear = 5e-4f, damping = 0.018f, friction = 0.4f, thickness = 0.0008f)
        val PADDED = Fabric(density = 0.62f, bending = 5f * KES, stretch = 1e-5f, shear = 4e-4f, damping = 0.04f, friction = 0.4f, thickness = 0.002f, loft = 0.012f, tires = 0.8f)
        val SCARF = Fabric(density = 0.50f, bending = 0.12f * KES, stretch = 5e-4f, shear = 3e-3f, damping = 0.02f, friction = 0.6f, thickness = 0.003f)
    }
}
