package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyDisc
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.bayer8
import com.sleetweather.core.shaders.wardrobe.Crew
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeFlats
import com.sleetweather.core.shaders.wardrobe.LifeLight
import com.sleetweather.core.shaders.wardrobe.LifeSpace
import com.sleetweather.core.shaders.wardrobe.RoomLight
import com.sleetweather.core.shaders.wardrobe.Smear
import com.sleetweather.core.shaders.wardrobe.each
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Draws a [LivingTree] into cells, with the canvas, the light and the kind of tones of the clothes in What to
 * Wear: every leaf is a small kite, every piece of wood a round rod. What makes a crown of ten thousand of them
 * read at one glance is where they look: a leaf is lit as a part of its tuft and its bough and only a little by
 * itself, so masses are round and dark between each other.
 *
 * The shutter is open for a moment ([Past]), and whatever goes on meanwhile is spread over its way ([Smear]): every leaf
 * by its own, as the simulation has it and not by what the last picture showed. So it is the same at every frame rate,
 * and a tree that stands still has none.
 */
class TreePainter internal constructor(private val tree: LivingTree, private val crew: Crew?, private val space: LifeSpace = LifeSpace(), showAll: Boolean = false) {
    constructor(tree: LivingTree) : this(tree, null)

    private val foliage = tree.foliage
    private val wood = tree.wood
    private val twigs = tree.twigs
    private val canvas = LifeCanvas(crew, space)
    private val known = TreeLeaves(tree, showAll)
    private val woodLayer = WoodLayer(tree, known.around)
    private val meadow = MeadowLayer(tree, known.around)
    internal val drawn get() = known.drawn
    private val leaves = LifeFlats(known.drawn)

    /** What each of them looks like in the light of now. */
    private val sees = FloatArray(known.drawn)
    private val gets = FloatArray(known.drawn)
    private val flecked = FloatArray(known.drawn)
    private val litFrom = FloatArray(known.drawn)
    private val green = FloatArray(known.drawn)
    private val through = FloatArray(known.drawn)
    private val grain = FloatArray(known.drawn)
    private val tones = FloatArray(known.drawn)
    private val tops = ShortArray(known.drawn)
    private val unders = ShortArray(known.drawn)
    private var edition = 0

    private val flurry = FlurryPainter(tree)
    private var clear = IntArray(0)

    /** False for pictures of a single instant, in which nothing is blurred, however quick it is: see [isBlurred]. */
    var isShutterOpen = true
    private var view = TreeView(0f, 0f, 1f)

    /** What the last picture lets through of a light behind it, for [Backlight]. Found only for whoever has asked for it with [seeThrough]. */
    var behind: ThroughCrown? = null
        private set

    private var seenAt = 0L

    fun seeThrough() {
        if (behind == null) behind = ThroughCrown()
    }

    fun seeNothing() {
        behind = null
    }

    /** What of the last picture is brighter than white where a display can show it. */
    val glints: Glints get() = flurry.glints

    /** Words stand in these rectangles of the picture, as left, top, right and bottom in cells: leaves are dark behind them, and no snow is bright. */
    fun keepClear(cells: IntArray) {
        clear = cells
    }

    /** Leaves that get behind a word lose half of their light, over the last cells before it in the steps of the matrix. */
    private fun dim(columns: Int, rows: Int, out: IntArray) {
        for (k in clear.indices step 4) {
            for (r in max(clear[k + 1] - SOFT, 0) until min(clear[k + 3] + SOFT, rows)) for (c in max(clear[k] - SOFT, 0) until min(clear[k + 2] + SOFT, columns)) {
                val argb = out[r * columns + c]
                if (argb ushr 24 != 255) continue
                val off = max(max(clear[k] - c, c - clear[k + 2] + 1), max(clear[k + 1] - r, r - clear[k + 3] + 1))
                if (off > 0 && off > bayer8(c, r) * (SOFT + 1)) continue
                out[r * columns + c] = (0xFF000000.toInt()) or ((argb shr 1) and 0x7F7F7F)
            }
        }
    }

