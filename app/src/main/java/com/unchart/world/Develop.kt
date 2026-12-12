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
