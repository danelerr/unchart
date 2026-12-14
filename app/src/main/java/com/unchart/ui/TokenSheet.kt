package com.unchart.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import sh.calvin.reorderable.ReorderableColumn
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.unchart.UiState
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.market.RAIL_TOKENS

/** Glass sheet: whose market paints your weather. */
@Composable
internal fun TokenSheet(
    state: UiState,
    backdrop: Backdrop,
    sheetBackdrop: LayerBackdrop,
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onChoose: (Coin) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onSearch: (String) -> Unit,
    onChooseSearched: (com.unchart.market.SearchHit) -> Unit,
    onAdd: (com.unchart.market.SearchHit) -> Unit,
    onRemove: (String) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    val names = remember(state.myTokens) { state.myTokens.associate { it.id to it.name } }
    GlassSheet(backdrop, dark, progress, closeLabel = "Close", onClose = onClose, horizontalPadding = 10.dp, sheetBackdrop = sheetBackdrop) { sheetBackdrop ->
        Column(Modifier.padding(horizontal = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Follow a token", Modifier.weight(1f), style = TextStyle(fontFamily = Fraunces, fontSize = 28.sp, color = fg))
                if (state.search.isBlank()) GlassChip(if (editing) "Done" else "Edit", sheetBackdrop, { editing = !editing }, dark = dark,
                    onClickLabel = if (editing) "Stop editing your list" else "Edit your list")
            }
            val since = state.tokens.filter { MarketWeather.isStale(it) }.minByOrNull { it.updatedAt }?.takeIf { state.past }
            Text(
                if (since == null) "Its market sets your weather. The first number is the 24-hour change."
                else "${if (state.connected) "CoinGecko can't be reached" else "You're offline"}: these are the numbers last read, from ${MarketWeather.time(since)}.",
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = fg.copy(alpha = 0.8f)),
            )
            SearchField(state.search, fg, onSearch)
        }
        if (state.search.isNotBlank()) {
            SearchResults(state, fg, onChooseSearched, onAdd, { onSearch(state.search) }, sheetBackdrop, dark)
            Credit(fg)
            return@GlassSheet
        }
        Column(Modifier.padding(horizontal = 14.dp)) {
            if (state.tokenError) {
                Body("Couldn’t load prices. Check your connection.", fg)
                GlassChip("Retry", sheetBackdrop, onRetry, dark = dark)
            } else if (state.tokens.isEmpty()) {
                Text("Reading the market…", modifier = Modifier.padding(vertical = 16.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, color = fg))
            }
        }
        if (editing) {
            // Your list: drag to order it, take tokens out, and search to add them. The one you follow stays while you
            // follow it.
            Column(Modifier.padding(horizontal = 14.dp)) {
                Text("Drag to order them: the first $RAIL_TOKENS are on your main screen. Up to ${com.unchart.market.MAX_TOKENS} tokens.", Modifier.padding(bottom = 6.dp),
                    style = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = fg.copy(alpha = 0.8f)))
                OrderedTokens(state, fg, sheetBackdrop, dark, onMove, onRemove)
            }
        } else LiquidTokenList(
            tokens = state.tokens,
            selectedId = state.coin?.id,
            sheetBackdrop = sheetBackdrop,
            dark = dark,
            fg = fg,
            onChoose = onChoose,
            names = names,
        )
        Credit(fg)
    }
}

/**
 * The person's tokens, to put in order by their handle. A screen reader gets "Move up" and "Move down" instead.
 * Dragging is Calvin Liang's Reorderable (Apache-2.0): https://github.com/Calvin-LL/Reorderable
 */
