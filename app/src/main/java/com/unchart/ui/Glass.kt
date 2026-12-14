package com.unchart.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.unchart.ui.liquid.InteractiveHighlight
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tanh

val Ink = Color(0xFF2B2630)
val Paper = Color(0xFFF2ECE1)
/** The paper of a world painted at night. */
val NightPaper = Color(0xFF1B1B2B)

/** The blank paper a world is painted on, by day or at night. */
fun paperAt(night: Boolean) = if (night) NightPaper else Paper

/** The light in Unchart's glass is warm, like the paper of the watercolor, not a cold screen white. */
private val WarmLight = Color(0xFFFFF6EA)

/*
 * Unchart's liquid glass, built on Backdrop (Kyant0, Apache-2.0): https://kyant.gitbook.io/backdrop
 * - Effect order from the docs: color, then blur, then lens (https://kyant.gitbook.io/backdrop/api/backdrop-effects).
 * - Shapes with continuous curvature corners from Kyant's shapes library, the outline the glass highlight follows.
 * - Glass on glass: a panel exports what it draws (exportedBackdrop) and the buttons inside refract the panel,
 *   not the raw world behind it (https://kyant.gitbook.io/backdrop/tutorials/glass-bottom-sheet).
 * - Scale and squash go in layerBlock, so the glass moves and the world behind it doesn't
 *   (https://kyant.gitbook.io/backdrop/tutorials/interactive-glass-bottom-bar).
 */

/** Panels and sheets: frosted glass with a rim of light and a soft shadow that lifts it off the painting. */
fun Modifier.glassPanel(
    backdrop: Backdrop,
    dark: Boolean,
    radius: Dp = 32.dp,
    tint: Float = 0.40f,
    exported: LayerBackdrop? = null,
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { RoundedRectangle(radius) },
    effects = {
        vibrancy()
        blur(12.dp.toPx())
        lens(18.dp.toPx(), 36.dp.toPx(), true)
    },
    highlight = { Highlight.Default.copy(alpha = if (dark) 0.6f else 0.9f) },
    shadow = { Shadow(radius = 32.dp, color = Color.Black.copy(alpha = if (dark) 0.30f else 0.14f)) },
    exportedBackdrop = exported,
    onDrawSurface = { drawRect(glassTint(dark, tint)) },
)

internal fun glassTint(dark: Boolean, tint: Float) =
    if (dark) Color(0xFF19182D).copy(alpha = (tint + 0.06f).coerceAtMost(1f)) else WarmLight.copy(alpha = tint)

/**
 * A glass panel with things in it. The glass is laid behind them, not around them: the library draws a glass and all
 * its content as one image, so a slider moving inside would make the whole panel again on every frame (seen on a POCO
 * X3 NFC: 17 to 22 ms a frame for a 46 dp drop). This way only what moves is drawn.
 */
@Composable
internal fun GlassPanel(
    backdrop: Backdrop,
    dark: Boolean,
    modifier: Modifier = Modifier,
    radius: Dp = 32.dp,
    tint: Float = 0.40f,
    exported: LayerBackdrop? = null,
    content: @Composable () -> Unit,
) {
    Box(modifier) {
        PanelGlass(backdrop, dark, radius, tint, exported, Modifier.matchParentSize())
        content()
    }
}

/** On its own, so what changes inside the panel doesn't reach it: called again, the library makes the glass again. */
@Composable
private fun PanelGlass(backdrop: Backdrop, dark: Boolean, radius: Dp, tint: Float, exported: LayerBackdrop?, modifier: Modifier) {
    Box(modifier.glassPanel(backdrop, dark, radius, tint, exported))
}

/**
 * A capsule of clear glass that answers the finger: it swells a little when pressed, leans and stretches toward
 * where the finger drags, and a soft light follows the touch. Adapted from LiquidButton in Kyant0's catalog
 * (https://github.com/Kyant0/AndroidLiquidGlass, Apache-2.0).
 */
