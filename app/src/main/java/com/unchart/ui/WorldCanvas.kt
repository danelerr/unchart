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
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import com.unchart.world.Develop
import com.unchart.world.PAINT_SCALE
import com.unchart.world.RainPainter
import com.unchart.world.Reveal
import com.unchart.world.Sweep
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The shaders that move a painting, compiled once and shared by the ones that pass through a canvas. */
private class Brushes {
    val develop = Develop()
    val reveal = Reveal()
    val sweep = Sweep()
}

/** PAINT_SCALE of the space given. */
private fun scaled(space: Constraints) = Constraints.fixed(
    (space.maxWidth * PAINT_SCALE).roundToInt().coerceAtLeast(1),
    (space.maxHeight * PAINT_SCALE).roundToInt().coerceAtLeast(1),
)

/**
 * Draws the [stage]'s paintings full screen, over blank paper. Each one is a finished image (see PaintedWorlds), and
 * every animation is a RenderEffect (or the opacity) over it, so nothing here ever paints the watercolor:
 * https://developer.android.com/reference/android/graphics/RenderEffect#createRuntimeShaderEffect(android.graphics.RuntimeShader,%20java.lang.String)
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
 * The whole painting (the watercolor and its effect) is drawn at PAINT_SCALE of the screen and shown at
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
            val small = scaled(constraints)
            val sw = small.maxWidth
            val sh = small.maxHeight
            val world = measurable.measure(small)
            layout(w, h) {
                world.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = w / sw.toFloat()
                    scaleY = h / sh.toFloat()
                    val progress = if (painting.effect == Effect.None) 1f else painting.progress
                    alpha = when (painting.effect) {
                        Effect.Fade -> 1f - progress
                        // The first thing seen: the drained painting comes up from the paper as its color starts back.
                        Effect.Develop -> (progress * 14f).coerceAtMost(1f)
                        else -> 1f
                    }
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
        Box(Modifier.fillMaxSize().drawBehind {
            painting.image?.let { drawImage(it.asImageBitmap(), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
        })
    }
}

/**
 * The rain of the world on screen, in its own thin layer over it: it falls for a moment when the weather arrives, then
 * stays still. Put it outside the content the glass refracts, so a frame of rain costs the rain and not every piece of
 * glass again.
 */
@Composable
internal fun Rain(stage: WorldStage) {
    val painting = stage.paintings.singleOrNull()?.takeIf { it.effect == Effect.None && it.scene.picture.weather.rain > 0.01f }
    Presence(painting) { falling, shown ->
        val picture = falling.scene.picture
        val rain = remember { RainPainter() }
        val brush = remember(rain) { ShaderBrush(rain.shader) }
        val time = remember { mutableFloatStateOf(0f) }
        val power = LocalContext.current.getSystemService(PowerManager::class.java)
        if (!LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled() &&
            !power.isPowerSaveMode && power.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE) {
            LaunchedEffect(falling) {
                val start = withFrameMillis { it }
                do {
                    delay(33)
                    withFrameMillis { now -> time.floatValue = (now - start) / 1000f }
                } while (time.floatValue < 2.5f)
            }
        }
        Box(
            Modifier.fillMaxSize().layout { measurable, constraints ->
                val small = scaled(constraints)
                val drops = measurable.measure(small)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    drops.placeWithLayer(0, 0) {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = constraints.maxWidth / small.maxWidth.toFloat()
                        scaleY = constraints.maxHeight / small.maxHeight.toFloat()
                        alpha = shown().coerceIn(0f, 1f)
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
            }.drawBehind {
                rain.update(picture.dna, picture.weather, size.width, size.height, time.floatValue, picture.night)
                drawRect(brush)
            },
        )
    }
}
