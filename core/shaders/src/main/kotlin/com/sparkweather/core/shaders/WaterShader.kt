package com.sparkweather.core.shaders

import com.sparkweather.core.shaders.WaterOptics.BRIGHT
import com.sparkweather.core.shaders.WaterOptics.CLEAREST
import com.sparkweather.core.shaders.WaterOptics.CLEAR_DP
import com.sparkweather.core.shaders.WaterOptics.CLEAR_STEPS
import com.sparkweather.core.shaders.WaterOptics.DIFFUSE_DP
import com.sparkweather.core.shaders.WaterOptics.DROP_BENDS
import com.sparkweather.core.shaders.WaterOptics.EDGE_BENDS_DP
import com.sparkweather.core.shaders.WaterOptics.EDGE_DP
import com.sparkweather.core.shaders.WaterOptics.EYE_AWAY
import com.sparkweather.core.shaders.WaterOptics.FILM_DP
import com.sparkweather.core.shaders.WaterOptics.FLECK_DP
import com.sparkweather.core.shaders.WaterOptics.FOAM_DEEP_DP
import com.sparkweather.core.shaders.WaterOptics.GLITTERS
import com.sparkweather.core.shaders.WaterOptics.GRAIN_COLUMNS
import com.sparkweather.core.shaders.WaterOptics.GRAIN_ROWS
import com.sparkweather.core.shaders.WaterOptics.HOLE_DP
import com.sparkweather.core.shaders.WaterOptics.KEEPS_DP
import com.sparkweather.core.shaders.WaterOptics.LEAVES_BLUE
import com.sparkweather.core.shaders.WaterOptics.LEAVES_GREEN
import com.sparkweather.core.shaders.WaterOptics.LEAVES_RED
import com.sparkweather.core.shaders.WaterOptics.LONG_DP
import com.sparkweather.core.shaders.WaterOptics.LONG_X
import com.sparkweather.core.shaders.WaterOptics.LONG_Z
import com.sparkweather.core.shaders.WaterOptics.LOOKS
import com.sparkweather.core.shaders.WaterOptics.MIRRORS
import com.sparkweather.core.shaders.WaterOptics.PATCHY
import com.sparkweather.core.shaders.WaterOptics.PATCH_X
import com.sparkweather.core.shaders.WaterOptics.PATCH_Z
import com.sparkweather.core.shaders.WaterOptics.QUIET_EDGE_DP
import com.sparkweather.core.shaders.WaterOptics.RAGGED_DP
import com.sparkweather.core.shaders.WaterOptics.SHEET_DP
import com.sparkweather.core.shaders.WaterOptics.SHORT_DP
import com.sparkweather.core.shaders.WaterOptics.SHORT_X
import com.sparkweather.core.shaders.WaterOptics.SHORT_Z
import com.sparkweather.core.shaders.WaterOptics.SKEW
import com.sparkweather.core.shaders.WaterOptics.THICK
import com.sparkweather.core.shaders.WaterOptics.THIN_DP
import com.sparkweather.core.shaders.WaterOptics.TORN_DP
import com.sparkweather.core.shaders.WaterOptics.TORN_OVER_DP
import com.sparkweather.core.shaders.WaterOptics.WAVES_BEND_DP
import com.sparkweather.core.shaders.WaterOptics.WET_DP
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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
uniform float4 uWords;     // Cells behind words, across and down; from slice 0 to slice 4 of the foam; 0 for water that is opaque

const float NONE = -1.0;
const float ON_SAND = -2.0;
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
    return sheet(float2((cell.x + uFrom.z) * uFrom.w, mod(uCard.y - 1.0 - cell.y, $GRAIN_ROWS.0) * uCard.z * 0.031)) * 0.12;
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
float inside(float2 p, float d, float shine, float under, float sand, float sun, float dither, inout float3 through) {
    if (d > -$FOAM_DEEP_DP) {
        // Foam at the front glass, with its lower side in the water
        float white = foam(p, 0.0, 0.0, across(p.x, ${WaterAtlas.RIPPLES + 2}.0).r, 1.0 + d / $FOAM_DEEP_DP * 0.8);
        if (white > 0.15 + 0.6 * dither) return white > 0.65 + 0.4 * dither ? ${Tone.FOAM}.0 : ${Tone.FOAM_SHADE}.0;
    }
    if (shine > 1.0 && shine - 1.0 > 0.5 * dither) return ${Tone.FOAM_DEEP}.0;
    // Low down one sees the sand that lies further back, and the water in between
    float up = sand - p.y;
    float back = (sand - uEye.y) * ${1f - 1f / (1f + THICK / EYE_AWAY)};
    if (up < back) {
        float near = 1.0 - up / back;
        if (near * near * min(0.25 + 1.4 * shine, 0.85) > 1.0 - dither) {
            float light = shine * 0.55 + 0.14 + uLamp.x * 0.16 * min(sun, 2.4);
            return ${Tone.SAND}.0 + tone(light, ${WaterLight.SANDS}.0, dither * near);
        }
    }
    through = clear(p, d, under);
    return tone(shine, ${WaterLight.DEPTHS}.0, dither);
}

