package com.sleetweather.core.shaders.windtree

import com.sleetweather.core.shaders.wardrobe.Dye
import com.sleetweather.core.shaders.wardrobe.LifeCanvas
import com.sleetweather.core.shaders.wardrobe.Smear

/**
 * The programs of [GpuTreePainter]. They do what [TreePainter] does with [LifeCanvas], [Smear] and [FlurryPainter], stage by
 * stage, in the same order and with their numbers: change one and you change the other.
 *
 * Leaves and wood are drawn with a depth buffer, each sample with the parts of its light. All that follows is small
 * compute work on that: mean depths, shade and cells, and for fine cells the smear. A cell is an 0xAARRGGBB number, as in
 * Kotlin. What lands in a cell from elsewhere is added up in whole numbers, so the order makes no difference.
 */
internal object TreeShaders {
    private const val HEAD = """#version 310 es
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp usampler2D;
precision highp image2D;
precision highp uimage2D;
"""

    /** Where the depth buffer has a place that is so near, in meters of the canvas. 0 of the buffer is nothing at all, which is the glass. */
    private const val DEPTH = """
const float DEEPEST = 0.25;
const float DEPTHS = 1.25;
float deep(float z) { return (z + DEEPEST) / DEPTHS * 2.0 - 1.0; }
"""
    private const val READ_DEPTH = """
uniform sampler2D uDepth;
bool isThere(ivec2 p) { return texelFetch(uDepth, p, 0).r > 0.0; }
float near(ivec2 p) {
    float d = texelFetch(uDepth, p, 0).r;
    return d > 0.0 ? d * 1.25 - 0.25 : 0.0;
}
"""
    private const val GRAIN = """
uniform sampler2D uGrains;
float grainAt(ivec2 p) { return texelFetch(uGrains, p & 7, 0).r; }
"""

    /** The parts of the light on a sample, its dye, how much of the lamp it gets and how much it covers, and the way it has come, in cells. */
    private fun outputs(hasWays: Boolean) = """
layout(location = 0) out vec4 oLight;
layout(location = 1) out vec4 oKind;
${if (hasWays) "layout(location = 2) out vec4 oWay;" else ""}
"""

    const val LEAF_NUMBERS = 20

    /** Numbers that [lay] writes down for each leaf: its light, where it is and which way its tip points, then how wide it is, how near, of which dye and how thick, and the way it has come. */
    fun laidNumbers(hasWays: Boolean) = if (hasWays) 16 else 12

    /** Hangs each leaf at its twig as [TreePainter] does. Once for a leaf, and not for each of its corners. */
    fun lay(hasWays: Boolean) = HEAD + DEPTH + """
layout(local_size_x = 64) in;
layout(std430, binding = 0) readonly buffer Leaves { vec4 leaves[]; };
layout(std430, binding = 1) writeonly buffer Laid { vec4 laid[]; };
uniform int uCount;
uniform sampler2D uTwigs;
uniform sampler2D uDyes;
uniform vec4 uCanvas;  // m of the canvas to a meter, samples to one of those, and where the foot is, in samples
uniform vec3 uLamp;
uniform vec2 uBright;  // the light from everywhere and the lamp
uniform vec2 uBreath;  // how long leaves have turned in a calm, and how many of them do
uniform float uWayCells;
vec4 twig(int t, int row) { return texelFetch(uTwigs, ivec2(t, row), 0); }
void main() {
    int leaf = int(gl_GlobalInvocationID.x);
    if (leaf >= uCount) return;
    vec4 aHangs = leaves[leaf * 5];      // how far along its twig, m, and how far beside it
    vec4 aLooks = leaves[leaf * 5 + 1];  // where it points, and how steady it is
    vec4 aMoves = leaves[leaf * 5 + 2];  // half of its length, its phase and pace, and what shines through it
    vec4 aTakes = leaves[leaf * 5 + 3];  // how much of the sky it sees and of the sun it gets, from which pull of the air on light shines through, and its green
    vec4 aColors = leaves[leaf * 5 + 4]; // from above, from below, in which tone, and its twig
    int t = int(aColors.w);
    vec4 stands = twig(t, 0);
    vec4 points = twig(t, 1);
    vec4 trails = twig(t, 2);
    vec3 air = twig(t, 3).xyz;
    vec3 tuft = twig(t, 4).xyz;
    vec3 bough = twig(t, 5).xyz;
    float speed = stands.w;
    vec3 d = points.xyz;
    float closes = points.w;
    float steady = aLooks.w;
    float hard = min(speed / ${Twigs.TURNED_AT}, 1.0);
    float lies = 2.4 * hard * sqrt(hard);
    float turns = min(0.03 + 0.30 * hard * hard, 0.55);
    bool isStill = speed < ${Twigs.STILL};
    float shivers = isStill ? uBreath.y : min(0.10 + speed * 0.03, 0.34);
    vec3 p = stands.xyz + d * aHangs.x + aHangs.yzw * closes + trails.xyz * steady;
    vec3 g = d * 0.6 + aLooks.xyz + air * lies;
    g.y -= 0.25;
    g /= sqrt(dot(g, g) + 1e-6);
    // The mass it is a part of
    vec3 a = p - tuft;
    a.y = a.y * 1.25 + 0.1;
    vec3 b = p - bough;
    b.y += 0.2;
    vec3 n = a * (${TreePainter.OF_TUFT} / sqrt(dot(a, a) + 0.12)) + b * (${1f - TreePainter.OF_TUFT} / sqrt(dot(b, b) + 0.12));
    n += vec3(p.x * 0.02, (p.y - 9.0) * 0.012, p.z * 0.02 + 0.1) + aLooks.xyz * ${TreePainter.OWN_LIT};
    n /= sqrt(dot(n, n) + 1e-6);
    n.y = -n.y;
    // A shivering leaf shows now one side and now the other, and now its edge
    float turn = abs(2.0 * fract(aMoves.y + aMoves.z * (trails.w + (isStill && steady < ${Twigs.BREATHES} ? uBreath.x : 0.0))) - 1.0);
    float flap = turn * turn * (3.0 - 2.0 * turn);
    bool isLively = steady < shivers;
    float turned = turns * (isLively ? 0.55 + 0.6 * flap : 0.8);
    bool isUnder = fract(steady * 7.3) < turned && speed > 1.0;
    float sun = mix(aTakes.x, aTakes.y, hard);
    bool isLit = !isUnder && hard > aTakes.z;
    float through = isLit ? aMoves.w : -1.0;
    float green = aTakes.w + ${TreeLeaves.SUNNY} * (sun - 0.5);
    int look = isUnder ? int(aColors.y) : isLit ? ${TreeLeaves.LIT} : aTakes.w >= ${TreeLeaves.NEVER} ? int(aColors.x)
        : green < ${TreeLeaves.COOL_TO} ? ${TreeLeaves.COOL} : green < ${TreeLeaves.PLAIN_TO} ? ${TreeLeaves.PLAIN} : ${TreeLeaves.WARM};
    look += int(aColors.z) + (isLively && flap > 0.72 ? 1 : 0);
    float sky = ${TreePainter.SHADED} + (1.1 - ${TreePainter.SHADED}) * aTakes.x;
    int dye = int(texelFetch(uDyes, ivec2(look / ${Foliage.TONES}, 0), 0).r);
    float wrap = texelFetch(uDyes, ivec2(0, dye), 0).a;
    float sheen = texelFetch(uDyes, ivec2(1, dye), 0).a;
    float falls = through >= 0.0 ? through : max(0.0, (dot(n, uLamp) + wrap) / (1.0 + wrap));
    float away = 1.0 - max(0.0, n.z);
    vec4 light = vec4(uBright.x * (0.62 - 0.38 * n.y) * sky, uBright.y * sun * falls, sheen * away * away * sky,
        (float(look % ${Foliage.TONES}) - ${(Foliage.TONES - 1) / 2f}) * 0.055);
    float close = ${TreeView.AWAY} / (${TreeView.AWAY} - p.z);
    float s = uCanvas.x;
    float half0 = aMoves.x * close * s;
    // Shorter where it points at the viewer, and never quite gone
    vec2 along = vec2(g.x, -g.y);
    float flat0 = length(along);
    if (flat0 < 0.35) along *= 0.35 / max(flat0, 1e-3);
    float wide = half0 * (0.62 - 0.14 * hard) * (isLively ? 0.75 + 0.25 * flap : 1.0);
    vec2 tip = along * half0 * uCanvas.y;
    vec2 at = vec2(p.x * close, ${TreeView.EYE} * (close - 1.0) - p.y * close) * s * uCanvas.y + uCanvas.zw;
    leaf *= ${laidNumbers(hasWays) / 4};
    laid[leaf] = light;
    laid[leaf + 1] = vec4(at, tip);
    laid[leaf + 2] = vec4(wide * uCanvas.y / max(length(tip), 1e-6), deep((p.z - (${TreeView.DEEPEST})) * ${TreeView.FLAT} * s + ${TreeView.OFF_THE_GLASS}), float(dye) / 255.0,
        (${ThroughCrown.LEAST} + ${ThroughCrown.OVER} * fract(aColors.z) * 2.0) * ${ThroughCrown.DENSE});
${if (hasWays) """
    vec4 went = twig(t, 6);
    vec4 before = twig(t, 7);
    vec4 trailed = twig(t, 8);
    vec4 trailedBefore = twig(t, 9);
    vec2 now = went.xy + went.zw * aHangs.x + trailed.xy * steady + aHangs.yz * trailed.z;
    vec2 then = before.xy + before.zw * aHangs.x + trailedBefore.xy * steady + aHangs.yz * trailedBefore.z;
    laid[leaf + 3] = vec4(now.x, -now.y, then.x, -then.y) * close * s * uWayCells;
""" else ""}
}
"""

