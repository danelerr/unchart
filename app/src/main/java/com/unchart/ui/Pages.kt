package com.unchart.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.Tab
import com.unchart.UiState
import com.unchart.chain.Day
import com.unchart.market.MarketWeather
import com.unchart.market.TOKENS
import com.unchart.market.railOf
import com.unchart.world.Picture
import com.unchart.widget.Sticker
import com.unchart.world.Theme
import com.unchart.world.WorldDna
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Words written straight on the painting: chalk over the shaded land, with a soft shadow of their own. */
private fun onLand(size: Int, line: Int = size + 6, weight: FontWeight = FontWeight.Normal, display: Boolean = false) = TextStyle(
    fontFamily = if (display) Fraunces else Sans, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, color = Paper,
    shadow = Shadow(Color(0x8014121C), Offset(0f, 2f), 14f),
)

/** The app's three places, on glass. */
@Composable
internal fun Tabs(tab: Tab, dna: WorldDna, backdrop: Backdrop, modifier: Modifier = Modifier, onTab: (Tab) -> Unit) {
    val fg = Paper
    LiquidRail(
        count = Tab.entries.size, selected = tab.ordinal, onSelect = { onTab(Tab.entries[it]) }, backdrop = backdrop, dark = true,
        height = 62.dp, label = { Tab.entries[it].label }, modifier = modifier, itemRole = Role.Tab,
    ) { i ->
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            when (Tab.entries[i]) {
                Tab.Today -> TodayIcon(fg)
                Tab.Days -> DaysIcon(fg)
                // Your seal is your tab.
                Tab.You -> Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) { SealMark(dna, 20.dp, color = fg) }
            }
            Text(Tab.entries[i].label, style = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 14.sp,
                fontWeight = if (i == tab.ordinal) FontWeight.SemiBold else FontWeight.Medium, color = fg))
        }
    }
}

/**
 * Today: the world itself. What the weather is and why, in a line; the tokens to follow, one tap away.
 */
@Composable
internal fun ColumnScope.TodayPage(
    state: UiState,
    said: Scene,
    backdrop: Backdrop,
    wallpaperSet: Boolean,
    onWhy: () -> Unit,
    onSetWallpaper: () -> Unit,
    onToken: (String) -> Unit,
    onTokens: () -> Unit,
    onRefresh: () -> Unit,
) {
    val coin = said.coin
    // Over the shaded land the glass is dark and the words are chalk, by day too.
    val dark = true
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (coin != null) MarketWeather.mood(coin).label else if (state.refreshing) "Reading…" else "Offline", Modifier.weight(1f), style = onLand(42, 48, display = true))
        // Only until it's done: then the painting is left alone.
        if (!wallpaperSet) GlassChip("Set as wallpaper", backdrop, onSetWallpaper, dark = dark)
    }
    // Why the weather is this one: the sentence itself opens the answer, and the round glass at its end says so. Round
    // glass is always a tool (share, why, more tokens), and they share the same edge. When what is here is old, the
    // tool is the one to read the market again.
    val old = coin == null || state.offline || MarketWeather.isOld(coin)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).clickable(enabled = coin != null, role = Role.Button, onClickLabel = "Why am I seeing this?", onClick = onWhy).padding(start = 8.dp)) {
            Text(
                if (coin == null) when {
                    state.refreshing -> "The market sets the weather."
                    state.connected -> "The market sets the weather, and it can't be reached yet."
                    else -> "The market sets the weather. It comes by itself when you're back online."
                } else if (!state.past) MarketWeather.because(coin)
                else (if (state.connected) "Last read: " else "Offline. Last read: ") + MarketWeather.because(coin),
                style = onLand(16, 22),
            )
            Text("Powered by CoinGecko API" + coin?.let { " · " + MarketWeather.time(it) }.orEmpty(), Modifier.padding(vertical = 3.dp), style = onLand(12, 16))
        }
        Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
            val action = if (!old) "Why am I seeing this?" else if (state.refreshing) "Reading the market" else "Read the market again"
            LiquidButton(if (old) onRefresh else onWhy, backdrop, Modifier.size(46.dp).semantics { contentDescription = action }, dark = dark, height = 46.dp, tint = 0.36f, onClickLabel = action) {
                if (old) RefreshIcon(Paper, turning = state.refreshing)
                else Text("?", style = TextStyle(fontFamily = Fraunces, fontSize = 22.sp, lineHeight = 24.sp, color = Paper))
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = railOf(state.myTokens.map { it.id }, state.coin?.id)
        // As wide as what it holds: with one or two tokens it doesn't stretch across the screen.
        Box(Modifier.weight(1f)) {
            LiquidRail(
                count = shown.size, selected = shown.indexOf(state.coin?.id), onSelect = { i -> shown.getOrNull(i)?.let(onToken) }, backdrop = backdrop, dark = dark,
                height = 56.dp, label = { "Follow ${nameOf(shown[it], state)}" }, modifier = Modifier.widthIn(max = 64.dp * shown.size + 8.dp).fillMaxWidth(),
            ) { i ->
                val reading = state.tokens.find { it.id == shown[i] } ?: state.coin?.takeIf { it.id == shown[i] }
                CoinIcon(reading?.image, 28.dp, name = nameOf(shown[i], state), color = Paper)
            }
        }
        LiquidButton(onTokens, backdrop, Modifier.size(56.dp).semantics { contentDescription = "More tokens" }, dark = dark, height = 56.dp, tint = 0.36f,
            onClickLabel = "Search any token or edit your list") { PlusIcon(if (dark) Paper else Ink) }
    }
}

