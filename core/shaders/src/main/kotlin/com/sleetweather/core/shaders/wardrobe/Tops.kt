package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** The pattern of a top: half of its width and so on, laid flat, in meters, measured on real garments. */
internal class TopCut(
    val chest: Float,
    val hem: Float,
    val length: Float,
    val shoulder: Float,
    val shoulderDrop: Float,
    val neck: Float,
    val neckFront: Float,
    val neckBack: Float,
    val armhole: Float,
    val sleeve: Float,
    /** Half of the way around the end of a sleeve. */
    val cuff: Float,
    /** How steeply the sleeve leaves the shoulder, degrees below level. */
    val sleeveDrop: Float,
    val fabric: Fabric,
    /** How far front and back are kept apart in the middle of the body and in the sleeves by what the garment is made of. */
    val body: Float = 0.006f,
    val arm: Float = 0.006f,
    /** How deep the folds are that it starts with, m. Which of them stay is up to the cloth. */
    val waves: Float = 0.012f,
    /** How far the filling stands off, m. */
    val swell: Float = 0f,
    val hangerWidth: Float = 0.19f,
    val hangerRadius: Float = 0.009f,
    /** A neck like a V, for what opens at the front. */
    val isOpen: Boolean = false
)

/** A top on its hanger: the cloth that is moved and the sheets that are drawn. */
internal class Top3D(val cut: TopCut, look: TopLook, finer: Int, hasScarf: Boolean = false) {
    val cloth: Cloth
    val sheets = ArrayList<Sheet>()
    val hanger: Hanger
    private val front: Panel
    private val back: Panel
    val trims = ArrayList<Trim>()
    private val form: HangerForm

