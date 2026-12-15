package com.unchart.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.unchart.UiState
import com.unchart.market.MarketWeather

/** Explains freezing before the wallet opens: what it keeps, where, and that it costs nothing. */
@Composable
internal fun FreezeSheet(
    state: UiState,
    backdrop: Backdrop,
    sheetBackdrop: LayerBackdrop,
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onFreeze: () -> Unit,
    onRefresh: () -> Unit,
    onCancel: () -> Unit,
) {
    // What is kept is today's reading, so it needs one: with an old one there is nothing to sign yet.
    val coin = state.coin
    val fresh = coin != null && !state.offline && !MarketWeather.isStale(coin)
    GlassSheet(backdrop, dark, progress, closeLabel = "Not now", onClose = onCancel, sheetBackdrop = sheetBackdrop) { sheetBackdrop ->
            Text(if (state.registered) "Keep today on Solana" else "Register your world on Solana", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, lineHeight = 34.sp, color = fg))
            Text(
                if (state.registered) "Writes today down for good: ${state.coin?.let { "${it.symbol} at ${MarketWeather.price(it.price)} (${MarketWeather.change(it)})" } ?: "this reading"} and its weather, with the date. It joins your days, and your world can come back to it from any phone. Your wallet signs one line of text that says so."
                else "Your wallet signs one line of text, not a transaction. Unchart's program checks on chain that this world's seed came from your signature, registers the world to your wallet, and keeps today's reading (${state.coin?.let(MarketWeather::line) ?: "the market"}) as its first day.",
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp, color = fg.copy(alpha = 0.9f)),
            )
            Text(
                "Free · Unchart pays the network fee · devnet",
                modifier = Modifier.padding(top = 10.dp),
                style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg.copy(alpha = 0.78f)),
            )
            Credit(fg, state.coin)
            val missing = when {
                fresh || state.refreshing -> null
                !state.connected -> "You're offline. This needs the market and Solana: it will be ready when you're back."
                state.offline || coin == null -> "The market can't be read right now, and that is what gets written down."
                else -> "CoinGecko's last price for ${coin.symbol} is from ${MarketWeather.time(coin)}. Writing today down needs a newer one."
            }
            if (missing != null) Body(missing, fg)
            GlassButton(
                text = if (fresh || !state.connected) if (state.registered) "Keep today" else "Register" else if (state.refreshing) "Reading the market…" else "Read the market again",
                backdrop = sheetBackdrop, onClick = if (fresh) onFreeze else onRefresh, modifier = Modifier.padding(top = 16.dp), height = 54.dp, dark = dark,
                enabled = fresh || (state.connected && !state.refreshing),
            )
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Not now", sheetBackdrop, onCancel, dark = dark) }
    }
}

/** After a freeze: the moment is on Solana, with the transaction to prove it. */
@Composable
internal fun FrozenCard(
    frozen: com.unchart.chain.Frozen,
    domain: String?,
    backdrop: Backdrop,
    sheetBackdrop: LayerBackdrop,
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onOpenUrl: () -> Unit,
    onClose: () -> Unit,
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Back to your world", onClose = onClose, sheetBackdrop = sheetBackdrop) { sheetBackdrop ->
            Text(if (frozen.index == 0) "Registered." else "Kept.", style = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.Light, fontSize = 46.sp, color = fg))
            Text(
                if (frozen.index == 0) "Your world is registered to your wallet, proven by your signature${domain?.let { " ($it)" }.orEmpty()}. Today is its first day."
                else "Today is now one of your days, on Solana${domain?.let { ", signed by $it" }.orEmpty()}. Find it in Days.",
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, color = fg.copy(alpha = 0.85f)),
            )
            Text(
                "Day ${frozen.index + 1} · ${frozen.line}",
                modifier = Modifier.padding(top = 14.dp),
                style = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, color = fg),
            )
            Text(
                "tx ${frozen.signature.take(8)}…${frozen.signature.takeLast(8)} · devnet",
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg.copy(alpha = 0.75f)),
            )
            Credit(fg)
            GlassButton(
                text = "View on Solana Explorer",
                backdrop = sheetBackdrop,
                onClick = onOpenUrl,
                modifier = Modifier.padding(top = 16.dp),
                height = 54.dp,
                dark = dark,
            )
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Back to your world", sheetBackdrop, onClose, dark = dark) }
    }
}
