package com.unchart.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.unchart.ui.liquid.DampedDragAnimation
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

private val RailPadding = 4.dp

/**
 * A few choices on a glass track, with a drop of glass over the chosen one: the tabs, the tokens on the main screen
 * and day or night. Tap a choice and the drop flows there; drag it and it follows the finger, stretching with its
 * speed, with a light tick on each choice. The choice lands when the finger lifts.
 *
 * Adapted from LiquidBottomTabs in Kyant0's catalog (Apache-2.0):
 * https://github.com/Kyant0/AndroidLiquidGlass · https://kyant.gitbook.io/backdrop/tutorials/interactive-glass-bottom-bar
 */
@Composable
internal fun LiquidRail(
    count: Int,
    /** The chosen one, or -1 for none. */
    selected: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop,
    dark: Boolean,
    height: Dp,
    /** What a screen reader says for each choice. */
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    itemRole: Role = Role.RadioButton,
    item: @Composable BoxScope.(index: Int) -> Unit,
) {
    if (count == 0) return
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val items = rememberLayerBackdrop()
    val choose by rememberUpdatedState(onSelect)
    val chosen by rememberUpdatedState(selected)
    Box(modifier.height(height)) {
        // The track lies behind: it is blurred once, not when the drop moves or the choices are measured again.
        Track(backdrop, dark, Modifier.matchParentSize())
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { }) {
            val itemWidth = (maxWidth - RailPadding * 2) / count
            val itemPx = with(LocalDensity.current) { itemWidth.toPx() }
            val padPx = with(LocalDensity.current) { RailPadding.toPx() }
            val glass = remember(scope, count, itemPx) {
                // The animation lags a quick tap. Commit the finger's position, never its last rendered frame.
                var finger = 0f
                DampedDragAnimation(
                    animationScope = scope,
                    initialValue = chosen.coerceIn(0, count - 1).toFloat(),
                    valueRange = 0f..(count - 1).toFloat(),
                    visibilityThreshold = 0.001f,
                    initialScale = 1f,
                    pressedScale = 1.14f,
                    onDragStarted = { position ->
                        finger = (position.x - padPx) / itemPx - 0.5f
                        updateValue(finger)
                    },
                    onDragStopped = {
                        val index = finger.roundToInt().coerceIn(0, count - 1)
                        animateToValue(index.toFloat())
                        if (index != chosen) choose(index)
                    },
                    onDragCancelled = { animateToValue(chosen.coerceIn(0, count - 1).toFloat()) },
                    onDrag = { _, drag ->
                        finger += drag.x / itemPx
                        updateValue(finger)
                    },
                )
            }
            // Chosen somewhere else (a sheet, the back gesture): the drop goes there on its own.
            LaunchedEffect(glass, selected) {
                if (selected in 0 until count && glass.targetValue.roundToInt() != selected) glass.animateToValue(selected.toFloat())
            }
            val under by remember(glass) { derivedStateOf { glass.value.roundToInt().coerceIn(0, count - 1) } }
            LaunchedEffect(glass) {
                snapshotFlow { under }.drop(1).collect { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) }
            }
            Box(Modifier.fillMaxSize().then(glass.modifier)) {
                Row(
                    Modifier.fillMaxSize().layerBackdrop(items).drawBehind {
                        // The drop's light lies under the choices, so the chosen word keeps all its ink.
                        if (chosen >= 0) drawRoundRect(
                            Color.White.copy(alpha = (if (dark) 0.17f else 0.5f) * (1f - glass.pressProgress * 0.7f)),
                            Offset(padPx + glass.value * itemPx, padPx), Size(itemPx, size.height - padPx * 2), CornerRadius(size.height / 2),
                        )
                    }.padding(RailPadding),
                ) {
                    repeat(count) { i ->
                        Box(
                            Modifier.width(itemWidth).fillMaxSize().semantics(mergeDescendants = true) {
                                role = itemRole
                                this.selected = i == selected
                                contentDescription = label(i)
                                onClick { choose(i); true }
                            },
                            contentAlignment = Alignment.Center,
                        ) { item(i) }
                    }
                }
                if (selected >= 0) Drop(glass, itemWidth, itemPx, backdrop, items, dark)
            }
        }
    }
}

/**
 * The glass of a rail's track. On its own, so a new state of the app doesn't reach it: called again, the library makes
 * the glass again even when nothing about it changed.
 */
@Composable
private fun Track(backdrop: Backdrop, dark: Boolean, modifier: Modifier) {
    Box(modifier.drawBackdrop(
        backdrop = backdrop,
        shape = { Capsule() },
        effects = {
            vibrancy()
            blur(8.dp.toPx())
            lens(16.dp.toPx(), 24.dp.toPx(), true)
        },
        highlight = { Highlight.Default.copy(alpha = if (dark) 0.5f else 0.85f) },
        shadow = { Shadow(radius = 18.dp, color = Color.Black.copy(alpha = if (dark) 0.24f else 0.12f)) },
        onDrawSurface = { drawRect(glassTint(dark, 0.36f)) },
    ))
}

