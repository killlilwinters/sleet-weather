package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The front or back of a top, from edge to edge. */
private fun bodyArt(cut: TopCut, paint: Spot.(x: Float, y: Float) -> Unit) = Art(-cut.chest - 0.03f, -0.01f, 2 * cut.chest + 0.06f, cut.length + 0.03f, paint = paint)

internal object TankTopLook : TopLook() {
    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        fun body(deep: Float) = bodyArt(cut) { x, y ->
            dye = Dyes.SEA
            // Bound in a lighter band around the neck and the arms
            val under = y - cut.shoulderDrop * 0.5f
            val beside = if (under < cut.armhole) cut.armholeAt((under / cut.armhole).coerceIn(0f, 1f)) - abs(x) else 1f
            if (min(neckline(x, y, cut.neck, deep), beside) < 0.016f) { dye = Dyes.SEA_PALE; height = 0.0014f }
            val up = cut.length - y
            if (up in 0.022f..0.0265f) tone = -0.12f
        }
        top.sheets += Sheet(back, finer, body(cut.neckBack), Dyes.SEA_IN)
        top.sheets += Sheet(front, finer, body(cut.neckFront), Dyes.SEA_IN)
    }
}

/** Blue stripes on white cotton, as sailors have them. */
internal object LongSleevesLook : TopLook() {
    private const val EVERY = 0.060f
    private const val STRIPE = 0.023f

    private fun Spot.stripes(down: Float) {
        dye = if (down - floor(down / EVERY) * EVERY < STRIPE) Dyes.NAVY else Dyes.COTTON
    }

    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        val loft = cut.fabric.loft
        val stands = { x: Float, y: Float -> loft * cut.besideArmhole(x, y) * ramp(0f, 0.03f, y) }
        fun body(deep: Float) = bodyArt(cut) { x, y ->
            val to = neckline(x, y, cut.neck, deep)
            // White at the shoulders and the hem
            if (y > 0.105f && cut.length - y > 0.045f) stripes(y - 0.105f) else dye = Dyes.COTTON
            if (to < 0.02f) height = 0.0016f
            if (to in 0.019f..0.026f) tone = -0.22f
            if (cut.length - y in 0.022f..0.0265f) tone = -0.10f
        }
        top.sheets += Sheet(back, finer, body(cut.neckBack), Dyes.COTTON_IN, swell = stands)
        top.sheets += Sheet(front, finer, body(cut.neckFront), Dyes.COTTON_IN, swell = stands)
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { _, _, along, up ->
            // Half a stripe out of step with the body, or an arm that hangs down is lost before it
            if (along > 0.03f && up > 0.04f) stripes(along) else dye = Dyes.COTTON
            if (along < 0.005f) tone = -0.16f
            if (up in 0.02f..0.025f) tone = -0.10f
        }, null, swell = sleeveSwell(cut) { along, _ -> loft * ramp(0f, 0.04f, along) })
    }
}

/**
 * Open, with a white T-shirt below it. Both are one cloth here: a second one that lies in it all over would
 * cost as much again, and nobody would see more of it than this strip.
 */
