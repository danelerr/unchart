package com.unchart.world

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

private const val HASH = """
float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}
"""

/** The noise every wash is made of: a square of [NOISE_SIDE] by [NOISE_SIDE] hashed numbers. */
private const val NOISE_SHADER = """
$HASH
half4 main(float2 p) {
    return half4(half3(hash12(floor(p))), 1.0);
}
"""
private const val NOISE_SIDE = 1024

/**
 * Drawn once by the GPU and kept. The world shader reads it instead of computing four hashes at every step of every
 * pixel, and the texture blends between them for free: the same worlds in 29 ms instead of 200 (POCO X3 NFC).
 */
private val noise: Bitmap by lazy {
    val picture = android.graphics.Picture()
    picture.beginRecording(NOISE_SIDE, NOISE_SIDE).drawPaint(Paint().apply { shader = RuntimeShader(NOISE_SHADER) })
    picture.endRecording()
    Bitmap.createBitmap(picture, NOISE_SIDE, NOISE_SIDE, Bitmap.Config.HARDWARE)
}

/**
 * The watercolor world, drawn by the GPU with AGSL (Android 13+):
 * https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl
 *
 * Techniques, all standard:
 * - Value noise with the "Hash without Sine" hash by Dave Hoskins (MIT): https://www.shadertoy.com/view/4djSRW
 * - Fractal Brownian motion for ridge lines and washes.
 * - Domain warping for the wobbly, bleeding watercolor edges: https://iquilezles.org/articles/warp/
 * - Darker pigment along each edge, paper grain and aerial haze to sell the painted look.
 */
const val WORLD_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float4 uRidge0;
uniform float4 uRidge1;
uniform float4 uRidge2;
uniform float4 uRidge3;
uniform float uLayers;
uniform float2 uSunPos;
uniform float uSunR;
uniform float uLight;
uniform float uMist;
uniform float uSat;
uniform float uRain;
uniform float uWater;
uniform float uLand;
uniform float4 uSharp;
uniform float4 uHand;
uniform float uCloudStyle;
uniform float uStacks;
uniform float uTrees;
uniform shader uSeal;
uniform float uSealOn;
uniform float2 uSealCenter;
uniform float uSealSize;
uniform float uCloud;
uniform float uNight;
uniform float uGenesis;
uniform float uHorizonMix;
uniform shader uHorizon;
uniform shader uHashes;
uniform float2 uNoise;
layout(color) uniform half4 uSkyTop;
layout(color) uniform half4 uSkyHorizon;
layout(color) uniform half4 uL0;
layout(color) uniform half4 uL1;
layout(color) uniform half4 uL2;
layout(color) uniform half4 uL3;
layout(color) uniform half4 uSun;
layout(color) uniform half4 uPaper;

$HASH
// One read between four hashes (see noise): the texture does the blending.
float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = p - i;
    return uHashes.eval(i + f * f * (3.0 - 2.0 * f) + 0.5).r;
}

float fbm4(float2 p) {
    float v = 0.0;
    float a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * vnoise(p);
        p = p * 2.03 + float2(17.0, 9.0);
        a *= 0.5;
    }
    return v;
}

float fbm2(float2 p) {
    return 0.65 * vnoise(p) + 0.35 * vnoise(p * 2.1 + float2(5.0, 3.0));
}

float ridgeHeight(float x, float4 r, float sharp) {
    float n = fbm4(float2(x * r.z + r.w, r.w * 0.37));
    float peaks = 1.0 - abs(2.0 * n - 1.0);
    float shape = mix(n, peaks, sharp);
    return r.x + r.y * (shape - 0.5) * 2.0;
}

// The farthest ridge can be the last 7 days of the token you follow (CoinGecko sparkline, 56 points in a
// 56x1 texture): the chart is still there, unchart-ed into mountains. Mountain noise keeps it a landscape.
float horizonRidge(float x01, float4 r) {
    float week = uHorizon.eval(float2(clamp(x01, 0.0, 1.0) * 56.0, 0.5)).r;
    float detail = fbm4(float2(x01 * 18.0 + r.w, 7.0)) - 0.5;
    return r.x + r.y * 1.25 * ((week - 0.5) * 2.0) + detail * 0.018;
}