    /** A leaf where [lay] has put it. */
    fun leafVertex(hasWays: Boolean) = HEAD + """
layout(location = 0) in vec4 aLight;
layout(location = 1) in vec4 aAt;
layout(location = 2) in vec4 aIs;
layout(location = 3) in vec4 aWay;
uniform vec2 uSize;
flat out vec4 vLight;
flat out float vDye;
${if (hasWays) "flat out vec4 vWay;" else ""}
void main() {
    vec2 tip = aAt.zw;
    vec2 side = vec2(-tip.y, tip.x) * aIs.x;
    vec2 corner = gl_VertexID == 0 ? tip : gl_VertexID == 1 ? side : gl_VertexID == 2 ? -side : -tip;
    gl_Position = vec4((aAt.xy + corner * 1.0002) / uSize * 2.0 - 1.0, aIs.y, 1.0);
    vLight = aLight;
    vDye = aIs.z;
    ${if (hasWays) "vWay = aWay;" else ""}
}
"""

    fun leafFragment(hasWays: Boolean) = HEAD + outputs(hasWays) + """
flat in vec4 vLight;
flat in float vDye;
${if (hasWays) "flat in vec4 vWay;" else ""}
void main() {
    oLight = vLight;
    oKind = vec4(vDye, 1.0, 1.0, 1.0);
    ${if (hasWays) "oWay = vWay;" else ""}
}
"""

    fun meshVertex(hasWays: Boolean) = HEAD + DEPTH + """
layout(location = 0) in float aX;
layout(location = 1) in float aY;
layout(location = 2) in float aZ;
layout(location = 3) in float aNx;
layout(location = 4) in float aNy;
layout(location = 5) in float aNz;
layout(location = 6) in float aU;
layout(location = 7) in float aV;
layout(location = 8) in vec4 aWay;
layout(location = 9) in vec2 aGets;
uniform vec4 uCanvas;
uniform vec2 uSize;
uniform float uWayCells;
out vec3 vAt;
out vec3 vNormal;
out vec2 vPattern;
out vec2 vGets;
${if (hasWays) "out vec4 vWay;" else ""}
void main() {
    vAt = vec3(aX, aY, aZ);
    vNormal = vec3(aNx, aNy, aNz);
    vPattern = vec2(aU, aV);
    vGets = aGets;
    ${if (hasWays) "vWay = aWay * uWayCells;" else ""}
    gl_Position = vec4((vAt.xy * uCanvas.y + uCanvas.zw) / uSize * 2.0 - 1.0, deep(aZ), 1.0);
}
"""

    fun meshFragment(hasWays: Boolean) = HEAD + GRAIN + outputs(hasWays) + """
in vec3 vAt;
in vec3 vNormal;
in vec2 vPattern;
in vec2 vGets;
${if (hasWays) "in vec4 vWay;" else ""}
uniform sampler2D uArt;
uniform sampler2D uDyes;
uniform vec3 uArtFrom; // its corner, m, and dots to a meter
uniform vec3 uLamp;
uniform vec2 uBright;
uniform vec3 uShows;   // how much a twig covers, which share of the cells it is in, and samples to a cell
void main() {
    vec3 e1 = dFdx(vAt);
    vec3 e2 = dFdy(vAt);
    vec2 d1 = dFdx(vPattern);
    vec2 d2 = dFdy(vPattern);
    if (uShows.y < 1.0 && grainAt(ivec2(gl_FragCoord.xy) / int(uShows.z)) >= uShows.y) discard;
    vec4 art = texelFetch(uArt, clamp(ivec2((vPattern - uArtFrom.xy) * uArtFrom.z + 1.0), ivec2(0), textureSize(uArt, 0) - 1), 0);
    vec3 n = gl_FrontFacing ? vNormal : -vNormal;
    float det = d1.x * d2.y - d2.x * d1.y;
    if (art.zw != vec2(0.0) && det != 0.0) {
        // Along the pattern, for what stands out of the wood
        n -= ((e1 * d2.y - e2 * d1.y) * art.z + (e2 * d1.x - e1 * d2.x) * art.w) / det;
    }
    n /= sqrt(dot(n, n) + 1e-12);
    int dye = int(art.x);
    float wrap = texelFetch(uDyes, ivec2(0, dye), 0).a;
    float sheen = texelFetch(uDyes, ivec2(1, dye), 0).a;
    float away = 1.0 - max(0.0, n.z);
    oLight = vec4(uBright.x * (0.62 - 0.38 * n.y) * vGets.y, uBright.y * max(0.0, (dot(n, uLamp) + wrap) / (1.0 + wrap)), sheen * away * away, art.y);
    oKind = vec4(art.x / 255.0, vGets.x, uShows.x, 1.0);
    ${if (hasWays) "oWay = vWay;" else ""}
}
"""

