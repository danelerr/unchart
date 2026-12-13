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
    onCancel: () -> Unit,
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Not now", onClose = onCancel, sheetBackdrop = sheetBackdrop) { sheetBackdrop ->
            Text(if (state.registered) "Save today on Solana" else "Register your world on Solana", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, lineHeight = 34.sp, color = fg))
            Text(
                if (state.registered) "Adds today to your world's public record on Solana devnet: ${state.coin?.let(MarketWeather::line) ?: "this reading"} and its weather, as a dated moment. Your wallet signs it. The image stays on your phone."
                else "Your wallet signs one transaction. Unchart's program checks on chain that this world's seed came from your signature, registers the world to your wallet, and keeps today's reading (${state.coin?.let(MarketWeather::line) ?: "the market"}) as its first moment.",
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp, color = fg.copy(alpha = 0.9f)),
            )
            Text(
                "Free · Unchart pays the network fee · devnet",
                modifier = Modifier.padding(top = 10.dp),
                style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg.copy(alpha = 0.78f)),
            )
            Credit(fg, state.coin)
            GlassButton(text = if (state.registered) "Save today" else "Register", backdrop = sheetBackdrop, onClick = onFreeze, modifier = Modifier.padding(top = 16.dp), height = 54.dp, dark = dark)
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
            Text(if (frozen.index == 0) "Registered." else "Saved.", style = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.Light, fontSize = 46.sp, color = fg))
            Text(
                if (frozen.index == 0) "Your world is registered to your wallet, proven by your signature${domain?.let { " ($it)" }.orEmpty()}. Today is its first moment."
                else if (domain != null) "This moment is now on Solana, signed by $domain." else "This moment is now on Solana, proven by your signature.",
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, color = fg.copy(alpha = 0.85f)),
            )
            Text(
                "Moment #${frozen.index + 1} · ${frozen.line}",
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