// How wide a wash's edge is: far ones bleed softly into the sky, near ones dried hard.
float softness(float k) {
    return mix(0.018, 0.0035, k / 3.0) * mix(0.6, 1.6, uHand.w);
}

// Below its edge a wash is opaque: whatever was painted behind it can't be seen, so it isn't painted. The margin is
// the widest the edge can get (see the bleed in paintLayer).
bool covers(float h, float y, float k) {
    return h - y > softness(k) * 1.85;
}

float3 paintLayer(float3 col, float2 q, float2 fc, float h, float3 pigment, float k, float haze, float3 mistCol) {
    // Far washes were laid wet on wet: their edge bleeds softly into the sky. Near ones dried with a hard edge.
    float near = k / 3.0;
    float soft = softness(k);
    float bleed = (vnoise(float2(q.x * 38.0 + k * 7.0, q.y * 6.0)) - 0.5) * soft * 1.6;
    float inside = smoothstep(-soft * 0.3, soft, h - q.y + bleed);
    if (inside <= 0.0) {
        return col;
    }
    float depth = h - q.y;
    // Uneven wash: big soft blotches plus a slight warm/cool drift of the pigment.
    float wash = fbm4(q * float2(2.2, 5.0) + float2(k * 13.0, k * 7.0));
    float drift = vnoise(q * float2(1.3, 2.6) + float2(k * 3.1, 9.0));
    float3 c = pigment * (0.80 + 0.40 * wash);
    c = mix(c, c * float3(1.06, 0.98, 0.92), smoothstep(0.35, 0.75, drift) * 0.6);
    c = mix(c, c * float3(0.92, 0.97, 1.06), (1.0 - smoothstep(0.25, 0.65, drift)) * 0.6);
    // Pigment settles lower in the wash.
    c = mix(c, c * 0.80, clamp(depth * 3.0, 0.0, 1.0));
    // Blooms: where water crept back into a drying wash it pushed the pigment out, leaving a pale patch
    // with a darker frill. Every painter fights them; here they are what makes it paint, not vector.
    float b = fbm2(q * float2(2.4, 4.1) + float2(k * 9.0 + uNoise.x, k * 4.0));
    float bt = mix(0.76, 0.62, uHand.z);
    float pale = smoothstep(bt, bt + 0.04, b);
    float frill = smoothstep(bt - 0.025, bt, b) * (1.0 - smoothstep(bt, bt + 0.02, b));
    c = mix(c, mix(c, float3(uPaper.rgb), 0.2), pale * 0.7);
    c *= 1.0 - 0.12 * frill;
    if (uLand == 2.0) {
        // Dunes: the crest catches the light instead of drying dark.
        c = mix(c, mix(c, float3(uPaper.rgb), 0.38), exp(-depth * 70.0));
    } else {
        // Dark line where the wet edge dried, stronger on the near washes.
        float edge = exp(-depth * 140.0);
        c *= 1.0 - mix(0.18, 0.5, uHand.y) * edge * mix(0.45, 1.0, near);
    }
    float grain = mix(0.06, 0.2, uHand.x);
    c *= 1.0 - grain + grain * 1.83 * vnoise(fc * 0.9 + float2(k * 41.0, 0.0));
    c = mix(c, mistCol, haze);
    return mix(col, c, inside);
}

// At most one tree per cell. The boughs taper in tiers and sit above the ridge,
// so their shadows never streak into the wash beneath them.
float fir(float2 point, float seed, float density) {
    float cell = floor(point.x);
    float r = hash12(float2(cell, seed));
    float y = point.y / (0.25 + r * 0.75);
    float x = abs(fract(point.x) - 0.5 + 0.07 * sin(4.0 * y + cell));
    float width = (1.0 - y) * (0.19 + 0.24 * (1.0 - fract(y * 4.5)));
    return (1.0 - smoothstep(width, width + 0.046, x)) * smoothstep(-0.06, 0.0, y) *
        (1.0 - smoothstep(0.86, 1.0, y)) * smoothstep(0.14 + (1.0 - density) * 0.55, 0.34 + (1.0 - density) * 0.55, r);
}

