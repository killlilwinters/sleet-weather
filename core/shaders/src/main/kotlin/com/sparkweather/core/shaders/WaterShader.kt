package com.sparkweather.core.shaders

import com.sparkweather.core.shaders.WaterOptics.APRON_DP
import com.sparkweather.core.shaders.WaterOptics.APRON_RISES
import com.sparkweather.core.shaders.WaterOptics.BRIGHT
import com.sparkweather.core.shaders.WaterOptics.CLEAREST
import com.sparkweather.core.shaders.WaterOptics.CLEAR_DP
import com.sparkweather.core.shaders.WaterOptics.CLEAR_STEPS
import com.sparkweather.core.shaders.WaterOptics.COVER_STEPS
import com.sparkweather.core.shaders.WaterOptics.CREST_DP
import com.sparkweather.core.shaders.WaterOptics.DEEPENS_DP
import com.sparkweather.core.shaders.WaterOptics.DIFFUSE_DP
import com.sparkweather.core.shaders.WaterOptics.DROP_BENDS
import com.sparkweather.core.shaders.WaterOptics.EDGE_BENDS_DP
import com.sparkweather.core.shaders.WaterOptics.EDGE_DP
import com.sparkweather.core.shaders.WaterOptics.EYE_AWAY
import com.sparkweather.core.shaders.WaterOptics.FLASH_BLUE
import com.sparkweather.core.shaders.WaterOptics.FLASH_GREEN
import com.sparkweather.core.shaders.WaterOptics.FLASH_RED
import com.sparkweather.core.shaders.WaterOptics.FLECK_DP
import com.sparkweather.core.shaders.WaterOptics.FOAM_DEEP_DP
import com.sparkweather.core.shaders.WaterOptics.GATHERS
import com.sparkweather.core.shaders.WaterOptics.GLINT_MIRRORS
import com.sparkweather.core.shaders.WaterOptics.GLITTERS
import com.sparkweather.core.shaders.WaterOptics.GLOW_STEPS
import com.sparkweather.core.shaders.WaterOptics.GRAIN_COLUMNS
import com.sparkweather.core.shaders.WaterOptics.GRAIN_LIGHT
import com.sparkweather.core.shaders.WaterOptics.GRAIN_ROWS
import com.sparkweather.core.shaders.WaterOptics.GROUND_SHINES
import com.sparkweather.core.shaders.WaterOptics.GROUND_SHINES_DP
import com.sparkweather.core.shaders.WaterOptics.HALO_DP
import com.sparkweather.core.shaders.WaterOptics.HALO_FAR
import com.sparkweather.core.shaders.WaterOptics.HALO_NEAR
import com.sparkweather.core.shaders.WaterOptics.HOLE_DP
import com.sparkweather.core.shaders.WaterOptics.KEEPS_DP
import com.sparkweather.core.shaders.WaterOptics.LACE
import com.sparkweather.core.shaders.WaterOptics.LEAVES_BLUE
import com.sparkweather.core.shaders.WaterOptics.LEAVES_GREEN
import com.sparkweather.core.shaders.WaterOptics.LEAVES_RED
import com.sparkweather.core.shaders.WaterOptics.LONG_BENDS
import com.sparkweather.core.shaders.WaterOptics.LONG_DP
import com.sparkweather.core.shaders.WaterOptics.LONG_X
import com.sparkweather.core.shaders.WaterOptics.LONG_Z
import com.sparkweather.core.shaders.WaterOptics.LOOKS
import com.sparkweather.core.shaders.WaterOptics.MIRRORS
import com.sparkweather.core.shaders.WaterOptics.MORE_SHELLS_ACROSS
import com.sparkweather.core.shaders.WaterOptics.MORE_SHELLS_DOWN
import com.sparkweather.core.shaders.WaterOptics.MOST_OVER_SAND_DP
import com.sparkweather.core.shaders.WaterOptics.NET_LIGHT
import com.sparkweather.core.shaders.WaterOptics.NET_X
import com.sparkweather.core.shaders.WaterOptics.NET_Z
import com.sparkweather.core.shaders.WaterOptics.PATCHY
import com.sparkweather.core.shaders.WaterOptics.PATCH_X
import com.sparkweather.core.shaders.WaterOptics.PATCH_Z
import com.sparkweather.core.shaders.WaterOptics.QUIET_EDGE_DP
import com.sparkweather.core.shaders.WaterOptics.QUIET_MOST
import com.sparkweather.core.shaders.WaterOptics.RAGGED_DP
import com.sparkweather.core.shaders.WaterOptics.SAND_BEHIND
import com.sparkweather.core.shaders.WaterOptics.SAND_DEEPENS
import com.sparkweather.core.shaders.WaterOptics.SAND_DEEPENS_DP
import com.sparkweather.core.shaders.WaterOptics.SAND_SHINES
import com.sparkweather.core.shaders.WaterOptics.SAND_STEPS
import com.sparkweather.core.shaders.WaterOptics.SAND_VEILS
import com.sparkweather.core.shaders.WaterOptics.SCATTERS_DP
import com.sparkweather.core.shaders.WaterOptics.SHEET_DP
import com.sparkweather.core.shaders.WaterOptics.SHELLS_ACROSS
import com.sparkweather.core.shaders.WaterOptics.SHELLS_DOWN
import com.sparkweather.core.shaders.WaterOptics.SHELLS_FROM
import com.sparkweather.core.shaders.WaterOptics.SHELL_WET
import com.sparkweather.core.shaders.WaterOptics.SHORT_BENDS
import com.sparkweather.core.shaders.WaterOptics.SHORT_DP
import com.sparkweather.core.shaders.WaterOptics.SHORT_X
import com.sparkweather.core.shaders.WaterOptics.SHORT_Z
import com.sparkweather.core.shaders.WaterOptics.SKEW
import com.sparkweather.core.shaders.WaterOptics.SOFTENS
import com.sparkweather.core.shaders.WaterOptics.SOFT_DP
import com.sparkweather.core.shaders.WaterOptics.SOFT_GLINT
import com.sparkweather.core.shaders.WaterOptics.THICK
import com.sparkweather.core.shaders.WaterOptics.THIN_DP
import com.sparkweather.core.shaders.WaterOptics.THIN_FROM_DP
import com.sparkweather.core.shaders.WaterOptics.THIN_TO_DP
import com.sparkweather.core.shaders.WaterOptics.THROUGH_SHEET
import com.sparkweather.core.shaders.WaterOptics.THROWN_FROM_DP
import com.sparkweather.core.shaders.WaterOptics.THROWN_TO_DP
import com.sparkweather.core.shaders.WaterOptics.THROWS_OUT
import com.sparkweather.core.shaders.WaterOptics.TONGUES_DP
import com.sparkweather.core.shaders.WaterOptics.TONGUES_X
import com.sparkweather.core.shaders.WaterOptics.TONGUES_Z
import com.sparkweather.core.shaders.WaterOptics.TORN_DP
import com.sparkweather.core.shaders.WaterOptics.TORN_OVER_DP
import com.sparkweather.core.shaders.WaterOptics.VEIL_DEEPENS_DP
import com.sparkweather.core.shaders.WaterOptics.WAVES_BEND_DP
import com.sparkweather.core.shaders.WaterOptics.WAVES_SHINE
import com.sparkweather.core.shaders.WaterOptics.WAVES_STRAIGHT
import com.sparkweather.core.shaders.WaterOptics.WET_DP
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Water thinner than the way between two looks is looked for at so many places between them at the most. */
private const val MOST_PARTS = 8