/**
 * Your days: the ones kept on Solana, as small windows onto the same world. Tap one and the whole world goes back to
 * its weather.
 */
@Composable
internal fun ColumnScope.DaysPage(state: UiState, said: Scene, signed: Boolean, backdrop: Backdrop, onDay: (Day) -> Unit, onKeep: () -> Unit, onPaint: () -> Unit, onRead: () -> Unit) {
    val dark = true
    if (!signed) {
        Text("Days worth keeping", Modifier.padding(horizontal = 8.dp), style = onLand(34, 40, display = true))
        Text("Sign your world first. Then you can keep a day on Solana, and your whole world goes back to it whenever you want.",
            Modifier.padding(horizontal = 8.dp).padding(top = 4.dp, bottom = 14.dp), style = onLand(16, 22))
        GlassButton("Paint mine", backdrop, onPaint, dark = dark)
        return
    }
    val day = said.day
    // Without the chain there is no telling whether there are days. The ones this phone has seen are always here.
    val unread = state.days.isEmpty() && (!state.connected || (state.daysUnread && !state.readingDays))
    Text(
        if (day != null) "${dateOf(day)}, ${day.mood.label.lowercase()}" else if (unread) "Can't reach Solana" else if (state.readingDays) "Reading your days…" else "No days yet",
        Modifier.padding(horizontal = 8.dp), style = onLand(36, 42, display = true),
    )
    Text(
        if (day != null) "${nameOf(day.coinId, state)} ${movedIn(day)} in 24 hours. It was at ${MarketWeather.price(day.price)}."
        else if (unread) if (state.connected) "The days you kept are safe there." else "You're offline. The days you kept are safe there, and they come by themselves when you're back."
        else if (state.readingDays) "They live on Solana, not on this phone."
        else "Keep today, and your world can come back to it from any phone.",
        Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = onLand(16, 22),
    )
    if (day == null && unread && state.connected) OnLandLink("Retry", "Read your days again", onRead)
    else Text(if (day != null) "Kept on Solana  ·  price from CoinGecko" else "", Modifier.padding(horizontal = 8.dp).padding(bottom = 12.dp), style = onLand(12, 16))
    val scroll = rememberScrollState()
    // The latest days are the ones at hand.
    LaunchedEffect(state.days.size, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(Modifier.fillMaxWidth().height(138.dp).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Bottom) {
        state.days.forEach { d ->
            val shown = d.index == state.day?.index
            val shape = RoundedCornerShape(18.dp)
            Box(
                Modifier.size(if (shown) 74.dp else 62.dp, if (shown) 136.dp else 116.dp).clip(shape)
                    .border(if (shown) 2.5.dp else 1.dp, Paper.copy(alpha = if (shown) 1f else 0.45f), shape)
                    .clickable(role = Role.Button, onClickLabel = "Go back to this day") { onDay(d) }
                    .semantics { contentDescription = "${dateOf(d)}, ${nameOf(d.coinId, state)} ${movedIn(d)}"; selected = shown },
                contentAlignment = Alignment.BottomCenter,
            ) {
                SmallPainting(pictureOf(d, said.picture), 148, 278, Modifier.matchParentSize())
                Text(dateOf(d), Modifier.padding(bottom = 8.dp), maxLines = 1, style = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, color = Paper, shadow = Shadow(Color(0xCC14121C), Offset(0f, 1f), 6f)))
            }
        }
        Column(
            Modifier.size(86.dp, 116.dp).glassPanel(backdrop, dark, radius = 18.dp)
                .clickable(enabled = !state.freezing, role = Role.Button, onClickLabel = "Keep today on Solana", onClick = onKeep).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            val fg = if (dark) Paper else Ink
            if (!state.freezing) PlusIcon(fg)
            Text(if (state.freezing) "Waiting for Solana…" else "Keep\ntoday", Modifier.padding(top = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, color = fg, textAlign = TextAlign.Center))
        }
    }
}

