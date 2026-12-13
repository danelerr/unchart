package com.unchart.ui

import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.unchart.world.Develop
import com.unchart.world.PAINT_SCALE
import com.unchart.world.RainPainter
import com.unchart.world.Reveal
import com.unchart.world.Sweep
import com.unchart.world.WorldPainter
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The shaders of one canvas, compiled once and shared by the paintings that pass through it. */
private class Brushes {
    val painter = WorldPainter()
    val paint = ShaderBrush(painter.shader)
    val develop = Develop()
    val reveal = Reveal()
    val sweep = Sweep()
}

/**
 * Draws the [stage]'s paintings full screen, over blank paper. Each watercolor is painted once:
 * - Into offscreen layers, one per band. While nothing in them changes, the GPU reuses them, also for the glass
 *   panels that refract the painting (hardware layers:
 *   https://developer.android.com/topic/performance/hardware-accel#layers ·
 *   https://developer.android.com/develop/ui/compose/graphics/draw/modifiers#compositing-strategy).
 * - Every animation is a RenderEffect (or the opacity) over those stored layers, so it never repaints the watercolor:
 *   https://developer.android.com/reference/android/graphics/RenderEffect#createRuntimeShaderEffect(android.graphics.RuntimeShader,%20java.lang.String)
 * - Rain is its own thin layer on top. It moves briefly on a change and settles; only that layer redraws.
 * Progress is read while drawing, so an animation never recomposes the screen:
 * https://developer.android.com/develop/ui/compose/performance/bestpractices#defer-reads
 */
@Composable
fun WorldCanvas(stage: WorldStage, modifier: Modifier = Modifier) {
    val brushes = remember { Brushes() }
    Box(modifier.drawBehind { drawRect(paperAt(stage.said.picture.night)) }) {
        for (painting in stage.paintings) key(painting) { PaintingLayer(painting, brushes) }
    }
}

/**
 * The whole painting (the watercolor, the rain and the effect) is drawn at PAINT_SCALE of the screen and shown at
 * full size: the watercolor is soft, so it looks the same for a fraction of the GPU work (measured on a POCO X3 NFC,
 * Adreno 618: painting at full resolution took ~970 ms of GPU, at half ~260 ms).
 */
@Composable
private fun PaintingLayer(painting: Painting, brushes: Brushes) {
    val picture = painting.scene.picture
    Box(
        Modifier.layout { measurable, constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val sw = (w * PAINT_SCALE).roundToInt().coerceAtLeast(1)
            val sh = (h * PAINT_SCALE).roundToInt().coerceAtLeast(1)
            val world = measurable.measure(Constraints.fixed(sw, sh))
            layout(w, h) {
                world.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = w / sw.toFloat()
                    scaleY = h / sh.toFloat()
                    val progress = if (painting.effect == Effect.None) 1f else painting.progress
                    alpha = if (painting.effect == Effect.Fade) 1f - progress else 1f
                    val shader: RuntimeShader? = when (painting.effect) {
                        Effect.None, Effect.Fade -> null
                        Effect.Develop -> brushes.develop.also {
                            it.uniforms(size.width, size.height, Develop.sunPixels(picture.dna, picture.weather, size.width, size.height), progress, painting.scene.warmth, picture.night)
                        }.shader
                        Effect.Reveal -> brushes.reveal.also { it.uniforms(size.width, size.height, progress, picture.night) }.shader
                        Effect.Sweep -> brushes.sweep.also {
                            val next = painting.next ?: picture
                            it.uniforms(size.width, size.height, Develop.sunPixels(next.dna, next.weather, size.width, size.height), progress)
                        }.shader
                    }
                    renderEffect = shader?.let { RenderEffect.createRuntimeShaderEffect(it, "image").asComposeRenderEffect() }
                    // Offscreen, so the layer is rasterized at its own (reduced) size and scaled up as one image.
                    compositingStrategy = CompositingStrategy.Offscreen
                }
            }
        },
    ) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val week = picture.week?.toFloatArray()
                val width = size.width.roundToInt()
                val height = size.height.roundToInt()
                val tops = IntArray(BANDS + 1) { height * it / BANDS }
                val layers = List(BANDS) { i ->
                    obtainGraphicsLayer().apply {
                        compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
                        topLeft = IntOffset(0, tops[i])
                    }
                }
                var recorded = 0
                onDrawBehind {
                    // Only the bands that are new are painted. The others are already images on the GPU.
                    while (recorded < painting.bands) {
                        val top = tops[recorded].toFloat()
                        val band = tops[recorded + 1] - tops[recorded]
                        layers[recorded].record(IntSize(width, band)) {
                            // Still: no clock, and no rain (the rain layer drawn over it has the streaks).
                            brushes.painter.update(picture.dna, picture.weather.copy(rain = 0f), width.toFloat(), height.toFloat(), 0f,
                                picture.genesis, week, picture.sealed, picture.night)
                            translate(top = -top) { drawRect(brushes.paint, Offset(0f, top), Size(width.toFloat(), band.toFloat())) }
                        }
                        recorded++
                    }
                    for (i in 0 until recorded) drawLayer(layers[i])
                }
            },
        )
        if (picture.weather.rain > 0.01f) Rain(painting)
    }
}

@Composable
private fun Rain(painting: Painting) {
    val picture = painting.scene.picture
    val rain = remember { RainPainter() }
    val brush = remember(rain) { ShaderBrush(rain.shader) }
    val time = remember { mutableFloatStateOf(0f) }
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    if (!LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled() &&
        !power.isPowerSaveMode && power.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE) {
        LaunchedEffect(painting) {
            val start = withFrameMillis { it }
            do {
                delay(33)
                withFrameMillis { now -> time.floatValue = (now - start) / 1000f }
            } while (time.floatValue < 2.5f)
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { }
            .drawBehind {
                rain.update(picture.dna, picture.weather, size.width, size.height, time.floatValue, picture.night)
                drawRect(brush)
            },
    )
}