/**
 * The picture of the water, one pixel of it to a cell. It says of each cell what [WaterPainter] says, and
 * the two follow each other: change one and you change the other.
 *
 * Seen through the front glass from a little above, so behind the edge of the water there is its surface as
 * far as the back of the tank, and below it one looks into the water. All it knows of the water is in
 * `uData`, see [WaterAtlas]. A cell has one of the colors of the light, and the 8x8 Bayer matrix decides
 * between two that are next to each other.
 *
 * Where water is thin, `uBehind` shows through it: the sky behind the card, bent by the surface. Each cell
 * says how far and how much of it is left, and deeper down it is swallowed.
 */
internal const val WATER_AGSL = """
uniform shader uBehind;    // What is behind the card, one pixel to a cell, the rim included
uniform shader uData;      // Numbers, not colors: see WaterAtlas
uniform shader uRipples;   // A sheet of small waves that repeats: height, and how steep it is across and along
uniform shader uNet;       // The holes in foam, which repeat too
uniform float4 uCard;      // Cells inside the rim, across and down; size of a cell, dp; radius of the corners, cells
uniform float4 uFrom;      // Where the first of them begins in the tank, dp; first column and width of the sand's grain
uniform float4 uTank;      // Width, floor and middle of the tank, and how far it has travelled, dp
uniform float4 uEye;       // The eye, across and down; the sun or moon, across; no drop is higher than this
uniform float4 uGrid;      // Of the surface: way between two points, dp; points, first row, and the row after the last
uniform float4 uFoam;      // Of the tank: size of a cell, dp; columns, first row, and the row after the last
uniform float4 uSmall;     // How far the two sheets of small waves have moved
uniform float4 uLamp;      // How strong the sun or moon is, how high and how far away; light of the water itself
uniform float4 uSky;       // Light of the sky, low and high; how far the tatters of thrown water have moved
uniform float uMirror[${WaterLight.MIRRORS}];
uniform float4 uDisc;      // Sun or moon behind the card: across, down and radius, dp in the tank; how it glows, 0 for none
uniform float4 uFlash;     // Lightning, the same
uniform float3 uTakes;     // What a dp of water takes of a light behind it, and what each dp over it takes besides
uniform float3 uDeepTakes;
uniform float4 uBright;    // Brighter than this nothing gets, 1 for white; how much the brightest glints are over white
uniform float3 uSandTakes; // What a dp of it takes of the light on the sand
uniform float3 uVeil[2];   // The light of the water itself before the sand, at its edge and in the deep
uniform float4 uWords;     // Cells behind words, across and down; from slice 0 to slice 4 of the foam; 0 for water that is opaque

const float NONE = -1.0;
const float LAST = 1.001;

float bayer2(float2 a) {
    a = floor(a);
    return fract(a.x * 0.5 + a.y * a.y * 0.75);
}

float bayer8(float2 p) {
    p = mod(p, 8.0);
    return bayer2(p) + 0.25 * bayer2(0.5 * p) + 0.0625 * bayer2(0.25 * p);
}

// The side walls of a full tank are mirrors to whoever looks through its front
float mirrored(float x) {
    return x < 0.0 ? min(-x, uTank.x) : (x > uTank.x ? max(2.0 * uTank.x - x, 0.0) : x);
}

float sheet(float2 p) { return uRipples.eval(p * ${WaterRipples.SIZE}.0 + 0.5).r; }
float2 steepness(float2 p) { return uRipples.eval(p * ${WaterRipples.SIZE}.0 + 0.5).gb; }
float net(float2 p) { return uNet.eval(p * ${FoamNet.PER_HOLE}.0).r; }

// What there is one of for each place across, from one of the first rows
float4 across(float x, float row) {
    return float4(uData.eval(float2(clamp(x / uGrid.x, 0.0, uGrid.y - LAST), row) + 0.5));
}

// How thick the water lies on the beach, dp, and how wet the sand is. Further back its edge is ahead here and behind there
float2 shore(float x, float deep) {
    float at = x + $TONGUES_DP * sheet(float2((x + uTank.w) * $TONGUES_X, deep * $TONGUES_Z) + uSmall.xy * 3.0);
    return float2(uData.eval(float2(clamp((at + $APRON_DP) / (uTank.x + ${2f * APRON_DP}), 0.0, 1.0) * (uGrid.y - 1.0), ${WaterAtlas.RIPPLES + 2}.0) + 0.5).gb);
}

// Distance to the surface, less than 0 in the water, how bright it is there and through how much water light
// has come. In points of the grid
float3 water(float2 g) {
    return float3(uData.eval(float2(g.x, g.y - uGrid.z + ${WaterAtlas.HEAD}.0) + 0.5).rgb);
}

float3 waterAt(float2 p) {
    return water(clamp(p / uGrid.x, float2(0.0, uGrid.z), uGrid.yw - LAST));
}

float tone(float light, float tones, float dither) {
    return min(floor(clamp(light, 0.0, 0.999) * (tones - 1.0) + dither), tones - 1.0);
}

float dropAt(float2 g) {
    return float(uData.eval(float2(g.x, g.y - uGrid.z + ${WaterAtlas.HEAD}.0) + 0.5).a);
}

// A drop (1) or a large bubble (2) in this cell, seen from one of the four points around it, and the way to it
float3 dropFrom(float2 g, float2 p) {
    float code = dropAt(g) - 1.0;
    if (code < 0.0) return float3(0.0);
    bool isSpray = code < ${WaterAtlas.IS_BUBBLE}.0;
    code = mod(code, ${WaterAtlas.IS_BUBBLE}.0);
    float down = floor(code / ${WaterAtlas.DROP_STEPS}.0);
    float2 off = g * uGrid.x + (float2(code - down * ${WaterAtlas.DROP_STEPS}.0, down) * ${2f / (WaterAtlas.DROP_STEPS - 1)} - 1.0) * ${WaterAtlas.DROP_REACH_DP} - p;
        // Smaller than a cell it fills the one it is in
    bool isHit = $FLECK_DP <= 0.75 * uCard.z ? max(abs(off.x), abs(off.y)) <= 0.5 * uCard.z : dot(off, off) < $FLECK_DP * $FLECK_DP;
    return isHit ? float3(isSpray ? 1.0 : 2.0, off) : float3(0.0);
}

float3 drop(float2 p) {
    float2 g = p / uGrid.x;
    float2 most = uGrid.yw - 1.0;
    float2 near = clamp(floor(g + 0.5), float2(0.0, uGrid.z), most);
    if (dropAt(near) <= 0.0) return float3(0.0);
    float2 a = clamp(floor(g), float2(0.0, uGrid.z), most);
    float2 b = min(a + 1.0, most);
    float3 found = dropFrom(a, p);
    if (found.x != 1.0) { float3 next = dropFrom(float2(b.x, a.y), p); if (next.x > 0.0) found = next; }
    if (found.x != 1.0) { float3 next = dropFrom(float2(a.x, b.y), p); if (next.x > 0.0) found = next; }
    if (found.x != 1.0) { float3 next = dropFrom(b, p); if (next.x > 0.0) found = next; }
    return found;
}

// How much foam lies around a place, 1 where it covers the water
float foamAt(float2 p, float deep) {
    float2 g = clamp(p / uFoam.x - 0.5, float2(0.0, uFoam.z), uFoam.yw - LAST);
    g.y += uGrid.w - uGrid.z - uFoam.z + ${WaterAtlas.HEAD}.0;
    float slice = clamp(deep, 0.0, 1.0) * (${WaterFroth.SLICES}.0 - LAST);
    float much = 0.0;
    if (slice < 4.0) much += dot(float4(uData.eval(g + 0.5)), clamp(1.0 - abs(slice - float4(0.0, 1.0, 2.0, 3.0)), 0.0, 1.0));
    if (slice > 3.0) much += dot(float4(uData.eval(g + float2(uWords.z + 0.5, 0.5))), clamp(1.0 - abs(slice - float4(4.0, 5.0, 6.0, 7.0)), 0.0, 1.0));
    return much;
}

// How white it is there. Fresh foam is a closed cover, then it tears into a net and then into flecks
float foam(float2 p, float deep, float falls, float small, float share) {
    float2 skin = across(p.x, ${WaterAtlas.SKIN}.0).rg;
    if (skin.g <= 0.0) return 0.0;
    float from = p.x + uTank.w + skin.r;
    float ragged = sheet(float2(from * $PATCH_X, deep * $PATCH_Z + 0.21));
    float much = foamAt(float2(p.x + small * 5.0 + ragged * $RAGGED_DP, p.y), deep / $THICK) * share * max(0.0, 1.0 + ragged * $PATCHY);
    if (much <= 0.02) return 0.0;
    float2 u = float2(from, deep + falls) / $HOLE_DP;
    float fine = net(u * 2.7 + float2(0.37, 0.0));
    float holes = net(u) * 0.65 + fine * 0.35;
    much = min(much, 1.3);
    return smoothstep(holes - 0.16, holes + 0.16, much * (1.42 - 0.40 * much) * 1.25 - 0.12) * (0.70 + 0.30 * (1.0 - fine));
}

float grain(float2 cell) {
    float2 at = float2(cell.x + uFrom.z, uCard.y - 1.0 - cell.y);
    return sheet(float2(at.x * uFrom.w, mod(at.y, $GRAIN_ROWS.0) * uCard.z * 0.031)) * $GRAIN_LIGHT;
}

bool isShell(float2 cell) {
    float2 at = float2(cell.x + uFrom.z, uCard.y - 1.0 - cell.y);
    return sheet(at * float2($SHELLS_ACROSS, $SHELLS_DOWN)) + sheet(at.yx * float2($MORE_SHELLS_DOWN, $MORE_SHELLS_ACROSS)) > $SHELLS_FROM;
}

// The net of light on sand under water, 0 to 1
float lightNet(float x, float deep) {
    float2 u = float2(x * $NET_X, deep * $NET_Z);
    float line = 1.0 - min(abs(sheet(u + uSmall.xy * 2.0) + sheet(u.yx * 0.83 + uSmall.zw * 2.0)) * 2.4, 1.0);
    return line * line;
}

// How far the small waves have what is behind them seen from its place, dp
float2 wavesBend(float2 p, float deep) {
    float2 u = float2((p.x + uTank.w) * $LONG_X, deep * $LONG_Z) + uSmall.xy;
    return steepness(u) * float2(${LONG_DP * LONG_X * WAVES_BEND_DP}, ${LONG_DP * LONG_Z * WAVES_BEND_DP});
}

// Through how much of the water one sees what is behind it, and from where. At its edge the surface is
// round, as that of a drop: there it turns what is behind it upside down
float3 clear(float2 p, float d, float under) {
    float left = exp(-under / $CLEAR_DP) * $CLEAREST;
    if (left < 0.02) return float3(0.0);
    float2 bend = wavesBend(p, p.y);
    float edge = 1.0 + d / $EDGE_DP;
    if (edge > 0.0) {
        float2 g = clamp(p / uGrid.x, float2(1.0, uGrid.z + 1.0), uGrid.yw - 1.0 - LAST);
        float2 away = float2(water(g + float2(1.0, 0.0)).x - water(g - float2(1.0, 0.0)).x, water(g + float2(0.0, 1.0)).x - water(g - float2(0.0, 1.0)).x);
        bend -= away / max(length(away), 0.5) * edge * edge * $EDGE_BENDS_DP;
    }
    return float3(bend, left);
}

// Below the edge of the water: what comes back from its depth. d is how far the edge is, less than 0
float inside(float2 p, float d, float shine, float under, float sand, float sun, float dither, inout float3 through, inout float3 glows, inout float2 wet) {
    if (d > -$FOAM_DEEP_DP) {
        // Foam at the front glass, with its lower side in the water
        float white = foam(p, 0.0, 0.0, across(p.x, ${WaterAtlas.RIPPLES + 2}.0).r, 1.0 + d / $FOAM_DEEP_DP * 0.8);
        if (white > 0.15 + 0.6 * dither) return white > 0.65 + 0.4 * dither ? ${Tone.FOAM}.0 : ${Tone.FOAM_SHADE}.0;
    }
    if (shine > 1.0 && shine - 1.0 > 0.5 * dither) return ${Tone.FOAM_DEEP}.0;
    // Low down one sees the sand that lies further back, and the water in between
    float up = sand - p.y;
    float back = (sand - uEye.y) * ${1f - 1f / (1f + THICK / EYE_AWAY)};
    through = clear(p, d, under);
    glows = float3(under, 1.0, 1.0);
    float water = tone(shine, ${WaterLight.DEPTHS}.0, dither);
    if (up >= back) return water;
    float deep = up / back * $THICK;
    float light = 0.34 + shine * 0.45 + uLamp.x * (0.10 * min(sun, 2.4) + $NET_LIGHT * exp(-under / $DIFFUSE_DP) * lightNet(p.x + uTank.w, deep));
    wet = float2(under + deep * $SAND_BEHIND, water);
    float seen = exp(-$SAND_VEILS * deep);
    through.z *= 1.0 - seen;
    glows = float3(under, mix(1.0, $SAND_SHINES, seen), 1.0 - seen);
    return ${Tone.SAND}.0 + tone(light, ${WaterLight.SANDS}.0, dither);
}

// The sand at the front glass, lit through the water over it
float ground(float2 cell, float x, float deep, float4 sand, float dither, inout float3 glows, inout float2 wet) {
    if (sand.g > 0.0) glows = float3(sand.g, $GROUND_SHINES * exp(-deep / $GROUND_SHINES_DP) * min(sand.g / $WET_DP, 1.0), 0.0);
    float light = (0.44 + 0.40 * exp(-sand.g / $DIFFUSE_DP) + uLamp.x * 0.30 * min(sand.b, 2.2)) * (0.62 + 0.38 * exp(-deep / 40.0))
        + grain(cell) + (deep < 2.2 ? 0.14 : 0.0);
    wet = float2(sand.g * exp(-deep / 40.0) + deep * deep / (deep + $SAND_DEEPENS_DP) * $SAND_DEEPENS, NONE);
    if (isShell(cell)) {
        light = 1.0;
        wet.x *= $SHELL_WET;
    }
    // Beside the water the sand is still wet for some way
    bool isWet = across(x, ${WaterAtlas.SKIN}.0).a > $WET_DP * dither;
    return (isWet ? ${Tone.SAND}.0 : ${Tone.DRY_SAND}.0) + tone(light, ${WaterLight.SANDS}.0, dither);
}

// The top of the sand behind its edge, 0 to 1 of the way to its end. It is darker where it is wet
float beach(float2 cell, float far, float damp, float dither) {
    return (damp > dither ? ${Tone.SAND}.0 : ${Tone.DRY_SAND}.0)
        + clamp(floor((0.88 - 0.34 * far + grain(cell) * 1.6) * ${WaterLight.SANDS - 1}.0 + dither), 0.0, ${WaterLight.SANDS - 1}.0);
}

// Distance to the surface where a look has come to, and 0 to 1 how much of what is there has been thrown up:
// that does not fly as one sheet from the front to the back, it is torn into pieces
float2 depthAt(float2 p, float small, float look) {
    float x = mirrored(p.x);
    float d = waterAt(float2(x, p.y)).x + small;
    float torn = 0.0;
    if (d < 0.0) {
        float above = uTank.y - across(x, ${WaterAtlas.SKIN}.0).b - $KEEPS_DP - p.y;
        if (above > 0.0) {
            torn = min(above / $TORN_OVER_DP, 1.0);
            d += torn * $TORN_DP
                * (0.55 + sheet(float2(look * ${THICK / LOOKS * 0.0135f} + uSky.z, p.y * 0.0105 + uSky.w)));
        }
    }
    return float2(d, torn);
}

// As in the sea of the widget: how near the slope is to the one that mirrors the sun or moon
float glitter(float side, float2 view, float2 steep) {
    float along = uLamp.z / sqrt(1.0 + side * side);
    float high = uLamp.y + view.x;
    float2 off = steep + float2(-side * along, along + view.y) / high;
    return exp(-dot(off, off) / ${2f * GLITTERS}) * uLamp.x * 1.6;
}

// The surface of the water at a place, as it is seen from the eye
float shade(float2 p, float deep, float small, float torn, float foams, float dither, inout float3 through, inout float3 glows) {
    float x = mirrored(p.x);
    // How the surface lies there: the large waves and the small ones on them
    float2 g = clamp(float2(x, p.y) / uGrid.x, float2(1.0, uGrid.z + 1.0), uGrid.yw - 1.0 - LAST);
    float steepX = (water(g + float2(1.0, 0.0)).x - water(g - float2(1.0, 0.0)).x) / (2.0 * uGrid.x) * (x == p.x ? 1.0 : -1.0);
    float steepY = (water(g + float2(0.0, 1.0)).x - water(g - float2(0.0, 1.0)).x) / (2.0 * uGrid.x);
    float away = -1.0 / min(steepY, -0.25);
    // Where water falls the foam on it hangs down the fall, and elsewhere it lies on the surface
    float falls = smoothstep(0.9, 1.8, abs(steepX) * away) * (p.y - uTank.z);
    float white = foam(float2(x, p.y), deep, falls, small, foams);
    float there = p.x + uTank.w;
    float2 slow = steepness(float2(there * $LONG_X, deep * $LONG_Z) + uSmall.xy);
    float2 quick = steepness(float2(there * $SHORT_X, deep * $SHORT_Z) + uSmall.zw);
    float2 steep = float2(
        -clamp(steepX * away, -2.0, 2.0) + 2.0 * (slow.x * ${LONG_DP * LONG_X} + quick.x * ${SHORT_DP * SHORT_X}),
        2.5 * (slow.y * ${LONG_DP * LONG_Z} + quick.y * ${SHORT_DP * SHORT_Z}));
    if (white > 0.15 + 0.6 * dither) {
        // The side towards the light is white, the other one takes the color of the sky
        float sunny = 0.62 - 0.55 * steep.x * clamp((uEye.z - p.x) / uTank.x, -1.0, 1.0) + 0.5 * steep.y + 0.35 * (white - 0.7);
        return sunny > 0.38 + 0.3 * dither ? ${Tone.FOAM}.0 : ${Tone.FOAM_SHADE}.0;
    }
    float3 view = normalize(float3(uEye.x - p.x, p.y - uEye.y, -($EYE_AWAY + deep)));
    float n = 1.0 / sqrt(1.0 + dot(steep, steep));
    float facing = clamp((-steep.x * view.x + view.y - steep.y * view.z) * n, 0.0, 1.0);
    float f = 1.0 - facing;
    float fresnel = 0.02 + 0.98 * f * f * f * f * f * f;
    float sky = mix(uSky.x, uSky.y, min(abs(2.0 * facing * n - view.y), 1.0));
    float body = uLamp.w * (1.25 - 0.5 * deep / $THICK);
    float light = mix(body, sky * $MIRRORS, min(1.0, fresnel * 1.7));
    if (uLamp.x > 0.0) {
        float glint = glitter((p.x - uEye.z) / $EYE_AWAY, view.yz, steep);
        if (glint > 0.2 + 0.8 * dither) return glint > 0.9 + dither ? ${Tone.GLOW}.0 : ${Tone.GLOW_SOFT}.0;
    }
    float at = 0.0;
    float low = uMirror[0];
    float high = uMirror[1];
    for (int i = 1; i < ${WaterLight.MIRRORS - 1}; i++) {
        if (light <= uMirror[i]) break;
        at = float(i);
        low = uMirror[i];
        high = uMirror[i + 1];
    }
    if (torn > 0.0) torn *= clamp(1.0 + waterAt(float2(x, p.y + $SHEET_DP)).x / $SHEET_DP, 0.0, 1.0);
    through = float3(steep * $WAVES_BEND_DP, torn * $CLEAREST);
    // Waves let through what they do not mirror
    float opens = $WAVES_SHINE * (1.0 - min(1.0, fresnel * 1.7));
    glows = float3($CREST_DP, opens, opens * $WAVES_STRAIGHT);
    return ${Tone.MIRROR}.0 + at + ((light - low) / max(high - low, 0.004) > 0.1 + 0.8 * dither ? 1.0 : 0.0);
}

// Where the sand lies under a look
float sandUnder(float x) { return uTank.y - across(mirrored(max(x, 0.0)), ${WaterAtlas.SAND}.0).r + min(x, 0.0) * $APRON_RISES; }

// How far a look goes until it comes to the sand, 1 for as far as the back glass
float landing(float2 p, float top, float2 way) {
    float2 all = way * $LOOKS.0;
    float far = (top - p.y) / max(all.y + top - sandUnder(p.x + all.x), 0.1);
    float there = clamp(far, 0.05, 1.0);
    // The beach is not quite even
    return max((top - p.y) / max(all.y + (top - sandUnder(p.x + all.x * there)) / there, 0.1), 0.0);
}

// Above the edge: the surface behind it, if the look meets it before the back glass, and else the beach. Where
// the water on that is thin both are seen, and film is the color of the water and how much of it there is
float behind(float2 cell, float2 p, float x, float top, float front, float dither, inout float3 through, inout float3 glows, inout float2 wet, inout float2 film) {
    float4 small = across(x, ${WaterAtlas.RIPPLES}.0);
    float4 later = across(x, ${WaterAtlas.RIPPLES + 1}.0);
    float2 way = ((p - uEye.xy) * ${THICK / EYE_AWAY} + float2($SKEW, 0.0)) / $LOOKS.0;
    float apart = abs(way.x);
    float parts = min(ceil(apart / $THIN_DP), $MOST_PARTS.0);
    float before = max(front, 0.01);
    float last = across(x, ${WaterAtlas.RIPPLES + 2}.0).r;
    float met = NONE;
    float waves = 0.0;
    float torn = 0.0;
    float look = 1.0;
    float ahead = 0.0;
    // Towards the sides two looks are further apart than the water that runs down a wall is thick. It would be
    // seen by some of them and missed by the next, in even bars. So there it looks at some places between them
    // too, and part says which. One loop for both, as everything in this function is written only once: a
    // phone pays for the length of this program in every cell, also where it is not run
    float part = 0.0;
    for (int n = 0; n < ${LOOKS * MOST_PARTS}; n++) {
        float t = part == 0.0 ? 1.0 : part / parts;
        float2 found = depthAt(p + way * (look - 1.0 + t), mix(last, small.x, t), look - 1.0 + t);
        if (found.x < 0.0) {
            torn = found.y;
            if (part == 0.0) t = before / (before - found.x);
            met = look - 1.0 + t;
            waves = mix(last, small.x, t);
            break;
        }
        if (part == 0.0) {
            ahead = found.x;
            if (apart > $THIN_DP && before + ahead < apart + $THIN_DP) part = 1.0;
        } else {
            part += 1.0;
        }
        if (part == 0.0 || part / parts > 0.999 || part >= $MOST_PARTS.0) {
            part = 0.0;
            before = ahead;
            last = small.x;
            small = float4(small.yzw, later.x);
            later = float4(later.yzw, 0.0);
            look += 1.0;
            if (look > $LOOKS.0) break;
        }
    }
    bool lands = met < 0.0;
    float2 at = p + way * met;
    float deep = met * ${THICK / LOOKS};
    float far = 0.0;
    float2 lies = float2(0.0);
    float covers = 1.0;
    // Well above the sand it is the open sea, and nothing has to be known of the beach
    float over = lands ? 0.0 : sandUnder(at.x) - at.y;
    if (over < $THROWN_TO_DP) {
        far = landing(p, top, way);
        if (lands) {
            if (far > 1.0) return NONE;
            met = far * $LOOKS.0;
            at = p + way * met;
        } else if (over < 0.0) {
            // It has gone into the sand on its way
            lands = true;
            met = max(met + over / way.y, 0.0);
            at = p + way * met;
        }
        deep = met * ${THICK / LOOKS};
        lies = shore(at.x, deep);
        covers = smoothstep($THIN_FROM_DP, $THIN_TO_DP, lies.x);
        if (!lands) covers = max(covers, smoothstep($THROWN_FROM_DP, $THROWN_TO_DP, over));
    }
    // Over the far end of the beach there is no sand behind it
    bool isEnd = far > 1.0 && !lands;
    if (isEnd && covers < dither) return NONE;
    float index = NONE;
    if (covers > 0.0 || isEnd) index = shade(at, deep, waves, torn, covers >= 1.0 ? 1.0 : $LACE + ${1f - LACE} * covers, dither, through, glows);
    if (covers >= 1.0 || isEnd) return index;
    if (covers > 0.0) {
        film = float2(index, floor(covers * $COVER_STEPS + dither) / $COVER_STEPS);
        through.z *= covers;
        glows.yz *= covers;
    }
    wet = float2(max(lies.x, 0.0) * $THROUGH_SHEET, NONE);
    return beach(cell, min(far, 1.0), lies.y, dither);
}

// Which of the colors a cell has, what shows through it: from how far away, dp, and how much of it, and how
// it is lit from behind: through how much water, dp, by what glows in it and by what comes straight. Sand is
// wet by so many dp of water over it, which has the color of a tone or that of the shallows
float toneOf(float2 cell, float2 p, float dither, inout float3 through, inout float3 glows, inout float2 wet, inout float2 film) {
    float3 found = p.y > uEye.w ? drop(p) : float3(0.0);
    if (found.x == 1.0) {
        // The side of a drop towards the light is bright. Where it is only one cell, that is all of it
        if ($FLECK_DP <= 0.75 * uCard.z || found.z > -0.15) return 0.9 > 0.7 + 0.5 * dither ? ${Tone.FOAM}.0 : ${Tone.FOAM_SHADE}.0;
        through = float3(found.yz * ${DROP_BENDS + 1f}, $CLEAREST);
        return ${Tone.FOAM_SHADE}.0;
    }
    float x = mirrored(p.x);
    float4 sand = across(x, ${WaterAtlas.SAND}.0);
    // A side of the card can be ahead of the wall of the tank, and there nobody has looked
    if (x == p.x && p.y < uTank.y - sand.a) return NONE;
    float top = uTank.y - sand.r;
    if (p.y > top) return ground(cell, x, p.y - top, sand, dither, glows, wet);
    float3 here = waterAt(float2(x, p.y));
    if (here.x < 0.0) return inside(float2(x, p.y), here.x, here.y + (found.x == 2.0 ? 0.16 : 0.0), here.z, top, sand.b, dither, through, glows, wet);
    // Whatever is higher than the eye has nothing behind its edge
    if (p.y <= uEye.y) return NONE;
    return behind(cell, p, x, top, here.x, dither, through, glows, wet, film);
}

float4 color(float index) { return float4(uData.eval(float2(index + 0.5, 0.5))); }

float insetOf(float row) {
    float r = uCard.w;
    float down = r - row - 0.5;
    return down <= 0.0 ? 0.0 : floor(r - sqrt(max(r * r - down * down, 0.0)) + 0.5);
}

// What the water has thrown out of the way of a light glows around it
float around(float4 light, float2 p, float soft) {
    float away = length(p - light.xy);
    float wide = light.z + 1.5 * soft;
    return light.w * ($HALO_NEAR * exp(-away * away / (2.0 * wide * wide)) + $HALO_FAR * exp(-max(away - light.z, 0.0) / $HALO_DP));
}

float steps(float light, float dither) { return floor(sqrt(light) * ${2f * GLOW_STEPS} + dither) / ${2f * GLOW_STEPS}; }

// A color of the water with the light of what is bright behind the card. What comes straight is the sky
// itself as the waves bend it, softer and with less of its red the more water there is
float3 lit(float3 c, float2 cell, float2 p, float3 glows, float left, bool isQuiet, float dither) {
    float water = $THICK * (1.0 - exp(-glows.x / $DEEPENS_DP));
    float there = p.x + uTank.w;
    float3 slow = float3(uRipples.eval((float2(there * $LONG_X, p.y * ${2f * LONG_Z}) + uSmall.xy) * ${WaterRipples.SIZE}.0 + 0.5).rgb);
    float3 quick = float3(uRipples.eval((float2(there * $SHORT_X, p.y * ${2f * SHORT_Z}) + uSmall.zw) * ${WaterRipples.SIZE}.0 + 0.5).rgb);
    float2 bend = water * (slow.gb * float2(${LONG_X * LONG_BENDS * LONG_DP}, ${LONG_Z * LONG_BENDS * LONG_DP}) + quick.gb * float2(${SHORT_X * SHORT_BENDS * SHORT_DP}, ${SHORT_Z * SHORT_BENDS * SHORT_DP}));
    float2 from = p + bend;
    float soft = $SOFT_DP + $SOFTENS * water;
    float gathers = clamp(1.0 + ${GATHERS / THICK} * water * (slow.r + quick.r), 0.2, 1.0);
    float scatters = 1.0 - exp(-water / $SCATTERS_DP);
    float straight = 0.0;
    if (uDisc.w > 0.0 && glows.z > 0.0) {
        straight = floor((1.0 - smoothstep(uDisc.z - soft, uDisc.z + soft, length(from - uDisc.xy))) * gathers * $GLOW_STEPS + dither) / $GLOW_STEPS;
        straight *= (1.0 - left) * glows.z * (1.0 - $THROWS_OUT * scatters);
    }
    float thrown = scatters * (0.6 + 0.4 * gathers) * glows.y;
    float glow = steps(thrown * around(uDisc, from, soft), dither);
    float flash = uFlash.w > 0.0 ? steps(thrown * around(uFlash, from, soft), dither) : 0.0;
    if (max(straight, max(glow, flash)) <= 0.0) return c;
    float3 lamp = color(${Tone.GLOW}.0).rgb * glow;
    float3 bolt = float3($FLASH_RED, $FLASH_GREEN, $FLASH_BLUE) * flash;
    float3 light = lamp * lamp + bolt * bolt;
    if (straight > 0.0) {
        float3 sky = min(float3(uBehind.eval(clamp(cell + floor(bend / uCard.z + 0.5), float2(0.0), uCard.xy - 1.0) + 1.5).rgb), uBright.x);
        light += sky * sky * straight;
    }
    c = sqrt(c * c + exp(-uTakes * water - uDeepTakes * glows.x) * light);
    // Light that has come through water may be above white, but sand in it never is
    return c * min((isQuiet ? $QUIET_MOST : mix(1.0, uBright.x, min(glows.z * ${1f / WAVES_STRAIGHT}, 1.0))) / max(c.r, max(c.g, c.b)), 1.0);
}

half4 main(float2 fragCoord) {
    // The rim of the glass is one cell wide
    float2 cell = floor(fragCoord) - 1.0;
    float2 other = uCard.xy - 1.0 - cell;
    float2 side = min(cell, other);
    if (side.x < 0.0 || side.y < 0.0) return half4(0.0);
    // Its corners go in whole cells, and are as wide in a row as it takes to the one above
    if (side.x < max(insetOf(side.y + 1.0) + 1.0, insetOf(side.y)) - 1.0) return half4(0.0);

    float dither = bayer8(cell);
    float3 through = float3(0.0);
    float3 glows = float3(0.0);
    float2 p = uFrom.xy + (cell + 0.5) * uCard.z;
    float2 wet = float2(0.0);
    float2 film = float2(0.0);
    float index = toneOf(cell, p, dither, through, glows, wet, film);
    if (index < 0.0) return half4(0.0);
    float4 c = color(index);
    if (wet.x > 0.0) {
        // Clear water over sand takes the red of its light first, and has some light of its own
        float over = floor(sqrt(min(wet.x / $MOST_OVER_SAND_DP, 1.0)) * $SAND_STEPS + dither) / $SAND_STEPS;
        over *= over * $MOST_OVER_SAND_DP;
        float3 own = wet.y >= 0.0 ? color(wet.y).rgb : mix(uVeil[1], uVeil[0], exp(-over / $VEIL_DEEPENS_DP));
        c.rgb = mix(own, c.rgb * exp(-uSandTakes * over), exp(-$SAND_VEILS * over));
    }
    if (film.y > 0.0) c.rgb = mix(c.rgb, color(film.x).rgb, film.y);
    // Behind white words all that is pale stays darker than they are
    bool isQuiet = min(uWords.x - cell.x, uWords.y - cell.y) * uCard.z > $QUIET_EDGE_DP * dither;
    if (isQuiet && index >= ${Tone.SAND}.0 && index < ${Tone.FOAM}.0) c.rgb *= min($QUIET_MOST / max(c.r, max(c.g, c.b)), 1.0);
    if (index == ${Tone.GLOW}.0) c.rgb *= uBright.y;
    if (index == ${Tone.GLOW_SOFT}.0) c.rgb *= uBright.z;
    float left = floor(through.z * uWords.w * $CLEAR_STEPS + dither) / $CLEAR_STEPS;
    if (left > 0.0) {
        float2 from = clamp(cell + floor(through.xy / uCard.z + 0.5), float2(0.0), uCard.xy - 1.0);
        float3 sky = min(float3(uBehind.eval(from + 1.5).rgb), uBright.x);
        c.rgb = mix(c.rgb, sky * mix(float3($LEAVES_RED, $LEAVES_GREEN, $LEAVES_BLUE), float3(1.0), left), left);
    }
    if (glows.y > 0.0 && uWords.w * (uDisc.w + uFlash.w) > 0.0) c.rgb = lit(c.rgb, cell, p, glows, through.z, isQuiet, dither);
    // White foam behind white words would hide them, so there it has little of its light
    if (c.g >= ${(BRIGHT - 0.5f) / 255f} && isQuiet) {
        c = mix(color(${WaterLight.DEPTHS / 2}.0), c, 0.25);
    }
    return half4(half3(c.rgb), 1.0);
}
"""

