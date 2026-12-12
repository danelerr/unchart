package com.unchart.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalInspectionMode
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
 * - Only rain needs a clock, and it ticks at 30 frames a second, which is plenty for falling streaks.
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
) {
    val painter = remember { WorldPainter() }
    val brush = remember(painter) { ShaderBrush(painter.shader) }
    val time = remember { mutableFloatStateOf(0f) }

    if (weather.rain > 0.01f && !LocalInspectionMode.current) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it } - (time.floatValue * 1000).toLong()
            while (true) {
                delay(33)
                withFrameMillis { now -> time.floatValue = (now - start) / 1000f }
            }
        }
    }

    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                painter.update(dna, weather, size.width, size.height, time.floatValue, reveal, genesis, horizon)
                drawRect(brush)
            },
    )
}
