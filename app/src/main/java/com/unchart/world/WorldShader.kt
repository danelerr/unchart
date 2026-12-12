package com.unchart.world

import android.graphics.RuntimeShader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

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
uniform float uCloud;
uniform float uNight;
uniform float uReveal;
uniform float uGenesis;
uniform float uHorizonMix;
uniform shader uHorizon;
uniform float2 uNoise;
layout(color) uniform half4 uSkyTop;
layout(color) uniform half4 uSkyHorizon;
layout(color) uniform half4 uL0;
layout(color) uniform half4 uL1;
layout(color) uniform half4 uL2;
layout(color) uniform half4 uL3;
layout(color) uniform half4 uSun;
layout(color) uniform half4 uPaper;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + float2(1.0, 0.0));
    float c = hash12(i + float2(0.0, 1.0));
    float d = hash12(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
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

float3 paintLayer(float3 col, float2 q, float2 fc, float h, float3 pigment, float k, float haze, float3 mistCol) {
    float inside = smoothstep(0.0, 0.0035, h - q.y);
    if (inside <= 0.0) {
        return col;
    }
    float depth = h - q.y;
    // Uneven wash: big soft blotches plus a slight warm/cool drift of the pigment.
    float wash = fbm4(q * float2(2.2, 5.0) + float2(k * 13.0, k * 7.0));
    float drift = vnoise(q * float2(1.3, 2.6) + float2(k * 3.1, 9.0));
    float3 c = pigment * (0.80 + 0.40 * wash);
    c = mix(c, c * float3(1.06, 0.98, 0.92), smoothstep(0.35, 0.75, drift) * 0.6);
    c = mix(c, c * float3(0.92, 0.97, 1.06), smoothstep(0.65, 0.25, drift) * 0.6);
    // Pigment settles lower in the wash.
    c = mix(c, c * 0.80, clamp(depth * 3.0, 0.0, 1.0));
    // Dark line where the wet edge dried, and granulation in the paper grain.
    float edge = exp(-depth * 140.0);
    c *= 1.0 - 0.34 * edge;
    c *= 0.90 + 0.12 * vnoise(fc * 0.9 + float2(k * 41.0, 0.0));
    c = mix(c, mistCol, haze);
    return mix(col, c, inside);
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
    float3 mistCol = mix(skyHor, paper, 0.45);
    float3 sunCol = float3(uSun.rgb);

    float3 col = mix(skyHor, skyTop, smoothstep(0.3, 1.0, q.y));
    col *= 0.92 + 0.16 * fbm4(q * float2(1.4, 2.8) + uNoise * 0.5);

    float star = step(0.9965, hash12(floor(fc * 0.5))) * smoothstep(0.55, 0.95, q.y) * uNight;
    col = mix(col, paper, star * 0.8);

    float2 sp = float2(uSunPos.x * aspect, uSunPos.y);
    float d = length(q - sp);
    float halo = exp(-max(d - uSunR, 0.0) / (uSunR * 1.8));
    float sunIn = 1.0;
    col = mix(col, mix(col, sunCol, 0.6), halo * 0.45 * uLight * sunIn);
    float disk = smoothstep(uSunR, uSunR - 0.004, d + w.x * 0.012);
    float3 diskCol = sunCol * (0.92 + 0.12 * fbm2(q * 18.0));
    col = mix(col, diskCol, disk * sunIn);
    // Seeker Genesis holders: a thin gold rim around the sun, like gold leaf on paper.
    float rim = smoothstep(uSunR + 0.006, uSunR + 0.002, d + w.y * 0.006) - smoothstep(uSunR + 0.001, uSunR - 0.002, d + w.y * 0.006);
    float leaf = 0.85 + 0.3 * vnoise(q * 90.0);
    col = mix(col, float3(0.80, 0.64, 0.30) * leaf, clamp(rim, 0.0, 1.0) * uGenesis * sunIn);

    float cn = fbm4(float2(q.x * 1.8 + iTime * 0.006 + uNoise.x, q.y * 5.0 + uNoise.y));
    float cloudMask = smoothstep(0.5, 0.85, q.y) * uCloud;
    float cloud = smoothstep(0.56, 0.72, cn) * cloudMask;
    float cloudEdge = smoothstep(0.56, 0.6, cn) - smoothstep(0.6, 0.66, cn);
    col = mix(col, mix(paper, skyTop, 0.25), cloud * 0.85);
    col *= 1.0 - 0.06 * cloudEdge * cloudMask;

    // A uniform branch costs nothing on the GPU (every pixel takes the same side), and saves one ridge of noise.
    float h0 = uHorizonMix > 0.5 ? horizonRidge(q.x / aspect, uRidge0) : ridgeHeight(q.x, uRidge0, 1.0);
    float h1 = ridgeHeight(q.x, uRidge1, 0.6);
    float h2 = ridgeHeight(q.x, uRidge2, 0.2);
    float h3 = ridgeHeight(q.x, uRidge3, 0.0);
    float haze = 0.18 + 0.5 * uMist;
    col = paintLayer(col, q, fc, h0, float3(uL0.rgb), 0.0, haze, mistCol);
    col = paintLayer(col, q, fc, h1, float3(uL1.rgb), 1.0, haze * 0.6, mistCol);
    if (uLayers > 3.5) {
        col = paintLayer(col, q, fc, h2, float3(uL2.rgb), 2.0, haze * 0.3, mistCol);
    }

    float mn = fbm4(float2(q.x * 1.2 - iTime * 0.012, q.y * 7.0 + uNoise.y));
    float band = smoothstep(h3, h1, q.y) * (1.0 - smoothstep(h1, h0 + 0.1, q.y));
    float mistField = band * (0.25 + 0.75 * mn) * (0.2 + uMist);
    col = mix(col, mistCol, clamp(mistField * 0.9, 0.0, 0.9));

    col = paintLayer(col, q, fc, h3, float3(uL3.rgb), 3.0, haze * 0.1, mistCol);

    if (uWater > 0.5) {
        float wl = uRidge3.x - uRidge3.y - 0.02;
        if (q.y < wl + 0.01) {
            float t = clamp((wl - q.y) / wl, 0.0, 1.0);
            float3 near = float3(uL3.rgb);
            float3 wcol = mix(mix(skyHor, near, 0.35), near * 0.8, t);
            float rip = vnoise(float2(q.x * 4.0 + iTime * 0.02, q.y * 140.0));
            wcol = mix(wcol, paper, smoothstep(0.7, 0.9, rip) * 0.25);
            float glint = exp(-abs(q.x - sp.x) * 14.0) * smoothstep(0.55, 0.9, rip) * uLight;
            wcol = mix(wcol, sunCol, glint * 0.5);
            col = mix(col, wcol, smoothstep(wl, wl - 0.004, q.y + w.y * 0.006));
        }
    }

    float rn = vnoise(float2((p.x + p.y * 0.3) * 120.0, p.y * 3.0 + iTime * 2.2));
    col = mix(col, mistCol, smoothstep(0.93, 0.985, rn) * uRain * 0.55);

    col *= mix(0.84, 1.04, uLight);
    float luma = dot(col, float3(0.299, 0.587, 0.114));
    col = mix(float3(luma), col, uSat);
    col = mix(col, col * float3(0.94, 0.97, 1.03), uMist * 0.6);

    float g = vnoise(fc * 0.45) * 0.6 + vnoise(fc * 1.3) * 0.4;
    float fiber = vnoise(float2(fc.x * 0.08, fc.y * 0.9));
    col *= 0.95 + 0.07 * g + 0.025 * fiber;
    col = mix(col, col * paper, 0.12);
    col *= 1.0 - 0.10 * smoothstep(0.4, 0.95, length(uv - 0.5));
    return clamp(col, 0.0, 1.0);
}

// The reveal, "pixels to pigment": the squares are data, the watercolor is your world. First your world appears
// as a grid of squares, darker cells bigger, like a halftone chart. Then the watercolor washes over it cell by
// cell, in a soft wave from left to right, the same gesture as the Unchart mark.
half4 main(float2 fragCoord) {
    if (uReveal >= 1.0) {
        return half4(half3(world(fragCoord)), 1.0);
    }
    float cellPx = 34.0 * iResolution.y / 2400.0;
    float2 cell = floor(fragCoord / cellPx);
    float n = hash12(cell + 3.1);
    float2 uv = fragCoord / iResolution;
    float wave = 0.36 + (uv.x * 0.72 + n * 0.22 + (1.0 - uv.y) * 0.06) * 0.56;
    float wash = smoothstep(wave - 0.07, wave + 0.07, uReveal);
    // Each pixel computes the world only where it shows: the watercolor where the wash has arrived, the squares
    // where it hasn't. Only the soft edge of the wave pays for both.
    if (wash >= 1.0) {
        return half4(half3(world(fragCoord)), 1.0);
    }
    float2 center = (cell + 0.5) * cellPx;
    float2 local = (fragCoord - center) / cellPx;
    float3 cellCol = world(center);
    float luma = dot(cellCol, float3(0.299, 0.587, 0.114));
    // Squares are drawn left to right, like a chart: big where the world is dark, tiny where it is light.
    float born = uv.x * 0.12 + n * 0.06;
    float emerge = smoothstep(born, born + 0.12, uReveal);
    float halfSide = emerge * mix(0.47, 0.09, smoothstep(0.3, 0.92, luma));
    float edge = max(abs(local.x), abs(local.y));
    float square = 1.0 - smoothstep(halfSide - 0.025, halfSide + 0.025, edge);
    // They start in ink, as data, and take the world's colors just before the watercolor arrives.
    float3 ink = float3(0.17, 0.15, 0.19);
    float3 squareCol = mix(ink, cellCol * 0.94, smoothstep(0.16, 0.38, uReveal));
    float3 paper = float3(uPaper.rgb);
    float3 col = mix(paper, squareCol, square);
    if (wash > 0.0) {
        col = mix(col, world(fragCoord), wash);
    }
    return half4(half3(col), 1.0);
}
"""

private val PAPER = Color(0xFFF2ECE1)

/** Keeps one RuntimeShader and feeds it a world, a weather, the week's horizon and the clock. */
class WorldPainter {
    val shader = RuntimeShader(WORLD_SHADER)
    private val horizonBitmap = android.graphics.Bitmap.createBitmap(56, 1, android.graphics.Bitmap.Config.ARGB_8888)
    private var horizonShown: FloatArray? = null

    init {
        horizonBitmap.eraseColor(android.graphics.Color.rgb(128, 128, 128))
        shader.setInputShader("uHorizon", horizonShader())
    }

    private fun horizonShader() = android.graphics.BitmapShader(horizonBitmap, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        .apply { filterMode = android.graphics.BitmapShader.FILTER_MODE_LINEAR }

    private fun setHorizon(horizon: FloatArray?) {
        if (horizon == null || horizon.size != 56 || horizon.contentEquals(horizonShown)) return
        val pixels = IntArray(56) { i -> val v = (horizon[i].coerceIn(0f, 1f) * 255).toInt(); android.graphics.Color.rgb(v, v, v) }
        horizonBitmap.setPixels(pixels, 0, 56, 0, 0, 56, 1)
        horizonShown = horizon.copyOf()
        shader.setInputShader("uHorizon", horizonShader())
    }

    fun update(dna: WorldDna, weather: Weather, width: Float, height: Float, timeSeconds: Float, reveal: Float = 1f, genesis: Boolean = false, horizon: FloatArray? = null) {
        setHorizon(horizon)
        val s = shader
        s.setFloatUniform("iResolution", width, height)
        s.setFloatUniform("iTime", timeSeconds % 3600f)
        dna.ridges.forEachIndexed { i, r ->
            s.setFloatUniform("uRidge$i", r.base, r.amplitude, r.frequency, r.offset)
        }
        s.setFloatUniform("uLayers", dna.layerCount.toFloat())

        val farTop = dna.ridges[0].base + dna.ridges[0].amplitude
        val sunY = farTop + (0.92f - farTop) * weather.sunHeight
        s.setFloatUniform("uSunPos", dna.sunX, sunY)
        s.setFloatUniform("uSunR", weather.sunRadius)
        s.setFloatUniform("uLight", weather.light)
        s.setFloatUniform("uMist", weather.mist)
        s.setFloatUniform("uSat", weather.saturation)
        s.setFloatUniform("uRain", weather.rain)
        s.setFloatUniform("uWater", if (dna.water) 1f else 0f)
        s.setFloatUniform("uCloud", (dna.clouds + weather.mist * 0.3f).coerceAtMost(1f))
        s.setFloatUniform("uNight", if (dna.palette.night) 1f else 0f)
        s.setFloatUniform("uReveal", reveal)
        s.setFloatUniform("uGenesis", if (genesis) 1f else 0f)
        s.setFloatUniform("uHorizonMix", if (horizon != null && horizon.size == 56) 1f else 0f)
        s.setFloatUniform("uNoise", dna.noiseX, dna.noiseY)

        val p = dna.palette
        s.setColorUniform("uSkyTop", p.skyTop)
        s.setColorUniform("uSkyHorizon", p.skyHorizon)
        p.layers.forEachIndexed { i, c -> s.setColorUniform("uL$i", c) }
        val sun = if (p.night) lerp(PAPER, weather.sun, 0.3f) else lerp(weather.sun, Color(p.skyHorizon), 0.3f)
        s.setColorUniform("uSun", sun.toArgb())
        s.setColorUniform("uPaper", PAPER.toArgb())
    }
}
