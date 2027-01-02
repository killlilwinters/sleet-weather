package com.sleetweather.core.shaders.wardrobe

import com.sleetweather.core.shaders.gpu.CellShaders
import com.sleetweather.core.shaders.gpu.CellShaders.BOX
import com.sleetweather.core.shaders.gpu.CellShaders.GRAIN
import com.sleetweather.core.shaders.gpu.CellShaders.HEAD
import com.sleetweather.core.shaders.gpu.CellShaders.PACK_ARGB

/**
 * The programs of [GpuClothesPainter]. They do what [Sheet], [Solid] and [LifeCanvas] do, stage by stage, in the same order
 * and with their numbers: change one and you change the other.
 *
 * First the corners of everything are worked out from the few points that are moved. Then all of it is drawn with a depth
 * buffer, each sample with the parts of its light. All that follows is small compute work on that: how near everything
 * really is, mean depths, shade and cells.
 */
internal object ClothesShaders {
    /** Where the depth buffer has a place that is so near, in meters. 0 of the buffer is nothing at all. */
    private const val DEPTH = """
float deep(float z) { return (z + 0.25) / 1.25 * 2.0 - 1.0; }
"""
    private const val NEAR = """
uniform sampler2D uNear;
float near(ivec2 p) { return texelFetch(uNear, p, 0).r; }
"""
    private const val GROUP = """
layout(local_size_x = 64) in;
uniform int uCount;
"""

    /** For each corner of a sheet: its first point and how many there are in a row; in which share of the way to the next point it is, of how many, and [BACK]; and how far it stands off. */
    private const val PATTERNS = """
layout(std430, binding = 1) readonly buffer Patterns { uvec4 patterns[]; };
"""

    /** For each corner of a sheet the ones to its left and right, above and below it. */
    private const val BESIDE = """
layout(std430, binding = 2) readonly buffer Beside { ivec4 beside[]; };
"""

    /** In the third number of a pattern: the sheet looks away from the viewer. */
    const val BACK = 1 shl 16

    /** Lays the corners of all sheets between their points: [Sheet.spread]. */
    const val SPREAD = HEAD + GROUP + PATTERNS + """
layout(std430, binding = 0) readonly buffer Points { vec4 points[]; };
layout(std430, binding = 3) writeonly buffer At { vec4 at[]; };
vec4 weights(float t) {
    float s = 1.0 - t;
    return vec4(s * s * s, 3.0 * t * t * t - 6.0 * t * t + 4.0, -3.0 * t * t * t + 3.0 * t * t + 3.0 * t + 1.0, t * t * t) / 6.0;
}
void main() {
    uint i = gl_GlobalInvocationID.x;
    if (int(i) >= uCount) return;
    uvec4 is = patterns[i];
    float finer = float(is.z >> 8 & 15u);
    vec4 across = weights(float(is.z & 15u) / finer);
    vec4 down = weights(float(is.z >> 4 & 15u) / finer);
    vec3 sum = vec3(0.0);
    for (uint r = 0u; r < 4u; r++) {
        uint p = is.x + r * is.y;
        sum += (points[p].xyz * across.x + points[p + 1u].xyz * across.y + points[p + 2u].xyz * across.z + points[p + 3u].xyz * across.w) * down[r];
    }
    at[i] = vec4(sum, 1.0);
}
"""
    private const val LOOK = """
vec3 look(uint i) {
    ivec4 b = beside[i];
    vec3 n = cross(at[b.y].xyz - at[b.x].xyz, at[b.w].xyz - at[b.z].xyz);
    return n * (((patterns[i].z & ${BACK}u) != 0u ? -1.0 : 1.0) / sqrt(dot(n, n) + 1e-20));
}
"""

    /** Lets what is filled stand off from its points. */
    const val SWELL = HEAD + GROUP + PATTERNS + BESIDE + """
layout(std430, binding = 0) readonly buffer At { vec4 at[]; };
layout(std430, binding = 3) writeonly buffer To { vec4 to[]; };
""" + LOOK + """
void main() {
    uint i = gl_GlobalInvocationID.x;
    if (int(i) >= uCount) return;
    to[i] = vec4(at[i].xyz + look(i) * uintBitsToFloat(patterns[i].w), 1.0);
}
"""

    /** Where each corner looks. */
    const val LOOKS = HEAD + GROUP + PATTERNS + BESIDE + """
layout(std430, binding = 0) readonly buffer At { vec4 at[]; };
layout(std430, binding = 3) writeonly buffer Looks { vec4 looks[]; };
""" + LOOK + """
void main() {
    uint i = gl_GlobalInvocationID.x;
    if (int(i) >= uCount) return;
    looks[i] = vec4(look(i), 0.0);
}
"""

