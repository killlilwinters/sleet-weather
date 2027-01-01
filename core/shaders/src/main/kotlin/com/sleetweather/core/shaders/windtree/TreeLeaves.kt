package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.LifeLight
import com.sleetweather.core.shaders.wardrobe.RoomLight
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * What is known of the leaves of a [LivingTree] before any wind: which of them are drawn, and what each looks like in
 * the light of an hour. All of it stays until the sun has moved on, so [TreePainter] and [GpuTreePainter] both ask here,
 * and only the motion is left for each picture.
 */
internal class TreeLeaves(private val tree: LivingTree, showAll: Boolean = false) {
    private val foliage = tree.foliage
    private val twigs = tree.twigs
    private val days = tree.days

    /** A bare tree has no layers of leaves, and no shade between them. */
    private val layers = if (foliage.leaves > 0f && (tree.crown.each > Crown.FIRST_LEAVES || tree.crown.shading.isNotEmpty())) CrownLayers(tree) else null
    val shade = if (layers != null && tree.crown.shading.isNotEmpty()) CrownShade(tree, layers) else null

    /** The shade for what is no leaf: wood and grass. */
    val around = shade.takeIf { Shading.SKY in tree.crown.shading }

    /** The leaves that are drawn: all that hang, or only those that are ever seen. */
    val hung = (if (showAll) null else layers?.hidden()).let { hides -> BooleanArray(twigs.leaves) { days.falls[it] < foliage.leaves && hides?.get(it) != true } }
    val drawn = hung.count { it }

    /** How many are drawn before those of each twig. */
    val first = IntArray(twigs.count + 1).also { all -> for (t in 0 until twigs.count) all[t + 1] = all[t] + (0 until twigs.each).count { hung[t * twigs.each + it] } }

    /** True where the crown's own shade makes its masses, and not how deep a leaf is in it. */
    val isDeep = Shading.SUN in tree.crown.shading || Shading.SKY in tree.crown.shading

    /** Another number for each light. */
    var edition = 0
        private set

    /** The lamp of a picture in this [light], with the sun as [low] as that, 0..1. The lower it is, the flatter its light comes in, always from the left, as everywhere in the app. */
    fun lamp(light: RoomLight, low: Float): LifeLight {
        val room = lampAt(light, low)
        val before = shade?.edition
        shade?.light(room.x, -room.y, room.z)
        if (edition == 0 || shade?.edition != before) edition++
        return room
    }

    private fun lampAt(light: RoomLight, low: Float): LifeLight {
        if (tree.crown.shading.isEmpty() || low <= 0f) return LifeLight(light.red, light.green, light.blue, light.key)
        val t = (low * TreePainter.HEIGHTS).roundToInt() / TreePainter.HEIGHTS.toFloat()
        val x = mix(LifeCanvas.LIGHT_X, TreePainter.LOW_X, t)
        val y = mix(LifeCanvas.LIGHT_Y, TreePainter.LOW_Y, t)
        val z = mix(LifeCanvas.LIGHT_Z, TreePainter.LOW_Z, t)
        val l = 1f / sqrt(x * x + y * y + z * z)
        return LifeLight(light.red, light.green, light.blue, light.key, x = x * l, y = y * l, z = z * l)
    }

    /**
     * What a leaf looks like in this light, for as long as it lasts. Found by [look]. How much of it is seen goes by
     * how hard the air pulls at its twig, 0..1: in a calm a leaf has the light of the sky that it sees, and the harder it
     * blows, the more it has of the sun's own. The look was approved like that.
     */
    class Look {
        /** 0..1: how much of the sky it sees, how much of the sun gets to it, and the same with some leaves all in it or not at all. */
        var sees = 1f
        var gets = 1f
        var flecked = 1f

        /** How much light shines through it from behind, once what it gets times the pull of the air is more than [litFrom]. */
        var through = -1f
        var litFrom = NEVER

        /** Its color from above and from below in its darkest tone, as a place among [Foliage.COLORS]. */
        var top = 0
        var under = 0

        /** For one in the green of summer: its lot among those greens in no sun, or [NEVER]. What is in the sun is yellower, see [greenAt]. */
        var green = NEVER

        /** In how many of these tones it hangs still: one more as it flaps. Not for a crown without shade. */
        var tone = 0f
        var grain = 0f
    }

