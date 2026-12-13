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
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import com.unchart.world.WorldPainter
import kotlinx.coroutines.delay

/**
 * Draws a world full screen, only when something changes: the world, the weather, the reveal or the week.
 *
 * The shader is the most expensive thing on screen, so it doesn't run every frame:
 * - It is drawn into an offscreen layer. While nothing in it changes, the GPU reuses that layer, also for the
 *   glass panels that refract it (hardware layers:
 *   https://developer.android.com/topic/performance/hardware-accel#layers ·
 *   https://developer.android.com/reference/kotlin/androidx/compose/ui/graphics/CompositingStrategy).
 * - The color coming back ([develop] below 1) is a RenderEffect over that stored layer, so it never repaints the
 *   watercolor: https://developer.android.com/reference/android/graphics/RenderEffect#createRuntimeShaderEffect(android.graphics.RuntimeShader,%20java.lang.String)
 * - Rain moves briefly on a change and settles, including while the app is left open.
 */
@Composable
fun WorldCanvas(
    dna: WorldDna,
    weather: Weather,
    modifier: Modifier = Modifier,
    /** 0 = blank paper, 1 = fully painted. */
    reveal: Float = 1f,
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
            val progress = develop()
            renderEffect = if (progress < 1f) {
                developer.uniforms(size.width, size.height, Develop.sunPixels(dna, weather, size.width, size.height), progress, warmth)
                RenderEffect.createRuntimeShaderEffect(developer.shader, "image").asComposeRenderEffect()
            } else {
                null
            }
        },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawBehind {
                    painter.update(dna, weather, size.width, size.height, time.floatValue, reveal, genesis, horizon, sealed)
                    drawRect(brush)
                },
        )
    }
}
