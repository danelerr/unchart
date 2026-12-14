package com.unchart.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.unchart.market.Coin
import com.unchart.market.CoinImages
import com.unchart.widget.Sticker
import com.unchart.widget.StickerColor
import com.unchart.widget.StickerShape
import com.unchart.widget.WidgetArt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Makes a token's sticker for the home screen: which token, in what shape and color. */
@Composable
internal fun StickerSheet(
    sticker: Sticker,
    /** CoinGecko ids to choose from. */
    tokens: List<String>,
    coinOf: (String) -> Coin?,
    nameOf: (String) -> String,
    backdrop: Backdrop,
    sheetBackdrop: LayerBackdrop,
    dark: Boolean,
    progress: () -> Float,
    onChange: (Sticker) -> Unit,
    onAdd: () -> Unit,
    onClose: () -> Unit,
) {
    val fg = if (dark) Paper else Ink
    GlassSheet(backdrop, dark, progress, closeLabel = "Close", onClose = onClose, sheetBackdrop = sheetBackdrop) { panel ->
        Text("Make a sticker", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, color = fg))
        StickerEditor(sticker, tokens, coinOf, nameOf, dark, panel, onChange)
        GlassButton("Add to home screen", panel, onAdd, Modifier.padding(top = 20.dp), dark = dark, height = 52.dp)
        Text("Add as many as you like, each with its own token. Hold one to change it.", Modifier.fillMaxWidth().padding(top = 10.dp),
            style = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 18.sp, color = fg.copy(alpha = 0.8f), textAlign = TextAlign.Center))
    }
}

/** The sticker as it will look, and its three choices. Also what opens when it is held on the home screen. */
@Composable
internal fun StickerEditor(
    sticker: Sticker, tokens: List<String>, coinOf: (String) -> Coin?, nameOf: (String) -> String, dark: Boolean, backdrop: Backdrop, onChange: (Sticker) -> Unit,
) {
    val fg = if (dark) Paper else Ink
    Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TokenPreview(sticker, sticker.coinId?.let(coinOf), dark, 176.dp, Modifier.padding(bottom = 6.dp))
        LiquidRail(tokens.size, tokens.indexOf(sticker.coinId), { onChange(sticker.copy(coinId = tokens[it])) }, backdrop, dark, 52.dp, { nameOf(tokens[it]) }, Modifier.fillMaxWidth()) { i ->
            CoinIcon(coinOf(tokens[i])?.image, 26.dp, name = nameOf(tokens[i]), color = fg)
        }
        LiquidRail(StickerShape.entries.size, sticker.shape.ordinal, { onChange(sticker.copy(shape = StickerShape.entries[it])) }, backdrop, dark, 52.dp, { StickerShape.entries[it].label }, Modifier.fillMaxWidth()) { i ->
            // Its outline is made once, not at every frame of the drop passing over it.
            Spacer(Modifier.size(24.dp).drawWithCache {
                val path = StickerShape.entries[i].path(size.width).asComposePath()
                onDrawBehind { drawPath(path, fg) }
            })
        }
        LiquidRail(StickerColor.entries.size, sticker.color.ordinal, { onChange(sticker.copy(color = StickerColor.entries[it])) }, backdrop, dark, 52.dp, { StickerColor.entries[it].label }, Modifier.fillMaxWidth()) { i ->
            // Its light side also at night, when the sticker's letters wear it: six dark ones would look the same.
            Canvas(Modifier.size(24.dp)) {
                drawCircle(Color(StickerColor.entries[i].fill))
                drawCircle(fg.copy(alpha = 0.35f), radius = size.minDimension / 2f - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            }
        }
    }
}

/** The Token widget as it looks at its usual size, shown [side] wide. */
@Composable
internal fun TokenPreview(sticker: Sticker, coin: Coin?, night: Boolean, side: Dp, modifier: Modifier = Modifier) {
    Drawn(listOf(sticker, coin, night), coin?.image, modifier.size(side)) { art, px, logo -> art.token(sticker, coin, logo, px, px, night) }
}

/** The Why widget, as wide as the space it is given. */
@Composable
internal fun WhyPreview(coin: Coin?, night: Boolean, modifier: Modifier = Modifier) {
    Drawn(listOf(coin, night), coin?.image, modifier.fillMaxWidth().aspectRatio(2f), 340.dp) { art, px, logo -> art.why(coin, logo, px, px / 2, night) }
}

/** A widget's own drawing, made off the main thread each time [what] it shows changes. The one before stays until then. */
@Composable
private fun Drawn(what: List<Any?>, symbol: String?, modifier: Modifier, width: Dp = 176.dp, draw: (WidgetArt, Int, Bitmap?) -> Bitmap) {
    val context = LocalContext.current.applicationContext
    val px = with(LocalDensity.current) { width.roundToPx() }
    // Read once for each token: a new shape or color draws again with the same symbol.
    val logo by produceState<Pair<String?, Bitmap?>?>(null, symbol) {
        value = symbol to withContext(Dispatchers.IO) { symbol?.let { runCatching { CoinImages.load(context, it, 192) }.getOrNull() } }
    }
    val image by produceState<ImageBitmap?>(null, what, logo, px) {
        val ready = logo?.takeIf { it.first == symbol } ?: return@produceState
        value = withContext(Dispatchers.Default) { draw(WidgetArt(context), px, ready.second).asImageBitmap() }
    }
    Box(modifier) { image?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize()) } }
}
