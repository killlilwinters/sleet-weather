package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.model.WeatherSceneState
import com.sleetweather.core.shaders.SkyDisc
import com.sleetweather.core.shaders.SkyLights
import com.sleetweather.core.shaders.SkyMath.mix
import com.sleetweather.core.shaders.SkyMath.smoothstep
import com.sleetweather.core.shaders.bayer8
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The sun or moon behind a card with a tree in it: how strong it is there and of what color. Where it is changes with every frame of a scroll. */
class BackLightSource(
    /** 0..1: how much light comes from it. */
    val level: Float,
    /** Its color, as light. */
    internal val red: Float,
    internal val green: Float,
    internal val blue: Float,
    /** 0..1: how much of the color of things an eye sees in it. By moonlight hardly any. */
    internal val colors: Float,
    /** 0..1: clouds before it make it a soft patch, without sparkles. */
    internal val soft: Float,
    /** How much of its light is seen in the air, as shafts between the leaves. */
    internal val hazy: Float,
    /** How far from the disc leaves still shine, as a share of how far they do in the sun. */
    internal val wide: Float
) {
    companion object {
        fun of(scene: WeatherSceneState): BackLightSource? {
            if (!SkyDisc.isShown(scene)) return null
            val disc = SkyDisc.of(scene)
            val open = 1f - 0.6f * scene.cloudCover
            val soft = smoothstep(0.25f, 0.6f, scene.cloudCover)
            if (!disc.isSun) return BackLightSource(disc.light * open * SkyLights.moonShare(scene.moonPhase) * MOON, 0.70f, 0.85f, 1f, 0.35f, soft, 0.45f, 0.62f)
            val low = smoothstep(0.24f, 0.42f, disc.y)
            return BackLightSource(disc.light * open, mix(1f, 1.25f, low), mix(0.93f, 0.56f, low), mix(0.70f, 0.16f, low), 1f, soft, mix(0.75f, 1f, low), mix(HIGH_REACHES, 1f, low))
        }

        private const val MOON = 0.42f

        /** On a phone a high sun stands behind the header and not behind a card: its light has to come down from there. */
        private const val HIGH_REACHES = 1.9f
    }
}

/**
 * Lets a light behind a card shine through its tree. What the tree lets through is a picture of its own ([ThroughCrown]),
 * and the light is put in only here, where the card is drawn: so it stands exactly where the sun or moon is in that very
 * frame, however fast the page scrolls, and a tree that stands still is lit as well as one that moves.
 *
 *  - Leaves shine with what comes through all of them that are in the way, the more the nearer the disc is.
 *  - Near the disc, whatever is thick gets darker than it was, as the eye goes by the light. Wood is a dark shape with a bright rim.
 *  - A small gap in front of the disc is a sparkle.
 *  - Shafts of light come through the gaps, away from the disc.
 */
class Backlight {
    private var columns = 0
    private var rows = 0

    /** What lies over the glass: red, green and blue that are in already, and how much of the glass is hidden, four numbers for each cell. */
    var over = FloatArray(0)
        private set

    /**
     * Lights the picture [tree] by a disc at ([discX], [discY]), [radius] in size, all in cells from the corner of the picture.
     * False, and nothing done, where no light gets to it: then the picture is shown as it is.
     */
    fun light(tree: IntArray, through: ThroughCrown, source: BackLightSource?, discX: Float, discY: Float, radius: Float, cellDp: Float, clear: IntArray): Boolean {
        columns = through.columns
        rows = through.rows
        if (source == null || source.level <= 0f) return false
        val away = hypot(max(max(-discX, discX - columns), 0f), max(max(-discY, discY - rows), 0f)) / radius
        if (away > REACH) return false
        if (over.size < columns * rows * 4) over = FloatArray(columns * rows * 4)
        IntStream.range(0, rows).parallel().forEach { r -> for (c in 0 until columns) cell(tree, through, source, discX, discY, radius, cellDp, clear, c, r) }
        return true
    }