    /** A leaf in the way of a light behind the tree, now or where it was while the shutter was open. All of them are added up. */
    fun leafBeforeVertex(hasWays: Boolean) = HEAD + """
layout(location = 1) in vec4 aAt;
layout(location = 2) in vec4 aIs;
layout(location = 3) in vec4 aWay;
uniform vec2 uSize;
uniform vec2 uBack;
uniform float uShare;
uniform sampler2D uDyes;
flat out vec4 vTakes;
void main() {
    vec2 tip = aAt.zw;
    vec2 side = vec2(-tip.y, tip.x) * aIs.x;
    vec2 corner = gl_VertexID == 0 ? tip : gl_VertexID == 1 ? side : gl_VertexID == 2 ? -side : -tip;
    vec2 at = aAt.xy + corner * 1.0002;
    // What is blurred has one sample to a cell
    ${if (hasWays) "at -= aWay.xy * uBack.x + aWay.zw * uBack.y;" else ""}
    gl_Position = vec4(at / uSize * 2.0 - 1.0, 0.0, 1.0);
    vec3 takes = texelFetch(uDyes, ivec2(${Dye.TONES}, int(aIs.z * 255.0 + 0.5)), 0).rgb;
    vTakes = vec4(takes, ${ThroughCrown.ONCE}) * (aIs.w * uShare);
}
"""
    const val LEAF_BEFORE = HEAD + """
flat in vec4 vTakes;
layout(location = 0) out vec4 oTakes;
layout(location = 1) out vec4 oWood;
void main() {
    oTakes = vTakes;
    oWood = vec4(0.0);
}
"""

    /** The same for wood, snow and grass. */
    fun meshBeforeVertex(hasWays: Boolean) = HEAD + """
layout(location = 0) in float aX;
layout(location = 1) in float aY;
layout(location = 8) in vec4 aWay;
uniform vec4 uCanvas;
uniform vec2 uSize;
uniform vec2 uBack;
void main() {
    vec2 at = vec2(aX, aY)${if (hasWays) " - aWay.xy * uBack.x - aWay.zw * uBack.y" else ""};
    gl_Position = vec4((at * uCanvas.y + uCanvas.zw) / uSize * 2.0 - 1.0, 0.0, 1.0);
}
"""
    const val MESH_BEFORE = HEAD + """
uniform vec4 uTakes;
uniform float uWood;
layout(location = 0) out vec4 oTakes;
layout(location = 1) out vec4 oWood;
void main() {
    oTakes = uTakes;
    oWood = vec4(uWood, 0.0, 0.0, 1.0);
}
"""

    /** What of each color gets through a cell of [fine] x [fine] samples, and how much of it is open and how much wood, over so many [moments]. */
    fun through(fine: Int, moments: Int) = HEAD + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(rgba8, binding = 0) writeonly uniform image2D uOne;
layout(rgba8, binding = 1) writeonly uniform image2D uTwo;
uniform ivec2 uFrom;
uniform ivec2 uTo;
${(0 until moments).joinToString("\n") { "uniform sampler2D uTaken$it;\nuniform sampler2D uWoods$it;" }}
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(cell, uTo))) return;
    vec3 passes = vec3(0.0);
    vec2 rest = vec2(0.0);
    for (int y = 0; y < $fine; y++) for (int x = 0; x < $fine; x++) {
        ivec2 p = cell * $fine + ivec2(x, y);
        vec4 taken = ${(0 until moments).joinToString(" + ") { "texelFetch(uTaken$it, p, 0)" }};
        float open = 1.0 - min(${(0 until moments).joinToString(" + ") { "texelFetch(uWoods$it, p, 0).r" }}, 1.0);
        float free = open * max(1.0 - taken.a, 0.0);
        passes += max(open * exp(-taken.rgb) - free, vec3(0.0));
        rest += vec2(free, 1.0 - open);
    }
    passes /= ${fine * fine}.0;
    rest /= ${fine * fine}.0;
    imageStore(uOne, cell, vec4(passes.rg, rest.x, 1.0));
    imageStore(uTwo, cell, vec4(passes.b, rest.y, 0.0, 1.0));
}
"""

    /** Only a gap before the disc shines, so gaps are looked for in the cells from [uFrom] up to [uTo] alone. */
    private const val NEAR_THE_DISC = """
uniform ivec2 uFrom;
uniform ivec2 uTo;
bool isFar(ivec2 p) { return any(lessThan(p, uFrom)) || any(greaterThanEqual(p, uTo)); }
"""

    /** The widest place of each small gap, as a number that is higher for a wider one and, of two alike, for the later one ([ThroughCrown.numberOf]). */
    const val GAPS = HEAD + NEAR_THE_DISC + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform highp uimage2D uGaps;
uniform sampler2D uOne;
uniform int uRing;
float gap(ivec2 p) { return texelFetch(uOne, p, 0).b; }
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = imageSize(uGaps);
    if (isFar(cell)) return;
    uint number = 0u;
    float here = gap(cell);
    // The first look is at the cell to the right: under the open sky it is as wide, and that is all
    if (here >= ${ThroughCrown.PIN_FROM} && all(greaterThanEqual(cell, ivec2(uRing))) && all(lessThan(cell, size - uRing)) && gap(cell + ivec2(1, 0)) < here) {
        float around = 0.0;
        bool isBest = true;
        for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
            if (dx == 0 && dy == 0) continue;
            around += gap(cell + ivec2(dx, dy) * uRing);
            float beside = gap(cell + ivec2(dx, dy));
            if (beside > here || beside == here && dy * 2 + dx > 0) isBest = false;
        }
        around /= 8.0;
        float pin = min((here - ${ThroughCrown.PIN_FROM}) / ${1f - ThroughCrown.PIN_FROM} * 1.5, 1.0) * min((${ThroughCrown.OPEN_AT} - around) / 0.25, 1.0);
        if (isBest && pin > 0.0) number = (max(uint(pin * ${ThroughCrown.WIDTHS}.0 + 0.5), 1u) << ${2 * ThroughCrown.PLACE_BITS}) | uint(cell.y << ${ThroughCrown.PLACE_BITS} | cell.x);
    }
    imageStore(uGaps, cell, uvec4(number));
}
"""

    /** The widest gap so far to the left and right, as the number that [GAPS] gives it. */
    const val GAPS_BESIDE = HEAD + NEAR_THE_DISC + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform highp uimage2D uWidest;