    init {
        val maker = ClothMaker(cut.fabric)
        val rowsUnder = ((cut.length - cut.shoulderDrop - cut.armhole) / SPACING).roundToInt()
        val armRows = (cut.armhole / SPACING).roundToInt()
        val rows = armRows + rowsUnder + 1
        val half = (cut.shoulder / SPACING).roundToInt()
        val columns = 2 * half + 1
        val neckAt = (cut.neck / cut.shoulder * half).roundToInt()

        fun x(c: Int, r: Int): Float {
            val a = (c - half) / half.toFloat()
            val at = if (r <= armRows) {
                // The armhole goes in a little before it comes out to the side seam
                val t = r / armRows.toFloat()
                cut.shoulder + (cut.chest - cut.shoulder) * t * t * t - 0.012f * sin(t * PI.toFloat())
            } else mixed(cut.chest, cut.hem, (r - armRows) / rowsUnder.toFloat())
            return a * at
        }

        fun top(c: Int, isBack: Boolean): Float {
            val a = abs(c - half)
            val slope = cut.shoulderDrop / (half - neckAt)
            if (a >= neckAt) return (a - neckAt) * slope
            val t = a / neckAt.toFloat()
            val deep = if (isBack) cut.neckBack else cut.neckFront
            return deep * if (cut.isOpen && !isBack) 1f - t else kotlin.math.sqrt(max(0f, 1f - t * t))
        }

        fun y(c: Int, r: Int, isBack: Boolean): Float {
            val from = top(c, isBack)
            // The rows are level at the armhole and below, and follow the shoulders above
            val under = cut.shoulderDrop + cut.armhole
            return if (r <= armRows) mixed(from, under, r / armRows.toFloat()) else mixed(under, cut.length, (r - armRows) / rowsUnder.toFloat())
        }

        val frontNode = IntArray(columns * rows)
        val backNode = IntArray(columns * rows)
        for (r in 0 until rows) for (c in 0 until columns) {
            val a = abs(c - half)
            val i = r * columns + c
            val isSeam = (r == 0 && a >= neckAt) || (a == half && r >= armRows)
            val round = cos((c - half) / half.toFloat() * PI.toFloat() / 2f)
            val z = 0.012f + cut.body / 2f * round
            // Uneven from the start, as nothing hangs quite even
            val chance = cut.waves * sin(c * 1.15f + 0.9f * sin(c * 0.7f) + r * 0.03f) * (r / rows.toFloat())
            frontNode[i] = maker.point(x(c, r), y(c, r, false), if (isSeam) chance else z + chance)
            backNode[i] = if (isSeam) frontNode[i] else maker.point(x(c, r), y(c, r, true), -z + chance)
        }
        fun pattern(isBack: Boolean) = FloatArray(columns * rows) { y(it % columns, it / columns, isBack) }
        val px = FloatArray(columns * rows) { x(it % columns, it / columns) }
        front = maker.panel(columns, rows, false, px, pattern(false), frontNode, weight = look::weight, stiff = look::stiff)
        back = maker.panel(columns, rows, true, px, pattern(true), backNode, weight = look::weight, stiff = look::stiff)
        maker.face(front, back) { c, r ->
            val a = (c - half) / half.toFloat()
            mixed(0.003f, cut.body, ramp(0f, 0.25f, r / rows.toFloat())) * cos(a * PI.toFloat() / 2f).coerceAtLeast(0.15f)
        }

        val along = (cut.sleeve / SPACING).roundToInt() + 1
        val across = armRows + 1
        val arms = ArrayList<Triple<Panel, Panel, Int>>()
        for (side in intArrayOf(-1, 1)) {
            val edge = if (side < 0) 0 else columns - 1
            val drop = cut.sleeveDrop * PI.toFloat() / 180f
            val dx = cos(drop)
            val dy = sin(drop)
            val sx = cut.shoulder
            val sy = cut.shoulderDrop
            fun ax(i: Int, j: Int): Float {
                val s = i / (across - 1f)
                val end = sx + cut.sleeve * dx - dy * cut.cuff * s
                return side * mixed(side * x(edge, i), end, j / (along - 1f))
            }
            fun ay(i: Int, j: Int): Float {
                val s = i / (across - 1f)
                return mixed(y(edge, i, false), sy + cut.sleeve * dy + dx * cut.cuff * s, j / (along - 1f))
            }
            fun cut(isBack: Boolean, other: IntArray?): IntArray {
                val body = if (isBack) backNode else frontNode
                return IntArray(across * along) {
                    val i = it % across
                    val j = it / across
                    when {
                        j == 0 -> body[i * columns + edge]
                        other != null && (i == 0 || i == across - 1) -> other[it]
                        else -> maker.point(ax(i, j), ay(i, j), ARM_AHEAD * j / along + (if (isBack) -1f else 1f) * (0.004f + cut.arm / 2f * sin(i / (across - 1f) * PI.toFloat())))
                    }
                }
            }
            val f = cut(false, null)
            val b = cut(true, f)
            val fx = FloatArray(across * along) { ax(it % across, it / across) }
            val fy = FloatArray(across * along) { ay(it % across, it / across) }
            // Columns run from the shoulder to the underarm. On the right that mirrors the piece
            val fp = maker.panel(across, along, side > 0, fx, fy, f, weight = look::weight, stiff = look::stiffArm)
            val bp = maker.panel(across, along, side < 0, fx, fy, b, weight = look::weight, stiff = look::stiffArm)
            maker.tube(fp, bp) { c, r -> gap(c, r, across) }
            arms += Triple(fp, bp, side)
        }

        val scarf = if (hasScarf) Scarf(maker, cut) else null
        maker.cover(arms.flatMap { (f, b, _) -> (across * 3 until across * along).flatMap { listOf(f.node[it], b.node[it]) } }, front, cut.fabric.thickness + 0.004f, scarf?.over.orEmpty(), 0.022f + cut.swell)

        // From each point to the shoulder above it, along the cloth
        for (panel in listOf(front, back)) for (r in 2 until rows) for (c in 0 until columns) {
            val a = max(abs(c - half), neckAt)
            val to = if (c < half) half - a else half + a
            val i = r * columns + c
            maker.tie(panel.node[i], frontNode[to], hypot(px[i] - px[to], (if (panel === back) y(c, r, true) else y(c, r, false)) - top(to, false)))
        }
        for ((f, b) in arms) for (panel in listOf(f, b)) for (r in 2 until along) for (c in 0 until across) {
            val i = r * across + c
            maker.tie(panel.node[i], panel.node[0], hypot(panel.px[i] - panel.px[0], panel.py[i] - panel.py[0]))
        }

        cloth = maker.make()
        val hangerDrop = cut.shoulderDrop / (cut.shoulder - cut.neck) * cut.hangerWidth
        hanger = Hanger(cloth.count, cut.hangerRadius, cut.hangerWidth, hangerDrop, NECK_M)
        // The seam lies on the arms: the neck of the hanger is above it by the slope up to there
        hanger.place(cloth, 0f, -hangerDrop * cut.neck / cut.hangerWidth + cut.hangerRadius - NECK_M, 0f)
        cloth.hanger = hanger
        form = HangerForm(hanger, cut.hangerWidth, hangerDrop, NECK_M, cut.hangerRadius, isBar = false)
        val near = LinkedHashSet<Int>()
        for (r in 0..armRows / 2 + 2) for (c in 0 until columns) {
            near += frontNode[r * columns + c]
            near += backNode[r * columns + c]
        }
        cloth.nearHanger = near.toIntArray()
        val held = ArrayList<IntArray>()
        for (a in neckAt..half) for (s in intArrayOf(-1, 1)) held += intArrayOf(frontNode[half + s * a], s, a)
        val around = scarf?.around.orEmpty()
        cloth.held = Cloth.Held(
            IntArray(held.size) { held[it][0] } + around.map { it.point }, IntArray(held.size) { held[it][1] } + around.map { it.arm },
            FloatArray(held.size) { (held[it][2] / half.toFloat() * cut.shoulder / cut.hangerWidth).coerceAtMost(1f) } + around.map { it.along },
            FloatArray(held.size) { if (held[it][2] <= neckAt + 1) 0.004f else 0.010f } + around.map { it.slack }
        )

        look.dress(this, front, back, arms, finer)
        if (scarf != null) sheets += scarf.sheet(finer)
    }