    /** One cell. Everything in here is what a shader does for a cell, and needs no other cell's result. */
    private fun cell(tree: IntArray, t: ThroughCrown, s: BackLightSource, discX: Float, discY: Float, radius: Float, cellDp: Float, clear: IntArray, c: Int, r: Int) {
        val at = r * columns + c
        val argb = tree[at]
        var a = (argb ushr 24) / 255f
        val dx = discX - c - 0.5f
        val dy = discY - r - 0.5f
        val d = hypot(dx, dy) / radius
        val grain = bayer8(c, r)
        val quiet = quiet(c, r, clear)
        // Light is added as light: the square of what is in a picture
        var red = (argb ushr 16 and 255) / 255f
        var green = (argb ushr 8 and 255) / 255f
        var blue = (argb and 255) / 255f
        red *= red
        green *= green
        blue *= blue

        val fades = smoothstep(REACH, REACH * 0.6f, d)
        val e = d / s.wide
        val falls = (mix(0.72f, 0.52f, s.soft) * exp(-e * e / mix(2.4f, 4.5f, s.soft)) + 0.42f * exp(-e / 2.3f)) * fades
        val w = s.level * falls * quiet
        val gap = t.gap[at]
        val solid = t.solid[at]
        val passR = tinted(t.red[at], t.green[at], t.blue[at], t.red[at], s.colors)
        val passG = tinted(t.red[at], t.green[at], t.blue[at], t.green[at], s.colors)
        val passB = tinted(t.red[at], t.green[at], t.blue[at], t.blue[at], s.colors)

        // The eye goes by the light: what is thick gets dark around it
        val blinds = s.level * quiet * exp(-e * e / 6f) * fades
        val keeps = 1f - DARKENS * blinds
        red *= keeps
        green *= keeps
        blue *= keeps
        // A shade that the lamp of the room throws on the glass is gone where light comes from behind it
        if (a < 1f) a *= 1f - min(blinds * 1.2f, 1f)

        var lr = passR * LEAF
        var lg = passG * LEAF
        var lb = passB * LEAF
        if (solid > 0.3f) {
            // The rim of round wood takes the light of whatever is beside it
            val rim = rim(t, c, r, max(1, (RIM_DP / cellDp + 0.5f).toInt()), dx / (d * radius + 0.01f), dy / (d * radius + 0.01f), d) * solid
            lr += rim
            lg += rim
            lb += rim
        }
        if (a > 0.5f && gap > 0.5f) {
            // Something thin that flies by with nothing behind it: a leaf shines in its own color, a flake is white
            val most = max(red, max(green, blue)) / keeps + 0.04f
            val thin = FLIES * gap
            lr += thin * red / keeps / most
            lg += thin * green / keeps / most
            lb += thin * blue / keeps / most
        }
        lr *= w * s.red
        lg *= w * s.green
        lb *= w * s.blue
        val much = lr * 0.3f + lg * 0.6f + lb * 0.1f
        if (much > 0f) {
            // In a few tones, from nothing on, so that no cell ever starts to shine at once
            val tone = floor(sqrt(much) * TONES + grain) / TONES
            val per = tone * tone / much
            red += lr * per
            green += lg * per
            blue += lb * per
            // What is less than half covered is glass in the picture, and shines all the same
            a = max(a, min((1f - gap - solid) * 1.4f, 1f) * min(tone * 2.5f, 1f))
        }

        // Light in the air and sparkles lie over everything, as a share of their color and never brighter than white
        val shaft = shafts(t, c, r, dx, dy, d, radius, grain) * s.level * s.hazy * fades * quiet
        val spark = if (s.soft < 1f && d < 1.25f) sparkle(t, c, r, discX, discY, radius, cellDp) * s.level * (1f - s.soft) * quiet else 0f
        val veil = floor(min(shaft, 0.6f) * VEIL_TONES + grain) / VEIL_TONES
        val shines = floor(min(spark, 1f) * 4f + grain * 0.8f) / 4f
        val hides = 1f - (1f - veil) * (1f - shines)
        // The air has the light's own color, a sparkle is nearly white
        val vr = min(sqrt(s.red), 1f)
        val vg = sqrt(s.green) * 1.06f
        val vb = sqrt(s.blue)
        val o = at * 4
        over[o] = min(sqrt(red), 1f) * a * (1f - hides) + vr * veil * (1f - shines) + mix(vr, 1f, 0.8f) * shines
        over[o + 1] = min(sqrt(green), 1f) * a * (1f - hides) + vg * veil * (1f - shines) + mix(vg, 1f, 0.8f) * shines
        over[o + 2] = min(sqrt(blue), 1f) * a * (1f - hides) + vb * veil * (1f - shines) + mix(vb, 1f, 0.7f) * shines
        over[o + 3] = 1f - (1f - a) * (1f - hides)
    }

    private fun tinted(r: Float, g: Float, b: Float, own: Float, colors: Float) = if (colors >= 1f) own else mix(r * 0.3f + g * 0.6f + b * 0.1f, own, colors)