/** What a [WaterAtlas] was filled for, besides its numbers. The water may have moved on when it is shown. */
internal class WaterMoment {
    private val grid = FloatArray(4)
    private val foam = FloatArray(4)
    private val tank = FloatArray(4)
    private val eye = FloatArray(4)
    private val small = FloatArray(4)
    private val lamp = FloatArray(4)
    private val sky = FloatArray(4)
    private val mirror = FloatArray(WaterLight.MIRRORS)
    private val takes = FloatArray(3)
    private val deepTakes = FloatArray(3)
    private val veil = FloatArray(6)
    private val sandTakes = FloatArray(3)
    private var discShare = 1f

    /** How bright the sun or moon is in the scene, 1 for white. */
    var discBody = 1f
        private set
    private var slices = 0f

    /** The left side of the card, dp in the tank. */
    private var cardLeft = 0f

    fun take(tank: WaterTank, field: WaterField, atlas: WaterAtlas, light: WaterLight, cardLeft: Float) {
        this.cardLeft = cardLeft
        grid.set(field.pitch, field.points.toFloat(), field.topPoint.toFloat(), field.high.toFloat())
        foam.set(tank.h, tank.columns.toFloat(), tank.topRow.toFloat(), tank.ny.toFloat())
        this.tank.set(field.width, tank.floor, field.middle, field.travelled)
        eye.set(field.eyeX, field.eyeY, field.sunAt, atlas.dropsFrom)
        val s = field.seconds
        small.set(-s * 0.055f % 1f, s * 0.012f % 1f, (s * 0.043f + 0.4f) % 1f, -s * 0.031f % 1f)
        lamp.set(light.strength, light.height * 0.6f, light.lowAlong, light.bodyLight)
        sky.set(light.skyLow, light.skyHigh, s * 0.05f % 1f, -s * 0.35f % 1f)
        light.mirrorLight.copyInto(mirror)
        light.takes.copyInto(takes)
        light.deepTakes.copyInto(deepTakes)
        light.veil.copyInto(veil)
        light.sandTakes.copyInto(sandTakes)
        discShare = light.discShare
        discBody = light.discBody
        slices = tank.nx.toFloat()
    }

