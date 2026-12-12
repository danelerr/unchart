package com.unchart.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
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
import com.unchart.market.TOKENS
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.world.WorldDna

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
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(world, Weather.Clear, Modifier.fillMaxSize().blur(18.dp))
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Unchart", style = TextStyle(fontFamily = Serif, fontSize = 22.sp, color = Ink))
                Text("devnet", style = TextStyle(fontFamily = Mono, fontSize = 11.sp, color = Ink.copy(alpha = 0.7f)))
            }
            Spacer(Modifier.weight(1f))
            Text(
                "Sign to paint your world.",
                style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 38.sp, lineHeight = 43.sp, color = Ink),
            )
            Text(
                "Your wallet's signature becomes the seed of a landscape no one else has. The market sets its weather.",
                modifier = Modifier.padding(top = 14.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 24.sp, color = Ink.copy(alpha = 0.78f)),
            )
            Spacer(Modifier.size(36.dp))
            Text(
                "One signature, once. It moves no funds.",
                modifier = Modifier.padding(bottom = 10.dp),
                style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = Ink.copy(alpha = 0.8f)),
            )
            GlassButton(
                text = if (state.busy) "Waiting for your wallet…" else "Connect with Seeker",
                backdrop = backdrop,
                onClick = onPaint,
                enabled = !state.busy,
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onExplore),
                contentAlignment = Alignment.Center,
            ) {
                Text("or explore without a wallet", style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = Ink.copy(alpha = 0.8f)))
            }
            state.message?.let {
                Text(it, modifier = Modifier.padding(top = 4.dp), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = Ink))
            }
        }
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
    onAddWidget: () -> Unit,
    onStoryNext: () -> Unit,
    onStorySkip: () -> Unit,
    onHowItWorks: () -> Unit,
) {
    val dna = state.dna ?: return
    val backdrop = rememberLayerBackdrop()
    val dark = dna.palette.night
    val fg = if (dark) Paper else Ink

    // While the glass in the token sheet passes over a token, the world already shows that token's weather and week.
    var hovered by remember { mutableStateOf<Coin?>(null) }
    LaunchedEffect(state.choosingToken) { if (!state.choosingToken) hovered = null }
    val shownCoin = hovered ?: state.coin

    val liveMood = state.coin?.let(MarketWeather::mood) ?: Mood.Clear
    val target = state.preview?.let(Weather::of) ?: shownCoin?.let(MarketWeather::weather) ?: Weather.Clear
    val shown = animateWeather(target)
    val horizon = animateHorizon(shownCoin?.horizon)
    val panelBackdrop = rememberLayerBackdrop()

    // The reveal: your signature paints the world, first as squares of data, then washed into watercolor.
    val reveal = remember(dna) { Animatable(if (state.justPainted) 0f else 1f) }
    LaunchedEffect(dna) {
        if (reveal.value < 1f) reveal.animateTo(1f, tween(4200, easing = LinearEasing))
        onRevealDone() // also tells the first-run story if this phone hasn't seen it
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(dna, shown, Modifier.fillMaxSize(), reveal = reveal.value, genesis = state.seeker?.isGenesis == true && state.demoIndex == null, horizon = horizon)
        }
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Unchart", style = TextStyle(fontFamily = Serif, fontSize = 22.sp, color = fg))
                Box(
                    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Sign out", onClick = onSignOut),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" } ?: "Demo world",
                        style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.8f)),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (state.storyStep == null && state.demoIndex == null && state.seeker?.domain != null) {
                // The painter signs the painting.
                Text(
                    state.seeker.domain,
                    modifier = Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 10.dp),
                    style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 18.sp, color = fg.copy(alpha = 0.8f)),
                )
            }
            Presence(if (state.storyStep == null && reveal.value >= 1f) Unit else null) { _, progress ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .glassPanel(backdrop, dark, exported = panelBackdrop, layerBlock = sheetLayer(progress))
                        .swallowTaps()
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                ) {
                    Text(skyName(liveMood), style = TextStyle(fontFamily = Serif, fontSize = 34.sp, color = fg))
                    Text(
                        state.coin?.let(::todayLine) ?: "Reading the market…",
                        modifier = Modifier.padding(top = 2.dp),
                        style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = fg.copy(alpha = 0.9f)),
                    )
                    Text(
                        "↓ fog   → clear   ↑ sun",
                        modifier = Modifier.padding(top = 6.dp),
                        style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.72f)),
                    )
                    state.coin?.takeIf { it.horizon.size == 56 }?.let { coin ->
                        Text(
                            "The far mountains are ${coin.symbol}'s last 7 days (${MarketWeather.change7d(coin)}).",
                            modifier = Modifier.padding(top = 4.dp),
                            style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg.copy(alpha = 0.8f)),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Following", style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = fg.copy(alpha = 0.75f)))
                        Spacer(Modifier.weight(1f))
                        LiquidButton(onClick = onOpenTokens, backdrop = panelBackdrop, dark = dark, height = 44.dp, tint = 0.22f, onClickLabel = "Choose the token") {
                            CoinIcon(state.coin?.image, 20.dp)
                            Text(state.coin?.symbol ?: "SOL", style = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = fg))
                            Text("›", style = TextStyle(fontFamily = Sans, fontSize = 17.sp, color = fg.copy(alpha = 0.7f)))
                        }
                    }
                    GlassButton(
                        text = "Set as wallpaper",
                        backdrop = panelBackdrop,
                        onClick = onSetWallpaper,
                        modifier = Modifier.padding(top = 4.dp),
                        height = 54.dp,
                        dark = dark,
                    )
                    if (state.address != null && state.demoIndex == null) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            TextAction(if (state.freezing) "Freezing on Solana…" else "Freeze this moment on Solana", fg, onAskFreeze)
                        }
                    }
                    state.message?.let {
                        Text(it, modifier = Modifier.padding(top = 8.dp), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg))
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        if (state.demoIndex != null) TextAction("Another world", fg, onNextDemo)
                        TextAction("Add widget", fg, onAddWidget)
                        TextAction("How it works", fg, onHowItWorks)
                    }
                    Text(
                        "Market data by CoinGecko",
                        modifier = Modifier.padding(top = 2.dp).align(Alignment.CenterHorizontally),
                        style = TextStyle(fontFamily = Mono, fontSize = 10.sp, color = fg.copy(alpha = 0.7f)),
                    )
                }
            }
        }
        state.storyStep?.let { step ->
            StoryOverlay(step, state, liveMood, fg, backdrop, dark, onStoryNext, onStorySkip, onSetWallpaper)
        }
        Presence(if (state.choosingToken) Unit else null) { _, progress ->
            TokenSheet(state, backdrop, dark, fg, progress, onHover = { hovered = it }, onChoose = onChooseToken, onClose = onCloseTokens)
        }
        Presence(if (state.askingFreeze) Unit else null) { _, progress ->
            FreezeSheet(state, backdrop, dark, fg, progress, onFreeze, onCancelFreeze)
        }
        Presence(state.frozen) { frozen, progress ->
            FrozenCard(frozen, state.seeker?.domain, backdrop, dark, fg, progress, onOpenUrl = { onOpenUrl(frozen.explorerUrl) }, onClose = onCloseFrozen)
        }
    }
}