    /** The side of round wood that looks to the disc is bright, and right before the disc both are. What is thin has light around it, but no lit side of its own. */
    private fun rim(t: ThroughCrown, c: Int, r: Int, reach: Int, toX: Float, toY: Float, d: Float): Float {
        var most = 0f
        var sum = 0f
        val even = smoothstep(1.2f, 0.3f, d)
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val x = c + dx * reach
            val y = r + dy * reach
            if (x !in 0 until columns || y !in 0 until rows) continue
            val i = y * columns + x
            val open = t.gap[i] + 0.3f * t.green[i]
            val faces = (dx * toX + dy * toY) * if (dx != 0 && dy != 0) 0.7071f else 1f
            sum += open
            most = max(most, open * mix(max(faces, 0f), 1f, even * 0.6f))
        }
        return RIM * most * smoothstep(0.85f, 0.4f, sum / 8f)
    }

    /** How much of the disc is seen along the way to it: each gap in front of it throws its light outwards. */
    private fun shafts(t: ThroughCrown, c: Int, r: Int, dx: Float, dy: Float, d: Float, radius: Float, grain: Float): Float {
        var sum = 0f
        // From here to the far side of the disc's middle, which is where all of it comes from
        for (k in 0 until STEPS) {
            val part = (k + grain) / STEPS
            val from = d * (1f - part)
            if (from > DISC_TO) continue
            val x = (c + 0.5f + dx * part).toInt()
            val y = (r + 0.5f + dy * part).toInt()
            val bright = smoothstep(DISC_TO, 0.75f, from)
            // Above the card, or beside it, is the open sky
            val open = if (x !in 0 until columns || y !in 0 until rows) 1f else { val i = y * columns + x; t.gap[i] + 0.35f * t.green[i] }
            sum += bright * open
        }
        // Less, the further it has come
        return SHAFTS * sum / STEPS * exp(-d / 2.6f) * min(d + 0.35f, 1f)
    }

    /** A gap in front of the disc shines, and four short rays go out from it. */
    private fun sparkle(t: ThroughCrown, c: Int, r: Int, discX: Float, discY: Float, radius: Float, cellDp: Float): Float {
        fun at(x: Int, y: Int): Float {
            if (x !in 0 until columns || y !in 0 until rows) return 0f
            val pin = t.pin[y * columns + x]
            return if (pin <= 0f) 0f else pin * smoothstep(1.12f, 0.8f, hypot(discX - x - 0.5f, discY - y - 0.5f) / radius)
        }
        val reach = RAY_DP / cellDp
        val dot = max(0, (DOT_DP / cellDp).toInt() / 2)
        var best = 0f
        for (y in -dot..dot) for (x in -dot..dot) if (abs(x) + abs(y) <= dot + 1) best = max(best, at(c + x, r + y))
        for (k in 1..reach.toInt() + 1) {
            val falls = 0.85f * (1f - k / (reach + 2f))
            val pin = max(max(at(c - k, r), at(c + k, r)), max(at(c, r - k), at(c, r + k)))
            // Only a wide gap has long rays
            best = max(best, pin * falls * smoothstep(0.1f, 0.9f, pin))
        }
        return best
    }

    /** Less light behind words, over the last cells before them in the steps of the matrix. */
    private fun quiet(c: Int, r: Int, clear: IntArray): Float {
        var least = 1f
        for (k in clear.indices step 4) {
            val off = max(max(clear[k] - c, c - clear[k + 2] + 1), max(clear[k + 1] - r, r - clear[k + 3] + 1))
            if (off < WORDS_SOFT) least = min(least, mix(BEHIND_WORDS, 1f, (off / WORDS_SOFT).coerceIn(0f, 1f)))
        }
        return least
    }

    companion object {
        /** In radii of the disc: further away than this it changes nothing. */
        const val REACH = 7f

        /** How much brighter than white glass a single leaf is right before the disc. */
        private const val LEAF = 1.6f
        private const val FLIES = 1.1f
        private const val RIM = 0.9f
        private const val RIM_DP = 1.3f

        /** So much of what things had of the room's light is gone right before the disc. */
        private const val DARKENS = 0.82f
        private const val TONES = 11f
        private const val VEIL_TONES = 16f
        private const val STEPS = 24
        private const val DISC_TO = 1.15f
        private const val SHAFTS = 0.8f
        private const val RAY_DP = 4f
        private const val DOT_DP = 2.2f
        private const val BEHIND_WORDS = 0.35f
        private const val WORDS_SOFT = 6f
    }
}