uniform usampler2D uGaps;
uniform int uApart;
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    if (isFar(cell)) return;
    uint most = 0u;
    int to = min(cell.x + uApart, uTo.x - 1);
    for (int x = max(cell.x - uApart, uFrom.x); x <= to; x++) most = max(most, texelFetch(uGaps, ivec2(x, cell.y), 0).r);
    imageStore(uWidest, cell, uvec4(most));
}
"""

    /** Of those near each other only the widest stays: above, below and beside it there is none with a higher number. */
    const val GAPS_APART = HEAD + NEAR_THE_DISC + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32f, binding = 0) writeonly uniform image2D uStays;
uniform usampler2D uGaps;
uniform usampler2D uWidest;
uniform int uApart;
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    if (isFar(cell)) return;
    uint here = texelFetch(uGaps, cell, 0).r;
    if (here > 0u) {
        int to = min(cell.y + uApart, uTo.y - 1);
        for (int y = max(cell.y - uApart, uFrom.y); y <= to; y++) if (texelFetch(uWidest, ivec2(cell.x, y), 0).r > here) { here = 0u; break; }
    }
    imageStore(uStays, cell, vec4(float(here >> ${2 * ThroughCrown.PLACE_BITS}) / ${ThroughCrown.WIDTHS}.0));
}
"""

    /** Lets sparkles come and go in their own time. */
    const val SPARKLES = HEAD + NEAR_THE_DISC + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32f, binding = 0) writeonly uniform image2D uNow;
uniform sampler2D uGaps;
uniform sampler2D uBefore;
uniform int uNear;
uniform int uIsNew;
uniform vec2 uTurns; // how much brighter one may have got, and how much darker
uniform ivec2 uWasFrom;
uniform ivec2 uWasTo;
bool wasFar(ivec2 p) { return any(lessThan(p, uWasFrom)) || any(greaterThanEqual(p, uWasTo)); }
float wasAt(ivec2 p) { return wasFar(p) ? 0.0 : texelFetch(uBefore, p, 0).r; }
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = imageSize(uNow);
    if (isFar(cell)) return;
    float here = texelFetch(uGaps, cell, 0).r;
    float before = wasAt(cell);
    float now = here;
    // Almost every cell has none and had none, and looks no further
    // and where nobody has looked before, all are as they are at once
    if (uIsNew == 0 && here + before > 0.0 && !wasFar(cell)) {
        float most = 0.0;
        bool isBeside = false;
        ivec2 to = min(cell + uNear, size - 1);
        for (int y = max(cell.y - uNear, 0); y <= to.y; y++) for (int x = max(cell.x - uNear, 0); x <= to.x; x++) {
            most = max(most, wasAt(ivec2(x, y)));
            if (!isFar(ivec2(x, y)) && texelFetch(uGaps, ivec2(x, y), 0).r > 0.0) isBeside = true;
        }
        now = here > most ? min(here, most + uTurns.x) : here > 0.0 ? max(here, most - uTurns.y)
            : isBeside ? 0.0 : max(before - uTurns.y, 0.0);
    }
    imageStore(uNow, cell, vec4(now));
}
"""

    /** Around it there is nothing, and no shade either. */
    private const val BOX = """
uniform ivec4 uBox;
bool isOutside(ivec2 p) { return any(lessThan(p, uBox.xy)) || any(greaterThanEqual(p, uBox.zw)); }
"""

    /** The mean depth around each sample, near and wide, along its row. Down the columns [cells] does it itself, as only few samples ask. */
    const val ROWS = HEAD + READ_DEPTH + BOX + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform uimage2D uMeans;
uniform ivec2 uRadius;
void main() {
    ivec2 p = ivec2(gl_GlobalInvocationID.xy);
    if (isOutside(p)) return;
    vec2 per = 1.0 / vec2(textureSize(uDepth, 0));
    vec2 sum = vec2(0.0);
    // Two at a time: the places between two samples and two rows, of which the upper counts
    for (int k = -uRadius.y; k <= uRadius.y; k += 2) {
        vec2 d = textureGather(uDepth, vec2(p + ivec2(k + 1, 1)) * per).wz;
        vec2 z = vec2(d.x > 0.0 ? d.x * 1.25 - 0.25 : 0.0, d.y > 0.0 && k < uRadius.y ? d.y * 1.25 - 0.25 : 0.0);
        sum += vec2(abs(k) <= uRadius.x ? z.x : 0.0, z.x);
        sum += vec2(abs(k + 1) <= uRadius.x ? z.y : 0.0, z.y);
    }
    imageStore(uMeans, p, uvec4(packUnorm2x16(sum / vec2(2 * uRadius + 1) * 2.0)));
}
"""

    private const val PACK_ARGB = """
uint argb(float a, vec3 rgb) { return uint(a) << 24 | uint(rgb.r) << 16 | uint(rgb.g) << 8 | uint(rgb.b); }
vec3 rgbOf(uint c) { return vec3(float(c >> 16 & 255u), float(c >> 8 & 255u), float(c & 255u)); }
"""

    /** How long a way of two stretches is, in cells. */
    private const val LONG = """
float whole(vec4 way) { return max(abs(way.x), abs(way.y)) + max(abs(way.z), abs(way.w)); }
"""

    /** Lets light fall on the samples and makes cells of them: [LifeCanvas]' light and resolve. [fine] samples to a cell, and with ways what the smear has to know of each. */
    fun cells(fine: Int, hasWays: Boolean) = HEAD + READ_DEPTH + GRAIN + PACK_ARGB + LONG + BOX + """
const int F = $fine;
const int ALL = F * F;
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform uimage2D uCells;
${if (hasWays) """
layout(rgba16f, binding = 1) writeonly uniform image2D uQuick;
layout(rgba16f, binding = 2) writeonly uniform image2D uWays;
uniform sampler2D uWay;
uniform float uLongest;
""" else ""}
uniform sampler2D uLight;
uniform sampler2D uKind;
uniform usampler2D uMeans;
uniform ivec2 uRadius;
uniform sampler2D uDyes;
uniform ivec2 uShift[7];
uniform vec2 uStep[7];  // how much higher something has to be to throw a shade from there, and how soft that is
uniform vec3 uRoom;
uniform vec3 uShade;
ivec2 thrower;
float litAt(ivec2 p, float z) {
    float lit = 1.0;
    thrower = ivec2(-1);
    for (int k = 0; k < 7; k++) {
        ivec2 q = p + uShift[k];
        if (q.x < 0 || q.y < 0) break;
        float over = near(q) - z - uStep[k].x;
        if (over > 0.0) {
            float soft = 1.0 - over * uStep[k].y;
            if (soft < lit) {
                lit = soft;
                thrower = q;
                if (lit <= 0.0) { lit = 0.0; break; }
            }
        }
    }
    return lit;
}
float lightAt(ivec2 p, float z, float lit, vec4 kind) {
    vec2 mean = vec2(0.0);
    vec2 per = 1.0 / vec2(textureSize(uMeans, 0));
    for (int k = -uRadius.y; k <= uRadius.y; k += 2) {
        uvec2 m = textureGather(uMeans, vec2(p + ivec2(1, k + 1)) * per).wx;
        vec2 row = unpackUnorm2x16(m.x);
        mean += vec2(abs(k) <= uRadius.x ? row.x : 0.0, row.y);
        row = k < uRadius.y ? unpackUnorm2x16(m.y) : vec2(0.0);
        mean += vec2(abs(k + 1) <= uRadius.x ? row.x : 0.0, row.y);
    }
    mean *= 0.5 / vec2(2 * uRadius + 1);
    float open = (1.0 - clamp((mean.x - z) * ${LifeCanvas.CREASES}, 0.0, 0.65)) * (1.0 - clamp((mean.y - z) * ${LifeCanvas.LAYERS}, 0.0, 0.6));
    vec4 parts = texelFetch(uLight, p, 0);
    lit *= kind.y;
    return parts.x * open + parts.y * (0.25 + 0.75 * lit) * (0.4 + 0.6 * open) + parts.z * open * (0.4 + 0.6 * lit) + parts.w * (0.35 + 0.65 * open);
}
vec3 tone(int dye, int n) { return texelFetch(uDyes, ivec2(n, dye), 0).rgb; }
void main() {
    ivec2 cell = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(cell, imageSize(uCells)))) return;
    if (isOutside(cell * F)) {
        imageStore(uCells, cell, uvec4(0u));
        ${if (hasWays) """
        imageStore(uQuick, cell, vec4(0.0));
        imageStore(uWays, cell, vec4(0.0));
        """ else ""}
        return;
    }
    int dyes[ALL];
    int counts[ALL];
    float sums[ALL];
    int kinds = 0;
    int covered = 0;
    float shade = 0.0;
    float last = 0.0;
    for (int n = 0; n < ALL; n++) {
        ivec2 p = cell * F + ivec2(n % F, n / F);
        float z = near(p);
        float lit = litAt(p, z);
        vec4 kind = texelFetch(uKind, p, 0);
        int dye = int(kind.x * 255.0 + 0.5);
        if (dye == 0) {
            shade += 1.0 - lit;
            continue;
        }
        float light = lightAt(p, z, lit, kind);
        last = light;
        covered++;
        int k = 0;
        while (k < kinds && dyes[k] != dye) k++;
        if (k == kinds) {
            dyes[k] = dye;
            counts[k] = 0;
            sums[k] = 0.0;
            kinds++;
        }
        counts[k]++;
        sums[k] += light;
    }
    float grain = grainAt(cell);
    if (covered * 2 < ALL) {
        float dim = shade / float(ALL - covered) * ${LifeCanvas.WALL_SHADE};
        int step0 = int(floor(dim * ${LifeCanvas.SHADE_TONES}.0 + grain));
        imageStore(uCells, cell, uvec4(step0 <= 0 ? 0u : argb(float(step0 * 255 / ${LifeCanvas.SHADE_TONES}), uShade)));
${if (hasWays) """
        vec4 way = dim > 0.0 && thrower.x >= 0 ? texelFetch(uWay, thrower, 0) : vec4(0.0);
        float far = whole(way);
        bool isStill = far <= ${Smear.SHARP};
        float keeps = isStill ? 0.0 : min(far < 1.0 + ${Smear.SHARP} ? (far - ${Smear.SHARP}) * (1.0 + ${Smear.SHARP}) : far, uLongest) / far;
        imageStore(uQuick, cell, vec4(isStill ? -dim : dim, 0.0, 0.0, 0.0));
        imageStore(uWays, cell, way * keeps);
