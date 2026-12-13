package com.unchart.ui

import android.animation.ValueAnimator
import android.graphics.RenderEffect
import android.os.PowerManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import com.unchart.world.Develop
import com.unchart.world.RainPainter
import com.unchart.world.Reveal
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import com.unchart.world.WorldPainter
import kotlinx.coroutines.delay

/**
 * Draws a world full screen. The watercolor is painted only when the world, the weather or the week changes:
 * - It is drawn into an offscreen layer. While nothing in it changes, the GPU reuses that layer, also for the
 *   glass panels that refract it (hardware layers:
 *   https://developer.android.com/topic/performance/hardware-accel#layers ·
 *   https://developer.android.com/reference/kotlin/androidx/compose/ui/graphics/CompositingStrategy).
 * - The reveal of a new world ([reveal]) and the color coming back ([develop]) are RenderEffects over that stored
 *   layer, so they never repaint the watercolor:
 *   https://developer.android.com/reference/android/graphics/RenderEffect#createRuntimeShaderEffect(android.graphics.RuntimeShader,%20java.lang.String)
 * - Rain is its own thin layer on top. It moves briefly on a change and settles; only that layer redraws.
 * Both are read while drawing (lambdas), so an animation never recomposes the screen:
 * https://developer.android.com/develop/ui/compose/performance/bestpractices#defer-reads
 */
@Composable
fun WorldCanvas(
    dna: WorldDna,
    weather: Weather,
    modifier: Modifier = Modifier,
    /** 0 = blank paper, 1 = fully painted. Read only while drawing. */
    reveal: () -> Float = { 1f },
    genesis: Boolean = false,
    horizon: FloatArray? = null,
    /** How far the color has come back, from 0 (grey) to 1 (the painting). Read only while drawing. */
    develop: () -> Float = { 1f },
    /** -1 for a falling token, 1 for a rising one: the warmth of the wash's edge. */
    warmth: Float = 0f,
    /** Painted from a wallet's signature: press that wallet's seal on it. */
    sealed: Boolean = false,
) {
    val painter = remember { WorldPainter() }
    val brush = remember(painter) { ShaderBrush(painter.shader) }
    val developer = remember { Develop() }
    val revealer = remember { Reveal() }
    val rain = remember { RainPainter() }
    val rainBrush = remember(rain) { ShaderBrush(rain.shader) }
    val time = remember { mutableFloatStateOf(0f) }

    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    if (weather.rain > 0.01f && !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled() &&
        !power.isPowerSaveMode && power.currentThermalStatus < PowerManager.THERMAL_STATUS_MODERATE) {
        LaunchedEffect(dna) {
            val start = withFrameMillis { it }
            do {
                delay(33)
                withFrameMillis { now -> time.floatValue = (now - start) / 1000f }
            } while (time.floatValue < 1.5f)
        }
    }

    Box(
        modifier.graphicsLayer {
            val shown = reveal()
            val progress = develop()
            renderEffect = when {
                shown < 1f -> {
                    revealer.uniforms(size.width, size.height, shown)
                    RenderEffect.createRuntimeShaderEffect(revealer.shader, "image").asComposeRenderEffect()
                }
                progress < 1f -> {
                    developer.uniforms(size.width, size.height, Develop.sunPixels(dna, weather, size.width, size.height), progress, warmth)
                    RenderEffect.createRuntimeShaderEffect(developer.shader, "image").asComposeRenderEffect()
                }
                else -> null
            }
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    // Still: no clock, and no rain (the rain layer drawn over it has the streaks).
                    painter.update(dna, weather.copy(rain = 0f), size.width, size.height, 0f, genesis, horizon, sealed)
                    drawRect(brush)
                },
        )
        if (weather.rain > 0.01f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { }
                    .drawBehind {
                        rain.update(dna, weather, size.width, size.height, time.floatValue)
                        drawRect(rainBrush)
                    },
            )
        }
    }
}