internal object HoodieLook : TopLook() {
    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        val lid = bodyArt(cut) { x, y ->
            val edge = opening(cut, y)
            val beside = abs(x) - edge
            val up = cut.length - y
            if (beside < 0f) {
                dye = Dyes.COTTON
                height = 0f
                // In the shade of the edges
                tone = -0.20f * ramp(-0.022f, 0f, beside)
                val to = neckline(x, y, cut.neck, cut.neckFront)
                if (to < 0.018f) height = 0.0016f
                if (to in 0.017f..0.024f) tone -= 0.20f
            } else {
                dye = Dyes.FLEECE
                height = 0.004f
                if (beside < 0.009f) { dye = Dyes.STEEL; tone = -0.15f }
                if (up < 0.055f) ribs(x)
                if (up in 0.055f..0.060f) tone -= 0.14f
                // Pockets for the hands, cut at a slant, and the ends of a cord
                val a = abs(x)
                val slant = a - 0.205f + (y - 0.50f) * 0.45f
                if (y in 0.44f..0.60f) seam(slant, 0f, -0.24f)
                if (y in 0.435f..0.443f && a < 0.205f) tone -= 0.14f
                if (abs(a - 0.062f) < 0.0055f && y in 0.09f..0.27f) { dye = Dyes.COTTON; height += 0.004f }
            }
        }
        val rear = bodyArt(cut) { x, y ->
            dye = Dyes.FLEECE
            val up = cut.length - y
            if (up < 0.055f) ribs(x)
            if (up in 0.055f..0.060f) tone -= 0.14f
        }
        val loft = cut.fabric.loft
        fun round(isFront: Boolean) = { x: Float, y: Float ->
            val open = if (isFront) ramp(0f, 0.010f, abs(x) - opening(cut, y)) else 1f
            loft * open * cut.besideArmhole(x, y) * ramp(0f, 0.03f, y) * mixed(0.4f, 1f, cushion(max(0f, cut.length - 0.05f - y), 0.03f))
        }
        top.sheets += Sheet(back, finer, rear, Dyes.FLEECE_IN, swell = round(false))
        top.sheets += Sheet(front, finer, lid, Dyes.FLEECE_IN, swell = round(true))
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { across, _, along, up ->
            dye = Dyes.FLEECE
            if (along < 0.004f) tone -= 0.12f
            if (up < 0.055f) ribs(across)
            if (up in 0.055f..0.060f) tone -= 0.12f
        }, null, swell = sleeveSwell(cut) { along, up -> loft * ramp(0f, 0.05f, along) * mixed(0.4f, 1f, cushion(max(0f, up - 0.05f), 0.03f)) })
        val hood = Art(-0.5f, -0.05f, 1f, 0.4f) { _, y -> dye = Dyes.FLEECE; if (y in 0.080f..0.086f) tone -= 0.14f }
        top.trims += Trim(front, back, finer, Dyes.FLEECE, Dyes.FLEECE_IN, Trim.HOOD, hood)
    }

    /** Half of how far it stands open: wide at the neck, where the hood pulls, and at the hem. */
    private fun opening(cut: TopCut, y: Float) = 0.040f + 0.020f * ramp(0.12f, 0f, y) + 0.030f * ramp(0.25f, cut.length, y)
}

/** Blue denim with brass buttons. */
internal object LightJacketLook : TopLook() {
    // Two layers down the front and in the collar
    override fun stiff(c: Int, r: Int) = if (r < 3 || c in 8..10) 2.5f else 1f

    private fun Spot.stitched(from: Float) {
        if (abs(from) < 0.0036f) { dye = Dyes.THREAD; tone -= 0.06f }
        height -= 0.0012f * ridge(from, 0.007f)
    }

    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        val lid = bodyArt(cut) { x, y ->
            dye = Dyes.DENIM
            // Worn pale where it rubs
            tone = 0.03f * sin(x * 31f + 2f * sin(y * 23f)) * sin(y * 37f)
            val a = abs(x)
            val up = cut.length - y
            // The front is closed by a flap
            val flap = x - 0.022f
            if (flap < 0f && x > -0.022f) height += 0.003f
            if (abs(flap) < 0.0030f) tone -= 0.26f
            // A yoke, pockets with pointed flaps under it, and seams that run together down to the waist
            if (up > 0.05f) {
                if (a > 0.022f) stitched(y - 0.165f)
                val pocket = a - 0.125f
                val point = 0.205f + 0.022f * (1f - abs(pocket) / 0.052f)
                if (abs(pocket) < 0.052f && y in 0.165f..point) { height += 0.004f; tone += 0.05f }
                if (abs(pocket) < 0.052f && y - point in 0f..0.009f) tone -= 0.26f
                if (y > 0.21f) {
                    val narrow = (y - 0.21f) / (cut.length - 0.26f)
                    stitched(a - mixed(0.170f, 0.120f, narrow))
                    stitched(a - mixed(0.082f, 0.062f, narrow))
                }
            } else {
                height += 0.003f
                if (up in 0.044f..0.05f) tone -= 0.22f
            }
            for (k in 0..4) {
                val d = hypot(x, y - (0.12f + k * 0.112f))
                if (d < 0.0085f) { dye = Dyes.BRASS; height += 0.004f; tone = 0.05f }
            }
        }
        val rear = bodyArt(cut) { _, y -> dye = Dyes.DENIM; if (cut.length - y in 0.044f..0.05f) tone -= 0.22f }
        val loft = cut.fabric.loft
        val stands = { x: Float, y: Float -> loft * cut.besideArmhole(x, y) * ramp(0f, 0.03f, y) }
        top.sheets += Sheet(back, finer, rear, Dyes.DENIM_IN, swell = stands)
        top.sheets += Sheet(front, finer, lid, Dyes.DENIM_IN, swell = stands)
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { across, _, along, up ->
            dye = Dyes.DENIM
            if (along < 0.004f) tone -= 0.14f
            if (up < 0.05f) height += 0.003f
            if (up in 0.044f..0.05f) tone -= 0.22f
            if (hypot(across - cut.cuff * 0.6f, up - 0.024f) < 0.0075f) { dye = Dyes.BRASS; height += 0.003f }
        }, null, swell = sleeveSwell(cut) { along, _ -> loft * ramp(0f, 0.04f, along) })
        top.trims += Trim(front, back, finer, Dyes.DENIM, Dyes.DENIM_IN, Trim.folded(loft))
    }
}