    fun interface Uniforms {
        fun set(name: String, values: FloatArray)
    }

    /**
     * Shows it in a card [width] by [height] dp inside its rim, that has gone [movedX] dp to the right since.
     * Words reach [right] and [bottom] dp from its upper left corner. If it [isClear], what is behind the
     * card is to be seen in it, and [behind] says what of that is a light.
     */
    fun show(on: Uniforms, width: Float, height: Float, movedX: Float, cell: Float, radius: Float, right: Float, bottom: Float, isClear: Boolean, behind: LightBehind) {
        val columns = cellsIn(width, cell)
        val rows = cellsIn(height, cell)
        val fromX = cardLeft + movedX
        val across = max(1, (GRAIN_COLUMNS * cell * 0.013f).roundToInt()) / GRAIN_COLUMNS.toFloat()
        val scratch = scratch
        fun put(name: String, a: Float, b: Float, c: Float, d: Float) = on.set(name, scratch.also { it.set(a, b, c, d) })
        put("uCard", columns.toFloat(), rows.toFloat(), cell, radius / cell)
        put("uFrom", fromX, tank[1] - height, ((fromX + tank[3]) / cell).roundToInt().mod(GRAIN_COLUMNS).toFloat(), across)
        put("uWords", min(ceil(right / cell), columns.toFloat()), min(ceil(bottom / cell), rows.toFloat()), slices, if (isClear) 1f else 0f)
        fun put(name: String, light: FloatArray, share: Float) =
            put(name, fromX + light[0], tank[1] - height + light[1], max(light[2], 1f), light[3] * share)
        put("uDisc", behind.disc, discShare)
        put("uFlash", behind.flash, 1f)
        put("uBright", behind.most, behind.glint, 1f + (behind.glint - 1f) * SOFT_GLINT, 0f)
        on.set("uTakes", takes)
        on.set("uVeil", veil)
        on.set("uSandTakes", sandTakes)
        on.set("uDeepTakes", deepTakes)
        on.set("uTank", tank)
        on.set("uEye", eye)
        on.set("uGrid", grid)
        on.set("uFoam", foam)
        on.set("uSmall", small)
        on.set("uLamp", lamp)
        on.set("uSky", sky)
        on.set("uMirror", mirror)
    }