@Composable
private fun OrderedTokens(state: UiState, fg: Color, sheet: Backdrop, dark: Boolean, onMove: (from: Int, to: Int) -> Unit, onRemove: (String) -> Unit) {
    val haptics = LocalHapticFeedback.current
    val tokens = state.myTokens
    ReorderableColumn(
        list = tokens,
        onSettle = onMove,
        onMove = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) },
    ) { index, token, dragging ->
        key(token.id) {
            ReorderableItem {
                val coin = state.tokens.find { it.id == token.id }
                val lifted by animateFloatAsState(if (dragging) 1f else 0f, label = "lifted")
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 58.dp)
                        .graphicsLayer { scaleX = 1f + 0.02f * lifted; scaleY = 1f + 0.02f * lifted }
                        .background((if (dark) Color(0xFF33334A) else Paper).copy(alpha = 0.94f * lifted), RoundedCornerShape(20.dp))
                        // Only the first ones are on the main screen: the rest wait a little quieter.
                        .graphicsLayer { alpha = if (index < RAIL_TOKENS || dragging) 1f else 0.62f }
                        .semantics {
                            customActions = listOfNotNull(
                                CustomAccessibilityAction("Move up") { onMove(index, index - 1); true }.takeIf { index > 0 },
                                CustomAccessibilityAction("Move down") { onMove(index, index + 1); true }.takeIf { index < tokens.lastIndex },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp, 48.dp).draggableHandle(
                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) },
                            onDragStopped = { haptics.performHapticFeedback(HapticFeedbackType.GestureEnd) },
                        ).clearAndSetSemantics { },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(18.dp)) {
                            for (y in listOf(0.32f, 0.68f)) drawLine(fg.copy(alpha = 0.75f), Offset(0f, size.height * y), Offset(size.width, size.height * y), 1.8.dp.toPx(), StrokeCap.Round)
                        }
                    }
                    CoinIcon(coin?.image, 26.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(coin?.symbol ?: token.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = PlexMono, fontSize = 15.sp, lineHeight = 19.sp, color = fg))
                        if (coin != null) Text(token.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 17.sp, color = fg.copy(alpha = 0.78f)))
                    }
                    if (token.id == state.coin?.id) {
                        Text("Following", Modifier.padding(end = 10.dp), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg.copy(alpha = 0.8f)))
                    } else {
                        GlassChip("Remove", sheet, { onRemove(token.id) }, dark = dark, onClickLabel = "Remove ${token.name} from your list")
                    }
                }
            }
        }
    }
}

/** A plain search box: any token on CoinGecko, by name or symbol. */
@Composable
internal fun SearchField(value: String, fg: Color, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = { onChange(it.take(40)) },
        singleLine = true,
        textStyle = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = fg),
        cursorBrush = SolidColor(fg),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).background(fg.copy(alpha = 0.08f), RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("Search any token on CoinGecko", maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = fg.copy(alpha = 0.6f)))
                    inner()
                }
                if (value.isNotEmpty()) {
                    Box(Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp).clickable(role = Role.Button, onClickLabel = "Clear search") { onChange("") }, contentAlignment = Alignment.Center) {
                        Text("✕", style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.7f)))
                    }
                }
            }
        },
    )
}

@Composable
internal fun SearchResults(
    state: UiState,
    fg: Color,
    onChoose: (com.unchart.market.SearchHit) -> Unit,
    onAdd: (com.unchart.market.SearchHit) -> Unit,
    onRetry: () -> Unit,
    backdrop: Backdrop,
    dark: Boolean,
) {
    Column(Modifier.padding(horizontal = 14.dp)) {
        when {
            state.searching && state.results.isEmpty() -> Body("Searching CoinGecko…", fg)
            state.searchError -> {
                Body("Couldn’t reach CoinGecko to search for “${state.search}”. Check your connection.", fg)
                GlassChip("Retry", backdrop, onRetry, dark = dark)
            }
            state.results.isEmpty() -> Body("Nothing called “${state.search}” on CoinGecko.", fg)
        }
        state.results.forEach { hit ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = "Follow ${hit.symbol}") { onChoose(hit) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoinIcon(hit.thumb, 24.dp)
                Text(hit.symbol, Modifier.padding(start = 12.dp, end = 4.dp).width(78.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = PlexMono, fontSize = 15.sp, color = fg))
                Text(hit.name, Modifier.weight(1f).padding(end = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.78f)))
                hit.rank?.let { Text("#$it", Modifier.padding(end = 8.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg.copy(alpha = 0.7f))) }
                // Add to the list without following it (tapping the row follows it, and adds it too).
                val inList = state.myTokens.any { it.id == hit.id }
                GlassChip(if (inList) "Added" else "Add", backdrop, { onAdd(hit) }, dark = dark, enabled = !inList,
                    onClickLabel = "Add ${hit.symbol} to your list")
            }
        }
    }
}
