package com.unchart.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.runtime.withFrameMillis
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import com.unchart.world.WorldPainter

/**
 * Draws a world full screen. The clock is read only inside the draw phase, so each frame
 * redraws without recomposing (the pattern from the AGSL docs, with a Compose frame clock).
 */
@Composable
fun WorldCanvas(
    dna: WorldDna,
    weather: Weather,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    /** 0 = blank paper, 1 = fully painted. */
    reveal: Float = 1f,
    genesis: Boolean = false,
    horizon: FloatArray? = null,
) {
    val painter = remember { WorldPainter() }
    val brush = remember(painter) { ShaderBrush(painter.shader) }
    val time = remember { mutableFloatStateOf(0f) }
    val inPreview = LocalInspectionMode.current

    if (animate && !inPreview) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            while (true) {
                withFrameMillis { now -> time.floatValue = (now - start) / 1000f }
            }
        }
    }

    Box(
        modifier.drawBehind {
            painter.update(dna, weather, size.width, size.height, time.floatValue, reveal, genesis, horizon)
            drawRect(brush)
        },
    )
}