""" else ""}
        return;
    }
    int best = 0;
    for (int k = 1; k < kinds; k++) if (counts[k] > counts[best]) best = k;
    float value = clamp(sums[best] / float(counts[best]), 0.0, 1.0) * 8.0;
    float base = floor(value);
    float part = (value - base - 0.5) * ${LifeCanvas.GRAIN} + 0.5;
    vec3 rgb = floor(min(vec3(255.0), tone(dyes[best], clamp(int(base) + (part > grain ? 1 : 0), 0, 8)) * uRoom));
    imageStore(uCells, cell, uvec4(argb(255.0, rgb)));
${if (hasWays) """
    vec4 way = texelFetch(uWay, cell, 0);
    float far = whole(way);
    if (far <= ${Smear.SHARP}) {
        imageStore(uQuick, cell, vec4(0.0));
        imageStore(uWays, cell, vec4(0.0));
        return;
    }
    // From nothing on, so that no cell ever jumps from sharp to drawn out
    float keeps = min(far < 1.0 + ${Smear.SHARP} ? (far - ${Smear.SHARP}) * (1.0 + ${Smear.SHARP}) : far, uLongest) / far;
    float soft = min(far * keeps * ${Smear.SOFTENS}, 1.0);
    float much = 1.0 + (texelFetch(uKind, cell, 0).z - 1.0) * soft;
    float v = clamp(last, 0.0, 1.0) * 8.0;
    int low = min(int(v), 7);
    vec3 one = tone(dyes[0], low) / 255.0;
    vec3 other = tone(dyes[0], low + 1) / 255.0;
    vec3 mean = mix(one * one, other * other, v - float(low)) * uRoom * uRoom;
    vec3 seen = rgb / 255.0;
    imageStore(uQuick, cell, vec4(mix(seen * seen, mean, soft), much));
    imageStore(uWays, cell, way * keeps);
""" else ""}
}
"""

    /** Whole numbers, two or four for each cell, in which things are added up. Whoever reads them leaves zeros. */
    private const val SUMS = """
layout(std430, binding = 0) buffer Sums { uint sums[]; };
"""
    private const val QUICK = """
uniform sampler2D uQuick;
uniform sampler2D uWays;
"""

    /** The shade of what moves, over the way that its thrower has come: [Smear.finishShade]. */
    const val SPREAD_SHADE = HEAD + READ_DEPTH + GRAIN + SUMS + QUICK + LONG + """
layout(local_size_x = 8, local_size_y = 8) in;
uniform ivec2 uFrom;
uniform ivec2 uTo;
const float ONE = 65536.0;
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = textureSize(uQuick, 0);
    if (any(greaterThanEqual(cell, uTo)) || isThere(cell)) return;
    float dim = texelFetch(uQuick, cell, 0).r;
    if (dim == 0.0) return;
    int at = (cell.y * size.x + cell.x) * 2;
    if (dim < 0.0) {
        atomicAdd(sums[at], uint(-dim * ONE));
        return;
    }
    atomicAdd(sums[at + 1], 1u);
    vec4 ways = texelFetch(uWays, cell, 0);
    vec2 back = vec2(cell) + 0.5;
    vec2 ahead = back;
    float own = 0.0;
    for (int q = 0; q < 2; q++) {
        vec2 d = q == 0 ? ways.xy : ways.zw;
        // Of a long way some places will do, others for each neighbor: a shade is soft
        float long2 = max(abs(d.x), abs(d.y));
        int many = long2 < ${Smear.SPARSE} ? int(long2) + 1 : int(${Smear.SPARSE}) + int(long2 - ${Smear.SPARSE}) / 5;
        float one = 0.5 * dim / float(many);
        float first = long2 < ${Smear.SPARSE} ? 0.5 : grainAt(cell);
        for (int k = 0; k < many; k++) {
            float part = (float(k) + first) / float(many);
            vec2 f = back - d * part;
            if (all(greaterThanEqual(f, vec2(0.0))) && all(lessThan(f, vec2(size)))) {
                int to = (int(f.y) * size.x + int(f.x)) * 2;
                atomicAdd(sums[to], uint(one * ONE));
                atomicAdd(sums[to + 1], 1u);
            }
            // Where it has come from under the tree, nobody has seen it: it was there all the same
            vec2 g = ahead + d * part;
            if (all(greaterThanEqual(g, vec2(0.0))) && all(lessThan(g, vec2(size))) && isThere(ivec2(g))) own += one;
        }
        back -= d;
        ahead += d;
    }
    atomicAdd(sums[at], uint(own * ONE));
}
"""
    const val MIX_SHADE = HEAD + READ_DEPTH + GRAIN + SUMS + PACK_ARGB + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform uimage2D uCells;