/**
 * You: your seal, where your world lives on this phone, and the settings. A list, because it is read, not played with.
 */
@Composable
internal fun YouPage(
    state: UiState,
    said: Scene,
    signed: Boolean,
    wallpaperSet: Boolean,
    backdrop: Backdrop,
    progress: () -> Float,
    modifier: Modifier,
    onPaint: () -> Unit,
    onRegister: () -> Unit,
    onSticker: () -> Unit,
    onWhy: () -> Unit,
    onSetWallpaper: () -> Unit,
    onTheme: (Theme) -> Unit,
    onWorld: () -> Unit,
    onNextSample: () -> Unit,
    onSwitchWallet: () -> Unit,
    onAbout: () -> Unit,
    onSignOut: () -> Unit,
) {
    val picture = said.picture
    val dark = picture.night
    val fg = if (dark) Paper else Ink
    val panel = rememberLayerBackdrop()
    GlassPanel(backdrop, dark, modifier.enteringSheet(progress).fillMaxWidth().swallowTaps(), tint = 0.56f, exported = panel) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 20.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SealMark(picture.dna, 54.dp, color = if (signed) Vermilion else fg.copy(alpha = 0.5f))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(if (signed) state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" }.orEmpty() else "A sample world",
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Fraunces, fontSize = 27.sp, lineHeight = 33.sp, color = fg))
                    Text(
                        if (!signed) "Not yours yet: your signature paints its own."
                        else if (state.registered) "✓ This world is yours, on Solana" else "Painted from your signature",
                        style = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 19.sp, color = fg.copy(alpha = 0.85f)),
                    )
                }
            }
            if (!signed) GlassButton(if (state.busy) "Connecting…" else "Paint mine", panel, onPaint, Modifier.padding(top = 16.dp), dark = dark, height = 52.dp, enabled = !state.busy)
            else if (!state.registered) {
                GlassButton(if (state.freezing) "Waiting for Solana…" else "Register my world", panel, onRegister, Modifier.padding(top = 16.dp), dark = dark, height = 52.dp, enabled = !state.freezing)
                Text("Proves on Solana that this world is yours. Free.", Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg.copy(alpha = 0.8f), textAlign = TextAlign.Center))
            }

            Text("On your phone", Modifier.padding(top = 18.dp, bottom = 8.dp), style = TextStyle(fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OnPhone("Token", "Make a token sticker for your home screen", fg, Modifier.weight(1f), onSticker) { TokenPreview(remember(picture.dna) { Sticker.of(picture.dna) }, said.coin, dark, 88.dp) }
                OnPhone("Why", "Add the Why widget to your home screen", fg, Modifier.weight(1.7f), onWhy) { WhyPreview(said.coin, dark) }
                OnPhone(if (wallpaperSet) "Wallpaper ✓" else "Wallpaper", "Set as wallpaper", fg, Modifier.weight(0.8f), onSetWallpaper) {
                    Box(Modifier.size(54.dp, 88.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, fg.copy(alpha = 0.4f), RoundedCornerShape(12.dp))) {
                        SmallPainting(picture, 162, 264, Modifier.matchParentSize())
                    }
                }
            }

            val dayAndNight = @Composable { Text("Day and night", style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = fg)) }
            // Side by side, or one under the other when the phone's letters are large.
            if (LocalDensity.current.fontScale <= 1.1f) Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { dayAndNight() }
                ThemeRail(state.theme, onTheme, panel, dark, Modifier.width(184.dp))
            } else Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                dayAndNight()
                ThemeRail(state.theme, onTheme, panel, dark, Modifier.fillMaxWidth(), height = 50.dp)
            }
            if (signed) {
                ListRow("What your signature painted", fg, onWorld)
                ListRow("Switch wallet", fg, onSwitchWallet)
            } else ListRow("See another sample world", fg, onNextSample)
            ListRow("About, privacy and licenses", fg, onAbout)
            if (signed) ListRow("Sign out", fg, onSignOut, leads = false)
        }
    }
}