    private fun gap(c: Int, r: Int, across: Int) = max(0.002f, cut.arm * sin(c / (across - 1f) * PI.toFloat()) * ramp(0f, 3f, r.toFloat()))

    /** A point of the front, [c] columns from its middle and [r] rows below its neck. */
    fun front(c: Int, r: Int): Int = front[front.columns / 2 + c, r]

    /** Hangs it on a peg. */
    fun hang(x: Float, y: Float, z: Float) = cloth.carry(x - cloth.x[hanger.hook], y - cloth.y[hanger.hook], z - cloth.z[hanger.hook])

    fun follow() {
        for (sheet in sheets) sheet.follow(cloth.x, cloth.y, cloth.z)
        for (trim in trims) trim.follow(cloth, hanger)
    }

    fun drawHanger(on: LifeCanvas) = form.draw(cloth, on)

    fun draw(on: LifeCanvas, withHanger: Boolean = true) {
        if (withHanger) drawHanger(on)
        for (sheet in sheets) sheet.draw(on)
        for (trim in trims) trim.draw(on)
    }

    companion object {
        /** Between two points that are moved. */
        const val SPACING = 0.026f
        const val NECK_M = 0.075f

        /** Arms hang a little before the body. */
        private const val ARM_AHEAD = 0.035f
    }
}

/** How a top is painted and what is sewn on. */
internal abstract class TopLook {
    open fun weight(c: Int, r: Int) = 1f
    open fun stiff(c: Int, r: Int) = 1f
    open fun stiffArm(c: Int, r: Int) = 1f
    abstract fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int)
}

