package com.unchart.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import com.kyant.backdrop.backdrops.LayerBackdrop
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.UiState
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Develop
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.world.WorldDna

/** Where the intro hands over to the painting: the seal is formed and starts flying to its place. */
private const val SEAL_FORMED = 0.6f

/** A new token's squares start with the first ones already on the paper, never on a blank page. */
private const val SWAP_START = 0.1f

private val Serif = Fraunces
private val Mono = PlexMono

@Composable
fun WelcomeScreen(
    state: UiState,
    onPaint: () -> Unit,
    onExplore: () -> Unit,
) {
    val backdrop = rememberLayerBackdrop()
    val world = remember { WorldDna.demo(0) }
    var signing by remember { mutableStateOf(false) }
    // The first thing anyone sees: color flooding back into a grey world, from the sun.
    val develop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { develop.animateTo(1f, tween((Develop.seconds(Mood.Bloom) * 1000).toInt(), easing = FastOutSlowInEasing)) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(world, Weather.Bloom, Modifier.fillMaxSize(), develop = { develop.value }, warmth = 1f)
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent, Ink.copy(alpha = 0.74f), Ink.copy(alpha = 0.96f)))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 26.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Unchart", style = TextStyle(fontFamily = Serif, fontSize = 24.sp, color = Ink))
                Text("for Seeker", style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = Ink))
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("Your wallet paints your wallpaper.", style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 38.sp, lineHeight = 42.sp, color = Paper))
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
    }
}

@Composable
private fun Body(text: String, color: Color) {
    Text(text, Modifier.padding(vertical = 5.dp), style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 22.sp, color = color))
}

@Composable
private fun Credit(color: Color, coin: Coin? = null) {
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
private fun Legal(color: Color) {
    val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        FootLink("Privacy", color.copy(alpha = 0.8f)) { uri.openUri("https://unchart.parmelia.workers.dev/privacy") }
        FootLink("Terms", color.copy(alpha = 0.8f)) { uri.openUri("https://unchart.parmelia.workers.dev/terms") }
    }
}