float3 world(float2 fragCoord) {
    float2 uv = fragCoord / iResolution;
    float2 fc = fragCoord * (2400.0 / iResolution.y);
    float aspect = iResolution.x / iResolution.y;
    float2 p = float2(uv.x * aspect, 1.0 - uv.y);

    float2 w = float2(fbm4(p * 7.0 + uNoise), fbm4(p * 7.0 + uNoise + float2(5.2, 1.3))) - 0.5;
    float2 q = p + w * 0.014;

    float3 skyTop = float3(uSkyTop.rgb);
    float3 skyHor = float3(uSkyHorizon.rgb);
    float3 paper = float3(uPaper.rgb);
    bool night = uNight > 0.5;
    // By day the mist is thin paint over white paper. At night there is no white paper: it is moonlight, a dim blue
    // of the sky's own color, so the far mountains stay darker than the sky behind them.
    float3 mistCol = night ? mix(skyHor, float3(0.46, 0.53, 0.68), 0.25) * 0.94 : mix(skyHor, paper, 0.45);
    float3 sunCol = float3(uSun.rgb);

    // The land is a trait the signature picked: 0 valley, 1 coast, 2 dunes.
    bool coast = uLand == 1.0;
    bool dunes = uLand == 2.0;
    float pick = fract(uNoise.x * 0.713 + uNoise.y * 0.291);
    // Painted from the front: where the water or the nearest wash is opaque, nothing behind it is computed. The picture
    // is the same, for a fraction of the work (the land covers about half the screen).
    bool third = uLayers > 3.5 || coast || dunes;
    // Above the highest any ridge can reach, and the mist that hangs 0.1 over it, there is only sky.
    float highest = max(max(uRidge0.x + uRidge0.y * 1.3, uRidge1.x + uRidge1.y), max(uRidge2.x + uRidge2.y, uRidge3.x + uRidge3.y)) + 0.16;
    bool open = q.y > highest;
    float h3 = coast || open ? -1.0 : dunes
        ? ridgeHeight(q.x * 0.42 + 11.0, uRidge3, 0.0) - 0.05
        : ridgeHeight(q.x, uRidge3, uSharp.w);
    float wl = coast ? 0.36 : uRidge3.x - uRidge3.y - 0.02;
    bool sea = uWater > 0.5 && q.y + w.y * 0.006 < wl - 0.004;
    bool front = sea || covers(h3, q.y, 3.0);

    float x01 = q.x / aspect;
    float h0 = 0.0;
    float h1 = 0.0;
    float h2 = 0.0;
    if (!front && !open) {
        // The far ridge is the week of the token you follow (when there is one).
        h0 = uHorizonMix > 0.5 ? horizonRidge(x01, uRidge0) : ridgeHeight(q.x, uRidge0, uSharp.x);
        if (coast) {
            // A headland on one side, the open sea on the other. The week is a distant coast across the water.
            float side = pick < 0.5 ? x01 : 1.0 - x01;
            float land = 1.0 - smoothstep(0.30, 0.78, side + w.x * 0.1);
            h0 = 0.47 + (h0 - 0.55) * 0.55;
            h1 = mix(0.36, ridgeHeight(q.x, uRidge1, max(uSharp.y, 0.5)) + 0.04, land);
            h2 = mix(0.34, ridgeHeight(q.x, uRidge2, uSharp.z) + 0.01, land * 0.85);
        } else if (dunes) {
            // Long dunes, softer and wider than mountains, from the same ridges.
            h0 = 0.53 + (h0 - 0.55) * 0.75;
            h1 = ridgeHeight(q.x * 0.55 + 3.0, uRidge1, 0.0) - 0.035;
            h2 = ridgeHeight(q.x * 0.5 + 7.0, uRidge2, 0.0) - 0.04;
        } else {
            h1 = ridgeHeight(q.x, uRidge1, uSharp.y);
            h2 = uLayers > 3.5 ? ridgeHeight(q.x, uRidge2, uSharp.z) : 0.0;
        }
    }
    bool middle = front || (third && covers(h2, q.y, 2.0));
    bool back = middle || covers(h1, q.y, 1.0);
    bool far = back || covers(h0, q.y, 0.0);
    float2 sp = float2(uSunPos.x * aspect, uSunPos.y);

    float3 col = float3(0.0);
    if (!far) {
        col = mix(skyHor, skyTop, smoothstep(0.38, 1.0, q.y));
        // A wet-on-wet glow behind the land, warmer and wider the brighter the day.
        float glow = 1.0 - smoothstep(0.0, 0.38, abs(q.y - 0.62 + w.x * 0.08));
        // At night the glow is the palette's own horizon, brightened, so every family keeps its color under the moon.
        col = mix(col, night ? min(skyHor * 1.55 + 0.06, float3(1.0)) : float3(1.0, 0.70, 0.52), glow * (night ? 0.3 : 0.23) * uLight);
        if (night) {
            // A ribbon of aurora, painted wet into the sky, only on a good day: at night it is how the market says "up".
            float arc = 0.84 + 0.09 * sin(6.0 * q.x + uNoise.y) + w.y * 0.08;
            float ribbon = exp(-abs(q.y - arc) * 16.0) * (0.6 + 0.4 * vnoise(q * float2(90.0, 1.2)));
            col += float3(0.13, 0.46, 0.44) * ribbon * (1.0 - 0.55 * uMist) * smoothstep(0.9, 1.0, uLight);
        }
        col *= 0.92 + 0.16 * fbm4(q * float2(1.4, 2.8) + uNoise * 0.5);

        float star = step(0.9965, hash12(floor(fc * 0.5))) * smoothstep(0.55, 0.95, q.y) * uNight;
        col = mix(col, paper, star * 0.8);

        float d = length(q - sp);
        float halo = exp(-max(d - uSunR, 0.0) / (uSunR * 1.8));
        col = mix(col, mix(col, sunCol, 0.6), halo * 0.45 * uLight);
        float dd = d + w.x * 0.009 + (vnoise(q * 26.0 + uNoise) - 0.5) * 0.008;
        float disk = 1.0 - smoothstep(uSunR - 0.004, uSunR + 0.001, dd);
        if (disk > 0.0) {
            float pool = smoothstep(uSunR * 0.5, uSunR, dd);
            // The pigment's grain, turned and bent so it never lines up with the screen: aligned noise reads as pixels.
            float2 t = float2(0.8 * q.x - 0.6 * q.y, 0.6 * q.x + 0.8 * q.y) + w * 0.06;
            float grains = 0.6 * vnoise(t * 120.0) + 0.4 * vnoise(t.yx * 230.0 + 7.0);
            float3 diskCol = sunCol * mix(1.08, 0.80, pool) * (0.92 + 0.14 * grains) * (0.9 + 0.2 * fbm4(t * 22.0));
            // On a strong day the sun burns orange: the clearest sign that the token is up.
            if (!night) diskCol = mix(diskCol, float3(1.0, 0.54, 0.31), smoothstep(0.84, 0.99, uLight) * 0.78);
            col = mix(col, diskCol, disk);
        }
        // Seeker Genesis holders: a thin gold rim around the sun, like gold leaf on paper.
        if (uGenesis > 0.5) {
            float rim = smoothstep(uSunR - 0.002, uSunR + 0.001, d + w.y * 0.006) - smoothstep(uSunR + 0.002, uSunR + 0.006, d + w.y * 0.006);
            float leaf = 0.85 + 0.3 * vnoise(q * 90.0);
            col = mix(col, float3(0.80, 0.64, 0.30) * leaf, clamp(rim, 0.0, 1.0) * uGenesis);
        }

        float cloudMask = smoothstep(0.5, 0.85, q.y) * uCloud;
        if (cloudMask > 0.0) {
            float cn = uCloudStyle > 0.5
                ? fbm4(float2(q.x * 0.6 + iTime * 0.004 + uNoise.x, q.y * 14.0 + uNoise.y))
                : fbm4(float2(q.x * 1.8 + iTime * 0.006 + uNoise.x, q.y * 5.0 + uNoise.y));
            float cloud = smoothstep(0.56, 0.72, cn) * cloudMask;
            float cloudEdge = smoothstep(0.56, 0.6, cn) - smoothstep(0.6, 0.66, cn);
            col = mix(col, night ? mix(skyHor, float3(0.62, 0.67, 0.80), 0.22) : mix(paper, skyTop, 0.25), cloud * (night ? 0.6 : 0.85));
            col *= 1.0 - 0.06 * cloudEdge * cloudMask;
        }
    }

    float haze = 0.18 + 0.5 * uMist;
    if (!back && !open) col = paintLayer(col, q, fc, h0, float3(uL0.rgb), 0.0, haze, mistCol);
    if (!middle && !open) col = paintLayer(col, q, fc, h1, float3(uL1.rgb), 1.0, haze * 0.6, mistCol);
    // Some valleys grow a line of firs along the middle ridge; the signature decides.
    bool firs = !coast && !dunes && uTrees > 0.35;
    if (firs && !middle && q.y > h1 - 0.004 && q.y < h1 + 0.035) {
        float trees = fir(float2(q.x * 94.0, (q.y - h1) / 0.035), uNoise.x, uTrees);
        col = mix(col, mix(float3(uL1.rgb), mistCol, haze * 0.65), trees * 0.87);
    }
    if (third && !front && !open) {
        col = paintLayer(col, q, fc, h2, float3(uL2.rgb), 2.0, haze * 0.3, mistCol);
    }

    if (!front && !open) {
        float low = coast ? 0.30 : h3;
        float band = smoothstep(low, max(low + 0.01, h1), q.y) * (1.0 - smoothstep(h1, max(h0 + 0.1, h1 + 0.01), q.y));
        if (band > 0.0) {
            float mn = fbm4(float2(q.x * 1.2 - iTime * 0.012, q.y * 7.0 + uNoise.y));
            float mistField = band * (0.25 + 0.75 * mn) * (0.2 + uMist);
            col = mix(col, mistCol, clamp(mistField * 0.9, 0.0, 0.9));
        }
    }

    if (!sea && !open) col = paintLayer(col, q, fc, h3, float3(uL3.rgb), 3.0, haze * 0.1, mistCol);

    if (firs && !sea && q.y > h3 - 0.005 && q.y < h3 + 0.11) {
        float cluster = 0.36 + 0.64 * smoothstep(0.06, 0.48, abs(uv.x - 0.5));
        float trees = fir(float2(q.x * 38.0, (q.y - h3) / (0.10 * cluster)), uNoise.y, uTrees);
        col = mix(col, float3(uL3.rgb) * (0.94 + 0.12 * w.y), trees);
    }
    if (uWater > 0.5) {
        if (q.y < wl + 0.01) {
            float t = clamp((wl - q.y) / wl, 0.0, 1.0);
            float3 near = float3(coast ? uL2.rgb : uL3.rgb);
            float3 wcol = mix(mix(skyHor, near, 0.35), near * 0.8, t);
            float rip = vnoise(float2(q.x * 3.0 + iTime * 0.02, q.y * 70.0));
            // The land above is mirrored as a soft, darker band right under the waterline.
            wcol = mix(wcol, near * 0.7, exp(-(wl - q.y) * 26.0) * 0.45);
            wcol = mix(wcol, paper, smoothstep(0.8, 0.96, rip) * 0.12);
            // The sun breaks into strokes on the water, wider toward the viewer.
            float reflection = abs(q.x - sp.x + (rip - 0.5) * (0.006 + t * 0.04));
            float broken = (1.0 - smoothstep(0.0, 0.02 + t * 0.03, reflection)) * smoothstep(0.45, 0.7, rip);
            wcol = mix(wcol, mix(paper, sunCol, 0.35), broken * uLight * 0.6);
            col = mix(col, wcol, 1.0 - smoothstep(wl - 0.004, wl, q.y + w.y * 0.006));
            if (coast) {
                // A strip of wet sand in the foreground, with a pale line where the wave drew back.
                float shore = 0.07 + 0.05 * fbm4(float2(q.x * 1.6 + uNoise.y, 3.0)) + w.x * 0.03;
                col = mix(col, paper, (1.0 - smoothstep(0.001, 0.006, abs(q.y - shore - 0.012))) * 0.45);
                col = paintLayer(col, q, fc, shore, float3(uL3.rgb), 3.0, haze * 0.1, mistCol);
            }
        }
        if (coast && uStacks > 0.5) {
            // Rocks standing in the sea, where and how tall the signature says.
            for (int i = 0; i < 3; i++) {
                if (float(i) < uStacks) {
                    float fi = float(i);
                    float cx = 0.12 + 0.76 * fract(uNoise.y * 0.37 + fi * 0.414);
                    float width = 0.03 + 0.045 * fract(uNoise.x * 0.53 + fi * 0.27);
                    float top = wl + 0.02 + 0.055 * fract(uNoise.x * 0.71 + fi * 0.61);
                    float base = wl - 0.012;
                    float ty = clamp((q.y - base) / (top - base), 0.0, 1.0);
                    // A worn rock: wide at the water, rounded and uneven on top.
                    float halfW = width * (1.0 - 0.6 * ty * ty) + (vnoise(q * 45.0 + fi * 3.0) - 0.5) * 0.012;
                    float crown = top + (vnoise(float2(x01 * 30.0 + fi, 2.0)) - 0.5) * 0.012;
                    float inside = (1.0 - smoothstep(halfW - 0.003, halfW + 0.003, abs(x01 - cx))) *
                        smoothstep(base - 0.004, base, q.y) * (1.0 - smoothstep(crown - 0.006, crown + 0.003 + w.x * 0.01, q.y));
                    float3 rock = mix(float3(uL2.rgb), float3(uL3.rgb), 0.45) * (0.85 + 0.25 * vnoise(q * float2(30.0, 90.0) + fi * 7.0));
                    rock *= 1.0 - mix(0.18, 0.4, uHand.y) * exp(-(crown - q.y) * 110.0);
                    col = mix(col, mix(rock, mistCol, haze * 0.4), inside * 0.95);
                }
            }
        }
    }

    if (uRain > 0.01) {
        float rn = vnoise(float2((p.x + p.y * 0.3) * 120.0, p.y * 3.0 + iTime * 2.2));
        col = mix(col, mistCol, smoothstep(0.93, 0.985, rn) * uRain * 0.55);
    }

    if (uSealOn > 0.5) {
        // The wallet's seal, stamped in vermilion like a painter's chop: a frame and 8x8 squares read from the
        // signature, with uneven pressure and the paper showing through.
        float2 lp = (fragCoord - uSealCenter) / uSealSize + 0.5;
        if (lp.x > -0.05 && lp.x < 1.05 && lp.y > -0.05 && lp.y < 1.05) {
            float rough = (vnoise(fc * 0.35) - 0.5) * 0.03;
            float2 e = min(lp, 1.0 - lp) + rough;
            float edgeD = min(e.x, e.y);
            float frame = smoothstep(-0.005, 0.01, edgeD) * (1.0 - smoothstep(0.075, 0.09, edgeD));
            float2 cellUv = (lp - 0.14) / 0.72;
            float cellInk = 0.0;
            if (cellUv.x >= 0.0 && cellUv.x < 1.0 && cellUv.y >= 0.0 && cellUv.y < 1.0) {
                float2 cell = floor(cellUv * 8.0);
                float bit = uSeal.eval(cell + 0.5).r;
                float2 f = fract(cellUv * 8.0) - 0.5;
                float inset = max(abs(f.x), abs(f.y));
                cellInk = bit * (1.0 - smoothstep(0.40, 0.47, inset + rough * 4.0));
            }
            float ink = max(frame, cellInk);
            ink *= 0.78 + 0.3 * vnoise(fc * 0.9 + 17.0) - 0.18 * step(0.82, vnoise(fc * 2.3));
            float3 vermilion = float3(0.76, 0.20, 0.16);
            col = mix(col, col * 0.25 + vermilion * 0.75, clamp(ink, 0.0, 1.0) * 0.92);
        }
    }

    col *= mix(0.84, 1.04, uLight);
    float luma = dot(col, float3(0.299, 0.587, 0.114));
    // A drained day is grey; a drained night is still blue.
    col = mix(night ? luma * float3(0.86, 0.96, 1.22) : float3(luma), col, uSat);
    col = mix(col, col * float3(0.94, 0.97, 1.03), uMist * 0.6);

    float g = vnoise(fc * 0.45) * 0.6 + vnoise(fc * 1.3) * 0.4;
    float fiber = vnoise(float2(fc.x * 0.08, fc.y * 0.9));
    col *= 0.95 + mix(0.04, 0.1, uHand.x) * g + 0.025 * fiber;
    col = mix(col, col * paper, 0.12);
    col *= 1.0 - 0.10 * smoothstep(0.4, 0.95, length(uv - 0.5));
    return clamp(col, 0.0, 1.0);
}

