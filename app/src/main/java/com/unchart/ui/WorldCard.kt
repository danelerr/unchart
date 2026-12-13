package com.unchart.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.unchart.UiState
import com.unchart.world.WorldDna

/**
 * What your signature made, shown once after signing and from your seal at the top: the seal, the traits in plain
 * words, and putting the world on Solana.
 */
@Composable
internal fun WorldCard(
    state: UiState,
    dna: WorldDna,
    backdrop: Backdrop,
    sheetBackdrop: LayerBackdrop,
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onRegister: () -> Unit,
    onSetWallpaper: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchWallet: () -> Unit,
    onClose: () -> Unit,
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Close", onClose = onClose, sheetBackdrop = sheetBackdrop) { panel ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            SealMark(dna, 58.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text("Your world", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, color = fg))
                Text(state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" }.orEmpty(),
                    style = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, color = fg.copy(alpha = 0.8f)))
            }
        }
        Body("Painted from your wallet's signature. No other wallet paints this world, and yours paints it again on any phone.", fg)
        Column(Modifier.padding(vertical = 6.dp)) {
            (traits(dna) + listOfNotNull(state.seeker?.genesisNumber?.let { "Genesis" to "Seeker #$it · a gold sun" })).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(k, Modifier.width(96.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg.copy(alpha = 0.72f)))
                    Text(v, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg))
                }
            }
        }
        if (state.registered) {
            Text("✓ Registered to your wallet on Solana", Modifier.padding(top = 6.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, color = fg))
            GlassButton("Set as wallpaper", panel, onSetWallpaper, Modifier.padding(top = 12.dp), dark = dark)
        } else {
            GlassButton("Register my world", panel, onRegister, Modifier.padding(top = 10.dp), dark = dark)
            Text("Proves on Solana that this world is yours · free · devnet", Modifier.padding(top = 6.dp),
                style = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, color = fg.copy(alpha = 0.75f)))
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Set as wallpaper", panel, onSetWallpaper, dark = dark) }
        }
        // The wallet: switch to another one, or sign out. The world goes with the wallet, never with the phone.
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip("Switch wallet", panel, onSwitchWallet, Modifier.weight(1f), dark = dark)
            GlassChip("Sign out", panel, onSignOut, Modifier.weight(1f), dark = dark)
            GlassChip("Close", panel, onClose, dark = dark)
        }
        Legal(fg)
    }
}
