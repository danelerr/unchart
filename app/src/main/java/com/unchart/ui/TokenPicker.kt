package com.unchart.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.market.TOKENS
import com.unchart.ui.liquid.DampedDragAnimation
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

private val RowHeight = 56.dp

/**
 * The tokens, with a drop of glass over the one that paints your world. Touch a row and the glass flows there;
 * drag it and it follows the finger, stretching with its speed, with a light tick on each row. Let go and the choice
 * lands: the world takes that token's weather once, with the color coming back.
 *
 * The glass is the sliding indicator of LiquidBottomTabs in Kyant0's catalog, turned vertical
 * (https://github.com/Kyant0/AndroidLiquidGlass, Apache-2.0). It refracts both the sheet and the rows under it.
 */
@Composable
fun LiquidTokenList(
    tokens: List<Coin>,
    selectedId: String?,
    sheetBackdrop: Backdrop,
    dark: Boolean,
    fg: Color,
    onChoose: (Coin) -> Unit,
    /** Display names by CoinGecko id (the person's list). */
    names: Map<String, String> = emptyMap(),
) {
    val count = tokens.size
    if (count == 0) return
    val rowPx = with(LocalDensity.current) { RowHeight.toPx() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val rowsBackdrop = rememberLayerBackdrop()
    val currentTokens by rememberUpdatedState(tokens)
    val choose by rememberUpdatedState(onChoose)
    val followed = tokens.indexOfFirst { it.id == selectedId }
    val start by rememberUpdatedState(followed.coerceAtLeast(0))

    val glass = remember(scope, count, rowPx) {
        // The animation lags a quick tap. Commit the finger position, never its last rendered frame.
        var finger = start.toFloat()
        DampedDragAnimation(
            animationScope = scope,
            initialValue = start.toFloat(),
            valueRange = 0f..(count - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.04f,
            // The glass flows to the touched row first, then follows the finger.
            onDragStarted = { position ->
                finger = position.y / rowPx - 0.5f
                updateValue(finger)
            },
            onDragStopped = {
                val index = finger.roundToInt().coerceIn(0, count - 1)
                animateToValue(index.toFloat())
                // No wait: the glass keeps flowing to its row while the sheet leaves.
                currentTokens.getOrNull(index)?.let(choose)
            },
            onDragCancelled = {
                animateToValue(start.toFloat())
            },
            onDrag = { _, drag ->
                finger += drag.y / rowPx
                updateValue(finger)
            },
        )
    }
    val under by remember(glass) { derivedStateOf { glass.value.roundToInt().coerceIn(0, count - 1) } }

    // The list changed under the glass (a token added, moved or read late): it stays on the one being followed.
    LaunchedEffect(glass, followed) { if (followed >= 0 && glass.targetValue.roundToInt() != followed) glass.animateToValue(followed.toFloat()) }

    // Crossing into another row: a light tick.
    LaunchedEffect(glass) {
        snapshotFlow { under }.drop(1).collect {
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    Box(Modifier.fillMaxWidth().height(RowHeight * count).then(glass.modifier)) {
        Column(Modifier.fillMaxWidth().layerBackdrop(rowsBackdrop)) {
            tokens.forEachIndexed { i, coin ->
                TokenRow(
                    coin = coin,
                    name = names[coin.id] ?: TOKENS.find { it.id == coin.id }?.name ?: coin.symbol,
                    emphasized = i == under,
                    fg = fg,
                    modifier = Modifier.semantics(mergeDescendants = true) {
                        role = Role.RadioButton
                        selected = coin.id == selectedId
                        onClick(label = "Follow ${coin.symbol}") {
                            choose(coin)
                            true
                        }
                    },
                )
            }
        }
        Box(
            Modifier
                .graphicsLayer { translationY = glass.value * rowPx }
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(sheetBackdrop, rowsBackdrop),
                    shape = { Capsule() },
                    effects = {
                        val p = glass.pressProgress
                        lens(10.dp.toPx() * p, 16.dp.toPx() * p, true, true)
                    },
                    highlight = { Highlight.Default.copy(alpha = lerp(if (dark) 0.45f else 0.7f, 1f, glass.pressProgress)) },
                    shadow = { Shadow(radius = 12.dp, color = Color.Black.copy(alpha = 0.10f * glass.pressProgress)) },
                    innerShadow = { InnerShadow(radius = 8.dp * glass.pressProgress, alpha = glass.pressProgress) },
                    layerBlock = {
                        // Squash and stretch along the drag: taller and narrower the faster it moves.
                        scaleX = glass.scaleX
                        scaleY = glass.scaleY
                        val v = glass.velocity / 10f
                        scaleY /= 1f - (v * 0.75f).coerceIn(-0.2f, 0.2f)
                        scaleX *= 1f - (v * 0.25f).coerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val p = glass.pressProgress
                        drawRect((if (dark) Color.White else Ink).copy(alpha = 0.07f), alpha = 1f - p)
                        drawRect(Color.Black.copy(alpha = 0.03f * p))
                    },
                )
                .fillMaxWidth()
                .height(RowHeight),
        )
    }
}

@Composable
private fun TokenRow(coin: Coin, name: String, emphasized: Boolean, fg: Color, modifier: Modifier = Modifier) {
    val weight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal
    Row(modifier.fillMaxWidth().height(RowHeight).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        CoinIcon(coin.image, 24.dp)
        val symbol = @Composable { modifier: Modifier ->
            Text(coin.symbol, modifier, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = PlexMono, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = weight, color = fg))
        }
        // Side by side, or the name under the symbol when the phone's letters are large.
        if (LocalDensity.current.fontScale <= 1.1f) {
            symbol(Modifier.padding(start = 12.dp).width(60.dp))
            Text(name, Modifier.weight(1f).padding(end = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.75f)))
        } else Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            symbol(Modifier)
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 15.sp, color = fg.copy(alpha = 0.75f)))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(MarketWeather.change(coin), style = TextStyle(fontFamily = PlexMono, fontSize = 14.sp, color = fg))
            Text("7d ${MarketWeather.change7d(coin)}", style = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, color = fg.copy(alpha = 0.7f)))
        }
        Text(
            MarketWeather.mood(coin).label,
            modifier = Modifier.padding(start = 10.dp).width(with(LocalDensity.current) { 13.sp.toDp() * 3.7f }), maxLines = 1, softWrap = false,
            style = TextStyle(fontFamily = Sans, fontSize = 13.sp, fontWeight = weight, color = fg.copy(alpha = 0.8f)),
        )
    }
}
