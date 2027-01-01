package com.sleetweather.core.shaders

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsContext
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.unit.IntSize
import com.sleetweather.core.shaders.windtree.BackLightSource
import com.sleetweather.core.shaders.windtree.Backlight
import kotlin.math.ceil

/**
 * [Backlight] for the GPU, one pixel to a cell: change one and you change the other. It reads the tree and what that lets
 * through from one picture, each below the other, and has the disc where it is in this very frame.
 */
internal const val TREE_BACKLIGHT_AGSL = """
uniform shader uAll;     // the tree, then red, green and gap, then blue, wood and sparkles
uniform float uSide;
uniform float3 uDisc;    // where it is and how large, in cells
uniform float4 uLight;   // how strong, how soft, how hazy and how wide
uniform float4 uColor;   // of the light, and how much of the color of things is seen in it
uniform float3 uSizes;   // how far a rim looks, and how large a sparkle and its rays are, in cells
uniform float4 uWords[${TreeBacklight.MOST_WORDS}];
uniform float uBehindWords;
uniform float uBright;   // the brightest of a sparkle; 1 is white
uniform float uHasTree;  // 0 where a title hides the tree, and only the light in the air is seen

float ramp(float from, float to, float x) {
    float t = clamp((x - from) / (to - from), 0.0, 1.0);
    return t * t * (3.0 - 2.0 * t);
}
float bayer2(float2 a) { a = mod(floor(a), 2.0); return fract(a.x * 0.5 + a.y * 0.75); }
float bayer8(float2 p) { return bayer2(p) + 0.25 * bayer2(0.5 * p) + 0.0625 * bayer2(0.25 * p); }
bool isOut(float2 p) { return p.x < 0.0 || p.y < 0.0 || p.x >= uSide || p.y >= uSide; }
float3 one(float2 p) { return float3(uAll.eval(float2(p.x, p.y + uSide)).rgb); }
float3 two(float2 p) { return float3(uAll.eval(float2(p.x, p.y + 2.0 * uSide)).rgb); }
float dither(float much, float tones, float grain) { return floor(much * tones + grain) / tones; }

// Less light behind words, over the last cells before them
float quiet(float2 cell) {
    float least = 1.0;
    for (int k = 0; k < ${TreeBacklight.MOST_WORDS}; k++) {
        float4 w = uWords[k];
        float2 away = max(w.xy - cell, cell - w.zw + 1.0);
        float off = max(away.x, away.y);
        if (off < ${Backlight.WORDS_SOFT}) least = min(least, mix(uBehindWords, 1.0, clamp(off / ${Backlight.WORDS_SOFT}, 0.0, 1.0)));
    }
    return least;
}

// The side of round wood that looks to the disc is bright
float rim(float2 p, float2 to, float d) {
    float most = 0.0;
    float sum = 0.0;
    float even = ramp(1.2, 0.3, d);
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        if (x == 0 && y == 0) continue;
        float2 way = float2(float(x), float(y));
        float2 q = p + way * uSizes.x;
        if (isOut(q)) continue;
        float3 t = one(q);
        float open = t.z + 0.3 * t.y;
        float faces = dot(way, to) * (x != 0 && y != 0 ? 0.7071 : 1.0);
        sum += open;
        most = max(most, open * mix(max(faces, 0.0), 1.0, even * 0.6));
    }
    return ${Backlight.RIM} * most * ramp(0.85, 0.4, sum / 8.0);
}

// How much of the disc is seen along the way to it. What is nearer than the disc's edge only, so from there back to here
float shafts(float2 p, float2 to, float d, float grain) {
    float sum = 0.0;
    for (int n = 0; n < ${Backlight.STEPS}; n++) {
        float part = (float(${Backlight.STEPS - 1} - n) + grain) / ${Backlight.STEPS}.0;
        float from = d * (1.0 - part);
        if (from > ${Backlight.DISC_TO}) break;
        float2 q = p + to * part;
        float open = 1.0;
        if (!isOut(q)) {
            float3 t = one(floor(q) + 0.5);
            open = t.z + 0.35 * t.y;
        }
        sum += ramp(${Backlight.DISC_TO}, 0.75, from) * open;
    }
    return ${Backlight.SHAFTS} * sum / ${Backlight.STEPS}.0 * exp(-d / 2.6) * min(d + ${Backlight.CORE}, 1.0);
}

float pin(float2 p) {
    if (isOut(p)) return 0.0;
    float here = two(p).z;
    return here <= 0.0 ? 0.0 : here * ramp(1.12, 0.8, distance(uDisc.xy, p) / uDisc.z);
}

// A gap in front of the disc shines, and four short rays go out from it
float sparkle(float2 p) {
    float best = 0.0;
    for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) {
        float2 off = abs(float2(float(x), float(y)));
        if (max(off.x, off.y) > uSizes.y || off.x + off.y > uSizes.y + 1.0) continue;
        best = max(best, pin(p + float2(float(x), float(y))));
    }
    for (int n = 1; n <= ${TreeBacklight.LONGEST_RAY}; n++) {
        float k = float(n);
        if (k > floor(uSizes.z) + 1.0) break;
        float falls = 0.85 * (1.0 - k / (uSizes.z + 2.0));
        float most = max(max(pin(p - float2(k, 0.0)), pin(p + float2(k, 0.0))), max(pin(p - float2(0.0, k)), pin(p + float2(0.0, k))));
        best = max(best, most * falls * ramp(0.1, 0.9, most));
    }
    return best;
}

half4 main(float2 at) {
    float2 cell = floor(at);
    float2 p = cell + 0.5;
    half4 tree = uHasTree > 0.0 ? uAll.eval(p) : half4(0.0);
    float2 to = uDisc.xy - p;
    float d = length(to) / uDisc.z;
    if (d >= ${Backlight.REACH}) return tree;
    float grain = bayer8(cell);
    float quiets = quiet(cell);
    float fades = ramp(${Backlight.REACH}, ${Backlight.REACH * 0.6f}, d);
    float a = float(tree.a);
    float3 rgb = float3(0.0);
    float3 first = uHasTree > 0.0 ? one(p) : float3(0.0, 0.0, 1.0);
    float gap = first.z;
    // Nothing of this is for the empty glass, which is half of the card
    if (a > 0.0 || gap < 1.0) {
        // Light is added as light: the square of what is in a picture
        if (a > 0.0) rgb = float3(tree.rgb) / a;
        rgb *= rgb;
        float e = d / uLight.w;

        // The eye goes by the light: what is thick gets dark around it
        float blinds = uLight.x * quiets * exp(-e * e / 6.0) * fades;
        float keeps = 1.0 - ${Backlight.DARKENS} * blinds;
        rgb *= keeps;
        // A shade that the lamp of the room throws on the glass is gone where light comes from behind it
        if (a < 1.0) a *= 1.0 - min(blinds * 1.2, 1.0);

        // A torn leaf may fly where nothing else is
        if (gap < 1.0 || a > 0.5) {
            float3 second = two(p);
            float wood = second.y;
            float3 passes = float3(first.xy, second.x);
            passes = mix(float3(dot(passes, float3(0.3, 0.6, 0.1))), passes, uColor.w);
            float3 light = passes * ${Backlight.LEAF};
            if (wood > 0.3) light += rim(p, to / (d * uDisc.z + 0.01), d) * wood;
            if (a > 0.5 && gap > 0.5) {
                // Something thin that flies by with nothing behind it: a leaf shines in its own color, a flake is white
                light += ${Backlight.FLIES} * gap * rgb / keeps / (max(rgb.r, max(rgb.g, rgb.b)) / keeps + 0.04);
            }
            float falls = (mix(0.72, 0.52, uLight.y) * exp(-e * e / mix(2.4, 4.5, uLight.y)) + 0.42 * exp(-e / 2.3)) * fades;
            light *= uLight.x * falls * quiets * uColor.rgb;
            float much = dot(light, float3(0.3, 0.6, 0.1));
            if (much > 0.0) {
                // In a few tones, from nothing on, so that no cell ever starts to shine at once
                float tone = dither(sqrt(much), ${Backlight.TONES}, grain);
                rgb += light * (tone * tone / much);
                a = max(a, min((1.0 - gap - wood) * 1.4, 1.0) * min(tone * 2.5, 1.0));
            }
        }
    }

    // Light in the air and sparkles lie over everything
    float most = uLight.x * uLight.z * fades * quiets;
    // Far from the disc even an open way would not make a tone of it, so nobody looks along it
    float could = most * ${Backlight.SHAFTS} * (${Backlight.DISC_TO} / d + ${1f / Backlight.STEPS}) * exp(-d / 2.6);
    float veil = could * ${Backlight.VEIL_TONES * Backlight.FAINT} + grain < 1.0 ? 0.0 : min(shafts(p, to, d, grain) * most, 0.6);
    veil = dither(veil, veil * ${Backlight.VEIL_TONES} < 1.0 ? ${Backlight.VEIL_TONES * Backlight.FAINT} : ${Backlight.VEIL_TONES}, grain);
    float shines = 0.0;
    if (uHasTree > 0.0 && uLight.y < 1.0 && d < 1.25) {
        shines = floor(min(sparkle(p) * uLight.x * (1.0 - uLight.y) * quiets, 1.0) * 4.0 + grain * 0.8) / 4.0;
    }
    float hides = 1.0 - (1.0 - veil) * (1.0 - shines);
    float3 air = float3(min(sqrt(uColor.r), 1.0), sqrt(uColor.g) * 1.06, sqrt(uColor.b));
    float3 spark = mix(air, float3(1.0), float3(0.8, 0.8, 0.7)) * (1.0 + (uBright - 1.0) * shines * shines);
    return half4(half3(min(sqrt(rgb), float3(1.0)) * a * (1.0 - hides) + air * veil * (1.0 - shines) + spark * shines), half(1.0 - (1.0 - a) * (1.0 - hides)));
}
"""