private fun skyName(mood: Mood) = mood.label

private fun todayLine(coin: Coin): String {
    val pct = "%.1f".format(kotlin.math.abs(coin.change24h))
    return when {
        coin.change24h >= 0.05 -> "${coin.symbol} is up $pct% today."
        coin.change24h <= -0.05 -> "${coin.symbol} is down $pct% today."
        else -> "${coin.symbol} is flat today."
    }
}

/**
 * The first time a world is painted, it explains itself in four short lines over the painting.
 * Step 2 plays the weather live: mist, then bloom, then back to today.
 */
@Composable
private fun StoryOverlay(
    step: Int,
    state: UiState,
    liveMood: Mood,
    fg: androidx.compose.ui.graphics.Color,
    backdrop: com.kyant.backdrop.Backdrop,
    dark: Boolean,
    onNext: () -> Unit,
    onSkip: () -> Unit,
    onSetWallpaper: () -> Unit,
) {
    val demo = state.demoIndex != null
    val symbol = state.coin?.symbol ?: "SOL"
    val (title, body) = when (step) {
        0 -> if (demo) "This is a world." to "Connect your wallet and your signature paints one that only you have."
        else "This is your world." to "Your wallet's signature painted it. No one else has this one."
        1 -> (state.coin?.let(::todayLine) ?: "Today's market is loading.") to when (liveMood) {
            Mood.Mist -> "So your world is foggy, and the sun is setting."
            Mood.Clear -> "So your sky is clear."
            Mood.Bloom -> "So the sun is out."
        }
        2 -> "The market sets the weather." to ("When $symbol falls, fog rolls in. When it rises, the sun comes out." +
            if (state.coin?.horizon?.size == 56) " And the farthest mountains are $symbol's last 7 days." else "")
        else -> "Keep it on your home screen." to "Every time you unlock, you'll see how the market moved. No chart needed."
    }
    // Subtitles over the dark ground, so the sky and the sun stay clean.
    val light = Paper
    Box(
        Modifier
            .fillMaxSize()
            .clickable(onClickLabel = "Continue", onClick = { if (step < 3) onNext() }),
    ) {
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.5f)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent, Ink.copy(alpha = 0.55f)))),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(start = 28.dp, end = 28.dp, bottom = 20.dp),
        ) {
            Text(title, style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 36.sp, lineHeight = 40.sp, color = light))
            Text(body, modifier = Modifier.padding(top = 10.dp), style = TextStyle(fontFamily = Sans, fontSize = 18.sp, lineHeight = 26.sp, color = light.copy(alpha = 0.92f)))
            if (step == 2) {
                Text(
                    when (state.preview) { Mood.Mist -> "↓ a falling day: foggy"; Mood.Bloom -> "↑ a rising day: sunny"; else -> "today" },
                    modifier = Modifier.padding(top = 12.dp),
                    style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = light.copy(alpha = 0.85f)),
                )
            }
            Spacer(Modifier.size(22.dp))
            if (step == 3) {
                GlassButton(text = "Set as wallpaper", backdrop = backdrop, onClick = { onSkip(); onSetWallpaper() }, height = 56.dp, dark = true)
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextAction("Later", light, onSkip) }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextAction("Skip", light, onSkip)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(4) { i -> Box(Modifier.size(if (i == step) 9.dp else 6.dp).background(light.copy(alpha = if (i == step) 0.95f else 0.4f), CircleShape)) }
                    }
                    Text("Tap to continue", modifier = Modifier.padding(end = 4.dp), style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = light.copy(alpha = 0.85f)))
                }
            }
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
    content: @Composable ColumnScope.(sheetBackdrop: Backdrop) -> Unit,
) {
    val sheetBackdrop = rememberLayerBackdrop()
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.14f))
            .clickable(interactionSource = null, indication = null, onClickLabel = closeLabel, onClick = onClose),
    )
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .glassPanel(backdrop, dark, tint = 0.3f, exported = sheetBackdrop, layerBlock = sheetLayer(progress))
                .swallowTaps()
                .padding(horizontal = horizontalPadding, vertical = 22.dp),
        ) {
            content(sheetBackdrop)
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
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onFreeze: () -> Unit,
    onCancel: () -> Unit,
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Not now", onClose = onCancel) { sheetBackdrop ->
            Text("Freeze this moment", style = TextStyle(fontFamily = Serif, fontSize = 30.sp, color = fg))
            Text(
                "Keeps today's sky on Solana for good: ${state.coin?.let(::todayLine)?.removeSuffix(".") ?: "the market"}, " +
                    "and your world's weather at this minute. Anyone can check it is yours.",
                modifier = Modifier.padding(top = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp, color = fg.copy(alpha = 0.9f)),
            )
            Text(
                "Free · Unchart pays the network fee · devnet",
                modifier = Modifier.padding(top = 10.dp),
                style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.78f)),
            )
            GlassButton(text = "Freeze it", backdrop = sheetBackdrop, onClick = onFreeze, modifier = Modifier.padding(top = 16.dp), height = 54.dp, dark = dark)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextAction("Not now", fg, onCancel) }
    }
}

