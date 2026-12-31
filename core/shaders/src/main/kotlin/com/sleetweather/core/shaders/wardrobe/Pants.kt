package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

internal class PantsCut(
    val waist: Float, val hip: Float, val crotch: Float, val length: Float,
    /** Width of a leg at its end, laid flat. */
    val hem: Float,
    val fabric: Fabric,
    val dye: Dye, val inside: Dye,
    val isPressed: Boolean,
    /** Its seams across, m below the waist, for what is padded, and how high the fleece is that is turned up at its ends. */
    val quilted: List<Float> = emptyList(),
    val turnUp: Float = 0f
)

/** Pants held by two clips at the waist. */
internal class Pants3D(val cut: PantsCut, finer: Int, neck: Float) {
    val cloth: Cloth
    val sheets = ArrayList<Sheet>()
    val hanger: Hanger
    private val form: HangerForm

    init {
        val maker = ClothMaker(cut.fabric)
        val columns = 8
        val rows = (cut.length / SPACING).roundToInt() + 1
        val crotchRow = (cut.crotch / cut.length * (rows - 1)).roundToInt()
        val panels = HashMap<Int, IntArray>()
        val patterns = HashMap<Int, Pair<FloatArray, FloatArray>>()

        for (side in intArrayOf(-1, 1)) {
            val px = FloatArray(columns * rows)
            val py = FloatArray(columns * rows)
            for (r in 0 until rows) for (c in 0 until columns) {
                val t = r / (rows - 1f)
                val y = t * cut.length
                val outer = if (y < cut.crotch) mixed(cut.waist, cut.hip, ramp(0f, cut.crotch, y)) else mixed(cut.hip, cut.hem + INNER, ramp(cut.crotch, cut.length * 1.05f, y).let { minOf(1f, it * 1.02f) })
                val inner = if (y <= cut.crotch) 0f else INNER * ((y - cut.crotch) / (cut.length - cut.crotch))
                px[r * columns + c] = side * mixed(inner, outer, c / (columns - 1f))
                // The waist dips a little in the middle
                py[r * columns + c] = y
            }
            patterns[side] = px to py
        }
        for (isBack in listOf(false, true)) for (side in intArrayOf(-1, 1)) {
            val (px, py) = patterns.getValue(side)
            val key = (if (isBack) 2 else 0) + (if (side > 0) 1 else 0)
            val other = panels[key - 1].takeIf { side > 0 }
            val frontOne = panels[key - 2].takeIf { isBack }
            panels[key] = IntArray(columns * rows) {
                val c = it % columns
                val r = it / columns
                when {
                    // The seams at the sides, and between the legs
                    isBack && (c == columns - 1 || (c == 0 && r >= crotchRow)) -> frontOne!![it]
                    c == 0 && r <= crotchRow && other != null -> other[it]
                    else -> maker.point(px[it], py[it], (if (isBack) -1f else 1f) * (0.004f + 0.014f * sin(c / (columns - 1f) * PI.toFloat())) + 0.003f * sin(r * 0.4f + c))
                }
            }
        }
        val made = HashMap<Int, Panel>()
        for ((key, node) in panels) {
            val side = if (key and 1 == 1) 1 else -1
            val isBack = key >= 2
            val (px, py) = patterns.getValue(side)
            made[key] = maker.panel(columns, rows, isBack xor (side < 0), px, py, node, stiff = { c, r -> if (r < 2) 6f else if (cut.isPressed && c == columns / 2) 3f else 1f })
        }
        for (side in 0..1) {
            maker.tube(made.getValue(side), made.getValue(side + 2)) { c, _ -> 0.004f + 0.022f * sin(c / (columns - 1f) * PI.toFloat()) }
            // A leg that is pressed flat could open again the wrong way round. Which side is its front is told a little, and does not make it round
            maker.face(made.getValue(side), made.getValue(side + 2), isMirrored = side == 0) { c, r -> if (r < 3) -1f else 0.004f * sin(c / (columns - 1f) * PI.toFloat()) }
        }
        for ((key, panel) in made) for (r in 2 until rows) for (c in 0 until columns) {
            val at = CLIP_COLUMN
            val i = r * columns + c
            maker.tie(panel.node[i], panels.getValue(key and 1)[at], hypot(panel.px[i] - panel.px[at], panel.py[i] - panel.py[at]))
        }
        cloth = maker.make()
        val clipX = abs(patterns.getValue(1).first[CLIP_COLUMN])
        val halfWidth = clipX / HangerForm.CLIPS
        hanger = Hanger(cloth.count, 0.004f, halfWidth, 0.001f, neck)
        hanger.place(cloth, 0f, -neck - 0.006f, 0f)
        cloth.hanger = hanger
        // Below the crotch, where they are no longer sewn together
        fun around(side: Int) = (crotchRow + 4 until rows).flatMap { r -> (0 until columns).flatMap { c -> listOf(made.getValue(side)[c, r], made.getValue(side + 2)[c, r]) } }.toIntArray()
        cloth.legs = Cloth.Legs(around(0), around(1), 2 * columns, 0.002f + cut.fabric.loft)
        val held = ArrayList<IntArray>()
        for ((key, node) in panels) for (c in CLIP_COLUMN - 1..CLIP_COLUMN) held += intArrayOf(node[c], if (key and 1 == 1) 1 else -1, c)
        cloth.held = Cloth.Held(
            IntArray(held.size) { held[it][0] }, IntArray(held.size) { held[it][1] },
            FloatArray(held.size) { abs(patterns.getValue(1).first[held[it][2]]) / halfWidth }, FloatArray(held.size) { 0.010f }
        )
        form = HangerForm(hanger, halfWidth, 0.001f, neck, 0f, isBar = true)
        for (key in intArrayOf(2, 3, 0, 1)) {
            val panel = made.getValue(key)
            sheets += Sheet(panel, finer, paint(panel, key >= 2), cut.inside, swell = if (cut.fabric.loft > 0f) padding() else null).also { it.mesh.name = "pants" + (if (key and 1 == 1) " R" else " L") + (if (key >= 2) ", back" else "")
                it.yields = (if (key >= 2) 0.008f else 0f) + (if (key and 1 == 1) 0.004f else 0f)
            }
        }
    }