/** Becomes the brightest that [lights] has for a tree, and says which one that is. Null if there is none. */
internal fun BackLightSource.take(lights: SkyLights): SkyLights.Light? {
    none()
    if (lights.revision < 0) return null
    // A flash in the clouds outshines whatever else is up there
    val flash = lights.lightning.level
    if (flash > 0f && flash >= lights.discShare) {
        flash(minOf(flash, 1f))
        return lights.lightning
    }
    if (lights.discShare <= 0f) return null
    if (lights.discIsSun) sun(lights.discShare, lights.warmth, lights.cover) else moon(lights.discShare, lights.moonShare, lights.cover)
    return lights.disc
}

/** The light behind one card in this frame: what it is like, and where it is in cells from the corner of the tree's picture. */
internal class LightBehindTree {
    val source = BackLightSource()
    var x = 0f
        private set
    var y = 0f
        private set
    var radius = 1f
        private set

    /** Its brightness as a display shows it, more than 1 only in HDR. */
    var level = 0f
        private set

    /** Looks at the sky of [backdrop] from a picture with its corner at [origin] of the window. Read while drawing, so a light that changes has the card drawn anew. */
    fun look(backdrop: LiquidGlassBackdropState, origin: Offset, cellPx: Float) {
        val lights = backdrop.lights
        val light = source.take(lights) ?: return
        level = light.level
        x = (light.x * backdrop.blurScaleX * SKY_BLUR_W - origin.x) / cellPx
        y = (light.y * backdrop.blurScaleY * SKY_BLUR_H - origin.y) / cellPx
        // The disc that is seen is a little smaller than its edge, which is soft
        radius = (if (light === lights.lightning) maxOf(light.radius, SkyDisc.RADIUS) else light.radius * SEEN).coerceAtLeast(0.001f) * backdrop.blurScaleY * SKY_BLUR_H / cellPx
    }