    /** As many of them as there may be in a picture. */
    const val MOST_BODIES = 48

    /** Puts what keeps its form where it is: [Solid.put]. For each corner its place and how it looks, and then the same of what it may fold into. */
    const val BODIES = HEAD + GROUP + """
layout(std430, binding = 0) readonly buffer Bodies { vec4 bodies[]; };
layout(std430, binding = 1) writeonly buffer To { vec4 to[]; };
layout(std430, binding = 2) writeonly buffer Looks { vec4 looks[]; };
layout(std140, binding = 0) uniform Poses { vec4 poses[${MOST_BODIES * 4}]; };
uniform int uFirst;
void main() {
    int i = int(gl_GlobalInvocationID.x);
    if (i >= uCount) return;
    vec4 a = bodies[i * 4];
    int body = int(a.w) * 4;
    vec4 last = poses[body + 3];  // what it is not drawn above, and how much of the other one is in it
    vec4 p = vec4(mix(a.xyz, bodies[i * 4 + 2].xyz, last.y), 1.0);
    vec3 n = mix(bodies[i * 4 + 1].xyz, bodies[i * 4 + 3].xyz, last.y);
    vec4 x = poses[body];
    vec4 y = poses[body + 1];
    vec4 z = poses[body + 2];
    to[uFirst + i] = vec4(dot(x, p), max(last.x, dot(y, p)), dot(z, p), 1.0);
    looks[uFirst + i] = vec4(dot(x.xyz, n), dot(y.xyz, n), dot(z.xyz, n), 0.0);
}
"""

    /** Takes the corners of a collar as they have been worked out: all x, all y and so on. */
    const val GIVEN = HEAD + GROUP + """
layout(std430, binding = 0) readonly buffer Given { float given[]; };
layout(std430, binding = 1) writeonly buffer To { vec4 to[]; };
layout(std430, binding = 2) writeonly buffer Looks { vec4 looks[]; };
uniform int uFirst;
uniform int uFrom;
void main() {
    int i = int(gl_GlobalInvocationID.x);
    if (i >= uCount) return;
    int k = uFrom + i;
    to[uFirst + i] = vec4(given[k], given[k + uCount], given[k + uCount * 2], 1.0);
    looks[uFirst + i] = vec4(given[k + uCount * 3], given[k + uCount * 4], given[k + uCount * 5], 0.0);
}
"""

    /** As many meshes as one picture may be made of. */
    const val MOST_MESHES = 160

    /** Numbers for each of them in [VERTEX]. */
    const val MESH_NUMBERS = 12
    const val VERTEX = HEAD + DEPTH + """
layout(location = 0) in vec4 aAt;
layout(location = 1) in vec4 aLooks;
layout(location = 2) in vec3 aPattern;  // where it is on its pattern, m, and its mesh
layout(std140, binding = 0) uniform Meshes { vec4 meshes[${MOST_MESHES * 3}]; };
uniform vec3 uCanvas;  // samples to a meter, and where the corner of everything is, in samples
uniform vec2 uSize;
uniform vec2 uPitch;
uniform int uBack;     // the back of what has two sides is drawn now
out vec3 vAt;
out vec3 vLooks;
out vec2 vPattern;
flat out vec4 vArt;
flat out vec4 vFrom;
flat out vec2 vGives;
void main() {
    int mesh = int(aPattern.z) * 3;
    vec4 is = meshes[mesh];  // drawn so much nearer than it is, what it gives way by from the front and the back, and how much of it is there
    vAt = aAt.xyz;
    vLooks = aLooks.xyz;
    vPattern = aPattern.xy;
    vArt = meshes[mesh + 1];
    vFrom = meshes[mesh + 2];
    float yields = uBack == 1 ? is.z : is.y;
    vGives = vec2(yields, is.w);
    if (is.w <= 0.0) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    vec2 p = vec2(vAt.x, vAt.y * uPitch.y + vAt.z * uPitch.x) * uCanvas.x + uCanvas.yz;
    gl_Position = vec4(p / uSize * 2.0 - 1.0, deep(vAt.z * uPitch.y - vAt.y * uPitch.x + is.x - yields), 1.0);
}
"""