@Composable
internal fun ThemeRail(theme: Theme, onTheme: (Theme) -> Unit, backdrop: Backdrop, dark: Boolean, modifier: Modifier = Modifier, height: Dp = 44.dp) {
    LiquidRail(Theme.entries.size, theme.ordinal, { onTheme(Theme.entries[it]) }, backdrop, dark, height, { Theme.entries[it].label }, modifier) { i ->
        Text(Theme.entries[i].label, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Sans, fontSize = 13.5.sp,
            fontWeight = if (i == theme.ordinal) FontWeight.SemiBold else FontWeight.Medium, color = if (dark) Paper else Ink))
    }
}

/** One way to have the world on the phone, shown as it looks. */
@Composable
private fun OnPhone(name: String, action: String, fg: Color, modifier: Modifier, onClick: () -> Unit, preview: @Composable () -> Unit) {
    Column(modifier.clickable(role = Role.Button, onClickLabel = action, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(88.dp), contentAlignment = Alignment.Center) { preview() }
        Text(name, Modifier.padding(vertical = 6.dp).wrapContentWidth(unbounded = true), maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = fg))
    }
}

@Composable
private fun ListRow(text: String, fg: Color, onClick: () -> Unit, leads: Boolean = true) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(fg.copy(alpha = 0.12f)))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = TextStyle(fontFamily = Sans, fontSize = 16.sp, color = fg))
            if (leads) Text("›", style = TextStyle(fontFamily = Sans, fontSize = 19.sp, color = fg.copy(alpha = 0.6f)))
        }
    }
}

/** A short word to tap, written on the painting like the rest of the sentence. */
@Composable
private fun OnLandLink(text: String, action: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 40.dp).clickable(role = Role.Button, onClickLabel = action, onClick = onClick).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, maxLines = 1, softWrap = false, style = onLand(16, 22, FontWeight.SemiBold).copy(textDecoration = TextDecoration.Underline))
    }
}

private val DayFormat = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
internal fun dateOf(day: Day): String = Instant.ofEpochMilli(day.at).atZone(ZoneId.systemDefault()).format(DayFormat)

/** "rose 2.4%", "fell 3.1%" or "barely moved (+0.7%)". */
internal fun movedIn(day: Day): String {
    val size = "%.1f%%".format(Locale.ENGLISH, kotlin.math.abs(day.change24h))
    val percent = if (kotlin.math.abs(day.change24h) >= 1) size else if (day.change24h < -0.05) "−$size" else if (day.change24h >= 0.05) "+$size" else size
    return when {
        day.change24h >= 1 -> "rose $percent"
        day.change24h <= -1 -> "fell $percent"
        else -> "barely moved ($percent)"
    }
}