    /** In radii, from a picture of [side] cells. Far away if there is no light. */
    fun away(side: Int): Float = if (source.level <= 0f) Float.MAX_VALUE else Backlight.away(x, y, radius, side.toFloat(), side.toFloat())

    private companion object {
        const val SEEN = 0.93f
    }
}

/** Draws a tree with a light behind it, in the frame in which its card is drawn. Nothing of it exists on the GPU until there is one. */
internal class TreeBacklight(private val graphics: GraphicsContext) : RememberObserver {
    private val layers = arrayOfNulls<GraphicsLayer>(2)
    private val enlarged = Array(2) { UpscaleEffectCache() }
    private val words = FloatArray(MOST_WORDS * 4)

    /** Words stand in these rectangles of the picture, as left, top, right and bottom in cells. */
    fun keepClear(cells: FloatArray) {
        words.fill(-FAR)
        cells.copyInto(words, 0, 0, minOf(cells.size, words.size))
    }

    /**
     * The [columns] x [rows] cells of [picture] that the card shows. [hasTree] is false for what is in the air alone, behind a title.
     * [behindWords] is how much light is left there, and [bright] the brightest of a sparkle, encoded.
     */
    fun draw(scope: DrawScope, picture: TreePicture, light: LightBehindTree, columns: Int, rows: Int, density: Float, hasTree: Boolean, behindWords: Float, bright: Float) {
        Program.tell(picture.bitmap, picture.side, light.x, light.y, light.radius, light.source, picture.cellPx / density, words, behindWords, bright, hasTree)
        record(scope, if (hasTree) 0 else 1, picture.cellPx, columns, rows)
    }