@Composable
private fun WalletSheet(backdrop: Backdrop, onPaint: () -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    GlassSheet(backdrop, false, { 1f }, "Cancel", onClose) { panel ->
        Text("Your signature, your world", style = TextStyle(fontFamily = Serif, fontSize = 28.sp, color = Ink))
        Body("Your wallet signs one line of text. The signature, 64 bytes only your wallet can make, picks the colors, the land and the sun, and becomes the seal stamped on your painting. Sign again on any phone and the same world comes back. It moves no funds. Your wallet will show exactly this:", Ink)
        Text(WorldDna.SIGN_MESSAGE, Modifier.padding(vertical = 12.dp), style = TextStyle(fontFamily = Mono, fontSize = 13.sp, lineHeight = 19.sp, color = Ink))
        GlassButton("Connect & sign", panel, onPaint)
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Cancel", panel, onClose) }
        Legal(Ink)
    }
}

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
) {
    val dna = state.dna ?: return
    val backdrop = rememberLayerBackdrop()
    val dark = dna.palette.night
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
    BackHandler(state.showingGuide || state.choosingToken || state.askingFreeze || state.frozen != null || showWidgets || account || clean || state.showingWorld) {
        when {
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
    // The squares for a new token. Set to 0 in the same frame the world takes the token (when the sheet has left), so
    // the finished painting never flashes before them; read only while drawing.
    var swap by remember { mutableFloatStateOf(1f) }
    val shownMood = state.preview?.let { MarketWeather.mood(it) } ?: shownCoin?.let(MarketWeather::mood) ?: Mood.Clear
    val reading = Triple(dna, shownCoin?.id, state.preview)
    LaunchedEffect(reading) {
        if (state.justPainted) return@LaunchedEffect
        if (swap < 1f) {
            develop.snapTo(1f)
            animate(SWAP_START, 1f, animationSpec = tween(1200, easing = LinearEasing)) { value, _ -> swap = value }
        } else {
            develop.snapTo(0f)
            develop.animateTo(1f, tween((Develop.seconds(shownMood) * 1000).toInt(), easing = FastOutSlowInEasing))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(dna, shown, Modifier.fillMaxSize(), reveal = { minOf(reveal.value, swap) }, genesis = state.seeker?.isGenesis == true && state.demoIndex == null, horizon = horizon,
                develop = { develop.value }, warmth = state.preview?.let { MarketWeather.score(it) } ?: shownCoin?.let(MarketWeather::score) ?: 0f, sealed = signed && revealed)
        }
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null,
            onClickLabel = if (state.justPainted) "Skip" else if (clean) "Show controls" else "View wallpaper",
            enabled = !state.showingGuide) { if (state.justPainted) skipped = true else clean = !clean })
        if (!clean && !state.showingGuide && !state.justPainted) Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Unchart", style = TextStyle(fontFamily = Serif, fontSize = 23.sp, color = fg))
                Spacer(Modifier.weight(1f))
                if (signed) {
                    // Your seal and your name: the world is yours, and (once registered) proven on Solana.
                    Row(
                        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Your world", onClick = onShowWorld).padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SealMark(dna, 22.dp)
                        Column(Modifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                            Text((state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" }.orEmpty()) + "  ▾",
                                style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg))
                            if (state.registered) Text("✓ on Solana", style = TextStyle(fontFamily = Mono, fontSize = 11.sp, color = fg.copy(alpha = 0.85f)))
                        }
                    }
                } else {
                    GlassChip(if (state.busy) "Connecting…" else "Paint mine", backdrop, { if (!state.busy) account = true }, dark = dark)
                }
            }
            Spacer(Modifier.weight(1f))
            if (state.demoIndex == null) state.seeker?.domain?.let { name ->
                Text(name, Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 10.dp),
                    style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 18.sp, color = fg.copy(alpha = 0.85f)))
            }
            Presence(if (revealed) Unit else null) { _, progress ->
                Column(
                    Modifier.fillMaxWidth().glassPanel(backdrop, dark, exported = panelBackdrop, layerBlock = sheetLayer(progress))
                        .swallowTaps().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
                ) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (state.coin == null) "Sample" else liveMood.label, style = TextStyle(fontFamily = Serif, fontSize = 32.sp, color = fg))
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
                Text("Widgets", style = TextStyle(fontFamily = Serif, fontSize = 30.sp, color = fg))
                Body("Window shows the landscape and its weather. Seal keeps the daily change in a small circle.", fg)
                GlassButton("Add Window to home", panel, { showWidgets = false; onAddWidget(false) }, Modifier.padding(top = 10.dp), dark = dark)
                GlassButton("Add Seal to home", panel, { showWidgets = false; onAddWidget(true) }, Modifier.padding(top = 10.dp), dark = dark)
                Text("On your lock screen", Modifier.padding(top = 18.dp), style = TextStyle(fontFamily = Serif, fontSize = 22.sp, color = fg))
                Body("If your phone offers lock screen widgets, open its widget picker and choose Unchart → Seal. Your token and its change will be visible while locked.", fg)
                Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Done", panel, { showWidgets = false }, dark = dark) }
            }
        }
        if (state.showingGuide) {
            ExplainOverlay(state, dna, shown, horizon, sealed = signed, onPreview = onPreview, onClose = onStorySkip)
        }
        Presence(if (state.choosingToken) Unit else null, onGone = {
            if (held?.id != state.coin?.id) swap = SWAP_START
            held = null
        }) { _, progress ->
            TokenSheet(state, backdrop, sheetBackdrop, dark, fg, progress, onChoose = onChooseToken, onClose = onCloseTokens,
                onRetry = onOpenTokens, onSearch = onSearch, onChooseSearched = onChooseSearched)
        }
        Presence(if (state.askingFreeze) Unit else null) { _, progress ->
            FreezeSheet(state, backdrop, sheetBackdrop, dark, fg, progress, onFreeze, onCancelFreeze)
        }
        Presence(state.frozen) { frozen, progress ->
            FrozenCard(frozen, state.seeker?.domain, backdrop, sheetBackdrop, dark, fg, progress, onOpenUrl = { onOpenUrl(frozen.explorerUrl) }, onClose = onCloseFrozen)
        }
        Presence(state.walletHint) { (name, pkg), progress ->
            GlassSheet(backdrop, dark, progress, "Cancel", onCloseWalletHint, sheetBackdrop = sheetBackdrop) { panel ->
                Text("Your phone always opens $name", style = TextStyle(fontFamily = Serif, fontSize = 26.sp, lineHeight = 30.sp, color = fg))
                Body("More than one wallet is installed, but Android is set to always open $name, so it never asks. To use another wallet, open $name's settings, tap \"Open by default\" (or \"Set as default\") and clear it. Then come back and tap Switch wallet: Android will ask which wallet to use.", fg)
                GlassButton("Open $name settings", panel, { onCloseWalletHint(); onWalletSettings(pkg) }, Modifier.padding(top = 10.dp), dark = dark)
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassChip("Continue with $name", panel, { onCloseWalletHint(); onContinueWallet() }, Modifier.weight(1f), dark = dark)
                    GlassChip("Cancel", panel, onCloseWalletHint, dark = dark)
                }
            }
        }
        // Last, above everything: the signature becoming the seal and the world.
        if (introShown && state.signature != null) {
            SignatureIntro(state.signature, dna) { intro.value }
        }
    }
}

/**
 * A glass sheet over the world: a light veil behind it, the glass rising with a spring, and its own glass exported
 * so the buttons inside refract the sheet (glass on glass).
 */
