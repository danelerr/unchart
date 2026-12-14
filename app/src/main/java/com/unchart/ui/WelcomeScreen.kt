package com.unchart.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.UiState
import com.unchart.world.PaintedWorlds
import com.unchart.world.Picture
import com.unchart.world.Weather
import com.unchart.world.WorldDna

@Composable
fun WelcomeScreen(
    state: UiState,
    onPaint: () -> Unit,
    onExplore: () -> Unit,
    onShowSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onTheme: (com.unchart.world.Theme) -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val wantNight = state.theme.night(isSystemInDarkTheme())
    // Day or night changes once the settings sheet has left, not under its glass (see WorldScreen).
    var covered by remember { mutableStateOf(false) }
    LaunchedEffect(state.showingSettings) { if (state.showingSettings) covered = true }
    val world = remember { WorldDna.demo(0) }
    val wanted by rememberUpdatedState(Picture(world, Weather.Bloom, night = wantNight))
    // The first thing anyone sees: color flooding back into a grey world, from the sun.
    val screen = LocalWindowInfo.current.containerSize
    val stage = remember { WorldStage(Scene(wanted, warmth = 1f), newWorld = false, intro = false) { PaintedWorlds.paint(it, screen.width, screen.height) } }
    LaunchedEffect(stage) { stage.follow({ if (covered) null else Scene(wanted, warmth = 1f) }) }
    val night = stage.said.picture.night
    val top = if (night) Paper else Ink
    var signing by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { }.layerBackdrop(backdrop)) {
            WorldCanvas(stage, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Ink.copy(alpha = 0.74f), Ink.copy(alpha = 0.96f)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 26.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Unchart", style = TextStyle(fontFamily = Fraunces, fontSize = 24.sp, color = top))
                Spacer(Modifier.weight(1f))
                Text("for Seeker", Modifier.padding(end = 10.dp), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = top))
                SettingsButton(backdrop, night, onShowSettings)
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("Your wallet paints your wallpaper.", style = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.Light, fontSize = 38.sp, lineHeight = 42.sp, color = Paper))
                Text("Sign once with your Seeker wallet: your signature becomes a watercolor no other wallet has, stamped with your seal. Then pick a token, and its market sets the weather. The market, without the chart.",
                    Modifier.padding(top = 10.dp, bottom = 20.dp),
                    style = TextStyle(fontFamily = Sans, fontSize = 17.sp, lineHeight = 23.sp, color = Paper))
                GlassButton(if (state.busy) "Waiting for your wallet…" else "Paint mine", backdrop, onClick = { signing = true }, enabled = !state.busy, dark = true)
                Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                    GlassChip("Look around first", backdrop, onExplore, dark = true)
                }
                state.message?.let { Body(it, Paper) }
            }
        }
        if (signing) WalletSheet(backdrop, onPaint = { signing = false; onPaint() }, onClose = { signing = false })
        BackHandler(state.showingSettings, onCloseSettings)
        val sheetBackdrop = rememberLayerBackdrop()
        Presence(if (state.showingSettings) Unit else null, onGone = { covered = false }) { _, progress ->
            SettingsSheet(state.theme, backdrop, sheetBackdrop, night, progress, onTheme, onCloseSettings)
        }
    }
}

@Composable
internal fun WalletSheet(backdrop: Backdrop, onPaint: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    GlassSheet(backdrop, false, { 1f }, "Cancel", onClose) { panel ->
        Text("Your signature, your world", style = TextStyle(fontFamily = Fraunces, fontSize = 28.sp, color = Ink))
        Body("Your wallet signs one line of text. The signature, 64 bytes only your wallet can make, picks the colors, the land and the sun, and becomes the seal stamped on your painting. Sign again on any phone and the same world comes back. It moves no funds. Your wallet will show exactly this:", Ink)
        Text(WorldDna.SIGN_MESSAGE, Modifier.padding(vertical = 12.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 13.sp, lineHeight = 19.sp, color = Ink))
        GlassButton("Connect & sign", panel, onPaint)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Cancel", panel, onClose) }
        Legal(Ink)
    }
}