uniform vec3 uShade;
uniform ivec2 uFrom;
uniform ivec2 uTo;
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = imageSize(uCells);
    if (any(greaterThanEqual(cell, uTo))) return;
    int at = (cell.y * size.x + cell.x) * 2;
    if (sums[at] == 0u && sums[at + 1] == 0u) return;
    if (sums[at + 1] > 0u && !isThere(cell)) {
        int step0 = int(floor(min(float(sums[at]) / 65536.0, ${LifeCanvas.WALL_SHADE}) * ${LifeCanvas.SHADE_TONES}.0 + grainAt(cell)));
        imageStore(uCells, cell, uvec4(step0 <= 0 ? 0u : argb(float(step0 * 255 / ${LifeCanvas.SHADE_TONES}), uShade)));
    }
    sums[at] = 0u;
    sums[at + 1] = 0u;
}
"""

    /**
     * Adds a light and how much of it there is to a cell. Each number has steps so fine that a faint part of a dark light still
     * counts, and room for more than a cell can ever get.
     */
    private const val LAY = """
const float PER = 1048576.0;
void add(int at, vec3 rgb, float share) {
    uvec4 c = uvec4(vec4(rgb, 1.0) * share * PER + 0.5);
    atomicAdd(sums[at * 4], c.r);
    atomicAdd(sums[at * 4 + 1], c.g);
    atomicAdd(sums[at * 4 + 2], c.b);
    atomicAdd(sums[at * 4 + 3], c.a);
}
vec4 laid(int at) { return vec4(float(sums[at * 4]), float(sums[at * 4 + 1]), float(sums[at * 4 + 2]), float(sums[at * 4 + 3])) / PER; }
void leave(int at) { for (int k = 0; k < 4; k++) sums[at * 4 + k] = 0u; }
"""

    /** Lays each cell that is quick down along its way: [Smear.finish]. */
    const val SPREAD = HEAD + READ_DEPTH + SUMS + QUICK + LAY + LONG + """
layout(local_size_x = 8, local_size_y = 8) in;
uniform ivec2 uFrom;
uniform ivec2 uTo;
ivec2 size;
float over;
vec3 rgb;
void lay(int column, int row, float share) {
    ivec2 to = ivec2(column, row);
    // Behind what stands still before it, it is not seen
    if (near(to) > over && texelFetch(uWays, to, 0) == vec4(0.0)) return;
    add(row * size.x + column, rgb, share);
}
void main() {
    ivec2 cell = uFrom + ivec2(gl_GlobalInvocationID.xy);
    size = textureSize(uQuick, 0);
    if (any(greaterThanEqual(cell, uTo)) || !isThere(cell)) return;
    vec4 ways = texelFetch(uWays, cell, 0);
    if (ways == vec4(0.0)) return;
    vec4 quick = texelFetch(uQuick, cell, 0);
    rgb = quick.rgb;
    float much = quick.a;
    over = near(cell) + ${Smear.GIVES};
    int at = cell.y * size.x + cell.x;
    vec2 from = vec2(cell) + 0.5;
    // Each stretch has taken half of the time, however long it is
    for (int q = 0; q < 2; q++) {
        vec2 d = q == 0 ? ways.xy : ways.zw;
        bool isFlat = abs(d.x) >= abs(d.y);
        float far = max(abs(d.x), abs(d.y));
        // A long way is laid down in some of its cells: its neighbors lie in between. What is thin has none
        int stride = much < ${Smear.THIN} ? 1 : 1 + int(far / ${Smear.DENSE});
        int first = stride > 1 ? (at + cell.y * 2) % stride : 0;
        int full = int(far);
        float one = 0.5 * much * float(stride) / (1.0 + far);
        vec2 per = far > 0.0 ? d / far : vec2(0.0);
        for (int k = first; k <= full + 1; k += stride) {
            float share = k <= full ? one : one * (far - float(full));
            vec2 f = from - per * float(k);
            if (share <= 0.0 || any(lessThan(f, vec2(0.0))) || any(greaterThanEqual(f, vec2(size)))) break;
            if (stride > 1) {
                lay(int(f.x), int(f.y), share);
                continue;
            }
            // Between two rows, or columns, it lies on both
            float side = (isFlat ? f.y : f.x) + 0.5;
            int other = int(side);
            float part = side - float(other);
            if (isFlat) {
                if (part > 0.0 && other < size.y) lay(int(f.x), other, share * part);
                if (other > 0) lay(int(f.x), other - 1, share * (1.0 - part));
            } else {
                if (part > 0.0 && other < size.x) lay(other, int(f.y), share * part);
                if (other > 0) lay(other - 1, int(f.y), share * (1.0 - part));
            }
        }
        from -= d;
    }
}
"""

    /** A light in premultiplied numbers as a cell of few tones: as in [Smear]. */
    private const val PUT = """