@Composable
fun LiquidButton(
    onClick: () -> Unit,
    backdrop: Backdrop,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    tint: Float = 0.30f,
    onClickLabel: String? = null,
    /** The chosen one of a few: a drop of light glass on dark, or of dark glass on light. */
    selected: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val highlight = remember(scope, dark) { InteractiveHighlight(scope, light = if (dark) Color.White else WarmLight) }
    Row(
        modifier
            .drawBackdrop(
                backdrop = backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(3.dp.toPx())
                    lens(14.dp.toPx(), 28.dp.toPx(), true)
                },
                highlight = { Highlight.Default.copy(alpha = lerp(if (dark) 0.55f else 0.8f, 1f, highlight.pressProgress)) },
                shadow = { Shadow(radius = 14.dp, color = Color.Black.copy(alpha = if (dark) 0.22f else 0.10f)) },
                layerBlock = if (enabled) {
                    {
                        val width = size.width
                        val h = size.height
                        val progress = highlight.pressProgress
                        val scale = lerp(1f, 1f + 4.dp.toPx() / h, progress)
                        val maxOffset = size.minDimension
                        val offset = highlight.offset
                        translationX = maxOffset * tanh(0.05f * offset.x / maxOffset)
                        translationY = maxOffset * tanh(0.05f * offset.y / maxOffset)
                        val maxDragScale = 4.dp.toPx() / h
                        val angle = atan2(offset.y, offset.x)
                        scaleX = scale + maxDragScale * abs(cos(angle) * offset.x / size.maxDimension) * (width / h).fastCoerceAtMost(1f)
                        scaleY = scale + maxDragScale * abs(sin(angle) * offset.y / size.maxDimension) * (h / width).fastCoerceAtMost(1f)
                    }
                } else null,
                onDrawSurface = { drawRect(if (selected) (if (dark) Paper else Ink).copy(alpha = 0.88f) else glassTint(dark, tint)) },
            )
            .semantics { if (selected) this.selected = true }
            .clickable(
                interactionSource = null,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                },
            )
            .then(if (enabled) highlight.modifier.then(highlight.gestureModifier) else Modifier)
            .heightIn(min = height)
            .padding(horizontal = if (height < 48.dp) 14.dp else 18.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * A secondary action: a smaller liquid capsule with a label, the same glass as the main button, so every tappable
 * thing in Unchart is glass and only footnotes are plain text.
 */
@Composable
fun GlassChip(
    text: String,
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    selected: Boolean = false,
) {
    LiquidButton(onClick, backdrop, modifier, dark = dark, enabled = enabled, height = 44.dp, tint = 0.30f, onClickLabel = onClickLabel, selected = selected) {
        Text(
            text,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontFamily = Sans,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = (if (dark != selected) Paper else Ink).copy(alpha = if (enabled) 1f else 0.5f),
            ),
        )
    }
}

/** The main action of a screen: a full-width liquid capsule with a label. */
@Composable
fun GlassButton(
    text: String,
    backdrop: Backdrop,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    dark: Boolean = false,
) {
    LiquidButton(onClick, backdrop, modifier.fillMaxWidth(), dark = dark, enabled = enabled, height = height, tint = 0.48f) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Sans,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = (if (dark) Paper else Ink).copy(alpha = if (enabled) 1f else 0.5f),
            ),
        )
    }
}

/**
 * Keeps a sheet on screen while it springs in and out. [target] is what the sheet shows, or null to hide it; the
 * last value stays visible while the sheet leaves. [content] gets a progress from 0 (gone) to 1 (in place) that may
 * overshoot a little, which is what makes the glass feel liquid. [onGone] runs once the sheet has left the screen.
 *
 * Its place on the screen is always there, empty or not. A sheet added straight to the screen would lay all of it out
 * again, and the library makes every glass again when that happens.
 */
@Composable
fun <T : Any> Presence(target: T?, onGone: () -> Unit = {}, content: @Composable (value: T, progress: () -> Float) -> Unit) {
    val progress = remember { Animatable(0f) }
    var shown by remember { mutableStateOf<T?>(null) }
    val gone by rememberUpdatedState(onGone)
    LaunchedEffect(target) {
        if (target != null) {
            shown = target
            progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f))
        } else {
            // The sheet leaves the tree as soon as it can no longer be seen, not when the spring has fully settled:
            // what comes next (a new painting) never pays for glass that nobody sees.
            progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = 900f)) {
                if (value < 0.05f && shown != null) { shown = null; gone() }
            }
            if (shown != null) { shown = null; gone() }
        }
    }
    Box(Modifier.fillMaxSize()) { shown?.let { content(it) { progress.value } } }
}

/**
 * How glass comes and goes: it fades in, rises and grows [from] a little smaller, with the spring's small overshoot.
 * It moves as a finished image. Moved as a layer, its place would change and the library would blur the world behind
 * it again on every frame (a POCO X3 NFC spent 30 to 45 ms of GPU on each while a sheet opened).
 */
fun Modifier.entering(progress: () -> Float, rise: Dp = 18.dp, from: Float = 1f): Modifier = graphicsLayer {
    alpha = progress().coerceIn(0f, 1f)
    compositingStrategy = CompositingStrategy.ModulateAlpha
}.drawWithContent {
    val p = progress()
    val away = (1f - p) * rise.toPx()
    val grown = lerp(from, 1f, p)
    withTransform({
        translate(top = away)
        scale(grown, grown, Offset(size.width / 2f, size.height))
    }) { this@drawWithContent.drawContent() }
}.graphicsLayer { } // What moves, in a layer of its own: made once.

/** A sheet, rising from the bottom edge. */
fun Modifier.enteringSheet(progress: () -> Float): Modifier = entering(progress, rise = 56.dp, from = 0.94f)
