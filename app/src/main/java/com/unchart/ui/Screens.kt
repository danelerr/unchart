package com.unchart.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.unchart.market.TOKENS
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val Serif = Fraunces
private val Mono = PlexMono

/** Seven days of market in twelve seconds, about 70 ms an hour. */
private const val REPLAY_MS = 12_000
private val ReplayHour = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH).withZone(ZoneId.systemDefault())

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
            state.address?.let {
                Text(
                    "Connected as ${it.take(4)}…${it.takeLast(4)}",
                    modifier = Modifier.padding(bottom = 10.dp),
                    style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = Ink.copy(alpha = 0.8f)),
                )
            }
            GlassButton(
                text = when {
                    state.busy -> "Waiting for your wallet…"
                    state.address == null -> "Connect with Seeker"
                    else -> "Sign to paint my world"
                },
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
    onPreview: (Mood) -> Unit,
    onReplay: () -> Unit,
    onReplayDone: () -> Unit,
    onNextDemo: () -> Unit,
    onSetWallpaper: () -> Unit,
    onSignOut: () -> Unit,
    onRevealDone: () -> Unit,
    onOpenTokens: () -> Unit,
    onChooseToken: (Coin) -> Unit,
    onCloseTokens: () -> Unit,
    onFreeze: () -> Unit,
    onCloseFrozen: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onAddWidget: () -> Unit,
) {
    val dna = state.dna ?: return
    val backdrop = rememberLayerBackdrop()
    val dark = dna.palette.night
    val fg = if (dark) Paper else Ink

    // The replay walks the last seven days hour by hour, blending each hour's weather into the next.
    val week = state.week
    val weekWeather = remember(week) { week?.map(MarketWeather::weather) }
    val replay = remember(week) { Animatable(0f) }
    LaunchedEffect(week) {
        if (week != null) {
            replay.animateTo(1f, tween(REPLAY_MS, easing = LinearEasing))
            onReplayDone()
        }
    }
    val position = replay.value * ((week?.size ?: 1) - 1)
    val hour = week?.getOrNull(position.toInt())
    val replayed = weekWeather?.let { w ->
        Weather.lerp(w[position.toInt()], w[minOf(position.toInt() + 1, w.lastIndex)], position % 1f)
    }

    val liveMood = state.coin?.let(MarketWeather::mood) ?: Mood.Clear
    val shownMood = hour?.let(MarketWeather::mood) ?: state.preview ?: liveMood
    val target = state.preview?.let(Weather::of) ?: state.coin?.let(MarketWeather::weather) ?: Weather.Clear
    val animated = animateWeather(target)
    val shown = replayed ?: animated

    // The reveal: your signature paints the world on blank paper, sky first, the sun last.
    val reveal = remember(dna) { Animatable(if (state.justPainted) 0f else 1f) }
    LaunchedEffect(dna) {
        if (reveal.value < 1f) {
            reveal.animateTo(1f, tween(4200, easing = LinearEasing))
            onRevealDone()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            WorldCanvas(dna, shown, Modifier.fillMaxSize(), reveal = reveal.value, genesis = state.seeker?.isGenesis == true && state.demoIndex == null)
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
                    Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onSignOut),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" } ?: "Demo world",
                        style = TextStyle(fontFamily = Mono, fontSize = 12.sp, color = fg.copy(alpha = 0.8f)),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (state.demoIndex == null && state.seeker?.domain != null) {
                // The painter signs the painting.
                Text(
                    state.seeker.domain,
                    modifier = Modifier.align(Alignment.End).padding(end = 12.dp, bottom = 10.dp),
                    style = TextStyle(fontFamily = Serif, fontWeight = FontWeight.Light, fontSize = 18.sp, color = fg.copy(alpha = 0.8f)),
                )
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .glass(backdrop, radius = 30.dp, dark = dark)
                    .padding(horizontal = 22.dp, vertical = 20.dp),
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(shownMood.label, style = TextStyle(fontFamily = Serif, fontSize = 34.sp, color = fg))
                    Spacer(Modifier.weight(1f))
                    Text(
                        state.seeker?.genesisNumber?.takeIf { state.demoIndex == null }?.let { "Genesis #$it · seed ${dna.seedHex.take(8)}" } ?: "seed ${dna.seedHex.take(8)}",
                        modifier = Modifier.padding(bottom = 6.dp),
                        style = TextStyle(fontFamily = Mono, fontSize = 11.sp, color = fg.copy(alpha = 0.75f)),
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clickable(role = Role.Button, onClickLabel = "Choose the token", onClick = onOpenTokens),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            hour != null -> "${ReplayHour.format(Instant.ofEpochMilli(hour.fetchedAt))} · ${MarketWeather.line(hour)}"
                            state.preview != null -> "Preview · tap it again to go back to live"
                            state.coin != null -> MarketWeather.line(state.coin)
                            else -> "Reading the market…"
                        },
                        style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg.copy(alpha = 0.85f)),
                    )
                    Spacer(Modifier.weight(1f))
                    Text("Token ›", style = TextStyle(fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg))
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Mood.entries.forEach { mood -> MoodChoice(mood, selected = mood == shownMood, color = fg, onClick = { onPreview(mood) }) }
                }
                if (state.coin != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clickable(role = Role.Button, onClick = onReplay),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            if (week != null) "Back to now" else "Replay the last 7 days ›",
                            style = TextStyle(fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton(
                        text = "Set as wallpaper",
                        backdrop = backdrop,
                        onClick = onSetWallpaper,
                        modifier = Modifier.weight(1f),
                        height = 54.dp,
                        dark = dark,
                    )
                    if (state.address != null && state.demoIndex == null) {
                        GlassButton(
                            text = if (state.freezing) "Freezing…" else "Freeze moment",
                            backdrop = backdrop,
                            onClick = onFreeze,
                            modifier = Modifier.weight(1f),
                            enabled = !state.freezing && state.coin != null,
                            height = 54.dp,
                            dark = dark,
                        )
                    }
                }
                state.message?.let {
                    Text(it, modifier = Modifier.padding(top = 8.dp), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (state.demoIndex != null) {
                        TextAction("Another world", fg, onNextDemo)
                    }
                    TextAction("Add widget", fg, onAddWidget)
                }
                Text(
                    "Market data by CoinGecko",
                    modifier = Modifier.padding(top = 6.dp).align(Alignment.CenterHorizontally),
                    style = TextStyle(fontFamily = Mono, fontSize = 10.sp, color = fg.copy(alpha = 0.7f)),
                )
            }
        }
        if (state.choosingToken) {
            TokenSheet(state, backdrop, dark, fg, onChooseToken, onCloseTokens)
        }
        state.frozen?.let { frozen ->
            FrozenCard(frozen, state.seeker?.domain, backdrop, dark, fg, onOpenUrl = { onOpenUrl(frozen.explorerUrl) }, onClose = onCloseFrozen)
        }
    }
}