/** Down to the thighs, with a smooth shell over its filling, a cord at the waist and fur around the hood. */
internal object ParkaLook : TopLook() {
    private const val WAIST = 0.44f

    /** A sleeve is filled a little less than the body, or it looks like a balloon. */
    private const val SLEEVE_LOFT = 0.80f

    override fun stiff(c: Int, r: Int) = if (r < 3 || c in 8..10) 2f else 1f

    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        val lid = bodyArt(cut) { x, y ->
            dye = Dyes.RUST
            val a = abs(x)
            seam(y, WAIST, -0.24f)
            seam(cut.length - y, 0.03f, -0.10f)
            // A wide flap over the zip, held by studs
            val flap = x - 0.034f
            if (flap < 0f && x > -0.030f) height += 0.005f
            if (abs(flap) < 0.0036f) tone -= 0.26f
            for (k in 0..5) if (hypot(x - 0.004f, y - (0.17f + k * 0.128f)) < 0.0090f) { dye = Dyes.BRASS; height += 0.004f }
            // Large pockets on the skirt, and two for the hands above the waist
            val px = a - 0.160f
            val lid = min(0.076f - abs(px), 0.026f - abs(y - 0.555f))
            if (lid > -0.002f) { height += 0.005f; patch(lid, 0.004f) }
            if (abs(px) < 0.076f && y - 0.555f in 0.026f..0.038f) tone -= 0.24f
            patch(min(0.070f - abs(px), 0.075f - abs(y - 0.640f)), 0.005f)
            if (y in 0.26f..0.39f) seam(a - 0.150f - (y - 0.32f) * 0.35f, 0f, -0.24f)
        }
        val rear = bodyArt(cut) { _, y ->
            dye = Dyes.RUST
            seam(y, WAIST, -0.20f)
        }
        val loft = cut.fabric.loft
        fun body(isFront: Boolean) = { x: Float, y: Float ->
            val waist = cushion(y - WAIST, 0.07f)
            val hem = cushion(max(0f, cut.length - 0.03f - y), 0.04f)
            val zip = if (isFront) cushion(x - 0.012f, 0.045f) else 1f
            loft * mixed(0.15f, 0.92f, waist) * mixed(0.2f, 1f, hem) * mixed(0.4f, 1f, zip) * ramp(0f, 0.03f, y) * cut.besideArmhole(x, y)
        }
        top.sheets += Sheet(back, finer, rear, Dyes.RUST_IN, swell = body(false))
        top.sheets += Sheet(front, finer, lid, Dyes.RUST_IN, swell = body(true))
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { across, _, along, up ->
            dye = Dyes.RUST
            if (along < 0.004f) tone -= 0.14f
            if (up < 0.035f) { dye = Dyes.WOOL_LIGHT; tone = -0.06f; ribs(across, 0.01f) }
            seam(up, 0.04f, -0.14f)
        }, null, swell = sleeveSwell(cut) { along, up -> SLEEVE_LOFT * loft * cushion(along, 0.05f) * mixed(0.1f, 1f, cushion(max(0f, up - 0.03f), 0.04f)) })
        val hood = Art(-0.5f, -0.05f, 1f, 0.4f) { x, y ->
            dye = Dyes.RUST
            if (y > 0.062f) {
                dye = Dyes.FUR
                val n = sin(x * 260f + 5f * sin(y * 170f)) * sin(y * 330f + 4f * sin(x * 120f))
                tone += 0.10f * n
                height += 0.004f * n
            }
        }
        top.trims += Trim(front, back, finer, Dyes.RUST, Dyes.RUST_IN, if (top.hasScarf) Trim.under(Trim.FURRED) else Trim.FURRED, hood, insideArt = hood)
    }
}
