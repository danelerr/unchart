package com.unchart.ui

import android.os.PowerManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kyant.backdrop.Backdrop
import com.unchart.Tab
import com.unchart.chain.Day
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.UiState
import com.unchart.market.Coin
import com.unchart.market.railOf
import com.unchart.market.MarketWeather
import com.unchart.world.PaintedWorlds
import com.unchart.world.Picture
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
    /** Follows a token from the main screen, by its CoinGecko id. */
    onToken: (String) -> Unit,
    onTab: (Tab) -> Unit,
    onDay: (Day) -> Unit,
    onShare: () -> Unit,
    onCloseShare: () -> Unit,
    onTell: (String?) -> Unit,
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
    onMoveToken: (from: Int, to: Int) -> Unit,
) {
    val dna = state.dna ?: return
    val backdrop = rememberLayerBackdrop()
    // Day or night is the person's choice (their phone's dark mode, or Settings), never the signature's.
    val wantNight = state.theme.night(isSystemInDarkTheme())
    val signed = state.demoIndex == null && state.address != null
    val wanted by rememberUpdatedState(sceneOf(state, dna, signed, wantNight))
    // The only owner of the painting and its transitions. A new world arrives from the signature or as squares; any
    // other change sweeps out from the sun. See [WorldStage].
    val screen = LocalWindowInfo.current.containerSize
    val stage = remember { WorldStage(wanted, newWorld = state.justPainted, intro = state.signature != null) { PaintedWorlds.paint(it, screen.width, screen.height) } }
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
            onShown = { if (latest.justPainted && stage.said.picture.dna == latest.dna) onRevealDone() },
        )
    }
    // Ready before they are asked for: resting on Today, the worlds of the other tokens on the main screen are painted
    // quietly, so a tap starts the change at once. Any touch that changes something stops it, between two bands.
    val rail = railOf(state.myTokens.map { it.id }, state.coin?.id)
    val resting = state.tab == Tab.Today && !covered && !state.justPainted && !state.showingGuide && stage.paintings.singleOrNull()?.effect == Effect.None
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(resting, state.coin?.id, rail, state.tokens, wantNight, dna) {
        if (!resting || power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE) return@LaunchedEffect
        // Only while the app is in front: leaving it stops this too.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(1200)
            for (id in rail) {
                val coin = state.tokens.find { it.id == id }?.takeIf { it.id != state.coin?.id } ?: continue
                PaintedWorlds.paint(Picture.today(dna, coin, signed, state.seeker?.isGenesis == true, wantNight), screen.width, screen.height)
                delay(150)
            }
        }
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

    // One glass layer shared by every sheet (only one is open at a time), instead of a new one per sheet.
    val sheetBackdrop = rememberLayerBackdrop()
    var account by remember { mutableStateOf(false) }
    var clean by remember { mutableStateOf(false) }
    BackHandler(state.showingGuide || state.choosingToken || state.askingFreeze || state.frozen != null || account || clean || state.showingWorld || state.showingSettings || state.sharing || state.tab != Tab.Today) {
        when {
            state.sharing -> onCloseShare()
            state.showingSettings -> onCloseSettings()
            state.showingWorld -> onCloseWorld()
            state.choosingToken -> onCloseTokens()
            state.askingFreeze -> onCancelFreeze()
            state.frozen != null -> onCloseFrozen()
            state.showingGuide -> onStorySkip()
            account -> account = false
            clean -> clean = false
            else -> onTab(Tab.Today)
        }
    }
    // Whether the live wallpaper is already Unchart's, asked again each time the app comes back (from the picker, say).
    val context = LocalContext.current
    var wallpaperSet by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        wallpaperSet = android.app.WallpaperManager.getInstance(context).wallpaperInfo?.packageName == context.packageName
        onPauseOrDispose { }
    }
    val controls = !clean && !state.showingGuide && !state.justPainted
    // The land darkens softly, in its own color, under the tabs and (in Today and Days) under the words written on it.
    // A sheet covers them all, and its glass looks best over the painting as it is.
    val sheet = account || state.showingWorld || state.choosingToken || state.askingFreeze || state.frozen != null || state.walletHint != null || state.showingSettings || state.sharing
    val strip = animateFloatAsState(if (controls && !sheet) 1f else 0f, tween(350), label = "strip")
    val shade = animateFloatAsState(if (controls && !sheet && state.tab != Tab.You) 1f else 0f, tween(350), label = "shade")
    val land by animateColorAsState(
        lerp(Color((if (dark) said.picture.dna.palette.atNight() else said.picture.dna.palette).layers.last()), Ink, 0.62f), tween(400), label = "land")

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(stage, Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().drawBehind {
                    val words = shade.value
                    val tabs = strip.value
                    if (tabs > 0f) drawRect(Brush.verticalGradient(
                        0.52f to land.copy(alpha = 0f), 0.70f to land.copy(alpha = 0.58f * words), 0.84f to land.copy(alpha = 0.66f * maxOf(words, tabs * 0.5f)), 1f to land.copy(alpha = 0.86f * tabs)))
                },
            )
        }
        Rain(stage)
        Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null,
            onClickLabel = if (state.justPainted) "Skip" else if (clean) "Show controls" else "View wallpaper",
            enabled = !state.showingGuide) {
            when {
                state.justPainted -> stage.skip()
                state.tab == Tab.You -> onTab(Tab.Today)
                else -> clean = !clean
            }
        })
        Presence(if (controls) Unit else null) { _, shown ->
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp).heightIn(min = 48.dp).graphicsLayer { alpha = shown().coerceIn(0f, 1f) },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Unchart", Modifier.weight(1f), style = TextStyle(fontFamily = Fraunces, fontSize = 24.sp, color = fg))
                    if (!signed && state.tab == Tab.Today) GlassChip(if (state.busy) "Connecting…" else "Paint mine", backdrop, { if (!state.busy) account = true }, dark = dark)
                    if (state.tab == Tab.Today || (state.tab == Tab.Days && said.day != null)) {
                        LiquidButton(onShare, backdrop, Modifier.size(46.dp).semantics { contentDescription = "Share or save this world" }, dark = dark, height = 46.dp, tint = 0.30f,
                            onClickLabel = "Share or save this world") { ShareIcon(fg) }
                    }
                }
                Presence(if (state.tab == Tab.You) Unit else null) { _, progress ->
                    YouPage(state, said, signed, wallpaperSet, backdrop, { progress() * shown() }, Modifier.align(Alignment.BottomCenter).padding(top = 56.dp, bottom = 74.dp),
                        onPaint = { account = true }, onRegister = onAskFreeze, onWidget = onAddWidget, onSetWallpaper = onSetWallpaper, onTheme = onTheme,
                        onWorld = onShowWorld, onNextSample = onNextDemo, onSwitchWallet = onSwitchWallet, onAbout = onShowSettings, onSignOut = onSignOut)
                }
                Presence(if (state.tab == Tab.Today) Unit else null) { _, progress ->
                    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 74.dp).graphicsLayer(page { progress() * shown() })) {
                        TodayPage(state, said, backdrop, wallpaperSet, onHowItWorks, onSetWallpaper, onToken, onOpenTokens, onRefresh)
                    }
                }
                Presence(if (state.tab == Tab.Days) Unit else null) { _, progress ->
                    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 74.dp).graphicsLayer(page { progress() * shown() })) {
                        DaysPage(state, said, signed, backdrop, onDay, onAskFreeze, onPaint = { account = true })
                    }
                }
                Tabs(state.tab, dna, backdrop, Modifier.align(Alignment.BottomCenter).widthIn(max = 300.dp).fillMaxWidth().graphicsLayer(page(shown)), onTab)
            }
        }
        if (account && !signed) {
            WalletSheet(backdrop, onPaint = { account = false; onPaint() }, onClose = { account = false })
        }
        Presence(if (state.showingWorld) Unit else null) { _, progress ->
            WorldCard(state, dna, backdrop, sheetBackdrop, dark, fg, progress,
                onRegister = { onCloseWorld(); onAskFreeze() },
                onSetWallpaper = { onCloseWorld(); onSetWallpaper() },
                onClose = onCloseWorld)
        }
        if (state.showingGuide) {
            ExplainOverlay(state, said, backdrop = backdrop, onPreview = onPreview, onClose = onStorySkip)
        }
        Presence(if (state.choosingToken) Unit else null, onGone = { covered = false }) { _, progress ->
            TokenSheet(state, backdrop, sheetBackdrop, dark, fg, progress, onChoose = onChooseToken, onClose = onCloseTokens,
                onRetry = onOpenTokens, onSearch = onSearch, onChooseSearched = onChooseSearched, onAdd = onAddToken, onRemove = onRemoveToken, onMove = onMoveToken)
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
            SettingsSheet(state.theme, backdrop, sheetBackdrop, dark, progress, onTheme, onCloseSettings, withTheme = false)
        }
        Presence(if (state.sharing) Unit else null) { _, progress ->
            ShareSheet(state, said, signed, backdrop, sheetBackdrop, progress, onTell, onCloseShare)
        }
        Presence(state.message) { message, progress -> Notice(message, backdrop, dark, progress) { onTell(null) } }
        // Last, above everything: the signature becoming the seal and the world.
        if (introShown && state.signature != null) {
            SignatureIntro(state.signature, dna, wantNight) { stage.intro }
        }
    }
}

