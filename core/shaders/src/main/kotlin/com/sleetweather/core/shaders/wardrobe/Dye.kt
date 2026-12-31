package com.sleetweather.core.shaders.wardrobe

import kotlin.math.pow

/**
 * What a surface looks like under a lamp: its tones from the deepest fold to full light, and how it
 * throws light back. Cloth has a soft [sheen] where it turns away and no gloss; rubber and coated
 * fabric have a [gloss].
 */
internal class Dye(
    dark: Int,
    mid: Int,
    light: Int,
    val sheen: Float = 0f,
    val gloss: Float = 0f,
    /** The higher, the smaller and harder the glint. */
    val glossPower: Float = 24f,
    /** How far light creeps around the form: more for a thick, hairy cloth. */
    val wrap: Float = 0.25f
) {
    val tones = IntArray(TONES) { i ->
        val t = i / (TONES - 1f)
        if (t < MID) mix(dark, mid, t / MID) else mix(mid, light, (t - MID) / (1f - MID))
    }

    private val glints = FloatArray(GLINTS + 1) { gloss * (it / GLINTS.toFloat()).pow(glossPower) }

    /** The glint for a surface whose normal is this near to half way between the light and the eye, 0 to 1. */
    fun glint(near: Float): Float = glints[(near * GLINTS).toInt().coerceAtMost(GLINTS)]

    companion object {
        const val TONES = 9
        private const val GLINTS = 255
        private const val MID = 0.55f

        /** Mixes light and not numbers, or the tones between are too dark. */
        fun mix(a: Int, b: Int, t: Float): Int {
            var out = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) {
                val x = ((a shr shift and 0xFF) / 255f).pow(2f)
                val y = ((b shr shift and 0xFF) / 255f).pow(2f)
                out = out or ((((x + (y - x) * t).pow(0.5f)) * 255f + 0.5f).toInt() shl shift)
            }
            return out
        }
    }
}