// The sand at the front glass, lit through the water over it
float ground(float2 cell, float x, float deep, float4 sand, float dither) {
    float light = (0.40 + 0.46 * exp(-sand.g / $DIFFUSE_DP) + uLamp.x * 0.34 * min(sand.b, 2.2)) * exp(-deep / 30.0)
        + grain(cell) + (deep < 2.2 ? 0.16 : 0.0);
    // Beside the water the sand is still wet for some way
    bool isWet = across(x, ${WaterAtlas.SKIN}.0).a > $WET_DP * dither;
    return (isWet ? ${Tone.SAND}.0 : ${Tone.DRY_SAND}.0) + tone(light, ${WaterLight.SANDS}.0, dither);
}

// The top of the sand behind its edge, where the water has gone away from it
float bareSand(float2 cell, float up, float sand, bool isMet, float dither) {
    float back = (sand - uEye.y) * ${1f - 1f / (1f + THICK / EYE_AWAY)};
    if (up < 0.0 || (up > back && !isMet)) return NONE;
    up = min(up, back);
    return ${Tone.DRY_SAND}.0 + clamp(floor((0.80 - 0.35 * up / back + grain(cell) * 2.0) * ${WaterLight.SANDS - 1}.0 + dither), 0.0, ${WaterLight.SANDS - 1}.0);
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
float shade(float2 p, float deep, float small, float torn, float dither, inout float3 through) {
    float x = mirrored(p.x);
    // How the surface lies there: the large waves and the small ones on them
    float2 g = clamp(float2(x, p.y) / uGrid.x, float2(1.0, uGrid.z + 1.0), uGrid.yw - 1.0 - LAST);
    float steepX = (water(g + float2(1.0, 0.0)).x - water(g - float2(1.0, 0.0)).x) / (2.0 * uGrid.x) * (x == p.x ? 1.0 : -1.0);
    float steepY = (water(g + float2(0.0, 1.0)).x - water(g - float2(0.0, 1.0)).x) / (2.0 * uGrid.x);
    float away = -1.0 / min(steepY, -0.25);
    // Where water falls the foam on it hangs down the fall, and elsewhere it lies on the surface
    float falls = smoothstep(0.9, 1.8, abs(steepX) * away) * (p.y - uTank.z);
    float white = foam(float2(x, p.y), deep, falls, small, 1.0);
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
    return ${Tone.MIRROR}.0 + at + ((light - low) / max(high - low, 0.004) > 0.1 + 0.8 * dither ? 1.0 : 0.0);
}

// Where the sand lies under a look
float sandUnder(float x) { return uTank.y - across(mirrored(x), ${WaterAtlas.SAND}.0).r; }

// Above the edge: the surface behind it, if the look meets it before the back glass, and before the sand
float behind(float2 p, float x, float front, float dither, inout float3 through) {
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
    for (int k = 1; k <= $LOOKS; k++) {
        float look = float(k);
        float here = small.x;
        float2 found = depthAt(p + way * look, here, look);
        float d = found.x;
        if (d < 0.0) {
            torn = found.y;
            float t = before / (before - d);
            met = look - 1.0 + t;
            waves = mix(last, here, t);
            break;
        }
        // Towards the sides two looks are further apart than the water that runs down a wall is thick. It
        // would be seen by some of them and missed by the next, in even bars
        if (apart > $THIN_DP && before + d < apart + $THIN_DP) {
            for (int i = 1; i < $MOST_PARTS; i++) {
                float t = float(i) / parts;
                if (t > 0.999) break;
                found = depthAt(p + way * (look - 1.0 + t), mix(last, here, t), look - 1.0 + t);
                if (found.x < 0.0) {
                    torn = found.y;
                    met = look - 1.0 + t;
                    waves = mix(last, here, t);
                    break;
                }
            }
            if (met >= 0.0) break;
        }
        before = d;
        last = here;
        small = float4(small.yzw, later.x);
        later = float4(later.yzw, 0.0);
    }
    if (met < 0.0) return NONE;
    float2 at = p + way * met;
    float sand = sandUnder(at.x);
    if (at.y > sand) {
        // It has gone into the sand on its way. Water is only seen there if it lies right on it
        met = max(met - (at.y - sand) / way.y, 0.0);
        at = p + way * met;
        if (waterAt(float2(mirrored(at.x), at.y - $FILM_DP)).x >= 0.0) return ON_SAND;
    }
    return shade(at, met * ${THICK / LOOKS}, waves, torn, dither, through);
}

// Which of the colors a cell has, and what shows through it: from how far away, dp, and how much of it
float toneOf(float2 cell, float2 p, float dither, inout float3 through) {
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
    if (p.y > top) return ground(cell, x, p.y - top, sand, dither);
    float3 here = waterAt(float2(x, p.y));
    if (here.x < 0.0) return inside(float2(x, p.y), here.x, here.y + (found.x == 2.0 ? 0.16 : 0.0), here.z, top, sand.b, dither, through);
    // Whatever is higher than the eye has nothing behind its edge
    if (p.y <= uEye.y) return NONE;
    float index = behind(p, x, here.x, dither, through);
    return index >= 0.0 ? index : bareSand(cell, top - p.y, top, index == ON_SAND, dither);
}

float4 color(float index) { return float4(uData.eval(float2(index + 0.5, 0.5))); }

float insetOf(float row) {
    float r = uCard.w;
    float down = r - row - 0.5;
    return down <= 0.0 ? 0.0 : floor(r - sqrt(max(r * r - down * down, 0.0)) + 0.5);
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
    float index = toneOf(cell, uFrom.xy + (cell + 0.5) * uCard.z, dither, through);
    if (index < 0.0) return half4(0.0);
    float4 c = color(index);
    float left = floor(through.z * uWords.w * $CLEAR_STEPS + dither) / $CLEAR_STEPS;
    if (left > 0.0) {
        float2 from = clamp(cell + floor(through.xy / uCard.z + 0.5), float2(0.0), uCard.xy - 1.0);
        float3 sky = min(float3(uBehind.eval(from + 1.5).rgb), 1.0);
        c.rgb = mix(c.rgb, sky * mix(float3($LEAVES_RED, $LEAVES_GREEN, $LEAVES_BLUE), float3(1.0), left), left);
    }
    // White foam behind white words would hide them, so there it has little of its light
    if (c.g >= ${(BRIGHT - 0.5f) / 255f} && min(uWords.x - cell.x, uWords.y - cell.y) * uCard.z > $QUIET_EDGE_DP * dither) {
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
        slices = tank.nx.toFloat()
    }

    fun interface Uniforms {
        fun set(name: String, values: FloatArray)
    }

    /**
     * Shows it in a card [width] by [height] dp inside its rim, that has gone [movedX] dp to the right since.
     * Words reach [right] and [bottom] dp from its upper left corner. If it [isClear], what is behind the
     * card is to be seen in it.
     */
    fun show(on: Uniforms, width: Float, height: Float, movedX: Float, cell: Float, radius: Float, right: Float, bottom: Float, isClear: Boolean) {
        val columns = cellsIn(width, cell)
        val rows = cellsIn(height, cell)
        val fromX = cardLeft + movedX
        val across = max(1, (GRAIN_COLUMNS * cell * 0.013f).roundToInt()) / GRAIN_COLUMNS.toFloat()
        val scratch = scratch
        fun put(name: String, a: Float, b: Float, c: Float, d: Float) = on.set(name, scratch.also { it.set(a, b, c, d) })
        put("uCard", columns.toFloat(), rows.toFloat(), cell, radius / cell)
        put("uFrom", fromX, tank[1] - height, ((fromX + tank[3]) / cell).roundToInt().mod(GRAIN_COLUMNS).toFloat(), across)
        put("uWords", min(ceil(right / cell), columns.toFloat()), min(ceil(bottom / cell), rows.toFloat()), slices, if (isClear) 1f else 0f)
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