    /** What a sample shows, and the parts of its light: [LifeCanvas.paint]. Only where something comes out of the grid of cells has each of them to be asked. */
    fun fragment(hasShares: Boolean) = HEAD + GRAIN + """
in vec3 vAt;
in vec3 vLooks;
in vec2 vPattern;
flat in vec4 vArt;   // where its pattern is among all of them, and how large, in dots
flat in vec4 vFrom;  // its corner, m, dots to a meter, and the dye of its inside or 0
flat in vec2 vGives;
layout(location = 0) out vec4 oLight;
layout(location = 1) out vec4 oKind;
uniform sampler2D uArt;
uniform sampler2D uDyes;
uniform vec2 uPitch;
uniform vec3 uLamp;
uniform vec2 uBright;  // the light from everywhere and the lamp
uniform int uBack;
uniform int uFine;
void main() {
    vec3 e1 = dFdx(vAt);
    vec3 e2 = dFdy(vAt);
    vec2 d1 = dFdx(vPattern);
    vec2 d2 = dFdy(vPattern);
    ${if (hasShares) "if (vGives.y < 1.0 && grainAt(ivec2(gl_FragCoord.xy) / uFine) >= vGives.y) discard;" else ""}
    vec3 n = uBack == 1 ? -vLooks : vLooks;
    vec2 is = vec2(vFrom.w, 0.0);
    if (uBack == 0 || is.x == 0.0) {
        vec4 art = texelFetch(uArt, ivec2(vArt.xy) + clamp(ivec2((vPattern - vFrom.xy) * vFrom.z + 1.0), ivec2(0), ivec2(vArt.zw) - 1), 0);
        is = art.xy;
        float det = d1.x * d2.y - d2.x * d1.y;
        // Along the pattern, for what stands out of the cloth
        if (art.zw != vec2(0.0) && det != 0.0) n -= ((e1 * d2.y - e2 * d1.y) * art.z + (e2 * d1.x - e1 * d2.x) * art.w) / det;
    }
    n /= sqrt(dot(n, n) + 1e-12);
    n = vec3(n.x, n.y * uPitch.y + n.z * uPitch.x, n.z * uPitch.y - n.y * uPitch.x);
    vec4 stuff = texelFetch(uDyes, ivec2(${Dye.TONES}, int(is.x)), 0);  // how light creeps around it, its sheen, its gloss and how small that is
    float away = 1.0 - max(0.0, n.z);
    float half0 = dot(n, vec3(${LifeCanvas.HALF_X}, ${LifeCanvas.HALF_Y}, ${LifeCanvas.HALF_Z}));
    float glint = stuff.z > 0.0 && half0 > 0.0 ? stuff.z * pow(floor(min(half0, 1.0) * 255.0) / 255.0, stuff.w) : 0.0;
    oLight = vec4(uBright.x * (0.62 - 0.38 * n.y), uBright.y * max(0.0, (dot(n, uLamp) + stuff.x) / (1.0 + stuff.x)), stuff.y * away * away, is.y);
    oKind = vec4(is.x, glint, vGives.x, 1.0);
}
"""

    /**
     * How near everything is, now that it is known what is seen: without what it has given way by, and with the wall and the
     * floor behind it. Beyond the edge of the picture it goes on as it is there.
     */
    const val RELIEF = HEAD + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32f, binding = 0) writeonly uniform highp image2D uTo0;