internal object TShirtLook : TopLook() {
    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        fun body(deep: Float) = Art(-cut.chest - 0.01f, -0.01f, 2 * cut.chest + 0.02f, cut.length + 0.03f) { x, y ->
            dye = Dyes.COTTON
            tone = 0f
            // The ribbed band around the neck
            val to = neckline(x, y, cut.neck, deep)
            if (to < 0.02f) {
                height = 0.0016f
                tone = -0.02f + if (((x * 400f).toInt() and 1) == 0) 0.02f else -0.02f
            }
            if (to in 0.019f..0.026f) tone = -0.26f
            // Two rows of stitches above the hem
            val up = cut.length - y
            if (up in 0.022f..0.0265f) tone = -0.10f
            if (up < 0.022f) height = 0.0012f
        }
        top.sheets += Sheet(back, finer, body(cut.neckBack), Dyes.COTTON_IN)
        top.sheets += Sheet(front, finer, body(cut.neckFront), Dyes.COTTON_IN)
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeve(panel, cut) { up -> if (up in 0.02f..0.025f) tone = -0.10f }, Dyes.COTTON_IN)
    }

    private fun sleeve(panel: Panel, cut: TopCut, paint: Spot.(up: Float) -> Unit): Art {
        val left = panel.px.min() - 0.006f
        val top = panel.py.min() - 0.006f
        val drop = cut.sleeveDrop * PI.toFloat() / 180f
        return Art(left, top, panel.px.max() - left + 0.012f, panel.py.max() - top + 0.012f) { x, y ->
            dye = Dyes.COTTON
            paint(cut.sleeve - ((abs(x) - cut.shoulder) * cos(drop) + (y - cut.shoulderDrop) * sin(drop)))
        }
    }
}

/** Meters below the edge of a round neck, or negative beside it. */
internal fun neckline(x: Float, y: Float, half: Float, deep: Float): Float {
    val rx = half
    val e = hypot(x / rx, (y + 0.004f) / (deep + 0.004f))
    return (e - 1f) * minOf(rx, deep + 0.02f)
}

/** A line of stitches [at] from an edge, with the cloth a little pressed beside it. */
internal fun Spot.seam(from: Float, at: Float = 0f, deep: Float = -0.16f) {
    val d = abs(from - at)
    if (d < 0.0024f) tone += deep
    height -= 0.0012f * ridge(from - at, 0.006f)
}

/** Something flat sewn on, like a pocket: inside of its edge by [d] meters. */
internal fun Spot.patch(d: Float, high: Float = 0.003f) {
    if (d > 0f) height += high * ramp(0f, 0.004f, d)
    if (d in -0.003f..0.0005f) tone -= 0.14f
}

internal fun sleeveArt(panel: Panel, cut: TopCut, paint: Spot.(x: Float, y: Float, along: Float, up: Float) -> Unit): Art {
    val left = panel.px.min() - 0.006f
    val top = panel.py.min() - 0.006f
    val drop = cut.sleeveDrop * PI.toFloat() / 180f
    return Art(left, top, panel.px.max() - left + 0.012f, panel.py.max() - top + 0.012f) { x, y ->
        val along = (abs(x) - cut.shoulder) * cos(drop) + (y - cut.shoulderDrop) * sin(drop)
        val across = -(abs(x) - cut.shoulder) * sin(drop) + (y - cut.shoulderDrop) * cos(drop)
        paint(across, along, along, cut.sleeve - along)
    }
}