    /**
     * [columns] x [rows] cells of [cellDp] each into [out], 0 where the glass is seen. [fine] samples to a cell.
     */
    fun paint(view: TreeView, columns: Int, rows: Int, cellDp: Float, fine: Int, light: RoomLight, out: IntArray, snowLight: SnowLight = SnowLight.DAY, low: Float = 0f) {
        this.view = view
        val room = known.lamp(light, low)
        if (known.edition != edition) findLooks(room)
        canvas.size(columns, rows, fine)
        canvas.begin(1f / (cellDp * TreeView.DP), view.footX / cellDp, view.footY / cellDp, 0f)
        known.findMiddles()
        crew.each(PARTS, layPart)
        if (foliage.leaves > 0f) canvas.draw(leaves)
        woodLayer.draw(canvas, view, cellDp)
        meadow.draw(canvas, view, cellDp)
        canvas.finish(room, out, if (isShutterOpen) LONGEST_WAY * view.scale * TreeView.DP else 0f)
        behind?.find(canvas, leaves.takeIf { foliage.leaves > 0f }, grain, woodLayer, columns, rows, fine, fine / (cellDp * TreeView.DP), cellDp, isShutterOpen, tree.secondsSince(seenAt))
        seenAt = tree.steps
        if (isShutterOpen) meadow.fly(view, cellDp, space.smear, room, out) else meadow.flySharp(view, cellDp, canvas, columns, rows, room, out)
        dim(columns, rows, out)
        flurry.paint(view, columns, rows, cellDp, snowLight, clear, out, isShutterOpen)
    }

    private fun findLooks(room: LifeLight) {
        edition = known.edition
        val look = TreeLeaves.Look()
        for (t in 0 until twigs.count) {
            var k = known.first[t]
            for (i in t * twigs.each until (t + 1) * twigs.each) if (known.hung[i]) {
                known.look(t, i, room, look)
                sees[k] = look.sees
                gets[k] = look.gets
                flecked[k] = look.flecked
                litFrom[k] = look.litFrom
                green[k] = look.green
                through[k] = look.through
                grain[k] = look.grain
                tones[k] = look.tone
                tops[k] = look.top.toShort()
                unders[k++] = look.under.toShort()
            }
        }
    }

    private val layPart: (Int) -> Unit = { part -> lay(twigs.count * part / PARTS, twigs.count * (part + 1) / PARTS) }