/** The drop of glass over the chosen one. On its own for the same reason as [Track]. */
@Composable
private fun Drop(glass: DampedDragAnimation, itemWidth: Dp, itemPx: Float, backdrop: Backdrop, items: LayerBackdrop, dark: Boolean) {
    Box(
        Modifier
            .padding(RailPadding)
            .graphicsLayer { translationX = glass.value * itemPx }
            .width(itemWidth)
            .fillMaxSize()
            .drawBackdrop(
                backdrop = rememberCombinedBackdrop(backdrop, items),
                shape = { Capsule() },
                effects = {
                    val p = glass.pressProgress
                    lens(10.dp.toPx() * p, 14.dp.toPx() * p, true, true)
                },
                highlight = { Highlight.Default.copy(alpha = lerp(if (dark) 0.5f else 0.85f, 1f, glass.pressProgress)) },
                shadow = { Shadow(radius = 10.dp, color = Color.Black.copy(alpha = 0.10f)) },
                innerShadow = { InnerShadow(radius = 8.dp * glass.pressProgress, alpha = glass.pressProgress) },
                layerBlock = {
                    // Squash and stretch along the drag, as in the catalog.
                    scaleX = glass.scaleX
                    scaleY = glass.scaleY
                    val v = glass.velocity / 10f
                    scaleX /= 1f - (v * 0.75f).coerceIn(-0.2f, 0.2f)
                    scaleY *= 1f - (v * 0.25f).coerceIn(-0.2f, 0.2f)
                },
                onDrawSurface = { drawRect(Color.Black.copy(alpha = 0.03f * glass.pressProgress)) },
            ),
    )
}

/**
 * A value along a line, with a drop of glass to drag. [onChange] follows the finger; [onSettle] runs once, when it
 * lifts. Adapted from LiquidSlider in Kyant0's catalog (Apache-2.0).
 */
@Composable
internal fun LiquidSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onSettle: (Float) -> Unit,
    backdrop: Backdrop,
    track: Brush,
    /** What a screen reader says about the value. */
    description: String,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val change by rememberUpdatedState(onChange)
    val settle by rememberUpdatedState(onSettle)
    val trackBackdrop = rememberLayerBackdrop()
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).graphicsLayer { }.semantics {
            contentDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(value, range)
            setProgress { target -> change(target.coerceIn(range)); settle(target.coerceIn(range)); true }
        },
        contentAlignment = Alignment.CenterStart,
    ) {
        val thumb = 46.dp
        val travel = with(LocalDensity.current) { (maxWidth - thumb).toPx() }
        val half = with(LocalDensity.current) { (thumb / 2).toPx() }
        val span = range.endInclusive - range.start
        val glass = remember(scope, travel) {
            var finger = value
            var before = value
            DampedDragAnimation(
                animationScope = scope,
                initialValue = value,
                valueRange = range,
                visibilityThreshold = span / 1000f,
                initialScale = 1f,
                pressedScale = 1.3f,
                // The drop flows to the finger, wherever on the line it lands.
                onDragStarted = { position ->
                    before = targetValue
                    finger = (range.start + (position.x - half) / travel * span).coerceIn(range)
                    updateValue(finger)
                    change(finger)
                },
                onDragStopped = { settle(finger.coerceIn(range)) },
                // The gesture became a scroll of the panel: the value goes back to where it was.
                onDragCancelled = { updateValue(before); change(before) },
                onDrag = { _, drag ->
                    finger += drag.x / travel * span
                    updateValue(finger.coerceIn(range))
                    change(finger.coerceIn(range))
                },
            )
        }
        LaunchedEffect(glass, value) { if (kotlin.math.abs(glass.targetValue - value) > span / 500f) glass.updateValue(value) }
        Box(Modifier.fillMaxSize().then(glass.modifier), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxSize().layerBackdrop(trackBackdrop), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(6.dp).drawBehind { drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2)) })
            }
            Box(
                Modifier
                    .graphicsLayer { translationX = (glass.value - range.start) / span * travel }
                    .drawBackdrop(
                        backdrop = rememberCombinedBackdrop(backdrop, trackBackdrop),
                        shape = { Capsule() },
                        effects = {
                            val p = glass.pressProgress
                            lens(10.dp.toPx() * p, 14.dp.toPx() * p, true, true)
                        },
                        highlight = { Highlight.Default },
                        shadow = { Shadow(radius = 8.dp, color = Color.Black.copy(alpha = 0.18f)) },
                        innerShadow = { InnerShadow(radius = 5.dp * glass.pressProgress, alpha = glass.pressProgress) },
                        layerBlock = {
                            scaleX = glass.scaleX
                            scaleY = glass.scaleY
                            val v = glass.velocity / 10f
                            scaleX /= 1f - (v * 0.75f).coerceIn(-0.2f, 0.2f)
                            scaleY *= 1f - (v * 0.25f).coerceIn(-0.2f, 0.2f)
                        },
                        onDrawSurface = { drawRect(Color.White.copy(alpha = lerp(0.9f, 0.12f, glass.pressProgress))) },
                    )
                    .size(thumb, 28.dp),
            )
        }
    }
}
