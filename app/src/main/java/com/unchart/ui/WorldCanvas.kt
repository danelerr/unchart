package com.unchart.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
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

/**
 * Draws what follows at PAINT_SCALE of its space and shows it at full size, as one image: the watercolor is soft, so it
 * looks the same for a quarter of the pixels.
 */
private fun Modifier.drawnSmall(opacity: () -> Float): Modifier = fillMaxSize().layout { measurable, space ->
    val small = Constraints.fixed(
        (space.maxWidth * PAINT_SCALE).roundToInt().coerceAtLeast(1),
        (space.maxHeight * PAINT_SCALE).roundToInt().coerceAtLeast(1),
    )
    val content = measurable.measure(small)
    layout(space.maxWidth, space.maxHeight) {
        content.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = space.maxWidth / small.maxWidth.toFloat()
            scaleY = space.maxHeight / small.maxHeight.toFloat()
            alpha = opacity()
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

/**
 * Draws the [stage]'s paintings full screen, over blank paper. Each one is a finished image (see PaintedWorlds): at rest
 * it is simply drawn, and while it moves a shader reads it. Nothing here ever paints the watercolor.
 * Progress is read while drawing, so an animation never recomposes the screen:
 * https://developer.android.com/develop/ui/compose/performance/bestpractices#defer-reads
 */
@Composable
fun WorldCanvas(stage: WorldStage, modifier: Modifier = Modifier) {
    val brushes = remember { Brushes() }
    Box(modifier.drawBehind { drawRect(paperAt(stage.said.picture.night)) }) {
        for (painting in stage.paintings) key(painting) {
            val image = painting.image
            if (image != null) when (painting.effect) {
                Effect.None, Effect.Fade -> StillPainting(painting, image)
                else -> MovingPainting(painting, image, brushes)
            }
        }
    }
}

@Composable
private fun StillPainting(painting: Painting, image: Bitmap) {
    val picture = remember(image) { image.asImageBitmap() }
    Box(Modifier.fillMaxSize().drawBehind {
        drawImage(picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = if (painting.effect == Effect.Fade) 1f - painting.progress else 1f)
    })
}

@Composable
private fun MovingPainting(painting: Painting, image: Bitmap, brushes: Brushes) {
    val picture = painting.scene.picture
    val pixels = remember(image) { BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    val brush = remember(painting.effect) {
        ShaderBrush(when (painting.effect) {
            Effect.Reveal -> brushes.reveal.shader
            Effect.Sweep -> brushes.sweep.shader
            else -> brushes.develop.shader
        })
    }
    // The first thing seen: the drained painting comes up from the paper as its color starts back.
    Box(Modifier.drawnSmall { if (painting.effect == Effect.Develop) (painting.progress * 14f).coerceAtMost(1f) else 1f }.drawBehind {
        val (w, h) = size
        when (painting.effect) {
            Effect.Reveal -> brushes.reveal.update(pixels, w, h, painting.progress, picture.night)
            Effect.Sweep -> (painting.next ?: picture).let { brushes.sweep.update(pixels, w, h, Develop.sunPixels(it.dna, it.weather, w, h), painting.progress) }
            else -> brushes.develop.update(pixels, w, h, Develop.sunPixels(picture.dna, picture.weather, w, h), painting.progress, painting.scene.warmth, picture.night)
        }
        drawRect(brush)
    })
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
        Box(Modifier.drawnSmall { shown().coerceIn(0f, 1f) }.drawBehind {
            rain.update(picture.dna, picture.weather, size.width, size.height, time.floatValue, picture.night)
            drawRect(brush)
        })
    }
}
