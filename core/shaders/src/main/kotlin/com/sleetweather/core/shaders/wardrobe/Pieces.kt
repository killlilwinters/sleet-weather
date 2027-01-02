package com.sleetweather.core.shaders.wardrobe

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One thing of the wardrobe that knows how it lies folded and how it hangs or stands, and every way between. */
internal abstract class Piece {
    /** How wide it lies in the pile, m. */
    abstract val wide: Float

    /** Where it lies: the middle of it, and how high on what is below it. */
    var lieX = 0f
    var lieY = 0f
    var lieZ = 0f

    /** How much lower its weight has to lie than the pile, m, so that it is in the middle of it as one sees it. */
    var low = 0f

    /** Puts it where it is when it is [folded] by that share: 1 lies in the pile, 0 hangs or stands free. */
    abstract fun fold(folded: Float)
}

/** What lays all that is drawn of a garment over its points, in jobs that can be done at the same time. */
internal class Follows(
    /** Those of its sheets, which a GPU does by itself. */
    val sheets: List<() -> Unit>,
    /** And those of its hanger and its collar. */
    val rest: List<() -> Unit>
) {
    fun all() {
        for (job in sheets) job()
        for (job in rest) job()
    }
}

/** A garment of cloth. While it is folded the same cloth is drawn into its form, so it can be picked up at any moment. */
internal class Garment(
    val cloth: Cloth,
    private val folding: Folding,
    private val high: Float,
    override val wide: Float,
    val hangX: Float,
    val hangY: Float,
    val hangZ: Float,
    private val hook: Int,
    /** Where the middle of it is once it is folded. */
    private val middle: Float,
    private val back: Float,
    val follows: Follows,
    val draw: (LifeTarget, Float) -> Unit
) : Piece() {
    /** From the hook to where the pattern has its 0, 0. */
    private val dropX = -cloth.x[hook]
    private val dropY = -cloth.y[hook]
    private val goal = Cloth.Goal(cloth.count)
    private var foldedBy = -1f
    private var atX = 0f
    private var atY = 0f
    private var atZ = 0f

    override fun fold(folded: Float) {
        // On a shelf nothing is behind it
        cloth.back = back - folded
        if (folded <= 0f) {
            cloth.goal = null
            cloth.folding = 0f
            cloth.isHeld = true
            return
        }
        val x = mixed(hangX + dropX, lieX - middle, folded)
        val y = mixed(hangY + dropY, lieY - high / 2f, folded)
        val z = mixed(hangZ, lieZ, folded)
        cloth.goal = goal
        cloth.isHeld = folded < HOLDS_BELOW
        // Nearly hanging it is let go more and more, and the cloth finds its folds by itself
        cloth.folding = ramp(0f, 0.55f, folded)
        if (folded == foldedBy && x == atX && y == atY && z == atZ) return
        foldedBy = folded
        atX = x
        atY = y
        atZ = z
        folding.pose(cloth, goal, folded, x, y, z)
    }

    /** At once, without a way there. */
    fun put() {
        val g = cloth.goal ?: return
        g.x.copyInto(cloth.x)
        g.y.copyInto(cloth.y)
        g.z.copyInto(cloth.z)
        cloth.rest()
    }

    fun hang() = cloth.carry(hangX - cloth.x[hook], hangY - cloth.y[hook], hangZ - cloth.z[hook])

    companion object {
        /** The hanger takes the shoulders when the garment is nearly open. */
        const val HOLDS_BELOW = 0.35f
    }
}

/** Something that keeps its form. */
internal class Stiff(val body: Loose, override val wide: Float, private val lying: FloatArray, val lyingUp: Float) : Piece() {
    private val free = FloatArray(9)
    private var freeX = 0f
    private var freeY = 0f
    private var freeZ = 0f
    private var isTaken = false
    private val way = FloatArray(9)

    /** Where it stands or hangs at first. */
    fun stand(x: Float, y: Float, z: Float, how: FloatArray) {
        freeX = x
        freeY = y
        freeZ = z
        how.copyInto(free)
        body.place(x, y, z, how)
    }

    override fun fold(folded: Float) = fold(folded, 0f)

    /** The same on a [floor], which moves as the card gets taller: what stands on it keeps its place over it. */
    fun fold(folded: Float, floor: Float) {
        body.solid.foldedBy = folded
        if (folded <= 0f) {
            if (isTaken) {
                isTaken = false
                body.isCarried = false
                body.vx = 0f; body.vy = 0f; body.vz = 0f
                body.wx = 0f; body.wy = 0f; body.wz = 0f
            }
            return
        }
        if (!isTaken) {
            // From wherever it has slid to
            isTaken = true
            freeX = body.x
            freeY = body.y - floor
            freeZ = body.z
            body.turn.copyInto(free)
        }
        body.isCarried = true
        turnBetween(free, lying, folded, way)
        // Lifted over the others on its way
        val lift = 0.05f * sin(folded * PI.toFloat())
        body.place(mixed(freeX, lieX, folded), mixed(freeY + floor, lieY, folded) - lift, mixed(freeZ, lieZ + lyingUp, folded) + lift, way)
    }
}

/** A rotation on the shortest way from [a] to [b]. */
internal fun turnBetween(a: FloatArray, b: FloatArray, t: Float, to: FloatArray) {
    // d = b aᵀ turns a into b
    fun dot(r: Int, c: Int) = b[r * 3] * a[c * 3] + b[r * 3 + 1] * a[c * 3 + 1] + b[r * 3 + 2] * a[c * 3 + 2]
    val d0 = dot(0, 0); val d1 = dot(0, 1); val d2 = dot(0, 2)
    val d3 = dot(1, 0); val d4 = dot(1, 1); val d5 = dot(1, 2)
    val d6 = dot(2, 0); val d7 = dot(2, 1); val d8 = dot(2, 2)
    val angle = acos(((d0 + d4 + d8 - 1f) / 2f).coerceIn(-1f, 1f))
    if (angle < 1e-3f) {
        b.copyInto(to)
        return
    }
    var x = d7 - d5
    var y = d2 - d6
    var z = d3 - d1
    var l = sqrt(x * x + y * y + z * z)
    if (l < 1e-3f) {
        // Half a turn: the axis is in what is symmetric of it
        x = sqrt(((d0 + 1f) / 2f).coerceAtLeast(0f))
        y = sqrt(((d4 + 1f) / 2f).coerceAtLeast(0f)) * (if (d1 < 0f) -1f else 1f)
        z = sqrt(((d8 + 1f) / 2f).coerceAtLeast(0f)) * (if (d2 < 0f) -1f else 1f)
        l = sqrt(x * x + y * y + z * z)
    }
    x /= l; y /= l; z /= l
    val c = cos(angle * t)
    val s = sin(angle * t)
    val k = 1f - c
    val m0 = c + x * x * k; val m1 = x * y * k - z * s; val m2 = x * z * k + y * s
    val m3 = y * x * k + z * s; val m4 = c + y * y * k; val m5 = y * z * k - x * s
    val m6 = z * x * k - y * s; val m7 = z * y * k + x * s; val m8 = c + z * z * k
    for (i in 0..2) {
        val p = a[i]
        val q = a[3 + i]
        val r = a[6 + i]
        to[i] = m0 * p + m1 * q + m2 * r
        to[3 + i] = m3 * p + m4 * q + m5 * r
        to[6 + i] = m6 * p + m7 * q + m8 * r
    }
}