    private fun lay(from: Int, until: Int) {
        if (foliage.leaves <= 0f) return
        val all = leaves
        val past = twigs.past
        val was = past.all
        val n = past.stride
        val s = view.scale * TreeView.DP
        val isDeep = known.isDeep
        val own = if (isDeep) OWN_LIT else OWN
        val hung = known.hung
        val hasShade = known.shade != null
        val tuftX = known.tuftX
        val tuftY = known.tuftY
        val tuftZ = known.tuftZ
        val boughX = known.boughX
        val boughY = known.boughY
        val boughZ = known.boughZ
        for (t in from until until) {
            val u = wood.twigTuft[t]
            val b = wood.twigBough[t]
            val dx = twigs.dirX[t]
            val dy = twigs.dirY[t]
            val dz = twigs.dirZ[t]
            val speed = twigs.air[t]
            val o = past.oldest + t
            val m = past.middle + t
            // How the twig has gone, turned, trailed and closed in the later half of the time the shutter was open, and before
            val goX = twigs.x[t] - was[m]
            val goY = twigs.y[t] - was[m + n]
            val turnX = dx - was[m + 3 * n]
            val turnY = dy - was[m + 4 * n]
            val beforeX = was[m] - was[o]
            val beforeY = was[m + n] - was[o + n]
            val beforeTurnX = was[m + 3 * n] - was[o + 3 * n]
            val beforeTurnY = was[m + 4 * n] - was[o + 4 * n]
            val per = if (speed < 0.01f) 0f else 1f / speed
            val ax = twigs.airX[t] * per
            val ay = twigs.airY[t] * per
            val az = twigs.airZ[t] * per
            val hard = min(speed / Twigs.TURNED_AT, 1f)
            val lies = 2.4f * hard * sqrt(hard)
            val closes = twigs.closes[t]
            val trailsX = twigs.trailsX[t]
            val trailsY = twigs.trailsY[t]
            val trailsZ = twigs.trailsZ[t]
            val goTrailsX = trailsX - was[m + 6 * n]
            val goTrailsY = trailsY - was[m + 7 * n]
            val opens = closes - was[m + 8 * n]
            val beforeTrailsX = was[m + 6 * n] - was[o + 6 * n]
            val beforeTrailsY = was[m + 7 * n] - was[o + 7 * n]
            val beforeOpens = was[m + 8 * n] - was[o + 8 * n]
            val turns = min(0.03f + 0.30f * hard * hard, 0.55f)
            val shivers = if (speed < Twigs.STILL) (if (tree.wind.isKnown) Twigs.BREATHES else 0f) else min(0.10f + speed * 0.03f, 0.34f)
            var k = known.first[t]
            for (i in t * twigs.each until (t + 1) * twigs.each) {
                if (!hung[i]) continue
                val l = twigs.at[i] * wood.twigLength[t]
                val trail = twigs.steady[i]
                val px = twigs.x[t] + dx * l + twigs.besideX[i] * closes + trailsX * trail
                val py = twigs.y[t] + dy * l + twigs.besideY[i] * closes + trailsY * trail
                val pz = twigs.z[t] + dz * l + twigs.besideZ[i] * closes + trailsZ * trail
                // Along the leaf
                var gx = dx * 0.6f + twigs.lookX[i] + ax * lies
                var gy = dy * 0.6f + twigs.lookY[i] - 0.25f + ay * lies
                var gz = dz * 0.6f + twigs.lookZ[i] + az * lies
                val gl = 1f / sqrt(gx * gx + gy * gy + gz * gz + 1e-6f)
                gx *= gl
                gy *= gl
                gz *= gl
                // The mass it is a part of
                val tx = px - tuftX[u]
                val ty = (py - tuftY[u]) * 1.25f + 0.1f
                val tz = pz - tuftZ[u]
                val bx = px - boughX[b]
                val by = py - boughY[b] + 0.2f
                val bz = pz - boughZ[b]
                val tl = OF_TUFT / sqrt(tx * tx + ty * ty + tz * tz + 0.12f)
                val bl = (1f - OF_TUFT) / sqrt(bx * bx + by * by + bz * bz + 0.12f)
                var nx = tx * tl + bx * bl + px * 0.02f + twigs.lookX[i] * own
                var ny = ty * tl + by * bl + (py - 9f) * 0.012f + twigs.lookY[i] * own
                var nz = tz * tl + bz * bl + pz * 0.02f + 0.1f + twigs.lookZ[i] * own
                val nl = 1f / sqrt(nx * nx + ny * ny + nz * nz + 1e-6f)
                nx *= nl
                ny *= nl
                nz *= nl
                // A shivering leaf shows now one side and now the other, and now its edge
                val flap = Twigs.flap(twigs.phase(t, i))
                val isLively = twigs.steady[i] < shivers
                val turned = turns * (if (isLively) 0.55f + 0.6f * flap else 0.8f)
                val isUnder = twigs.steady[i] * 7.3f % 1f < turned && speed > 1f
                val lively = if (isLively && flap > 0.72f) 1f else 0f
                val tone = if (!isDeep) {
                    // Dim inside the crown and under a tuft, whatever shades it there. Neighbors differ by a tone at most
                    val inX = px / 7.2f
                    val inY = (py - 9.4f) / 7.6f
                    val inZ = pz / 7.2f
                    val open = smoothstep(0.35f, 1.0f, sqrt(inX * inX + inY * inY + inZ * inZ)) * 0.5f + smoothstep(-0.8f, 0.6f, py - tuftY[u]) * 0.5f
                    (open * 6.4f - 1.1f + grain[k] + lively).toInt().coerceIn(0, Foliage.TONES - 1)
                } else (tones[k] + lively).toInt()
                val sun = mix(sees[k], flecked[k], hard)
                all.sun[k] = sun
                all.sky[k] = if (hasShade) SHADED + (1.1f - SHADED) * sees[k] else 1f
                val isLit = !isUnder && gets[k] * hard > litFrom[k]
                all.through[k] = if (isLit) through[k] else -1f
                val look = tone + if (isUnder) unders[k].toInt() else if (isLit) TreeLeaves.LIT else if (green[k] < TreeLeaves.NEVER) TreeLeaves.greenAt(green[k], sun) else tops[k].toInt()
                val near = TreeView.near(pz)
                val half = twigs.long[i] * 0.5f * foliage.long(tree.days.falls[i] < foliage.stays) * near * s
                // Shorter where it points at the viewer, and never quite gone
                var sx = gx
                var sy = -gy
                val sl = sqrt(sx * sx + sy * sy)
                if (sl < 0.35f) {
                    val more = 0.35f / max(sl, 1e-3f)
                    sx *= more
                    sy *= more
                }
                val wide = half * (0.62f - 0.14f * hard) * if (isLively) 0.75f + 0.25f * flap else 1f
                val cx = px * near * s
                val cy = (TreeView.EYE * (near - 1f) - py * near) * s
                val cz = TreeView.deep(pz) * s + TreeView.OFF_THE_GLASS
                all.x[k] = cx
                all.y[k] = cy
                all.z[k] = cz
                all.longX[k] = sx * half
                all.longY[k] = sy * half
                all.wide[k] = wide
                all.nx[k] = nx
                all.ny[k] = -ny
                all.nz[k] = nz
                all.dye[k] = Foliage.COLORS[look]
                all.tone[k] = Foliage.LIGHTER[look]
                val leafX = (goX + turnX * l + goTrailsX * trail + twigs.besideX[i] * opens) * near * s
                val leafBeforeX = (beforeX + beforeTurnX * l + beforeTrailsX * trail + twigs.besideX[i] * beforeOpens) * near * s
                val leafBeforeY = -(beforeY + beforeTurnY * l + beforeTrailsY * trail + twigs.besideY[i] * beforeOpens) * near * s
                val leafY = -(goY + turnY * l + goTrailsY * trail + twigs.besideY[i] * opens) * near * s
                val w = k * 4
                all.ways[w] = leafX
                all.ways[w + 1] = leafY
                all.ways[w + 2] = leafBeforeX
                all.ways[w + 3] = leafBeforeY
                k++
            }
        }
    }