vec3 linear(uint c) { vec3 v = rgbOf(c) / 255.0; return v * v; }
uint put(vec3 rgb, float a, float grain) {
    float alpha = min(floor(a * ${Smear.SHARES} + grain), ${Smear.SHARES});
    if (alpha <= 0.0) return 0u;
    vec3 l = sqrt(rgb / a);
    float value = dot(l, vec3(0.3, 0.6, 0.1)) * ${Smear.TONES};
    float base = floor(value);
    float part = (value - base - 0.5) * ${Smear.GRAIN} + 0.5;
    float tone = (base + (part > grain ? 1.0 : 0.0)) / max(value, 1e-3) * 255.0;
    return argb(floor(alpha / ${Smear.SHARES} * 255.0), floor(min(l * tone, vec3(255.0))));
}
"""
    const val MIX = HEAD + READ_DEPTH + GRAIN + SUMS + QUICK + LAY + LONG + PACK_ARGB + PUT + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform uimage2D uCells;
uniform usampler2D uKept;
bool isQuick(ivec2 p) { return isThere(p) && texelFetch(uWays, p, 0) != vec4(0.0); }
void main() {
    ivec2 cell = ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = imageSize(uCells);
    if (any(greaterThanEqual(cell, size))) return;
    int at = cell.y * size.x + cell.x;
    vec4 sum = laid(at);
    uint own = texelFetch(uKept, cell, 0).r;
    float quick = sum.a;
    if (sum.a <= 0.0) {
        imageStore(uCells, cell, uvec4(own));
        return;
    }
    leave(at);
    float grain = grainAt(cell);
    float rest = 1.0 - quick;
    if (rest <= 0.0) {
        imageStore(uCells, cell, uvec4(put(sum.rgb / quick, 1.0, grain)));
        return;
    }
    if (!isQuick(cell)) {
        float a = float(own >> 24) / 255.0 * rest;
        imageStore(uCells, cell, uvec4(put(sum.rgb + linear(own) * a, quick + a, grain)));
        return;
    }
    // It has only just come here. For the rest of the time there was whatever is in the gaps ahead of it now, as those have come by before
    float steps = 0.0;
    float gaps = 0.0;
    vec4 behind = vec4(0.0);
    vec4 ways = texelFetch(uWays, cell, 0);
    vec2 from = vec2(cell) + 0.5;
    for (int q = 0; q < 2; q++) {
        vec2 d = q == 0 ? ways.xy : ways.zw;
        int many = int(max(abs(d.x), abs(d.y))) + 1;
        // Each stretch counts as much as the other
        float one = 1.0 / float(many);
        for (int k = 1; k <= many; k++) {
            vec2 f = from + d * float(k) * one;
            if (any(lessThan(f, vec2(0.0))) || any(greaterThanEqual(f, vec2(size)))) break;
            steps += one;
            ivec2 to = ivec2(f);
            if (isQuick(to)) continue;
            gaps += one;
            uint c = texelFetch(uKept, to, 0).r;
            float part = float(c >> 24) / 255.0 * one;
            behind += vec4(linear(c), 1.0) * part;
        }
        from += d;
    }
    // And where there is no gap it is more of what goes by: in the thick of a crown are only more leaves behind
    float each = steps > 0.0 ? rest / steps : 0.0;
    float even = 1.0 + rest * (steps > 0.0 ? (steps - gaps) / steps : 1.0) / quick;
    imageStore(uCells, cell, uvec4(put(sum.rgb * even + behind.rgb * each, quick * even + behind.a * each, grain)));
}
"""

    /** What flies by, as Kotlin has written it down: so many numbers for each. */
    private const val LIST = """
layout(std430, binding = 1) readonly buffer List { uint list[]; };
uniform int uCount;
uniform ivec2 uCells2;
"""

    const val AIR_NUMBERS = 14

    /** Torn leaves, each at every moment in which it was seen: [MeadowLayer.fly], and with [isSharp] as they are at one: [MeadowLayer.flySharp]. */
    fun air(isSharp: Boolean) = HEAD + READ_DEPTH + SUMS + LAY + LIST + """
layout(local_size_x = 16) in;
uniform int uFine;
float number(int n) { return uintBitsToFloat(list[int(gl_GlobalInvocationID.x) * $AIR_NUMBERS + n]); }
void main() {
    if (int(gl_GlobalInvocationID.x) >= uCount) return;
    vec2 at = vec2(number(0), number(1));
    vec2 along = vec2(number(2), -number(3));
    vec2 wide = vec2(number(4), -number(5));
    float half0 = number(6);
    int alongs = int(number(7));
    int acrosses = int(number(8));
    float over = number(9);
    vec3 rgb = vec3(number(10), number(11), number(12));
    float share = number(13);
    for (int a = 0; a < alongs; a++) for (int w = 0; w < acrosses; w++) {
        float u = ((float(a) + 0.5) / float(alongs) * 2.0 - 1.0) * half0;
        // A leaf is widest in its middle
        float v = ((float(w) + 0.5) / float(acrosses) * 2.0 - 1.0) * half0 * ${MeadowLayer.LEAF_WIDE} * (1.0 - abs(u) / half0);
        ivec2 to = ivec2(floor(at + along * u + wide * v));
        if (any(lessThan(to, ivec2(0))) || any(greaterThanEqual(to, uCells2)) || near(to * uFine + uFine / 2) > over) continue;
        int n = to.y * uCells2.x + to.x;
        ${if (isSharp) "atomicMax(sums[n * 2], gl_GlobalInvocationID.x + 1u);" else "add(n, rgb, share);"}
    }
}
"""

    /** And lays them over the picture. */
    fun mixAir(isSharp: Boolean) = HEAD + GRAIN + SUMS + LAY + LIST + PACK_ARGB + PUT + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) uniform uimage2D uCells;
void main() {
    ivec2 cell = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(cell, uCells2))) return;
    int at = cell.y * uCells2.x + cell.x;
${if (isSharp) """
    uint who = sums[at * 2];
    if (who == 0u) return;
    sums[at * 2] = 0u;
    imageStore(uCells, cell, uvec4(list[int(who - 1u) * $AIR_NUMBERS + 10]));
""" else """
    vec4 sum = laid(at);
    if (sum.a <= 0.0) return;
    leave(at);
    float much = min(sum.a, 1.0);
    uint own = imageLoad(uCells, cell).r;
    float a = float(own >> 24) / 255.0 * (1.0 - much);
    imageStore(uCells, cell, uvec4(put(sum.rgb * (much / sum.a) + linear(own) * a, much + a, grainAt(cell))));
"""}
}
"""

    /** Leaves that get behind a word lose half of their light: [TreePainter.dim]. */
    private const val DIM = """
uniform ivec4 uWords[${GpuTreePainter.MOST_WORDS}];
uniform int uWordCount;
uint dimmed(uint c, ivec2 p) {
    if (c >> 24 != 255u) return c;
    for (int k = 0; k < uWordCount; k++) {
        ivec4 w = uWords[k];
        ivec2 off2 = max(w.xy - p, p - w.zw + 1);
        int off = max(off2.x, off2.y);
        if (off > ${TreePainter.SOFT} || off > 0 && float(off) > grainAt(p) * ${TreePainter.SOFT + 1}.0) continue;
        c = 0xFF000000u | (c >> 1 & 0x7F7F7Fu);
    }
    return c;
}
"""
    const val FLAKE_NUMBERS = 6
    private const val VEIL = "const float VEIL = 4096.0;\nconst float SHINE = 65535.0;\n"

    /** Blown snow, and what sparkles in the snow that lies: [FlurryPainter.paint]. */
    const val FLAKES = HEAD + GRAIN + SUMS + LIST + DIM + VEIL + """