internal object JacketLook : TopLook() {
    // Two layers of canvas and a facing down the front and in the collar
    override fun stiff(c: Int, r: Int) = if (r < 3 || c in 8..10) 2.5f else 1f

    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        val lid = Art(-cut.chest - 0.01f, -0.01f, 2 * cut.chest + 0.02f, cut.length + 0.03f) { x, y ->
            dye = Dyes.CANVAS
            val a = abs(x)
            // Yoke, side pieces, hem
            seam(y, 0.15f + 0.02f * a / cut.chest)
            seam(cut.length - y, 0.045f)
            // The front is closed by a zip under a flap that is sewn down
            val flap = x - 0.021f
            if (flap < 0f && x > -0.018f) height += 0.0035f
            if (abs(flap) < 0.0028f) tone -= 0.24f
            seam(flap, -0.008f, -0.08f)
            if (abs(x + 0.019f) < 0.002f) tone -= 0.10f
            for (k in 0..4) {
                val dy = y - (0.215f + k * 0.098f)
                val d = hypot(x - 0.001f, dy)
                if (d < 0.0075f) {
                    dye = Dyes.WOOD
                    height += 0.004f
                    tone += 0.05f
                }
            }
            // Pockets with flaps
            val px = a - 0.145f
            val low = pocket(px, y - 0.505f, 0.066f, 0.075f)
            patch(low, 0.004f)
            val lid = pocket(px, y - 0.448f, 0.069f, 0.026f)
            if (lid > -0.002f) {
                height += 0.004f
                patch(lid, 0.003f)
            }
            if (abs(px) < 0.069f && y - 0.448f in 0.026f..0.034f) tone -= 0.20f
            val chest = pocket(a - 0.135f, y - 0.235f, 0.05f, 0.018f)
            patch(chest, 0.004f)
            if (abs(a - 0.135f) < 0.05f && y - 0.235f in 0.018f..0.026f) tone -= 0.18f
        }
        val rear = Art(-cut.chest - 0.01f, -0.01f, 2 * cut.chest + 0.02f, cut.length + 0.03f) { _, y ->
            dye = Dyes.CANVAS
            seam(cut.length - y, 0.045f)
        }
        top.sheets += Sheet(back, finer, rear, Dyes.LINING)
        top.sheets += Sheet(front, finer, lid, Dyes.LINING)
        for ((f, b, _) in arms) for (panel in listOf(b, f)) {
            top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { across, _, along, up ->
                dye = Dyes.CANVAS
                if (along < 0.004f) tone -= 0.14f
                seam(up, 0.055f)
                if (up < 0.055f) height += 0.002f
                if (hypot(across - cut.cuff * 0.6f, up - 0.027f) < 0.0065f) {
                    dye = Dyes.WOOD
                    height += 0.003f
                }
            }, null)
        }
        top.trims += Trim(front, back, finer, Dyes.CANVAS, Dyes.CANVAS_DARK, Trim.FOLDED)
    }

    /** Meters inside of the edge of a box with its middle at 0, 0. */
    private fun pocket(x: Float, y: Float, half: Float, halfHigh: Float) = minOf(half - abs(x), halfHigh - abs(y))
}

private fun Spot.knit(x: Float, y: Float) {
    // Stitches like small Vs in columns
    val column = x / 0.011f
    val at = abs(column - kotlin.math.floor(column) - 0.5f)
    val row = y / 0.010f + at * 1.1f
    val fall = row - kotlin.math.floor(row)
    height += 0.0011f * (1f - 2f * at) + 0.0006f * fall
    tone += 0.05f * (0.5f - at * 2f) + 0.03f * (fall - 0.5f)
}

private fun Spot.ribs(x: Float, wide: Float = 0.012f) {
    val at = abs(x / wide - kotlin.math.floor(x / wide) - 0.5f) * 2f
    height += 0.0030f * (1f - at * at)
    tone += 0.07f * (0.4f - at)
}

internal object SweaterLook : TopLook() {
    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        fun body(isBack: Boolean) = Art(-cut.chest - 0.02f, -0.01f, 2 * cut.chest + 0.04f, cut.length + 0.03f) { x, y ->
            dye = Dyes.WOOL
            val up = cut.length - y
            if (up < 0.055f) ribs(x) else {
                knit(x, y)
                // A band of a Nordic pattern across the chest
                if (!isBack) band(x, y - 0.17f)
            }
            if (up in 0.055f..0.059f) tone -= 0.12f
        }
        top.sheets += Sheet(back, finer, body(true), Dyes.WOOL_IN)
        top.sheets += Sheet(front, finer, body(false), Dyes.WOOL_IN)
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { across, _, along, up ->
            dye = Dyes.WOOL
            if (up < 0.06f) ribs(across) else {
                knit(across, along)
                band(across + 0.02f, along - 0.115f)
            }
            if (up in 0.06f..0.064f) tone -= 0.12f
        }, null)
        val rib = Art(-0.5f, -0.05f, 1f, 0.4f) { x, _ -> dye = Dyes.WOOL; ribs(x) }
        top.trims += Trim(front, back, finer, Dyes.WOOL, Dyes.WOOL_IN, Trim.BAND, rib)
    }

    private fun Spot.band(x: Float, y: Float) {
        fun light() { dye = Dyes.WOOL_LIGHT }
        if (y in 0f..0.012f || y in 0.108f..0.120f) light()
        val p = abs(x / 0.066f - kotlin.math.floor(x / 0.066f) - 0.5f) * 2f
        val zig = 0.036f + 0.036f * p
        if (y in zig..zig + 0.018f) light()
        if (p > 0.80f && y in 0.028f..0.040f) light()
        if (p < 0.20f && y in 0.080f..0.092f) light()
    }
}