/** After a freeze: the moment is on Solana, with the transaction to prove it. */
@Composable
private fun FrozenCard(
    frozen: com.unchart.chain.Frozen,
    domain: String?,
    backdrop: Backdrop,
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onOpenUrl: () -> Unit,
    onClose: () -> Unit,
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Back to your world", onClose = onClose) { sheetBackdrop ->
            Text("Frozen.", style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 46.sp, color = fg))
            Text(
                if (domain != null) "This moment is now on Solana, signed by $domain." else "This moment is now on Solana, proven by your signature.",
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
            GlassButton(
                text = "View on Solana Explorer",
                backdrop = sheetBackdrop,
                onClick = onOpenUrl,
                modifier = Modifier.padding(top = 16.dp),
                height = 54.dp,
                dark = dark,
            )
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextAction("Back to your world", fg, onClose) }
    }
}

/** Glass sheet: whose market paints your weather. */
@Composable
private fun TokenSheet(
    state: UiState,
    backdrop: Backdrop,
    dark: Boolean,
    fg: Color,
    progress: () -> Float,
    onHover: (Coin?) -> Unit,
    onChoose: (Coin) -> Unit,
    onClose: () -> Unit,
) {
    GlassSheet(backdrop, dark, progress, closeLabel = "Close", onClose = onClose, horizontalPadding = 10.dp) { sheetBackdrop ->
        Column(Modifier.padding(horizontal = 14.dp)) {
            Text("Whose weather?", style = TextStyle(fontFamily = Serif, fontSize = 28.sp, color = fg))
            Text(
                "Slide the glass over a token and your world takes its weather. Its day sets the sky; its week draws the far mountains.",
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = fg.copy(alpha = 0.8f)),
            )
            if (state.tokens.isEmpty()) {
                Text("Reading the market…", modifier = Modifier.padding(vertical = 16.dp), style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg))
            }
        }
        LiquidTokenList(
            tokens = state.tokens,
            selectedId = state.coin?.id,
            sheetBackdrop = sheetBackdrop,
            dark = dark,
            fg = fg,
            onHover = onHover,
            onChoose = onChoose,
        )
        Text(
            "Market data by CoinGecko",
            modifier = Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally),
            style = TextStyle(fontFamily = Mono, fontSize = 10.sp, color = fg.copy(alpha = 0.7f)),
        )
    }
}

/** The far ridge flows from one token's week to another's instead of jumping. */
@Composable
private fun animateHorizon(target: FloatArray?): FloatArray? {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target?.contentHashCode()) {
        if (target.contentEquals(to)) return@LaunchedEffect
        from = lerpHorizon(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1100, easing = FastOutSlowInEasing))
    }
    return lerpHorizon(from, to, progress.value)
}

private fun lerpHorizon(a: FloatArray?, b: FloatArray?, t: Float): FloatArray? {
    if (a == null || b == null || a.size != b.size || t >= 1f) return b
    return FloatArray(b.size) { i -> a[i] + (b[i] - a[i]) * t }
}

/** Moves smoothly from whatever weather is on screen to a new target. */
@Composable
private fun animateWeather(target: Weather): Weather {
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target == to) return@LaunchedEffect
        from = Weather.lerp(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1600, easing = FastOutSlowInEasing))
    }
    return Weather.lerp(from, to, progress.value)
}

@Composable
private fun TextAction(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = color.copy(alpha = 0.85f)))
    }
}
