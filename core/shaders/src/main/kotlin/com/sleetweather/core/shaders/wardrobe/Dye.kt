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

    companion object {
        const val TONES = 9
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
    val WOOL = Dye(0x4A1F22, 0xA24A3C, 0xD98468, sheen = 0.16f, wrap = 0.45f)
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
    val LEATHER = Dye(0x6C7078, 0xD3D1CA, 0xFBF9F2, gloss = 0.12f, glossPower = 14f, wrap = 0.2f)
    val SUEDE = Dye(0x3D4148, 0x8A8D90, 0xB9BBB8, sheen = 0.1f, wrap = 0.35f)
    val SOLE = Dye(0x6F6A66, 0xD8D2C5, 0xFAF6EA, gloss = 0.1f, glossPower = 16f)
    val GUM = Dye(0x4B2E1E, 0x9C6B42, 0xCB9A66, gloss = 0.1f, glossPower = 16f)
    val HOLE = Dye(0x14161C, 0x2C2F38, 0x4A4E58)
}
