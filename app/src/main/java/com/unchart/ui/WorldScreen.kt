package com.unchart.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.width
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.unchart.world.Develop
import com.unchart.world.Mood
import com.unchart.world.Weather
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** Where the intro hands over to the painting: the seal is formed and starts flying to its place. */
private const val SEAL_FORMED = 0.6f

/** A new token's squares start with the first ones already on the paper, never on a blank page. */
private const val SWAP_START = 0.1f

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
    // The night shown: it follows [wantNight] in the frame the squares start (below), so the new painting never
    // appears finished before them.
    var night by remember { mutableStateOf(wantNight) }
    val dark = night
    val fg = if (dark) Paper else Ink
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(dark) {
        val activity = view.context as? android.app.Activity
        val bars = activity?.let { androidx.core.view.WindowCompat.getInsetsController(it.window, view) }
        val previous = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = !dark
        onDispose { if (previous != null) bars.isAppearanceLightStatusBars = previous }
    }

    // The world changes once per chosen token, never while the glass slides over the list, and only after the
    // sheet has left: painting the watercolor costs about 50 ms of GPU on an S23, and under the sheet's glass about
    // twice that, so it waits for a moment when only the grey "color comes back" frame is on screen.
    var held by remember { mutableStateOf<Coin?>(null) }
    LaunchedEffect(state.choosingToken) { if (state.choosingToken) held = state.coin }
    val shownCoin = held ?: state.coin

    val liveMood = state.coin?.let(MarketWeather::mood) ?: Mood.Clear
    val target = state.preview?.let { MarketWeather.weather(it) } ?: shownCoin?.let(MarketWeather::weather) ?: Weather.Clear
    // The weather and the week change at once: the watercolor is painted once per change, never frame by frame
    // (measured on an S23: blending them repainted it every frame, ~73 ms each). The transition is the cheap
    // "color comes back" effect below.
    val shown = target
    val horizon = shownCoin?.horizon
    val panelBackdrop = rememberLayerBackdrop()
    // One glass layer shared by every sheet (only one is open at a time), instead of a new one per sheet.
    val sheetBackdrop = rememberLayerBackdrop()
    val signed = state.demoIndex == null && state.address != null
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

    // Right after signing: the signature's bytes become the seal (the intro), then the world is painted from squares
    // of data into watercolor (the reveal) while the seal flies to its place. A tap skips it. There are no fixed
    // waits: both are animations, so they follow the system's animation scale (instant with animations off).
    val reveal = remember(dna) { Animatable(if (state.justPainted) 0f else 1f) }
    val intro = remember(dna) { Animatable(if (state.justPainted && state.signature != null) 0f else 1f) }
    // Only crossing these lines recomposes the screen; every frame in between is drawing only.
    val revealed by remember(reveal) { derivedStateOf { reveal.value >= 1f } }
    val introShown by remember(intro) { derivedStateOf { intro.value < 1f } }
    var skipped by remember(dna) { mutableStateOf(false) }
    LaunchedEffect(dna, skipped) {
        if (skipped) {
            intro.snapTo(1f)
            reveal.snapTo(1f)
        } else {
            // The seal forms in the first 60% of the intro; then the world is painted while the seal flies.
            if (intro.value < SEAL_FORMED) intro.animateTo(SEAL_FORMED, tween(2900, easing = LinearEasing))
            coroutineScope {
                if (intro.value < 1f) launch { intro.animateTo(1f, tween(1900, easing = LinearEasing)) }
                if (reveal.value < 1f) reveal.animateTo(1f, tween(1550, easing = LinearEasing))
            }
        }
        onRevealDone() // shows what the signature made, or the explanation the first time
    }
    // Each animation means one thing. New data (a new world, another sample, another token): the squares of data
    // turn into pigment. The same world seen again (opening the app, a "what if" preview): the color comes back from
    // the sun, as on the wallpaper. Both are drawn over the stored painting, never by repainting it.
    val develop = remember { Animatable(1f) }
    // New data on the same screen (another token, day or night) arrives as a mosaic. The old painting breaks into
    // squares first (cheap: an effect over the stored painting), then the new one is painted under that mosaic: the
    // moment the GPU spends painting it (~0.4 s on a POCO X3 NFC) shows squares, never a frozen old world. Then the
    // watercolor washes over it. [swap]: 1 = the painting, SWAP_START = the full mosaic. Read only while drawing.
    var swap by remember { mutableFloatStateOf(1f) }
    val transitions = rememberCoroutineScope()
    suspend fun breakIntoSquares() {
        if (swap > SWAP_START) animate(swap, SWAP_START, animationSpec = tween(260, easing = LinearEasing)) { value, _ -> swap = value }
    }
    // Day or night chosen in Settings changes once the sheet has left (under its glass the repaint and the mosaic cost
    // about twice as much); a change of the phone's dark mode changes it right away.
    var settingsOnScreen by remember { mutableStateOf(false) }
    LaunchedEffect(state.showingSettings) { if (state.showingSettings) settingsOnScreen = true }
    LaunchedEffect(wantNight, settingsOnScreen) {
        if (wantNight == night || settingsOnScreen) return@LaunchedEffect
        breakIntoSquares()
        swap = SWAP_START
        night = wantNight
    }
    val shownMood = state.preview?.let { MarketWeather.mood(it) } ?: shownCoin?.let(MarketWeather::mood) ?: Mood.Clear
    val reading = Triple(dna, shownCoin?.id, state.preview)
    LaunchedEffect(reading, night) {
        if (state.justPainted) return@LaunchedEffect
        if (swap < 1f) {
            develop.snapTo(1f)
            animate(swap, 1f, animationSpec = tween(1200, easing = LinearEasing)) { value, _ -> swap = value }
        } else {
            develop.snapTo(0f)
            develop.animateTo(1f, tween((Develop.seconds(shownMood) * 1000).toInt(), easing = FastOutSlowInEasing))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(dna, shown, Modifier.fillMaxSize(), reveal = { reveal.value }, swap = { swap }, genesis = state.seeker?.isGenesis == true && state.demoIndex == null, horizon = horizon,
                develop = { develop.value }, warmth = state.preview?.let { MarketWeather.score(it) } ?: shownCoin?.let(MarketWeather::score) ?: 0f, sealed = signed && revealed, night = night)
        }
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null,
            onClickLabel = if (state.justPainted) "Skip" else if (clean) "Show controls" else "View wallpaper",
            enabled = !state.showingGuide) { if (state.justPainted) skipped = true else clean = !clean })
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
            Presence(if (revealed) Unit else null) { _, progress ->
                Column(
                    Modifier.fillMaxWidth().glassPanel(backdrop, dark, exported = panelBackdrop, layerBlock = sheetLayer(progress))
                        .swallowTaps().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (state.coin == null) "Sample" else liveMood.label, style = TextStyle(fontFamily = Fraunces, fontSize = 32.sp, color = fg))
                            Text(state.coin?.let(MarketWeather::because) ?: if (state.refreshing) "Reading the market…" else "No reading yet",
                                style = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 20.sp, color = fg))
                        }
                        LiquidButton(onClick = onOpenTokens, backdrop = panelBackdrop, dark = dark, height = 48.dp, tint = 0.32f, onClickLabel = "Choose a token") {
                            CoinIcon(state.coin?.image, 20.dp)
                            Text(state.coin?.symbol ?: "Token", style = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = fg))
                            Text("›", style = TextStyle(fontFamily = Sans, fontSize = 17.sp, color = fg))
                        }
                    }
                    state.coin?.takeIf { it.horizon.size == 56 }?.let { coin ->
                        Text(
                            "The far mountains are ${coin.symbol}'s last 7 days (${MarketWeather.change7d(coin)}).",
                            modifier = Modifier.padding(top = 4.dp),
                            style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg.copy(alpha = 0.85f)),
                        )
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassChip("Why am I seeing this?", panelBackdrop, onHowItWorks, dark = dark)
                        if (state.offline || state.coin?.let { MarketWeather.isStale(it) } == true) {
                            GlassChip(if (state.refreshing) "Refreshing…" else if (state.coin == null) "Retry" else "Refresh", panelBackdrop, onRefresh, dark = dark,
                                onClickLabel = if (state.coin == null) "No connection. Retry" else "Saved reading. Refresh")
                        }
                    }
                    GlassButton("Set as wallpaper", panelBackdrop, onSetWallpaper, Modifier.padding(top = 10.dp), dark = dark)
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassChip("Widgets", panelBackdrop, { showWidgets = true }, Modifier.weight(1f), dark = dark)
                        if (state.demoIndex != null) GlassChip("Another sample", panelBackdrop, onNextDemo, Modifier.weight(1f), dark = dark)
                        else GlassChip(if (state.freezing) "Saving…" else if (state.registered) "Save today" else "Register my world", panelBackdrop,
                            onAskFreeze, Modifier.weight(1f), dark = dark, enabled = !state.freezing)
                    }
                    if (state.freezing) Body("Waiting for Solana…", fg)
                    state.message?.let { Body(it, fg) }
                    Credit(fg, state.coin)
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
            ExplainOverlay(state, dna, shown, horizon, sealed = signed, night = night, backdrop = backdrop, onPreview = onPreview, onClose = onStorySkip)
        }
        Presence(if (state.choosingToken) Unit else null, onGone = {
            transitions.launch {
                if (held?.id != state.coin?.id) {
                    breakIntoSquares()
                    swap = SWAP_START
                }
                held = null
            }
        }) { _, progress ->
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
        Presence(if (state.showingSettings) Unit else null, onGone = { settingsOnScreen = false }) { _, progress ->
            SettingsSheet(state.theme, backdrop, sheetBackdrop, dark, progress, onTheme, onCloseSettings)
        }
        // Last, above everything: the signature becoming the seal and the world.
        if (introShown && state.signature != null) {
            SignatureIntro(state.signature, dna) { intro.value }
        }
    }
}