@Composable
private fun GlassSheet(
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

/**
 * What your signature made, shown once after signing and from your seal at the top: the seal, the traits in plain
 * words, and putting the world on Solana.
 */
@Composable
private fun WorldCard(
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
                Text("Your world", style = TextStyle(fontFamily = Serif, fontSize = 30.sp, color = fg))
                Text(state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" }.orEmpty(),
                    style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg.copy(alpha = 0.8f)))
            }
        }
        Body("Painted from your wallet's signature. No other wallet paints this world, and yours paints it again on any phone.", fg)
        Column(Modifier.padding(vertical = 6.dp)) {
            (traits(dna) + listOfNotNull(state.seeker?.genesisNumber?.let { "Genesis" to "Seeker #$it · a gold sun" })).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(k, Modifier.width(96.dp), style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.72f)))
                    Text(v, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg))
                }
            }
        }
        if (state.registered) {
            Text("✓ Registered to your wallet on Solana", Modifier.padding(top = 6.dp), style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg))
            GlassButton("Set as wallpaper", panel, onSetWallpaper, Modifier.padding(top = 12.dp), dark = dark)
        } else {
            GlassButton("Register my world", panel, onRegister, Modifier.padding(top = 10.dp), dark = dark)
            Text("Proves on Solana that this world is yours · free · devnet", Modifier.padding(top = 6.dp),
                style = TextStyle(fontFamily = Mono, fontSize = 11.sp, color = fg.copy(alpha = 0.75f)))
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

/** A plain search box: any token on CoinGecko, by name or symbol. */
@Composable
private fun SearchField(value: String, fg: Color, onChange: (String) -> Unit) {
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
private fun SearchResults(state: UiState, fg: Color, onChoose: (com.unchart.market.SearchHit) -> Unit) {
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
                Text(hit.symbol, Modifier.padding(start = 12.dp).width(82.dp), maxLines = 1, style = TextStyle(fontFamily = Mono, fontSize = 15.sp, color = fg))
                Text(hit.name, Modifier.weight(1f), maxLines = 1, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.78f)))
                hit.rank?.let { Text("#$it", style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.7f))) }
            }
        }
    }
}

/** Taps on a glass surface stay on it, instead of reaching the veil behind and closing the sheet. */
private fun Modifier.swallowTaps(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        waitForUpOrCancellation()?.consume()
    }
}

/** Explains freezing before the wallet opens: what it keeps, where, and that it costs nothing. */
@Composable
private fun FreezeSheet(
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
            Text(if (state.registered) "Save today on Solana" else "Register your world on Solana", style = TextStyle(fontFamily = Serif, fontSize = 30.sp, lineHeight = 34.sp, color = fg))
            Text(
                if (state.registered) "Adds today to your world's public record on Solana devnet: ${state.coin?.let(MarketWeather::line) ?: "this reading"} and its weather, as a dated moment. Your wallet signs it. The image stays on your phone."
                else "Your wallet signs one transaction. Unchart's program checks on chain that this world's seed came from your signature, registers the world to your wallet, and keeps today's reading (${state.coin?.let(MarketWeather::line) ?: "the market"}) as its first moment.",
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp, color = fg.copy(alpha = 0.9f)),
            )
            Text(
                "Free · Unchart pays the network fee · devnet",
                modifier = Modifier.padding(top = 10.dp),
                style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.78f)),
            )
            Credit(fg, state.coin)
            GlassButton(text = if (state.registered) "Save today" else "Register", backdrop = sheetBackdrop, onClick = onFreeze, modifier = Modifier.padding(top = 16.dp), height = 54.dp, dark = dark)
            Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Not now", sheetBackdrop, onCancel, dark = dark) }
    }
}

/** After a freeze: the moment is on Solana, with the transaction to prove it. */
@Composable
private fun FrozenCard(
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
            Text(if (frozen.index == 0) "Registered." else "Saved.", style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 46.sp, color = fg))
            Text(
                if (frozen.index == 0) "Your world is registered to your wallet, proven by your signature${domain?.let { " ($it)" }.orEmpty()}. Today is its first moment."
                else if (domain != null) "This moment is now on Solana, signed by $domain." else "This moment is now on Solana, proven by your signature.",
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 22.sp, color = fg.copy(alpha = 0.85f)),
            )
            Text(
                "Moment #${frozen.index + 1} · ${frozen.line}",
                modifier = Modifier.padding(top = 14.dp),
                style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg),
            )
            Text(
                "tx ${frozen.signature.take(8)}…${frozen.signature.takeLast(8)} · devnet",
                modifier = Modifier.padding(top = 4.dp),
                style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.75f)),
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

/** Glass sheet: whose market paints your weather. */
@Composable
private fun TokenSheet(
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
            Text("Follow a token", style = TextStyle(fontFamily = Serif, fontSize = 28.sp, color = fg))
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
                Text("Reading the market…", modifier = Modifier.padding(vertical = 16.dp), style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg))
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

@Composable
/** A footnote link (privacy, terms): the only plain-text actions; everything else is glass. */
private fun FootLink(text: String, color: Color, description: String? = null, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = description, onClick = onClick).padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontFamily = Sans, fontSize = if (description == null) 14.sp else 26.sp, color = color))
    }
}
