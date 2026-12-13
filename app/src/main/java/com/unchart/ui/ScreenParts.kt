package com.unchart.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.market.Coin
import com.unchart.market.MarketWeather

@Composable
internal fun Body(text: String, color: Color) {
    Text(text, Modifier.padding(vertical = 5.dp), style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 22.sp, color = color))
}

@Composable
internal fun Credit(color: Color, coin: Coin? = null) {
    val uri = LocalUriHandler.current
    val time = coin?.let { " · " + MarketWeather.time(it) }.orEmpty()
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) {
        uri.openUri("https://www.coingecko.com/en/api")
    }, contentAlignment = Alignment.Center) {
        Text("Powered by CoinGecko API$time", style = TextStyle(fontFamily = Sans, fontSize = 12.sp, color = color))
    }
}

/** Privacy policy and terms, as the Solana dApp Store developer agreement asks every app to link them. */
@Composable
internal fun Legal(color: Color) {
    val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        FootLink("Privacy", color.copy(alpha = 0.8f)) { uri.openUri("https://unchart.parmelia.workers.dev/privacy") }
        FootLink("Terms", color.copy(alpha = 0.8f)) { uri.openUri("https://unchart.parmelia.workers.dev/terms") }
    }
}

@Composable
/** A footnote link (privacy, terms): the only plain-text actions; everything else is glass. */
internal fun FootLink(text: String, color: Color, description: String? = null, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = description, onClick = onClick).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontFamily = Sans, fontSize = if (description == null) 14.sp else 26.sp, color = color))
    }
}

/** Taps on a glass surface stay on it, instead of reaching the veil behind and closing the sheet. */
internal fun Modifier.swallowTaps(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        waitForUpOrCancellation()?.consume()
    }
}

/**
 * A glass sheet over the world: a light veil behind it, the glass rising with a spring, and its own glass exported
 * so the buttons inside refract the sheet (glass on glass).
 */
@Composable
internal fun GlassSheet(
    backdrop: Backdrop,
    dark: Boolean,
    progress: () -> Float,
    closeLabel: String,
    onClose: () -> Unit,
    horizontalPadding: Dp = 22.dp,
    /** The glass layer the sheet exports to its buttons; pass a shared one so opening a sheet doesn't allocate one. */
    sheetBackdrop: LayerBackdrop = rememberLayerBackdrop(),
    content: @Composable ColumnScope.(sheetBackdrop: Backdrop) -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.14f))
            .clickable(interactionSource = null, indication = null, onClickLabel = closeLabel, onClick = onClose),
    )
    // Above the navigation bar, and above the keyboard when typing a search.
    Box(Modifier.fillMaxSize().statusBarsPadding().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)).padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .glassPanel(backdrop, dark, tint = 0.52f, exported = sheetBackdrop, layerBlock = sheetLayer(progress))
                .swallowTaps()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding, vertical = 22.dp),
        ) {
            content(sheetBackdrop)
        }
    }
}