internal object RainLook : TopLook() {
    override fun stiff(c: Int, r: Int) = if (r < 3 || c in 8..10) 2f else 1f

    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        val lid = Art(-cut.chest - 0.03f, -0.01f, 2 * cut.chest + 0.06f, cut.length + 0.03f) { x, y ->
            dye = Dyes.OCHRE
            val a = abs(x)
            val flap = x - 0.026f
            if (flap < 0f && x > -0.022f) height += 0.004f
            if (abs(flap) < 0.0030f) tone -= 0.22f
            seam(flap, -0.010f, -0.07f)
            for (k in 0..4) if (hypot(x - 0.002f, y - (0.17f + k * 0.125f)) < 0.0075f) { dye = Dyes.STEEL; height += 0.003f }
            // A cape seam from the neck to the armhole, as on sailors' coats
            seam(y, 0.19f + 0.03f * a / cut.chest, -0.14f)
            val px = a - 0.155f
            val high = minOf(0.075f - abs(px), 0.030f - abs(y - 0.545f))
            if (high > -0.002f) { height += 0.005f; patch(high, 0.004f) }
            if (abs(px) < 0.075f && y - 0.545f in 0.030f..0.040f) tone -= 0.22f
            seam(cut.length - y, 0.03f, -0.10f)
        }
        val rear = Art(-cut.chest - 0.03f, -0.01f, 2 * cut.chest + 0.06f, cut.length + 0.03f) { _, _ -> dye = Dyes.OCHRE }
        top.sheets += Sheet(back, finer, rear, Dyes.OCHRE_IN)
        top.sheets += Sheet(front, finer, lid, Dyes.OCHRE_IN)
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { _, _, along, up ->
            dye = Dyes.OCHRE
            if (along < 0.004f) tone -= 0.12f
            seam(up, 0.035f, -0.12f)
        }, null)
        val hood = Art(-0.5f, -0.05f, 1f, 0.4f) { _, y ->
            dye = Dyes.OCHRE
            if (y in 0.080f..0.086f) tone -= 0.14f
        }
        top.trims += Trim(front, back, finer, Dyes.OCHRE, Dyes.OCHRE_IN, Trim.HOOD, hood)
    }
}

internal object CoatLook : TopLook() {
    private const val BAFFLE = 0.078f

    private fun puff(y: Float): Float {
        val t = y / BAFFLE - kotlin.math.floor(y / BAFFLE)
        return kotlin.math.sqrt(sin(t * PI.toFloat()).coerceAtLeast(0f))
    }