    private val scratch = FloatArray(4)

    companion object {
        /** How much of what the brightest glints have over white those beside them have. */

        /** A cell that is only begun counts, but not for what rounding makes of it. */
        fun cellsIn(length: Float, cell: Float): Int = ceil(length / cell - 0.01f).toInt()

        private fun FloatArray.set(a: Float, b: Float, c: Float, d: Float) {
            this[0] = a
            this[1] = b
            this[2] = c
            this[3] = d
        }
    }
}

/**
 * What is bright behind a card of water in this frame. Each light is where it stands, dp from the upper left
 * corner of the water, its radius, dp, and how bright it is, 0 for none.
 */
internal class LightBehind {
    val disc = FloatArray(4)
    val flash = FloatArray(4)

    /**
     * The brightest that light through water may be, and the brightest glint of the sun or moon on a wave. Both
     * are 1, white, without HDR. Foam, drops, sand and the sky on the waves never are above it.
     */
    var most = 1f
        private set
    var glint = 1f
        private set

    /**
     * With [headroom] above white. The disc is as bright as [body] in the scene and as [shown] on the screen.
     * No display has the room between a sun and a moon, so the glints of the two are told apart here.
     */
    fun giveRoom(headroom: Float, body: Float, shown: Float) {
        // Without HDR this is exactly 1, and the picture the same to the last bit
        most = if (headroom > 1f) LightThroughGlass.encoded(headroom) else 1f
        val over = (min(shown, headroom) - 1f).coerceAtLeast(0f)
        glint = if (headroom > 1f) max(LightThroughGlass.encoded(1f + over * GLINT_MIRRORS * sqrt(min(body / LightLevel.SUN, 1f))), 1f) else 1f
    }

    fun copyFrom(other: LightBehind) {
        other.disc.copyInto(disc)
        other.flash.copyInto(flash)
        most = other.most
        glint = other.glint
    }

    fun isSameAs(other: LightBehind): Boolean =
        most == other.most && glint == other.glint && disc.contentEquals(other.disc) && flash.contentEquals(other.flash)

    fun clear() {
        disc.fill(0f)
        flash.fill(0f)
        most = 1f
        glint = 1f
    }
}