/** A page of words and glass: it rises a little and fades in, and leaves the same way. */
private fun page(progress: () -> Float): GraphicsLayerScope.() -> Unit = {
    val p = progress().coerceIn(0f, 1f)
    alpha = p
    translationY = (1f - p) * 18.dp.toPx()
}

/** Something the person should know, on a strip of glass at the top. It leaves on its own, or with a tap. */
@Composable
private fun Notice(message: String, backdrop: Backdrop, dark: Boolean, progress: () -> Float, onGone: () -> Unit) {
    LaunchedEffect(message) {
        delay(2500L + message.length * 55L)
        onGone()
    }
    Box(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 14.dp, vertical = 62.dp), contentAlignment = Alignment.TopCenter) {
        Text(
            message,
            Modifier.glassPanel(backdrop, dark, radius = 24.dp, tint = 0.66f, layerBlock = page(progress))
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clickable(role = Role.Button, onClickLabel = "Dismiss", onClick = onGone).padding(horizontal = 18.dp, vertical = 12.dp),
            style = TextStyle(fontFamily = Sans, fontSize = 15.sp, lineHeight = 20.sp, color = if (dark) Paper else Ink),
        )
    }
}

/** The scene the current state asks for. */
private fun sceneOf(state: UiState, dna: WorldDna, signed: Boolean, night: Boolean): Scene {
    val coin = state.coin
    val today = Picture.today(dna, coin, signed, genesis = state.seeker?.isGenesis == true, night = night, weather = state.preview?.let { MarketWeather.weather(it) })
    return state.day?.let { Scene(pictureOf(it, today), coin, day = it) } ?: Scene(today, coin, state.preview)
}