    override fun dress(top: Top3D, front: Panel, back: Panel, arms: List<Triple<Panel, Panel, Int>>, finer: Int) {
        val cut = top.cut
        fun Spot.baffles(x: Float, y: Float) {
            dye = Dyes.DOWN
            val t = y / BAFFLE - kotlin.math.floor(y / BAFFLE)
            val d = minOf(t, 1f - t) * BAFFLE
            if (d < 0.0035f) tone -= 0.13f
            // Small puckers where the thread pulls the filling together
            height += 0.0022f * sin(x * 190f + 3f * sin(y * 30f)) * ramp(0.022f, 0.002f, d)
        }
        val lid = Art(-cut.chest - 0.02f, -0.01f, 2 * cut.chest + 0.04f, cut.length + 0.03f) { x, y ->
            baffles(x, y)
            val zip = abs(x)
            if (zip < 0.013f) {
                height = 0f
                tone = -0.06f
                if (zip < 0.0045f) { dye = Dyes.STEEL; tone = if ((y * 200f).toInt() and 1 == 0) -0.05f else -0.22f }
            }
            val a = abs(x) - 0.165f
            val d = abs(a + (y - 0.53f) * 0.35f)
            if (d < 0.0045f && y in 0.455f..0.605f) { tone -= 0.26f }
        }
        val rear = Art(-cut.chest - 0.02f, -0.01f, 2 * cut.chest + 0.04f, cut.length + 0.03f) { x, y -> baffles(x, y) }
        val body = { x: Float, y: Float -> cut.swell * puff(y) * ramp(0.004f, 0.02f, abs(x)) }
        top.sheets += Sheet(back, finer, rear, Dyes.DOWN_IN, swell = body)
        top.sheets += Sheet(front, finer, lid, Dyes.DOWN_IN, swell = body)
        val drop = cut.sleeveDrop * PI.toFloat() / 180f
        for ((f, b, _) in arms) for (panel in listOf(b, f)) top.sheets += Sheet(panel, finer, sleeveArt(panel, cut) { across, _, along, up ->
            baffles(across, along)
            if (up < 0.03f) { tone = -0.10f; height = 0f; ribs(across, 0.01f) }
        }, null, swell = { x, y ->
            val along = (abs(x) - cut.shoulder) * cos(drop) + (y - cut.shoulderDrop) * sin(drop)
            cut.swell * puff(along) * ramp(0f, 0.25f, along)
        })
        val hood = Art(-0.5f, -0.05f, 1f, 0.4f) { x, y ->
            dye = Dyes.DOWN
            if (y > 0.062f) {
                dye = Dyes.FUR
                val n = sin(x * 260f + 5f * sin(y * 170f)) * sin(y * 330f + 4f * sin(x * 120f))
                tone += 0.10f * n
                height += 0.004f * n
            }
        }
        top.trims += Trim(front, back, finer, Dyes.DOWN, Dyes.DOWN_IN, Trim.FURRED, hood, insideArt = hood)
    }
}

internal object Cuts {
    val SWEATER = TopCut(
        chest = 0.275f, hem = 0.262f, length = 0.66f, shoulder = 0.23f, shoulderDrop = 0.05f, neck = 0.092f, neckFront = 0.075f, neckBack = 0.018f,
        armhole = 0.235f, sleeve = 0.58f, cuff = 0.115f, sleeveDrop = 60f, fabric = Fabric.KNIT, body = 0.022f, arm = 0.045f, waves = 0.006f, hangerWidth = 0.195f, hangerRadius = 0.012f
    )
    val RAIN = TopCut(
        chest = 0.30f, hem = 0.325f, length = 0.80f, shoulder = 0.235f, shoulderDrop = 0.055f, neck = 0.09f, neckFront = 0.10f, neckBack = 0.018f,
        armhole = 0.26f, sleeve = 0.62f, cuff = 0.15f, sleeveDrop = 62f, fabric = Fabric.COATED, body = 0.045f, arm = 0.065f, waves = 0.014f,
        hangerWidth = 0.205f, hangerRadius = 0.016f, isOpen = true
    )
    val COAT = TopCut(
        chest = 0.30f, hem = 0.30f, length = 0.80f, shoulder = 0.235f, shoulderDrop = 0.05f, neck = 0.092f, neckFront = 0.12f, neckBack = 0.018f,
        armhole = 0.265f, sleeve = 0.61f, cuff = 0.135f, sleeveDrop = 62f, fabric = Fabric.DOWN, body = 0.075f, arm = 0.070f, waves = 0.002f, swell = 0.013f,
        hangerWidth = 0.205f, hangerRadius = 0.017f, isOpen = true
    )
    val JACKET = TopCut(
        chest = 0.29f, hem = 0.285f, length = 0.72f, shoulder = 0.235f, shoulderDrop = 0.05f, neck = 0.09f, neckFront = 0.15f, neckBack = 0.018f,
        armhole = 0.25f, sleeve = 0.61f, cuff = 0.13f, sleeveDrop = 62f, fabric = Fabric.CANVAS, waves = 0.004f, body = 0.05f, arm = 0.060f,
        hangerWidth = 0.215f, hangerRadius = 0.017f, isOpen = true
    )

    val TSHIRT = TopCut(
        chest = 0.265f, hem = 0.285f, length = 0.68f, shoulder = 0.225f, shoulderDrop = 0.045f, neck = 0.09f, neckFront = 0.095f, neckBack = 0.022f,
        armhole = 0.22f, sleeve = 0.20f, cuff = 0.175f, sleeveDrop = 38f, fabric = Fabric.JERSEY
    )
}
