package com.unchart.world

import android.graphics.RuntimeShader
import android.graphics.Shader

/**
 * "Color comes back": the moment the wallpaper is seen, the painting starts drained to grey on paper and the color
 * spreads back out from the sun like a wet wash, with pigment gathering on its edge. On a sunny day the wash is quick
 * and warm; on a foggy day it is slow and cold. The idea comes from games like Gris, where color returning to a grey
 * world is the story itself.
 *
 * It is cheap on purpose: the watercolor is painted once into an image, and this shader only reads that image and
 * computes a ragged front, so even a modest phone GPU runs it smoothly.
 * AGSL with an input shader: https://developer.android.com/develop/ui/views/graphics/agsl/using-agsl
 */
const val DEVELOP_SHADER = """
uniform shader image;
uniform float2 iResolution;
uniform float2 uSun;
uniform float uProgress;
uniform float uWarmth;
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
    return mix(mix(hash12(i), hash12(i + float2(1.0, 0.0)), u.x),
               mix(hash12(i + float2(0.0, 1.0)), hash12(i + float2(1.0, 1.0)), u.x), u.y);
}

half4 main(float2 fc) {
    float3 col = image.eval(fc).rgb;
    if (uProgress >= 1.0) {
        return half4(half3(col), 1.0);
    }
    // Before the color comes back: the same painting, drained to grey on paper.
    float luma = dot(col, float3(0.299, 0.587, 0.114));
    // Lifted toward the paper, so even a pastel world reads as drained before the color returns.
    float3 grey = mix(float3(luma * 0.92 + 0.08), float3(uPaper.rgb), 0.38);

    // Distance from the sun, 0 at the sun and about 1 at the farthest corner, with a ragged watercolor edge.
    float2 uv = fc / iResolution.y;
    float d = length(fc - uSun) / length(iResolution);
    float n = vnoise(uv * 7.0) * 0.65 + vnoise(uv * 21.0 + 4.0) * 0.35;
    float edge = d + (n - 0.5) * 0.22;
    float front = uProgress * 1.3 - 0.1;
    float wet = 1.0 - smoothstep(front - 0.07, front, edge);
    float3 outc = mix(grey, col, wet);

    // Pigment gathers along the spreading edge, warm on good days and cold on bad ones.
    float rim = exp(-abs(edge - front) * 55.0) * (1.0 - uProgress);
    float3 tint = uWarmth > 0.0 ? float3(0.98, 0.62, 0.38) : float3(0.52, 0.56, 0.64);
    outc = mix(outc, outc * mix(float3(1.0), tint, max(abs(uWarmth), 0.35)), rim * 0.7);
    outc *= 1.0 - 0.16 * rim;
    return half4(half3(clamp(outc, 0.0, 1.0)), 1.0);
}
"""

/** Feeds the develop shader. One instance per surface; [image] is the finished painting. */
class Develop {
    val shader = RuntimeShader(DEVELOP_SHADER)

    init {
        shader.setColorUniform("uPaper", android.graphics.Color.rgb(0xF2, 0xEC, 0xE1))
    }

    /**
     * @param sun the sun in pixels, where the color starts.
     * @param progress 0 = grey paper, 1 = the painting.
     * @param warmth -1 for a falling token, 0 flat, 1 rising: the color of the wet edge.
     */
    fun update(image: Shader, width: Float, height: Float, sun: Pair<Float, Float>, progress: Float, warmth: Float) {
        shader.setInputShader("image", image)
        uniforms(width, height, sun, progress, warmth)
    }

    /** Same, for a RenderEffect, where the layer being drawn is the image. */
    fun uniforms(width: Float, height: Float, sun: Pair<Float, Float>, progress: Float, warmth: Float) {
        shader.setFloatUniform("iResolution", width, height)
        shader.setFloatUniform("uSun", sun.first, sun.second)
        shader.setFloatUniform("uProgress", progress)
        shader.setFloatUniform("uWarmth", warmth.coerceIn(-1f, 1f))
    }

    companion object {
        /** How long the color takes to come back: quick on a rising day, slow on a falling one. */
        fun seconds(mood: Mood) = when (mood) {
            Mood.Bloom -> 1.3f
            Mood.Clear -> 1.7f
            Mood.Mist -> 2.3f
        }

        /** The sun of a world in pixels, for a surface of the given size. */
        fun sunPixels(dna: WorldDna, weather: Weather, width: Float, height: Float): Pair<Float, Float> {
            val (x, y) = sunPosition(dna, weather)
            return x * width to (1f - y) * height
        }
    }
}

/**
 * The reveal after painting a new world, "pixels to pigment": the world first appears as a grid of squares, darker
 * cells bigger, like a halftone chart; then the watercolor washes over it cell by cell, left to right, the gesture of
 * the Unchart mark. Like [DEVELOP_SHADER] it works over the finished painting (each square takes the painting's
 * color at its center), so the watercolor is painted once and never again while the reveal plays.
 */
const val REVEAL_SHADER = """
uniform shader image;
uniform float2 iResolution;
uniform float uReveal;
// 0: a new world, from blank paper. 1: the same screen taking new data (a token, day or night): the new painting
// starts as a mosaic of its own colors, never as a blank page, and the watercolor washes over it.
uniform float uMosaic;
layout(color) uniform half4 uPaper;

float hash12(float2 p) {
    float3 p3 = fract(float3(p.x, p.y, p.x) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

half4 main(float2 fragCoord) {
    float3 painted = image.eval(fragCoord).rgb;
    if (uReveal >= 1.0) {
        return half4(half3(painted), 1.0);
    }
    float cellPx = 34.0 * iResolution.y / 2400.0;
    float2 cell = floor(fragCoord / cellPx);
    float n = hash12(cell + 3.1);
    float2 uv = fragCoord / iResolution;
    float wave = 0.36 + (uv.x * 0.72 + n * 0.22 + (1.0 - uv.y) * 0.06) * 0.56;
    float wash = smoothstep(wave - 0.07, wave + 0.07, uReveal);
    if (wash >= 1.0) {
        return half4(half3(painted), 1.0);
    }
    float2 center = (cell + 0.5) * cellPx;
    float2 local = (fragCoord - center) / cellPx;
    float3 cellCol = image.eval(center).rgb;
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
    float3 col = mix(float3(uPaper.rgb), squareCol, square);
    if (uMosaic > 0.5) {
        // Every cell a tile of the new painting's color, with a hairline of shade between tiles.
        float tile = 1.0 - smoothstep(0.44, 0.5, edge);
        col = cellCol * mix(0.86, 1.0, tile);
    }
    col = mix(col, painted, wash);
    return half4(half3(col), 1.0);
}
"""

/** Feeds [REVEAL_SHADER], for a RenderEffect over the stored painting. */
class Reveal {
    val shader = RuntimeShader(REVEAL_SHADER)

    init {
        shader.setColorUniform("uPaper", android.graphics.Color.rgb(0xF2, 0xEC, 0xE1))
    }

    /**
     * @param progress 0 = blank paper (or the full mosaic), 1 = the painting.
     * @param mosaic the same screen taking new data: start from a mosaic of the new painting, not from paper.
     */
    fun uniforms(width: Float, height: Float, progress: Float, mosaic: Boolean = false) {
        shader.setFloatUniform("iResolution", width, height)
        shader.setFloatUniform("uReveal", progress)
        shader.setFloatUniform("uMosaic", if (mosaic) 1f else 0f)
    }
}