layout(local_size_x = 16) in;
uniform usampler2D uKept;
uniform int uWide;
void veil(int column, int row, float much) { atomicAdd(sums[(row * uCells2.x + column) * 2], uint(much * VEIL + 0.5)); }
void put(int column, int row, int wide, float body, float flash) {
    for (int r = row; r < row + wide; r++) for (int c = column; c < column + wide; c++) {
        veil(c, r, body);
        atomicMax(sums[(r * uCells2.x + c) * 2 + 1], uint(flash * SHINE));
    }
    if (flash < 0.4) return;
    float glow = flash * ${FlurryPainter.GLOW};
    for (int k = 0; k < wide; k++) {
        veil(column + k, row - 1, glow);
        veil(column + k, row + wide, glow);
        veil(column - 1, row + k, glow);
        veil(column + wide, row + k, glow);
    }
}
void main() {
    int i = int(gl_GlobalInvocationID.x);
    if (i >= uCount) return;
    i *= $FLAKE_NUMBERS;
    ivec2 cell = ivec2(int(list[i] & 65535u), int(list[i] >> 16));
    uint what = list[i + 1];
    float body = uintBitsToFloat(list[i + 2]);
    float flash = uintBitsToFloat(list[i + 3]);
    vec2 back = vec2(uintBitsToFloat(list[i + 4]), uintBitsToFloat(list[i + 5]));
    uint own = dimmed(texelFetch(uKept, cell, 0).r, cell);
    bool isOverTree = own >> 24 == 255u;
    if (what == 2u) {
        // Only where the snow itself is seen, which is the brightest thing on the tree
        if (isOverTree && (own & 255u) > 0x90u) put(cell.x, cell.y, 1, 0.0, flash);
        return;
    }
    // What is behind the crown is seen between its boughs only
    if (isOverTree && what == 1u) return;
    if (isOverTree) body *= ${FlurryPainter.OVER_TREE};
    int far = int(max(abs(back.x), abs(back.y))) / uWide;
    float thin = 1.0 / (1.0 + 0.15 * float(far));
    put(cell.x, cell.y, uWide, body * thin, flash);
    for (int k = 1; k <= far; k++) {
        ivec2 to = cell + ivec2(floor(back * float(k) / float(far) + 0.5));
        if (any(lessThan(to, ivec2(1))) || any(greaterThanEqual(to, uCells2 - uWide))) break;
        put(to.x, to.y, uWide, body * thin * (1.0 - 0.7 * float(k) / float(far)), flash * ${FlurryPainter.STREAK_SHINES});
    }
}
"""

    const val GLINT_NUMBERS = 3

    /** The last of it: dark behind words, the veil over it, and round corners. */
    fun last(hasSnow: Boolean) = HEAD + GRAIN + SUMS + DIM + PACK_ARGB + VEIL + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) uniform uimage2D uCells;
uniform int uCorner;
bool isCut(ivec2 p, ivec2 size) {
    ivec2 in2 = min(p, size - 1 - p);
    if (in2.x >= uCorner || in2.y >= uCorner) return false;
    vec2 d = vec2(uCorner - in2) - 0.5;
    return dot(d, d) > (float(uCorner) - 0.5) * (float(uCorner) - 0.5);
}
${if (hasSnow) """
layout(std430, binding = 2) buffer Glints { uint glints; uint glint[]; };
uniform vec3 uBody;
uniform vec3 uGlint;
uniform vec3 uShines; // how much a flake is seen, how bright its glint is, and how bright the best are above white
uint over(uint base, vec3 rgb, float share) {
    float a = float(base >> 24) / 255.0;
    float both = share + a * (1.0 - share);
    return argb(floor(both * 255.0 + 0.5), floor((rgb * share + rgbOf(base) * a * (1.0 - share)) / both + 0.5));
}
uint snowed(uint c, ivec2 p, int at) {
    float body = float(sums[at * 2]) / VEIL;
    float flash = float(sums[at * 2 + 1]) / SHINE;
    if (sums[at * 2] == 0u && sums[at * 2 + 1] == 0u) return c;
    sums[at * 2] = 0u;
    sums[at * 2 + 1] = 0u;
    float quiet = 1.0;
    for (int k = 0; k < uWordCount; k++) if (all(greaterThanEqual(p, uWords[k].xy)) && all(lessThan(p, uWords[k].zw))) quiet = ${FlurryPainter.BEHIND_WORDS};
    float grain = grainAt(p);
    // A thick veil gets no more than white
    float much = min(body, 1.0) * uShines.x;
    float tone = floor(much * ${FlurryPainter.TONES}.0 + grain) / ${FlurryPainter.TONES}.0;
    if (tone > 0.0) c = over(c, uBody, min(tone, 1.0) * quiet);
    // What may be above white is as good as white without it
    bool isAbove = flash > ${FlurryPainter.ABOVE_FROM};
    float spark = isAbove ? uShines.y : floor(flash * uShines.y * ${FlurryPainter.SPARKS}.0 + grain * 0.6) / ${FlurryPainter.SPARKS}.0;
    if (spark > 0.0) c = over(c, uGlint, min(spark, 1.0) * quiet);
    if (isAbove && quiet == 1.0 && uShines.z > 1.0 && !isCut(p, imageSize(uCells))) {
        float best = min((flash - ${FlurryPainter.ABOVE_FROM}) / ${1f - FlurryPainter.ABOVE_FROM}, 1.0);
        uint n = atomicAdd(glints, 1u) * ${GLINT_NUMBERS}u;
        if (n + ${GLINT_NUMBERS}u <= uint(glint.length())) {
            glint[n] = uint(at);
            glint[n + 1u] = c;
            glint[n + 2u] = floatBitsToUint(1.0 + (uShines.z - 1.0) * best * best);
        }
    }
    return c;
}
""" else ""}
void main() {
    ivec2 cell = ivec2(gl_GlobalInvocationID.xy);
    ivec2 size = imageSize(uCells);
    if (any(greaterThanEqual(cell, size))) return;
    uint c = dimmed(imageLoad(uCells, cell).r, cell);
    ${if (hasSnow) "c = snowed(c, cell, cell.y * size.x + cell.x);" else ""}
    if (isCut(cell, size)) c = 0u;
    imageStore(uCells, cell, uvec4(c));
}
"""

    /** Hands the cells to the screen: a window has its first row below. */
    const val SHOW_VERTEX = HEAD + """
void main() { gl_Position = vec4(vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0), 0.0, 1.0); }
"""

    /** With [seesThrough] what the tree lets through follows below it, in two pictures of the same size. */
    fun show(seesThrough: Boolean) = HEAD + PACK_ARGB + """
uniform usampler2D uKept;
${if (seesThrough) """
uniform sampler2D uOne;
uniform sampler2D uTwo;
uniform sampler2D uSparkles;
uniform ivec2 uFrom;
uniform ivec2 uTo;
uniform ivec2 uBoxFrom; // outside of it is nothing but glass
uniform ivec2 uBoxTo;
""" else ""}
layout(location = 0) out vec4 oColor;
void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    int rows = textureSize(uKept, 0).y;
    p.y = ${if (seesThrough) "rows * ${ThroughCrown.PICTURES}" else "rows"} - 1 - p.y;
${if (seesThrough) """
    ivec2 there = ivec2(p.x, p.y % rows);
    if (p.y >= rows && (any(lessThan(there, uBoxFrom)) || any(greaterThanEqual(there, uBoxTo)))) {
        oColor = vec4(0.0, 0.0, p.y < rows * 2 ? 1.0 : 0.0, 1.0);
        return;
    }
    if (p.y >= rows * 2) {
        p.y -= rows * 2;
        oColor = vec4(texelFetch(uTwo, p, 0).rg, any(lessThan(p, uFrom)) || any(greaterThanEqual(p, uTo)) ? 0.0 : texelFetch(uSparkles, p, 0).r, 1.0);
        return;
    }
    if (p.y >= rows) {
        oColor = vec4(texelFetch(uOne, ivec2(p.x, p.y - rows), 0).rgb, 1.0);
        return;
    }
""" else ""}
    uint c = texelFetch(uKept, p, 0).r;
    float a = float(c >> 24);
    oColor = vec4(floor(rgbOf(c) * a / 255.0 + 0.5), a) / 255.0;
}
"""
}