    companion object {
        /**
         * Only fine cells are blurred, up to 1.5x. Coarse ones have softened the picture already, and a blur on top of that
         * leaves nothing of the leaves.
         */
        fun isBlurred(cellPx: Float): Boolean = cellPx <= BLURRED_TO_PX

        private const val BLURRED_TO_PX = 3f

        /** 0..1: how low the sun of a scene is, 1 at the horizon. Its light comes in flatter then. A moon always stands high, as the whole night is seen by it. */
        fun low(scene: WeatherSceneState): Float = if (SkyDisc.isMoon(scene)) 0f else 1f - smoothstep(4f, 32f, scene.solarElevationDeg)

        /** How much a leaf looks where it likes. */
        internal const val OWN = 0.12f

        /** The same where the crown's shade makes its masses: then each leaf may be one of its own. */
        internal const val OWN_LIT = 0.28f

        /** What is left of the light from everywhere where no sky is seen. */
        internal const val SHADED = 0.22f

        /** And how much more as a part of its tuft than of its bough. */
        internal const val OF_TUFT = 0.66f
        internal const val PARTS = 8

        /** Where the lamp is with the sun at the horizon, and in how many steps it gets there. */
        internal const val LOW_X = -0.80f
        internal const val LOW_Y = -0.20f
        internal const val LOW_Z = 0.56f
        internal const val HEIGHTS = 4

        /** How much of the sun comes through a leaf that faces it. */
        internal const val THROUGH = 1.15f

        /** From how much hard light on a light leaf shines, and by how much the last one needs more: under clouds none does. */
        internal const val LIT_FROM = 0.25f
        internal const val LIT_OVER = 0.3f

        /** How much of the sun each leaf has all of or nothing, and not as much as its neighbors. */
        internal const val FLECKS = 0.35f

        /** Nothing is drawn out by more than this, m: a leaf that crosses the card in a blink would be too faint to be seen. */
        internal const val LONGEST_WAY = 1.3f

        /** Cells around a word in which leaves get dark. */
        internal const val SOFT = 3
    }
}