half4 main(float2 fragCoord) {
    return half4(half3(world(fragCoord)), 1.0);
}
"""

private val PAPER = Color(0xFFF2ECE1)

/**
 * Where the sun sits: x as a fraction of the width, y as a fraction of the height from the bottom. It rises above
 * the far ridge as the token rises. The unlock animation starts from this point.
 */
fun sunPosition(dna: WorldDna, weather: Weather): Pair<Float, Float> {
    val farTop = when (dna.land) {
        Land.Valley -> dna.ridges[0].base + dna.ridges[0].amplitude
        Land.Coast -> 0.52f
        Land.Dunes -> 0.58f
    }
    return dna.sunX to farTop + (0.92f - farTop) * weather.sunHeight
}

/** Where the wallet's seal is pressed, in pixels: on the right, above the middle, like a painter's chop. */
fun sealCenter(width: Float, height: Float): Pair<Float, Float> = width * 0.855f to height * 0.535f

/** The seal's side, in pixels. */
fun sealSize(width: Float): Float = width * 0.088f

/**
 * How much of the screen's resolution the watercolor is painted at, in the app and on the wallpaper. Its washes are
 * soft, so half the resolution looks the same at a quarter of the GPU work (POCO X3 NFC, Adreno 618: ~970 ms for a
 * full-resolution painting, ~260 ms at half).
 */
const val PAINT_SCALE = 0.5f

/** Keeps one RuntimeShader and feeds it a world, a weather, the week's horizon and the clock. */
class WorldPainter {
    val shader = RuntimeShader(WORLD_SHADER)
    private var horizonShown: FloatArray? = null
    private var sealShown: WorldDna? = null

    init {
        shader.setInputShader("uHorizon", pixels(IntArray(1) { android.graphics.Color.rgb(128, 128, 128) }, 1, smooth = true))
        shader.setInputShader("uSeal", pixels(IntArray(1) { android.graphics.Color.BLACK }, 1, smooth = false))
        // Numbers, not colors: https://developer.android.com/reference/android/graphics/RuntimeShader#setInputBuffer(java.lang.String,%20android.graphics.BitmapShader)
        shader.setInputBuffer("uHashes", BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
    }

    /** A tiny image the shader reads numbers from. Always a new one: a painting drawn before keeps its own. */
    private fun pixels(colors: IntArray, width: Int, smooth: Boolean): android.graphics.Shader {
        val bitmap = android.graphics.Bitmap.createBitmap(colors, width, colors.size / width, android.graphics.Bitmap.Config.ARGB_8888)
        return android.graphics.BitmapShader(bitmap, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
            filterMode = if (smooth) android.graphics.BitmapShader.FILTER_MODE_LINEAR else android.graphics.BitmapShader.FILTER_MODE_NEAREST
        }
    }

    private fun setSeal(dna: WorldDna, sealed: Boolean) {
        if (!sealed || dna == sealShown) return
        val bits = dna.seal
        shader.setInputShader("uSeal", pixels(IntArray(64) { if (bits[it]) android.graphics.Color.WHITE else android.graphics.Color.BLACK }, 8, smooth = false))
        sealShown = dna
    }

    private fun setHorizon(horizon: FloatArray?) {
        if (horizon == null || horizon.size != 56 || horizon.contentEquals(horizonShown)) return
        shader.setInputShader("uHorizon", pixels(IntArray(56) { i ->
            val v = (horizon[i].coerceIn(0f, 1f) * 255).toInt()
            android.graphics.Color.rgb(v, v, v)
        }, 56, smooth = true))
        horizonShown = horizon.copyOf()
    }

    /**
     * [sealed]: the world was painted from a wallet's signature, so it carries that wallet's seal.
     * [night]: its night instead of its day (see [Theme]).
     */
    fun update(dna: WorldDna, weather: Weather, width: Float, height: Float, timeSeconds: Float, genesis: Boolean = false, horizon: FloatArray? = null, sealed: Boolean = false, night: Boolean = false) {
        setHorizon(horizon)
        val s = shader
        s.setFloatUniform("iResolution", width, height)
        s.setFloatUniform("iTime", timeSeconds % 3600f)
        dna.ridges.forEachIndexed { i, r ->
            s.setFloatUniform("uRidge$i", r.base, r.amplitude, r.frequency, r.offset)
        }
        s.setFloatUniform("uLayers", dna.layerCount.toFloat())

        s.setFloatUniform("uLand", dna.land.ordinal.toFloat())
        val sh = dna.sharpness
        s.setFloatUniform("uSharp", sh[0], sh[1], sh[2], sh[3])
        s.setFloatUniform("uHand", dna.hand.grain, dna.hand.edge, dna.hand.blooms, dna.hand.wet)
        s.setFloatUniform("uCloudStyle", if (dna.streaks) 1f else 0f)
        s.setFloatUniform("uStacks", if (dna.land == Land.Coast) dna.stacks.toFloat() else 0f)
        s.setFloatUniform("uTrees", if (dna.land == Land.Valley) dna.trees else 0f)
        setSeal(dna, sealed)
        val (sealX, sealY) = sealCenter(width, height)
        s.setFloatUniform("uSealOn", if (sealed) 1f else 0f)
        s.setFloatUniform("uSealCenter", sealX, sealY)
        s.setFloatUniform("uSealSize", sealSize(width))
        val (sunX, sunY) = sunPosition(dna, weather)
        s.setFloatUniform("uSunPos", sunX, sunY)
        s.setFloatUniform("uSunR", weather.sunRadius * dna.sunScale * if (dna.land == Land.Dunes) 1.2f else 1f)
        s.setFloatUniform("uLight", weather.light)
        s.setFloatUniform("uMist", weather.mist)
        s.setFloatUniform("uSat", weather.saturation)
        s.setFloatUniform("uRain", weather.rain)
        s.setFloatUniform("uWater", if (dna.water) 1f else 0f)
        s.setFloatUniform("uCloud", (dna.clouds + weather.mist * 0.3f).coerceAtMost(1f))
        val p = if (night) dna.palette.atNight() else dna.palette
        s.setFloatUniform("uNight", if (p.night) 1f else 0f)
        s.setFloatUniform("uGenesis", if (genesis) 1f else 0f)
        s.setFloatUniform("uHorizonMix", if (horizon != null && horizon.size == 56) 1f else 0f)
        s.setFloatUniform("uNoise", dna.noiseX, dna.noiseY)

        s.setColorUniform("uSkyTop", p.skyTop)
        s.setColorUniform("uSkyHorizon", p.skyHorizon)
        p.layers.forEachIndexed { i, c -> s.setColorUniform("uL$i", c) }
        val sun = if (p.night) lerp(PAPER, weather.sun, 0.3f) else lerp(weather.sun, Color(p.skyHorizon), 0.3f)
        s.setColorUniform("uSun", sun.toArgb())
        s.setColorUniform("uPaper", PAPER.toArgb())
    }
}

/**
 * The rain as its own thin layer over the painting, so moving it never repaints the watercolor (the world shader
 * keeps the same streaks, still, for the wallpaper and the widgets). The same streaks as the world shader's rain.
 */
const val RAIN_SHADER = """
uniform float2 iResolution;
uniform float iTime;
uniform float uRain;
layout(color) uniform half4 uMist;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + float2(1.0, 0.0)), u.x),
               mix(hash12(i + float2(0.0, 1.0)), hash12(i + float2(1.0, 1.0)), u.x), u.y);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / iResolution;
    float2 p = float2(uv.x * iResolution.x / iResolution.y, 1.0 - uv.y);
    float rn = vnoise(float2((p.x + p.y * 0.3) * 120.0, p.y * 3.0 + iTime * 2.2));
    float a = smoothstep(0.93, 0.985, rn) * uRain * 0.55;
    return half4(half3(uMist.rgb) * a, a);
}
"""

/** Feeds [RAIN_SHADER]: the streaks take the color of the world's mist. */
class RainPainter {
    val shader = RuntimeShader(RAIN_SHADER)

    fun update(dna: WorldDna, weather: Weather, width: Float, height: Float, timeSeconds: Float, night: Boolean = false) {
        shader.setFloatUniform("iResolution", width, height)
        shader.setFloatUniform("iTime", timeSeconds)
        shader.setFloatUniform("uRain", weather.rain)
        // The world shader's mist: thin paint over paper by day, dim moonlight at night.
        val mist = if (night) lerp(Color(dna.palette.atNight().skyHorizon), Color(0.46f, 0.53f, 0.68f), 0.25f) else lerp(Color(dna.palette.skyHorizon), PAPER, 0.45f)
        val light = (0.84f + (1.04f - 0.84f) * weather.light) * if (night) 0.94f else 1f
        shader.setColorUniform("uMist", Color((mist.red * light).coerceAtMost(1f), (mist.green * light).coerceAtMost(1f), (mist.blue * light).coerceAtMost(1f)).toArgb())
    }
}