/** The cloths and other stuff of the wardrobe, each in the color of its icon but dyed as real things are. */
internal object Dyes {
    val COTTON = Dye(0x5E6470, 0xC9C6BC, 0xF7F3E8, sheen = 0.05f, wrap = 0.35f)
    val COTTON_IN = Dye(0x4A4F5A, 0x8E8D88, 0xBDB9AF, wrap = 0.35f)
    val WOOL = Dye(0x421B20, 0x974438, 0xCC7A60, sheen = 0.16f, wrap = 0.45f)
    val WOOL_LIGHT = Dye(0x6B5A50, 0xCDB9A0, 0xF3E6CF, sheen = 0.16f, wrap = 0.45f)
    val WOOL_IN = Dye(0x35171A, 0x6E332C, 0x97503F, wrap = 0.45f)
    val CANVAS = Dye(0x1D2C28, 0x55705A, 0x9DB08A, sheen = 0.06f, wrap = 0.2f)
    val CANVAS_DARK = Dye(0x16211F, 0x3B5145, 0x6F8467, sheen = 0.06f, wrap = 0.2f)
    val LINING = Dye(0x2B2320, 0x7A5F48, 0xB49472, sheen = 0.05f, wrap = 0.2f)
    val STEEL = Dye(0x3C444E, 0x9BA5AE, 0xF4F7F8, gloss = 0.7f, glossPower = 30f)
    val WOOD = Dye(0x4A2C1B, 0xA9713F, 0xE0B077, gloss = 0.15f, glossPower = 20f)
    val CHINO = Dye(0x34333A, 0x857B6E, 0xBFB19B, sheen = 0.05f, wrap = 0.2f)
    val CHINO_IN = Dye(0x27262B, 0x57504A, 0x7F766A)
    val SAND = Dye(0x5A4632, 0xC09A5E, 0xEBCF94, sheen = 0.05f, wrap = 0.2f)
    val SAND_IN = Dye(0x3F3124, 0x80663F, 0xA98A5A)
    val OCHRE = Dye(0x5C3A14, 0xC98E2C, 0xF3CB62, gloss = 0.22f, glossPower = 18f, wrap = 0.15f)
    val OCHRE_IN = Dye(0x3E3020, 0x86683A, 0xAE8E57)
    val DOWN = Dye(0x172339, 0x416587, 0x8FB3C9, sheen = 0.05f, gloss = 0.12f, glossPower = 10f, wrap = 0.2f)
    val DOWN_IN = Dye(0x1A2233, 0x3A4E68, 0x5F7890)
    val FUR = Dye(0x6E6259, 0xCFC2AE, 0xFAF1DF, sheen = 0.22f, wrap = 0.6f)
    val RUBBER = Dye(0x12302E, 0x2F7466, 0x7DB9A0, gloss = 0.5f, glossPower = 26f, wrap = 0.1f)
    val RUBBER_PALE = Dye(0x5B6A66, 0xB9C7BB, 0xEFF4E8, gloss = 0.2f, glossPower = 20f)
    val TAN = Dye(0x3E2416, 0x9A6536, 0xCF9C62, sheen = 0.08f, wrap = 0.3f)
    val STRAW = Dye(0x6A4C22, 0xCFA757, 0xF6DE9A, wrap = 0.35f)
    val BAND = Dye(0x431A1C, 0x9C4038, 0xCF7059, wrap = 0.3f)
    val CANOPY = Dye(0x4A161B, 0xB23F3A, 0xE88770, gloss = 0.14f, glossPower = 14f, wrap = 0.2f)
    val GLASS = Dye(0x11151D, 0x232B38, 0x9FC0D0, gloss = 0.9f, glossPower = 40f)
    val AMBER = Dye(0x3A2212, 0x8E5A2A, 0xDCA35C, gloss = 0.5f, glossPower = 24f)
    val LEATHER = Dye(0x6C7078, 0xD3D1CA, 0xFBF9F2, gloss = 0.12f, glossPower = 14f, wrap = 0.2f)
    val SUEDE = Dye(0x3D4148, 0x8A8D90, 0xB9BBB8, sheen = 0.1f, wrap = 0.35f)
    val SOLE = Dye(0x6F6A66, 0xD8D2C5, 0xFAF6EA, gloss = 0.1f, glossPower = 16f)
    val GUM = Dye(0x4B2E1E, 0x9C6B42, 0xCB9A66, gloss = 0.1f, glossPower = 16f)
    val SEA = Dye(0x1C3D3C, 0x4E9A88, 0x9BD6BD, sheen = 0.05f, wrap = 0.35f)
    val SEA_PALE = Dye(0x3F6660, 0x9CCDBB, 0xE0F5E6, sheen = 0.05f, wrap = 0.35f)
    val SEA_IN = Dye(0x18302F, 0x3A6F64, 0x629A88, wrap = 0.35f)
    val NAVY = Dye(0x1A2540, 0x3A5E9A, 0x7FA6D8, sheen = 0.05f, wrap = 0.35f)
    val FLEECE = Dye(0x262B34, 0x6A737F, 0xA9B2BC, sheen = 0.12f, wrap = 0.45f)
    val FLEECE_IN = Dye(0x1D2129, 0x49515C, 0x737C87, wrap = 0.45f)
    val DENIM = Dye(0x141F38, 0x37598F, 0x8CB0D8, sheen = 0.06f, wrap = 0.2f)
    val DENIM_IN = Dye(0x1C2638, 0x5D7391, 0x93A8BF, wrap = 0.2f)
    val THREAD = Dye(0x3A3A48, 0x9A9284, 0xD8C9A2, wrap = 0.2f)
    val BRASS = Dye(0x4E3614, 0xB98B3A, 0xF6DA8A, gloss = 0.5f, glossPower = 24f)
    val RUST = Dye(0x3E1E12, 0xA35A28, 0xDD9A58, sheen = 0.06f, wrap = 0.2f)
    val RUST_IN = Dye(0x33211A, 0x74492E, 0xA3744E)
    val SLATE = Dye(0x181E28, 0x46535F, 0x86949F, sheen = 0.05f, gloss = 0.08f, glossPower = 10f, wrap = 0.2f)
    val SLATE_IN = Dye(0x151A22, 0x333D47, 0x56626C)
    val HOLE = Dye(0x14161C, 0x2C2F38, 0x4A4E58)
}