/** After a freeze: the moment is on Solana, with the transaction to prove it. */
@Composable
private fun FrozenCard(
    frozen: com.unchart.chain.Frozen,
    domain: String?,
    backdrop: com.kyant.backdrop.Backdrop,
    dark: Boolean,
    fg: androidx.compose.ui.graphics.Color,
    onOpenUrl: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .clickable(onClickLabel = "Back to your world", onClick = onClose)
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.10f)),
    )
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(backdrop, radius = 30.dp, tint = 0.3f, dark = dark)
                .padding(horizontal = 22.dp, vertical = 22.dp),
        ) {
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
                backdrop = backdrop,
                onClick = onOpenUrl,
                modifier = Modifier.padding(top = 16.dp),
                height = 54.dp,
                dark = dark,
            )
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text("Back to your world", style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = fg.copy(alpha = 0.85f)))
            }
        }
    }
}

/** Glass sheet: whose market paints your weather. */
@Composable
private fun TokenSheet(
    state: UiState,
    backdrop: com.kyant.backdrop.Backdrop,
    dark: Boolean,
    fg: androidx.compose.ui.graphics.Color,
    onChoose: (Coin) -> Unit,
    onClose: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .clickable(onClickLabel = "Close", onClick = onClose)
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.12f)),
    )
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(12.dp), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .glass(backdrop, radius = 30.dp, tint = 0.3f, dark = dark)
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            Text("Whose weather?", style = TextStyle(fontFamily = Serif, fontSize = 28.sp, color = fg))
            Text(
                "Pick the token whose market paints your world.",
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, color = fg.copy(alpha = 0.8f)),
            )
            if (state.tokens.isEmpty()) {
                Text("Reading the market…", modifier = Modifier.padding(vertical = 16.dp), style = TextStyle(fontFamily = Mono, fontSize = 13.sp, color = fg))
            }
            state.tokens.forEach { coin ->
                val selected = coin.id == state.coin?.id
                val name = TOKENS.find { it.id == coin.id }?.name ?: coin.symbol
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(role = Role.RadioButton, onClick = { onChoose(coin) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).background(MarketWeather.mood(coin).sun, CircleShape))
                    Text(
                        coin.symbol,
                        modifier = Modifier.padding(start = 12.dp).width(64.dp),
                        style = TextStyle(fontFamily = Mono, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = fg),
                    )
                    Text(name, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.75f)))
                    Spacer(Modifier.weight(1f))
                    Text(MarketWeather.change(coin), style = TextStyle(fontFamily = Mono, fontSize = 14.sp, color = fg))
                    Text(
                        MarketWeather.mood(coin).label,
                        modifier = Modifier.padding(start = 10.dp).width(48.dp),
                        style = TextStyle(fontFamily = Sans, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, color = fg.copy(alpha = 0.8f)),
                    )
                }
            }
            Text(
                "Market data by CoinGecko",
                modifier = Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally),
                style = TextStyle(fontFamily = Mono, fontSize = 10.sp, color = fg.copy(alpha = 0.7f)),
            )
        }
    }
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

@Composable
private fun MoodChoice(mood: Mood, selected: Boolean, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A thin ring keeps the grey Mist dot visible on light glass.
        Box(Modifier.size(11.dp).background(mood.sun, CircleShape).border(1.dp, color.copy(alpha = 0.35f), CircleShape))
        Text(
            mood.label,
            modifier = Modifier.padding(start = 8.dp),
            style = TextStyle(
                fontFamily = Sans,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = color.copy(alpha = if (selected) 1f else 0.6f),
            ),
        )
    }
}