uniform sampler2D uDepth;
uniform sampler2D uKind;
uniform ivec2 uFrom;
uniform ivec2 uTo;
uniform ivec2 uLast;
uniform vec4 uGround;  // samples to a meter, the row of y = 0, where the floor is, m, and how far down the picture that begins
uniform vec2 uPitch;
void main() {
    ivec2 p = uFrom + ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(p, uTo))) return;
    ivec2 q = min(p, uLast);
    float d = texelFetch(uDepth, q, 0).r;
    float z;
    if (d > 0.0) z = d * 1.25 - 0.25 + texelFetch(uKind, q, 0).z; else {
        float y = (float(q.y) + 0.5 - uGround.y) / uGround.x;
        z = y <= uGround.w || uPitch.x < 0.01 ? -y * uPitch.x / uPitch.y : (y - uGround.w) / uPitch.x * uPitch.y - uGround.z * uPitch.x;
    }
    imageStore(uTo0, p, vec4(z));
}
"""

    /** Mean depths are written down as numbers from 0 to 1: of so many meters, from half a meter behind the wall on. */
    private const val ROOM = "2.0"
    private const val BEHIND = "0.5"

    /** The mean depth around each sample, near and wide, along its row. */
    const val ROWS = HEAD + """
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform uimage2D uMeans;
uniform sampler2D uNear;
uniform ivec2 uRadius;
uniform ivec2 uFrom;
uniform ivec2 uTo;
void main() {
    ivec2 p = uFrom + ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(p, uTo))) return;
    vec2 per = 1.0 / vec2(textureSize(uNear, 0));
    vec2 sum = vec2(0.0);
    // Two at a time: the places between two samples and two rows, of which the upper counts
    for (int k = -uRadius.y; k <= uRadius.y; k += 2) {
        vec2 z = textureGather(uNear, vec2(p + ivec2(k + 1, 1)) * per).wz;
        if (k == uRadius.y) z.y = 0.0;
        sum += vec2(abs(k) <= uRadius.x ? z.x : 0.0, z.x);
        sum += vec2(abs(k + 1) <= uRadius.x ? z.y : 0.0, z.y);
    }
    imageStore(uMeans, p, uvec4(packUnorm2x16((sum / vec2(2 * uRadius + 1) + $BEHIND) / $ROOM)));
}
"""

    /** Lets light fall on the samples and makes cells of them: [LifeCanvas]' light and resolve, with [fine] x [fine] samples to a cell. */
    fun cells(fine: Int) = HEAD + NEAR + GRAIN + PACK_ARGB + BOX + CellShaders.LIT_AT + CellShaders.meanAt(ROOM) + """
const int F = $fine;
const int ALL = F * F;
layout(local_size_x = 8, local_size_y = 8) in;
layout(r32ui, binding = 0) writeonly uniform uimage2D uCells;
uniform sampler2D uLight;
uniform sampler2D uKind;
uniform sampler2D uDyes;
uniform ivec2 uTo;
uniform vec3 uRoom;
uniform vec3 uShade;
float lightAt(ivec2 p, float z, float lit, float glint) {
    vec2 mean = meanAt(p) - $BEHIND;
    float open = (1.0 - clamp((mean.x - z) * ${LifeCanvas.CREASES}, 0.0, 0.65)) * (1.0 - clamp((mean.y - z) * ${LifeCanvas.LAYERS}, 0.0, 0.6));
    vec4 parts = texelFetch(uLight, p, 0);
    return parts.x * open + parts.y * (0.25 + 0.75 * lit) * (0.4 + 0.6 * open) + parts.z * open * (0.4 + 0.6 * lit) + glint * lit + parts.w * (0.35 + 0.65 * open);
}
void main() {
    ivec2 cell = ivec2(gl_GlobalInvocationID.xy);
    if (any(greaterThanEqual(cell, uTo))) return;
    if (isOutside(cell * F)) {
        imageStore(uCells, cell, uvec4(0u));
        return;
    }
    int dyes[ALL];
    int counts[ALL];
    float sums[ALL];
    int kinds = 0;
    int covered = 0;
    float shade = 0.0;
    for (int n = 0; n < ALL; n++) {
        ivec2 p = cell * F + ivec2(n % F, n / F);
        float z = near(p);
        float lit = litAt(p, z);
        vec2 kind = texelFetch(uKind, p, 0).xy;
        int dye = int(kind.x + 0.5);
        if (dye == 0) {
            shade += 1.0 - lit;
            continue;
        }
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
        sums[k] += lightAt(p, z, lit, kind.y);
    }
    float grain = grainAt(cell);
    if (covered * 2 < ALL) {
        int step0 = int(floor(shade / float(ALL - covered) * ${LifeCanvas.WALL_SHADE} * ${LifeCanvas.SHADE_TONES}.0 + grain));
        imageStore(uCells, cell, uvec4(step0 <= 0 ? 0u : argb(float(step0 * 255 / ${LifeCanvas.SHADE_TONES}), uShade)));
        return;
    }
    int best = 0;
    for (int k = 1; k < kinds; k++) if (counts[k] > counts[best]) best = k;
    float value = clamp(sums[best] / float(counts[best]), 0.0, 1.0) * ${Dye.TONES - 1}.0;
    float base = floor(value);
    float part = (value - base - 0.5) * ${LifeCanvas.GRAIN} + 0.5;
    int tone = clamp(int(base) + (part > grain ? 1 : 0), 0, ${Dye.TONES - 1});
    imageStore(uCells, cell, uvec4(argb(255.0, floor(min(vec3(255.0), texelFetch(uDyes, ivec2(tone, dyes[best]), 0).rgb * uRoom)))));
}
"""
}
