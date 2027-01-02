package com.sleetweather.core.shaders.gpu

import com.sleetweather.core.shaders.wardrobe.LifeCanvas

/** What the programs of the tree and of the clothes have in common: both do with the GPU what [LifeCanvas] does, and with its numbers. */
internal object CellShaders {
    const val HEAD = """#version 310 es
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp usampler2D;
precision highp image2D;
precision highp uimage2D;
"""

    const val GRAIN = """
uniform sampler2D uGrains;
float grainAt(ivec2 p) { return texelFetch(uGrains, p & 7, 0).r; }
"""

    const val PACK_ARGB = """
uint argb(float a, vec3 rgb) { return uint(a) << 24 | uint(rgb.r) << 16 | uint(rgb.g) << 8 | uint(rgb.b); }
vec3 rgbOf(uint c) { return vec3(float(c >> 16 & 255u), float(c >> 8 & 255u), float(c & 255u)); }
vec4 shown(uint c) { float a = float(c >> 24); return vec4(floor(rgbOf(c) * a / 255.0 + 0.5), a) / 255.0; }
"""

    /** Around it there is nothing, and no shade either. */
    const val BOX = """
uniform ivec4 uBox;
bool isOutside(ivec2 p) { return any(lessThan(p, uBox.xy)) || any(greaterThanEqual(p, uBox.zw)); }
"""

    /** The shade of what stands between a place and the light, for whoever has a near() that says how near a place is: [LifeCanvas.shadeSteps]. */
    const val LIT_AT = """
uniform ivec2 uShift[7];
uniform vec2 uStep[7];  // how much higher something has to be to throw a shade from there, and how soft that is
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
"""

    /** The mean depths around a place, near and wide, from those along the rows, which are numbers from 0 to 1 that stand for so many meters. */
    fun meanAt(meters: String) = """
uniform usampler2D uMeans;
uniform ivec2 uRadius;
vec2 meanAt(ivec2 p) {
    vec2 mean = vec2(0.0);
    vec2 per = 1.0 / vec2(textureSize(uMeans, 0));
    for (int k = -uRadius.y; k <= uRadius.y; k += 2) {
        uvec2 m = textureGather(uMeans, vec2(p + ivec2(1, k + 1)) * per).wx;
        vec2 row = unpackUnorm2x16(m.x);
        mean += vec2(abs(k) <= uRadius.x ? row.x : 0.0, row.y);
        row = k < uRadius.y ? unpackUnorm2x16(m.y) : vec2(0.0);
        mean += vec2(abs(k + 1) <= uRadius.x ? row.x : 0.0, row.y);
    }
    mean *= $meters / vec2(2 * uRadius + 1);
    return mean;
}
"""

    /** Hands the cells to the screen: a window has its first row below. */
    const val SHOW_VERTEX = HEAD + """
void main() { gl_Position = vec4(vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0), 0.0, 1.0); }
"""

    /** A cell of uKept at p, as a window wants it. */
    const val SHOWN = "shown(texelFetch(uKept, p, 0).r)"

    const val SHOW = HEAD + PACK_ARGB + """
uniform usampler2D uKept;
layout(location = 0) out vec4 oColor;
void main() {
    ivec2 p = ivec2(gl_FragCoord.xy);
    p.y = textureSize(uKept, 0).y - 1 - p.y;
    oColor = $SHOWN;
}
"""
}