    /** Held down by the seams across, at the waist and along both sides of a leg. */
    private fun padding() = { x: Float, y: Float ->
        val outer = if (y < cut.crotch) mixed(cut.waist, cut.hip, ramp(0f, cut.crotch, y)) else mixed(cut.hip, cut.hem + INNER, ramp(cut.crotch, cut.length, y))
        val inner = INNER * ramp(cut.crotch, cut.length, y)
        val across = cushion(minOf(outer - abs(x), if (y < cut.crotch) outer else abs(x) - inner).coerceAtLeast(0f), 0.05f)
        val along = cushion((cut.quilted + 0.037f).minOf { abs(y - it) }, 0.05f)
        cut.fabric.loft * across * mixed(0.1f, 1f, along)
    }

    private fun paint(panel: Panel, isBack: Boolean): Art {
        val left = panel.px.min() - 0.006f
        return Art(left, -0.006f, panel.px.max() - left + 0.012f, cut.length + 0.012f) { x, y ->
            dye = cut.dye
            val a = abs(x)
            // Waistband with loops, fly, slanted pockets, turned hems
            if (y < 0.036f) height += 0.002f
            seam(y, 0.037f)
            if (y < 0.042f && (abs(a - 0.07f) < 0.005f || abs(a - 0.16f) < 0.005f)) { height += 0.003f; tone += 0.04f }
            if (!isBack) {
                if (y < cut.crotch * 0.75f) seam(x, 0.028f - 0.028f * ramp(cut.crotch * 0.5f, cut.crotch * 0.75f, y), -0.12f)
                seam(a - 0.13f - (y - 0.04f) * 0.45f, 0f, if (y in 0.04f..0.18f) -0.2f else 0f)
                if (hypot(x, y - 0.018f) < 0.007f) { dye = Dyes.STEEL; height += 0.003f }
            } else {
                val d = min(0.06f - abs(a - 0.11f), 0.004f - abs(y - 0.11f))
                if (d > 0f) tone -= 0.2f
            }
            for (at in cut.quilted) seam(y, at, -0.22f)
            if (cut.turnUp == 0f) seam(cut.length - y, 0.03f, -0.18f)
            else if (cut.length - y < cut.turnUp) {
                dye = Dyes.FUR
                val n = sin(x * 260f + 5f * sin(y * 170f)) * sin(y * 330f + 4f * sin(x * 120f))
                tone = 0.10f * n
                height = 0.006f + 0.004f * n
            }
            // Pressed creases down the middle of each leg
            if (cut.isPressed) {
                val mid = mixed(cut.hip / 2f, cut.hem / 2f + INNER, y / cut.length)
                height += 0.004f * ridge(a - mid, 0.02f) * ramp(0.1f, 0.3f, y)
            }
        }
    }

    fun hang(x: Float, y: Float, z: Float) = cloth.carry(x - cloth.x[hanger.hook], y - cloth.y[hanger.hook], z - cloth.z[hanger.hook])

    val follows: List<() -> Unit> by lazy { Sheet.follow(sheets, cloth) + { form.follow(cloth) } }

    fun follow() {
        for (job in follows) job()
    }

    fun drawHanger(on: LifeCanvas) = form.draw(on)

    fun draw(on: LifeCanvas, withHanger: Boolean = true) {
        if (withHanger) drawHanger(on)
        for (sheet in sheets) sheet.draw(on)
    }

    companion object {
        const val SPACING = 0.033f
        private const val INNER = 0.022f
        private const val CLIP_COLUMN = 5
        val CHINOS = PantsCut(waist = 0.205f, hip = 0.255f, crotch = 0.27f, length = 0.92f, hem = 0.185f, fabric = Fabric.CHINO, dye = Dyes.CHINO, inside = Dyes.CHINO_IN, isPressed = true)
        val PADDED = PantsCut(
            waist = 0.21f, hip = 0.265f, crotch = 0.28f, length = 0.92f, hem = 0.205f, fabric = Fabric.PADDED, dye = Dyes.SLATE, inside = Dyes.SLATE_IN, isPressed = false,
            quilted = listOf(0.44f, 0.58f), turnUp = 0.055f
        )
        val SHORTS = PantsCut(waist = 0.205f, hip = 0.26f, crotch = 0.27f, length = 0.47f, hem = 0.27f, fabric = Fabric.CHINO, dye = Dyes.SAND, inside = Dyes.SAND_IN, isPressed = false)
    }
}