/** A token's name: from the person's list or, for one kept long ago, from its CoinGecko id. */
internal fun nameOf(id: String, state: UiState): String =
    (state.myTokens + TOKENS).find { it.id == id }?.name ?: state.coin?.takeIf { it.id == id }?.symbol ?: id.replace('-', ' ').replaceFirstChar { it.uppercase() }

/** The same world on a kept day. The week of the token isn't kept on chain, so the far mountains are the world's own. */
internal fun pictureOf(day: Day, world: Picture): Picture = world.copy(weather = MarketWeather.weather(Picture.tenths(day.change24h)), week = null)

// The icons, drawn with the same line: a sun over a hill, two windows onto days, a plus, an arrow leaving a tray.

@Composable
private fun TodayIcon(color: Color) = Canvas(Modifier.size(22.dp)) {
    val w = size.width
    val line = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawCircle(color, w * 0.19f, Offset(w * 0.5f, w * 0.36f), style = line)
    drawPath(Path().apply {
        moveTo(w * 0.08f, w * 0.86f)
        cubicTo(w * 0.22f, w * 0.64f, w * 0.40f, w * 0.64f, w * 0.54f, w * 0.78f)
        cubicTo(w * 0.66f, w * 0.89f, w * 0.80f, w * 0.86f, w * 0.92f, w * 0.72f)
    }, color, style = line)
}

@Composable
private fun DaysIcon(color: Color) = Canvas(Modifier.size(22.dp)) {
    val w = size.width
    val line = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round)
    val r = androidx.compose.ui.geometry.CornerRadius(w * 0.08f)
    drawRoundRect(color, Offset(w * 0.12f, w * 0.26f), Size(w * 0.28f, w * 0.54f), r, style = line)
    drawRoundRect(color, Offset(w * 0.54f, w * 0.14f), Size(w * 0.34f, w * 0.72f), r, style = line)
}

@Composable
private fun PlusIcon(color: Color) = Canvas(Modifier.size(20.dp)) {
    val w = size.width
    drawLine(color, Offset(w * 0.5f, w * 0.12f), Offset(w * 0.5f, w * 0.88f), 1.8.dp.toPx(), StrokeCap.Round)
    drawLine(color, Offset(w * 0.12f, w * 0.5f), Offset(w * 0.88f, w * 0.5f), 1.8.dp.toPx(), StrokeCap.Round)
}

/** An arrow going round. It turns while the market is being read, and only then. */
@Composable
private fun RefreshIcon(color: Color, turning: Boolean) {
    val turn = if (turning) rememberInfiniteTransition(label = "reading").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "turn") else null
    Canvas(Modifier.size(20.dp).graphicsLayer { rotationZ = turn?.value ?: 0f }) {
        val w = size.width
        val line = Stroke(1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(Path().apply {
            arcTo(androidx.compose.ui.geometry.Rect(Offset(w * 0.5f, w * 0.5f), w * 0.37f), 20f, 295f, forceMoveTo = true)
            lineTo(w * 0.94f, w * 0.42f)
            moveTo(w * 0.94f, w * 0.16f); lineTo(w * 0.94f, w * 0.42f); lineTo(w * 0.68f, w * 0.42f)
        }, color, style = line)
    }
}

@Composable
internal fun ShareIcon(color: Color) = Canvas(Modifier.size(20.dp)) {
    val w = size.width
    val line = Stroke(1.7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    drawPath(Path().apply {
        moveTo(w * 0.5f, w * 0.64f); lineTo(w * 0.5f, w * 0.08f)
        moveTo(w * 0.30f, w * 0.26f); lineTo(w * 0.5f, w * 0.07f); lineTo(w * 0.70f, w * 0.26f)
        moveTo(w * 0.18f, w * 0.46f); lineTo(w * 0.18f, w * 0.90f); lineTo(w * 0.82f, w * 0.90f); lineTo(w * 0.82f, w * 0.46f)
    }, color, style = line)
}