    fun look(t: Int, i: Int, room: LifeLight, to: Look) {
        val lot = twigs.lot[i]
        to.grain = (lot * 2654435 ushr 7 and 255) / 230f
        to.tone = 2.3f + to.grain * 2.2f
        val kind = (lot * 40503 ushr 4 and 1023) / 1024f
        val turning = days.turns[i]
        val greening = days.greens[i]
        val isStaying = days.falls[i] < foliage.stays
        to.sees = 1f
        to.gets = 1f
        to.flecked = 1f
        to.through = -1f
        to.litFrom = NEVER
        to.green = NEVER
        if (shade != null) {
            val gets = if (Shading.SUN in tree.crown.shading) shade.sun[i] else 1f
            val fleck = (lot * 7561 ushr 3 and 1023) / 1024f
            to.sees = if (Shading.SKY in tree.crown.shading) shade.sky[i] else 1f
            to.gets = gets
            to.flecked = mix(gets, if (gets > fleck) 1f else 0f, TreePainter.FLECKS)
            if (foliage.isGreen(turning, greening, isStaying)) {
                // How it hangs, and not how it is turned now: or a whole tree would change color in a gust
                to.through = if (Shading.THROUGH in tree.crown.shading) behind(i, room) else -1f
                if (to.through >= 0f) to.litFrom = TreePainter.LIT_FROM + TreePainter.LIT_OVER * fleck
                // What is young is at the outside, and yellower. In the shade is the blue of the sky
                if (Shading.TINTS in tree.crown.shading) to.green = kind * 0.5f + (tree.wood.twigTuft[t] * 5077 % 1021) / 1021f * 0.3f + 0.3f * twigs.at[i] - 0.05f
            }
        }
        to.top = foliage.topAt(kind, turning, greening, isStaying, 0)
        to.under = foliage.underAt(turning, greening, isStaying, 0)
    }

    /** How much light shines through a leaf if the sun gets there, or below 0 if its lit side is the one that is seen. */
    private fun behind(i: Int, room: LifeLight): Float {
        // Where its flat side looks: across the way it points
        val a = (twigs.lot[i] * 9973 ushr 5 and 1023) / 1024f * 6.2832f
        val up = 0.25f + 0.55f * twigs.steady[i]
        val out = sqrt(1f - up * up)
        val toEye = out * sin(a)
        val toSun = (out * cos(a) * room.x - up * room.y + toEye * room.z)
        return if (toEye * toSun < 0f) TreePainter.THROUGH * (0.35f + 0.65f * abs(toSun)) else -1f
    }

    // The middles of tufts and boughs, for where their leaves look
    private val wood = tree.wood
    val tuftX = FloatArray(wood.tufts + 1)
    val tuftY = FloatArray(wood.tufts + 1)
    val tuftZ = FloatArray(wood.tufts + 1)
    private val tuftOf = FloatArray(wood.tufts + 1)
    val boughX = FloatArray(wood.boughs + 1)
    val boughY = FloatArray(wood.boughs + 1)
    val boughZ = FloatArray(wood.boughs + 1)
    private val boughOf = FloatArray(wood.boughs + 1)
    private val middles = arrayOf(tuftX, tuftY, tuftZ, tuftOf, boughX, boughY, boughZ, boughOf)

    /** Finds the middle of each tuft and each bough as they are now. */
    fun findMiddles() {
        for (sums in middles) sums.fill(0f)
        for (t in 0 until twigs.count) {
            val l = wood.twigLength[t] * 0.6f
            val x = twigs.x[t] + twigs.dirX[t] * l
            val y = twigs.y[t] + twigs.dirY[t] * l
            val z = twigs.z[t] + twigs.dirZ[t] * l
            val u = wood.twigTuft[t]
            val b = wood.twigBough[t]
            tuftX[u] += x
            tuftY[u] += y
            tuftZ[u] += z
            tuftOf[u]++
            boughX[b] += x
            boughY[b] += y
            boughZ[b] += z
            boughOf[b]++
        }
        for (u in tuftOf.indices) if (tuftOf[u] > 0f) {
            tuftX[u] /= tuftOf[u]
            tuftY[u] /= tuftOf[u]
            tuftZ[u] /= tuftOf[u]
        }
        for (b in boughOf.indices) if (boughOf[b] > 0f) {
            boughX[b] /= boughOf[b]
            boughY[b] /= boughOf[b]
            boughZ[b] /= boughOf[b]
        }
    }

    companion object {
        /** More than any light and any lot. */
        const val NEVER = 9f

        /** Which green a leaf has in so much [sun], as a place among [Foliage.COLORS]. */
        fun greenAt(green: Float, sun: Float): Int = (green + SUNNY * (sun - 0.5f)).let { if (it < COOL_TO) COOL else if (it < PLAIN_TO) PLAIN else WARM }

        const val SUNNY = 0.25f
        const val COOL_TO = 0.27f
        const val PLAIN_TO = 0.66f
        const val COOL = 2 * Foliage.TONES
        const val PLAIN = 0
        const val WARM = 3 * Foliage.TONES
        const val LIT = Foliage.LIT_AT * Foliage.TONES
    }
}