    private fun record(scope: DrawScope, which: Int, cell: Float, columns: Int, rows: Int) = with(scope) {
        val layer = layers[which] ?: graphics.createGraphicsLayer().apply { clip = true }.also { layers[which] = it }
        layer.renderEffect = enlarged[which].getOrCreate(Program.upscale, cell, columns.toFloat(), rows.toFloat())
        layer.record(this, layoutDirection, IntSize(ceil(columns * cell).toInt(), ceil(rows * cell).toInt())) {
            drawRect(Program.brush, Offset.Zero, Size(columns.toFloat(), rows.toFloat()))
        }
        drawLayer(layer)
    }

    /** Has the renderer make its programs, and draws nothing that is seen. */
    fun rehearse(scope: DrawScope) {
        val nothing = Bitmap.createBitmap(1, 3, Bitmap.Config.ARGB_8888)
        words.fill(-FAR)
        Program.tell(nothing, 1, 0f, 0f, 1f, BackLightSource(), 1f, words, 1f, 1f, hasTree = true)
        record(scope, 0, 1f, REHEARSED, REHEARSED)
    }

    override fun onRemembered() = Unit
    override fun onAbandoned() = Unit
    override fun onForgotten() {
        for (k in layers.indices) {
            layers[k]?.let(graphics::releaseGraphicsLayer)
            layers[k] = null
        }
    }

    /** Compiled once for all cards. For the main thread. */
    private object Program {
        val shader: RuntimeShader by lazy(LazyThreadSafetyMode.NONE) { shader() }
        val brush by lazy(LazyThreadSafetyMode.NONE) { ShaderBrush(shader) }
        val upscale by lazy(LazyThreadSafetyMode.NONE) { RuntimeShader(NEAREST_UPSCALE_AGSL) }

        fun tell(of: Bitmap, side: Int, x: Float, y: Float, radius: Float, source: BackLightSource, cellDp: Float, words: FloatArray, behindWords: Float, bright: Float, hasTree: Boolean) =
            tell(shader, of, side, x, y, radius, source, cellDp, words, behindWords, bright, hasTree)
    }

    internal companion object {
        const val MOST_WORDS = 5
        const val LONGEST_RAY = 12
        private const val FAR = 1e5f
        private const val REHEARSED = 4

        fun shader() = hdrAwareShader(TREE_BACKLIGHT_AGSL, rawInputs = setOf("uAll"))

        fun tell(
            shader: RuntimeShader, of: Bitmap, side: Int, x: Float, y: Float, radius: Float, source: BackLightSource, cellDp: Float,
            words: FloatArray, behindWords: Float, bright: Float, hasTree: Boolean
        ) = with(shader) {
            // A shader keeps the texture it first saw, so each picture needs a small object of its own. Numbers, not colors
            setInputBuffer("uAll", BitmapShader(of, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { filterMode = BitmapShader.FILTER_MODE_NEAREST })
            setFloatUniform("uSide", side.toFloat())
            setFloatUniform("uDisc", x, y, radius)
            setFloatUniform("uLight", source.level, source.soft, source.hazy, source.wide)
            setFloatUniform("uColor", source.red, source.green, source.blue, source.colors)
            setFloatUniform("uSizes", Backlight.rimCells(cellDp).toFloat(), Backlight.dotCells(cellDp).toFloat(), Backlight.RAY_DP / cellDp)
            setFloatUniform("uWords", words)
            setFloatUniform("uBehindWords", behindWords)
            setFloatUniform("uBright", bright)
            setFloatUniform("uHasTree", if (hasTree) 1f else 0f)
        }
    }
}

/**
 * Compiles the shader of a light behind [TreeInCard] without anything to be seen of it. Where a page has such a card, lay
 * this into the first frame, as [WaterRehearsal].
 */
@Composable
fun TreeRehearsal(modifier: Modifier = Modifier) {
    val graphics = LocalGraphicsContext.current
    val light = remember(graphics) { TreeBacklight(graphics) }
    Spacer(modifier.drawBehind { light.rehearse(this) })
}
