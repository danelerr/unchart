package com.unchart.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.width
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.UiState
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Weather
import com.unchart.world.WorldDna

@Composable
fun WorldScreen(
    state: UiState,
    onNextDemo: () -> Unit,
    onSetWallpaper: () -> Unit,
    onSignOut: () -> Unit,
    onRevealDone: () -> Unit,
    onOpenTokens: () -> Unit,
    onChooseToken: (Coin) -> Unit,
    onCloseTokens: () -> Unit,
    onAskFreeze: () -> Unit,
    onFreeze: () -> Unit,
    onCancelFreeze: () -> Unit,
    onCloseFrozen: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddWidget: (Boolean) -> Unit,
    onPaint: () -> Unit,
    onPreview: (Double?) -> Unit,
    onRefresh: () -> Unit,
    onStorySkip: () -> Unit,
    onHowItWorks: () -> Unit,
    onSearch: (String) -> Unit,
    onChooseSearched: (com.unchart.market.SearchHit) -> Unit,
    onShowWorld: () -> Unit,
    onCloseWorld: () -> Unit,
    onSwitchWallet: () -> Unit,
    onWalletSettings: (String) -> Unit,
    onContinueWallet: () -> Unit,
    onCloseWalletHint: () -> Unit,
    onShowSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onTheme: (com.unchart.world.Theme) -> Unit,
    onAddToken: (com.unchart.market.SearchHit) -> Unit,
    onRemoveToken: (String) -> Unit,
) {
    val dna = state.dna ?: return
    val backdrop = rememberLayerBackdrop()
    // Day or night is the person's choice (their phone's dark mode, or Settings), never the signature's.
    val wantNight = state.theme.night(isSystemInDarkTheme())
    val signed = state.demoIndex == null && state.address != null
    val wanted by rememberUpdatedState(sceneOf(state, dna, signed, wantNight))
    // The only owner of the painting and its transitions. A new world arrives from the signature or as squares; any
    // other change sweeps out from the sun. See [WorldStage].
    val stage = remember { WorldStage(wanted, newWorld = state.justPainted, intro = state.signature != null) }
    val latest by rememberUpdatedState(state)
    // The world never changes under a sheet (the person is reading, and repainting under its glass costs twice as
    // much): it waits until the sheet has left.
    var covered by remember { mutableStateOf(false) }
    LaunchedEffect(state.choosingToken, state.showingSettings) { if (state.choosingToken || state.showingSettings) covered = true }
    LaunchedEffect(stage) {
        stage.follow(
            wanted = { if (covered) null else wanted },
            signature = { latest.justPainted && latest.signature != null },
            // Shows what the signature made, or the explanation the first time.
            onShown = { if (latest.justPainted && stage.said.picture.dna === latest.dna) onRevealDone() },
        )
    }
    // What the words describe is what the landscape shows: both change together.
    val said = stage.said
    val coin = said.coin
    val dark = said.picture.night
    val introShown by remember(stage) { derivedStateOf { stage.intro < 1f } }
    val fg = if (dark) Paper else Ink
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(dark) {
        val activity = view.context as? android.app.Activity
        val bars = activity?.let { androidx.core.view.WindowCompat.getInsetsController(it.window, view) }
        val previous = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = !dark
        onDispose { if (previous != null) bars.isAppearanceLightStatusBars = previous }
    }

    val panelBackdrop = rememberLayerBackdrop()
    // One glass layer shared by every sheet (only one is open at a time), instead of a new one per sheet.
    val sheetBackdrop = rememberLayerBackdrop()
    var showWidgets by remember { mutableStateOf(false) }
    var account by remember { mutableStateOf(false) }
    var clean by remember { mutableStateOf(false) }
    BackHandler(state.showingGuide || state.choosingToken || state.askingFreeze || state.frozen != null || showWidgets || account || clean || state.showingWorld || state.showingSettings) {
        when {
            state.showingSettings -> onCloseSettings()
            state.showingWorld -> onCloseWorld()
            state.choosingToken -> onCloseTokens()
            state.askingFreeze -> onCancelFreeze()
            state.frozen != null -> onCloseFrozen()
            state.showingGuide -> onStorySkip()
            showWidgets -> showWidgets = false
            account -> account = false
            else -> clean = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(stage, Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null,
            onClickLabel = if (state.justPainted) "Skip" else if (clean) "Show controls" else "View wallpaper",
            enabled = !state.showingGuide) { if (state.justPainted) stage.skip() else clean = !clean })
        if (!clean && !state.showingGuide && !state.justPainted) Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Unchart", style = TextStyle(fontFamily = Fraunces, fontSize = 23.sp, color = fg))
                Spacer(Modifier.weight(1f))
                SettingsButton(backdrop, dark, onShowSettings)
                Spacer(Modifier.width(8.dp))
                if (signed) {
                    // Your seal and your name: the world is yours, and (once registered) proven on Solana.
                    Row(
                        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Your world", onClick = onShowWorld).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SealMark(dna, 22.dp)
                        Column(Modifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                            Text((state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" }.orEmpty()) + "  ▾",
                                style = TextStyle(fontFamily = PlexMono, fontSize = 12.sp, color = fg))
                            if (state.registered) Text("✓ on Solana", style = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, color = fg.copy(alpha = 0.85f)))
                        }
                    }
                } else {
                    GlassChip(if (state.busy) "Connecting…" else "Paint mine", backdrop, { if (!state.busy) account = true }, dark = dark)
                }
            }
            Spacer(Modifier.weight(1f))
            if (state.demoIndex == null) state.seeker?.domain?.let { name ->
                Text(name, Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 10.dp),
                    style = TextStyle(fontFamily = Fraunces, fontWeight = FontWeight.Light, fontSize = 18.sp, color = fg.copy(alpha = 0.85f)))
            }
            Presence(Unit) { _, progress ->
                Column(
                    Modifier.fillMaxWidth().glassPanel(backdrop, dark, exported = panelBackdrop, layerBlock = sheetLayer(progress))
                        .swallowTaps().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (coin == null) "Sample" else MarketWeather.mood(coin).label, style = TextStyle(fontFamily = Fraunces, fontSize = 32.sp, lineHeight = 40.sp, color = fg))
                            Text(coin?.let(MarketWeather::because) ?: if (state.refreshing) "Reading the market…" else "No reading yet",
                                style = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 20.sp, color = fg))
                        }
                        LiquidButton(onClick = onOpenTokens, backdrop = panelBackdrop, dark = dark, height = 48.dp, tint = 0.32f, onClickLabel = "Choose a token") {
                            CoinIcon(coin?.image, 20.dp)
                            Text(coin?.symbol ?: "Token", style = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = fg))
                            Text("›", style = TextStyle(fontFamily = Sans, fontSize = 17.sp, color = fg))
                        }
                    }
                    coin?.takeIf { it.horizon.size == 56 }?.let { coin ->
                        Text(
                            "The far mountains are ${coin.symbol}'s last 7 days (${MarketWeather.change7d(coin)}).",
                            modifier = Modifier.padding(top = 4.dp),
                            style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg.copy(alpha = 0.85f)),
                        )
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("Why am I seeing this?", panelBackdrop, onHowItWorks, dark = dark)
                        if (state.offline || coin?.let { MarketWeather.isStale(it) } == true) {
                            GlassChip(if (state.refreshing) "Refreshing…" else if (coin == null) "Retry" else "Refresh", panelBackdrop, onRefresh, dark = dark,
                                onClickLabel = if (coin == null) "No connection. Retry" else "Saved reading. Refresh")
                        }
                    }
                    GlassButton("Set as wallpaper", panelBackdrop, onSetWallpaper, Modifier.padding(top = 10.dp), dark = dark)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassChip("Widgets", panelBackdrop, { showWidgets = true }, Modifier.weight(1f), dark = dark)
                        if (state.demoIndex != null) GlassChip("Another sample", panelBackdrop, onNextDemo, Modifier.weight(1.5f), dark = dark)
                        else GlassChip(if (state.freezing) "Saving…" else if (state.registered) "Save today" else "Register my world", panelBackdrop,
                            onAskFreeze, Modifier.weight(1.5f), dark = dark, enabled = !state.freezing)
                    }
                    if (state.freezing) Body("Waiting for Solana…", fg)
                    state.message?.let { Body(it, fg) }
                    Credit(fg, coin)
                }
            }
        }
        if (account && !signed) {
            WalletSheet(backdrop, onPaint = { account = false; onPaint() }, onClose = { account = false })
        }
        Presence(if (state.showingWorld) Unit else null) { _, progress ->
            WorldCard(state, dna, backdrop, sheetBackdrop, dark, fg, progress,
                onRegister = { onCloseWorld(); onAskFreeze() },
                onSetWallpaper = { onCloseWorld(); onSetWallpaper() },
                onSignOut = { onCloseWorld(); onSignOut() },
                onSwitchWallet = { onCloseWorld(); onSwitchWallet() },
                onClose = onCloseWorld)
        }
        Presence(if (showWidgets) Unit else null) { _, progress ->
            GlassSheet(backdrop, dark, progress, "Close", { showWidgets = false }, sheetBackdrop = sheetBackdrop) { panel ->
                Text("Widgets", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, color = fg))
                Body("Window shows the landscape and its weather. Seal keeps the daily change in a small circle.", fg)
                GlassButton("Add Window to home", panel, { showWidgets = false; onAddWidget(false) }, Modifier.padding(top = 10.dp), dark = dark)
                GlassButton("Add Seal to home", panel, { showWidgets = false; onAddWidget(true) }, Modifier.padding(top = 10.dp), dark = dark)
                Text("On your lock screen", Modifier.padding(top = 18.dp), style = TextStyle(fontFamily = Fraunces, fontSize = 22.sp, color = fg))
                Body("If your phone offers lock screen widgets, open its widget picker and choose Unchart → Seal. Your token and its change will be visible while locked.", fg)
                Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Done", panel, { showWidgets = false }, dark = dark) }
            }
        }
        if (state.showingGuide) {
            ExplainOverlay(state, said, backdrop = backdrop, onPreview = onPreview, onClose = onStorySkip)
        }
        Presence(if (state.choosingToken) Unit else null, onGone = { covered = false }) { _, progress ->
            TokenSheet(state, backdrop, sheetBackdrop, dark, fg, progress, onChoose = onChooseToken, onClose = onCloseTokens,
                onRetry = onOpenTokens, onSearch = onSearch, onChooseSearched = onChooseSearched, onAdd = onAddToken, onRemove = onRemoveToken)
        }
        Presence(if (state.askingFreeze) Unit else null) { _, progress ->
            FreezeSheet(state, backdrop, sheetBackdrop, dark, fg, progress, onFreeze, onCancelFreeze)
        }
        Presence(state.frozen) { frozen, progress ->
            FrozenCard(frozen, state.seeker?.domain, backdrop, sheetBackdrop, dark, fg, progress, onOpenUrl = { onOpenUrl(frozen.explorerUrl) }, onClose = onCloseFrozen)
        }
        Presence(state.walletHint) { (name, pkg), progress ->
            GlassSheet(backdrop, dark, progress, "Cancel", onCloseWalletHint, sheetBackdrop = sheetBackdrop) { panel ->
                Text("Your phone always opens $name", style = TextStyle(fontFamily = Fraunces, fontSize = 26.sp, lineHeight = 30.sp, color = fg))
                Body("More than one wallet is installed, but Android is set to always open $name, so it never asks. To use another wallet, open $name's settings, tap \"Open by default\" (or \"Set as default\") and clear it. Then come back and tap Switch wallet: Android will ask which wallet to use.", fg)
                GlassButton("Open $name settings", panel, { onCloseWalletHint(); onWalletSettings(pkg) }, Modifier.padding(top = 10.dp), dark = dark)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassChip("Continue with $name", panel, { onCloseWalletHint(); onContinueWallet() }, Modifier.weight(1f), dark = dark)
                    GlassChip("Cancel", panel, onCloseWalletHint, dark = dark)
                }
            }
        }
        Presence(if (state.showingSettings) Unit else null, onGone = { covered = false }) { _, progress ->
            SettingsSheet(state.theme, backdrop, sheetBackdrop, dark, progress, onTheme, onCloseSettings)
        }
        // Last, above everything: the signature becoming the seal and the world.
        if (introShown && state.signature != null) {
            SignatureIntro(state.signature, dna, wantNight) { stage.intro }
        }
    }
}

/** The scene the current state asks for. */
private fun sceneOf(state: UiState, dna: WorldDna, signed: Boolean, night: Boolean): Scene {
    val coin = state.coin
    // Tenths of a percent are all anyone can see in a landscape: a smaller move doesn't repaint it. Cut, not rounded,
    // so a day never crosses into the next weather word (see MarketWeather.mood).
    fun tenths(change: Double) = kotlin.math.truncate(change * 10) / 10
    val weather = state.preview?.let { MarketWeather.weather(it) }
        ?: coin?.let { MarketWeather.weather(tenths(it.change24h), tenths(it.change1h)) }
        ?: Weather.Clear
    return Scene(
        Picture(dna, weather, coin?.horizon?.takeIf { it.size == 56 }?.asList(), genesis = signed && state.seeker?.isGenesis == true, sealed = signed, night = night),
        coin, state.preview,
    )
}
