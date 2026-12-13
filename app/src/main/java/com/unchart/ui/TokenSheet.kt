package com.unchart.ui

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
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Close", onClose = onClose, horizontalPadding = 10.dp, sheetBackdrop = sheetBackdrop) { sheetBackdrop ->
        Column(Modifier.padding(horizontal = 14.dp)) {
            Text("Follow a token", style = TextStyle(fontFamily = Fraunces, fontSize = 28.sp, color = fg))
            Text(
                "Its market sets your weather. The first number is the 24-hour change.",
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = fg.copy(alpha = 0.8f)),
            )
            SearchField(state.search, fg, onSearch)
        }
        if (state.search.isNotBlank()) {
            SearchResults(state, fg, onChooseSearched)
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
        LiquidTokenList(
            tokens = state.tokens,
            selectedId = state.coin?.id,
            sheetBackdrop = sheetBackdrop,
            dark = dark,
            fg = fg,
            onChoose = onChoose,
        )
        Credit(fg)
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
                    if (value.isEmpty()) Text("Search any token on CoinGecko", style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = fg.copy(alpha = 0.6f)))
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
internal fun SearchResults(state: UiState, fg: Color, onChoose: (com.unchart.market.SearchHit) -> Unit) {
    Column(Modifier.padding(horizontal = 14.dp)) {
        when {
            state.searching && state.results.isEmpty() -> Body("Searching CoinGecko…", fg)
            state.results.isEmpty() -> Body("Nothing called “${state.search}” on CoinGecko.", fg)
        }
        state.results.forEach { hit ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = "Follow ${hit.symbol}") { onChoose(hit) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoinIcon(hit.thumb, 24.dp)
                Text(hit.symbol, Modifier.padding(start = 12.dp).width(82.dp), maxLines = 1, style = TextStyle(fontFamily = PlexMono, fontSize = 15.sp, color = fg))
                Text(hit.name, Modifier.weight(1f), maxLines = 1, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.78f)))
                hit.rank?.let { Text("#$it", style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg.copy(alpha = 0.7f))) }
            }
        }
    }
}
