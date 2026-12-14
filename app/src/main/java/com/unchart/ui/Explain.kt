package com.unchart.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import com.unchart.world.Mood
import com.unchart.UiState
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Develop
import com.unchart.world.Land
import com.unchart.world.Theme
import com.unchart.world.WorldDna
import com.unchart.world.sealCenter
import com.unchart.world.sealSize
import kotlin.math.roundToInt

/** The vermilion of the seal, the same as the shader's. */
val Vermilion = Color(0xFFC2332A)

private fun phase(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)
private fun smooth(x: Float) = x * x * (3f - 2f * x)

/**
 * Right after signing: the signature's 64 bytes appear as squares of ink (that is what a signature is: data only
 * this wallet can make), they turn into the wallet's seal, the seal flies to its place on the painting, and the
 * world is painted underneath. The squares are the brand's "pixels to pigment".
 */
@Composable
fun SignatureIntro(signature: ByteArray, dna: WorldDna, night: Boolean, progress: () -> Float) {
    val seal = remember(dna) { dna.seal }
    val paper = paperAt(night)
    val inkColor = if (night) Paper else Ink
    // Three captions: only moving from one to the next recomposes. Everything else reads the progress while drawing.
    val step by remember(progress) { derivedStateOf { progress().let { if (it < 0.36f) 0 else if (it < 0.62f) 1 else 2 } } }
    val caption = IntroCaptions[step]
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        Canvas(Modifier.fillMaxSize()) {
            val t = progress()
            // The sheet of paper slides in over whatever was on screen, and gives way once the seal is flying.
            drawRect(paper.copy(alpha = smooth(phase(t, 0f, 0.05f)) * (1f - smooth(phase(t, 0.62f, 0.9f)))))
            val grid = w * 0.62f
            val (sx, sy) = sealCenter(w, h)
            val endSide = sealSize(w) * 0.72f
            val fly = smooth(phase(t, 0.6f, 0.86f))
            val side = lerp(grid, endSide, fly)
            val cx = lerp(w / 2f, sx, fly)
            val cy = lerp(h * 0.42f, sy, fly)
            val cell = side / 8f
            val toSeal = smooth(phase(t, 0.36f, 0.6f))
            val fade = 1f - smooth(phase(t, 0.86f, 0.98f))
            for (i in 0 until 64) {
                val appear = smooth(phase(t, 0.02f + i / 64f * 0.26f, 0.08f + i / 64f * 0.26f))
                if (appear <= 0f) continue
                val byte = (signature.getOrElse(i) { 0 }.toInt() and 0xFF) / 255f
                val ink = lerp(0.12f + 0.78f * byte, if (seal[i]) 0.95f else 0.05f, toSeal)
                val color = lerp(inkColor, Vermilion, toSeal).copy(alpha = ink * appear * fade)
                val gap = cell * lerp(0.14f, 0.1f, toSeal)
                val x = cx - side / 2f + (i % 8) * cell
                val y = cy - side / 2f + (i / 8) * cell
                val grow = lerp(0.6f, 1f, appear)
                val s = (cell - gap) * grow
                drawRect(color, Offset(x + (cell - s) / 2f, y + (cell - s) / 2f), Size(s, s))
            }
            if (toSeal > 0f) {
                val frame = side * 1.12f
                drawRect(
                    Vermilion.copy(alpha = 0.9f * toSeal * fade),
                    Offset(cx - frame / 2f, cy - frame / 2f), Size(frame, frame),
                    style = Stroke(width = frame * 0.05f),
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().align(Alignment.TopCenter).offset { IntOffset(0, (h * 0.42f + w * 0.36f).roundToInt()) }
                .graphicsLayer { alpha = 1f - smooth(phase(progress(), 0.84f, 0.97f)) }
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(caption.first, style = TextStyle(fontFamily = Fraunces, fontSize = 32.sp, color = inkColor, textAlign = TextAlign.Center))
            Text(caption.second, Modifier.padding(top = 6.dp), style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = inkColor.copy(alpha = 0.8f), textAlign = TextAlign.Center))
            Text("Tap to skip", Modifier.padding(top = 18.dp), style = TextStyle(fontFamily = Sans, fontSize = 13.sp, color = inkColor.copy(alpha = 0.55f), textAlign = TextAlign.Center))
        }
    }
}

private val IntroCaptions = listOf(
    "Your signature" to "64 bytes only your wallet can make",
    "becomes your seal" to "stamped on everything Unchart paints for you",
    "and paints a world" to "no other wallet has this one",
)

/** The wallet's seal, drawn small for cards: a frame and the 8x8 squares. */
@Composable
fun SealMark(dna: WorldDna, size: Dp, modifier: Modifier = Modifier, color: Color = Vermilion) {
    val bits = dna.seal
    Canvas(modifier.size(size)) {
        val side = this.size.minDimension
        drawRect(color, style = Stroke(width = side * 0.07f))
        val inner = side * 0.72f
        val origin = (side - inner) / 2f
        val cell = inner / 8f
        for (i in 0 until 64) if (bits[i]) {
            drawRect(color, Offset(origin + (i % 8) * cell + cell * 0.07f, origin + (i / 8) * cell + cell * 0.07f), Size(cell * 0.86f, cell * 0.86f))
        }
    }
}

/** What the signature decided, in words. */
fun traits(dna: WorldDna): List<Pair<String, String>> {
    val tint = dna.tint.roundToInt()
    val land = when (dna.land) {
        Land.Valley -> listOfNotNull("A valley", "a lake".takeIf { dna.water }, "a forest".takeIf { dna.trees > 0.7f } ?: "firs".takeIf { dna.trees > 0.35f })
            .joinToString(", ").replaceFirstChar { it.uppercase() }
        Land.Coast -> "A coast by the sea" + when (dna.stacks) { 0 -> ""; 1 -> ", one rock at sea"; else -> ", ${dna.stacks} rocks at sea" }
        Land.Dunes -> "Dunes"
    }
    val peaks = dna.sharpness.take(2).average()
    val mountains = when {
        dna.land == Land.Dunes -> "Long, soft dunes"
        peaks > 0.72 -> "Jagged peaks"
        peaks > 0.55 -> "Ridges and peaks"
        else -> "Rolling hills"
    } + ", ${dna.layerCount} layers"
    val sun = when {
        dna.sunX < 0.4f -> "left"
        dna.sunX > 0.6f -> "right"
        else -> "in the middle"
    }
    val sky = (if (dna.streaks) "Long streaks of cloud" else "Soft clouds") + ", a ${if (dna.sunScale > 1.15f) "big" else if (dna.sunScale < 0.95f) "small" else ""} sun ${if (sun == "in the middle") sun else "on the $sun"}"
    val brush = listOf(
        if (dna.hand.grain > 0.6f) "grainy pigment" else "smooth pigment",
        if (dna.hand.wet > 0.6f) "wet edges" else "crisp edges",
        if (dna.hand.blooms > 0.6f) "many blooms" else if (dna.hand.blooms < 0.3f) "few blooms" else null,
    ).filterNotNull().joinToString(", ").replaceFirstChar { it.uppercase() }
    return listOf(
        "Colors" to "${dna.palette.name}, turned ${if (tint >= 0) "+" else "−"}${kotlin.math.abs(tint)}°",
        "Land" to land,
        "Mountains" to mountains,
        "Sky" to sky.replace("  ", " "),
        "Brush" to brush,
        "Seal" to "8×8, from your signature",
    )
}

/** The full swing of a day, in percent: past it the weather doesn't change any more (see MarketWeather). */
private const val SWING = 4f

/** From fog to sun, in the colors of the three moods. */
private val SwingTrack = Brush.horizontalGradient(listOf(Mood.Mist.sun, Mood.Clear.sun, Color(0xFFF28B52)))

/**
 * "Why am I seeing this?": first the reason in words, from today's CoinGecko numbers; then numbered marks on the
 * painting itself (the far ridge gets a dotted line that traces the token's last 7 days); then "what if" previews of
 * the same world on another day.
 */
@Composable
fun ExplainOverlay(
    state: UiState,
    /** What the landscape shows right now: the marks sit on it. */
    said: Scene,
    backdrop: Backdrop,
    onPreview: (Double?) -> Unit,
    onClose: () -> Unit,
) {
    val coin = said.coin
    val (dna, weather, week, _, sealed, night) = said.picture
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink.copy(alpha = 0.18f))) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val (sunX, sunY) = Develop.sunPixels(dna, weather, w, h)
        val ridge = week?.let { ridgePoints(dna, it, w, h) }
        val (sealX, sealY) = sealCenter(w, h)

        val markerR = with(density) { 13.dp.toPx() }
        // Numbered marks on the painting; what they mean is listed below, so labels never cover each other.
        val sunMark = Offset((sunX + w * 0.09f).coerceAtMost(w - markerR * 2), (sunY - w * 0.07f).coerceAtLeast(markerR * 4))
        val ridgeMark = ridge?.maxByOrNull { -it.y }?.let { Offset(it.x.coerceIn(markerR * 2, w - markerR * 2), it.y - markerR * 2.2f) }
        val sealMark = Offset(sealX - sealSize(w) / 2f - markerR * 1.8f, sealY)
        Canvas(Modifier.fillMaxSize()) {
            // Chalk at night, ink by day, so the marks show on any land.
            val line = (if (night) Paper else Ink).copy(alpha = 0.92f)
            // The week, traced on the ridge.
            ridge?.let { pts ->
                for (i in 0 until pts.size - 1) {
                    drawLine(line, pts[i], pts[i + 1], strokeWidth = 3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 9f)))
                }
                drawCircle(line, 5.dp.toPx(), pts.first())
                drawCircle(line, 6.dp.toPx(), pts.last())
            }
            drawCircle(line, 4.dp.toPx(), Offset(sunX, sunY), style = Stroke(2.dp.toPx()))
            drawLine(line, Offset(sunX, sunY), sunMark, strokeWidth = 1.5.dp.toPx())
            val marks = listOfNotNull(sunMark, ridgeMark, sealMark.takeIf { sealed })
            marks.forEach { drawCircle(Ink.copy(alpha = 0.9f), markerR, it); drawCircle(Paper, markerR, it, style = Stroke(1.5.dp.toPx())) }
        }
        fun at(x: Float, y: Float) = IntOffset(x.roundToInt(), y.roundToInt())
        val half = with(density) { 7.dp.toPx() }
        Text("1", Modifier.offset { at(sunMark.x - half * 0.6f, sunMark.y - half * 1.2f) }, style = markStyle)
        ridgeMark?.let { Text("2", Modifier.offset { at(it.x - half * 0.6f, it.y - half * 1.2f) }, style = markStyle) }
        if (sealed) Text("3", Modifier.offset { at(sealMark.x - half * 0.6f, sealMark.y - half * 1.2f) }, style = markStyle)
        ridge?.let { pts ->
            Text("7 days ago", Modifier.offset { at(pts.first().x + 8f, pts.first().y + 14f) }, style = labelStyle.copy(color = if (night) Paper else Ink))
            Text("now", Modifier.offset { at(pts.last().x - with(density) { 40.dp.toPx() }, pts.last().y + 14f) }, style = labelStyle.copy(color = if (night) Paper else Ink))
        }

        // A compact glass panel, never taller than 44% of the screen, so the sun, the dotted week and the seal it
        // explains stay in view above it. If large fonts need more room the words scroll; the way out always shows.
        val panel = rememberLayerBackdrop()
        GlassPanel(
            backdrop, dark = true,
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).heightIn(max = maxHeight * 0.44f),
            radius = 28.dp, tint = 0.74f, exported = panel,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(
                        coin?.let { MarketWeather.why(it, night) } ?: "A sample world. Follow a token and its market sets the weather.",
                        style = TextStyle(fontFamily = Fraunces, fontSize = 17.sp, lineHeight = 22.sp, color = Paper),
                    )
                    if (coin != null && state.past) Text(
                        "${if (state.connected) "The market can't be read right now" else "You're offline"}: this was the weather on ${MarketWeather.time(coin)}.",
                        Modifier.padding(top = 6.dp),
                        style = TextStyle(fontFamily = Sans, fontSize = 13.sp, lineHeight = 17.sp, color = Paper),
                    )
                    // What each number on the painting is, in one line: the sentence above already says what they mean.
                    Text(
                        listOfNotNull("1 Today", "2 The last 7 days".takeIf { ridge != null }, "3 Your wallet's seal".takeIf { sealed }).joinToString("   ·   "),
                        Modifier.padding(top = 8.dp),
                        style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Paper.copy(alpha = 0.85f)),
                    )
                    if (night) Text(
                        if (state.theme == Theme.Night) "It's night because you chose it in You." else "It's night because your phone is in dark mode.",
                        Modifier.padding(top = 2.dp),
                        style = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp, color = Paper.copy(alpha = 0.85f)),
                    )
                    if (coin != null) {
                        WhatIf(coin, state.preview, panel, onPreview)
                    }
                }
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
                    GlassChip(if (state.preview == null) "Got it" else "Back to today", panel, onClose, dark = true)
                }
            }
        }
    }
}

/**
 * The same world on another day: drag, and let go to see it. The number follows the finger; the world is painted once,
 * when the finger lifts. On its own so a moving finger recomposes this and not the panel around it.
 */
@Composable
private fun WhatIf(coin: Coin, preview: Double?, panel: Backdrop, onPreview: (Double?) -> Unit) {
    val real = coin.change24h.toFloat().coerceIn(-SWING, SWING)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shown = dragged ?: preview?.toFloat() ?: real
    val change = if (dragged == null && preview == null) coin.change24h else shown.toDouble()
    val percent = (if (change < -0.05) "−" else if (change >= 0.05) "+" else "") + "%.1f%%".format(java.util.Locale.ENGLISH, kotlin.math.abs(change))
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
        Text("What if ${coin.symbol} had moved…", Modifier.weight(1f).padding(bottom = 3.dp), style = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper))
        Text(percent, style = TextStyle(fontFamily = Fraunces, fontSize = 25.sp, lineHeight = 30.sp, color = Paper))
    }
    LiquidSlider(
        value = shown, range = -SWING..SWING,
        onChange = { dragged = it },
        onSettle = { dragged = null; onPreview((it * 10).roundToInt() / 10.0) },
        backdrop = panel, track = SwingTrack, description = "What if ${coin.symbol} had moved $percent in 24 hours",
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("−4% foggy", "flat", "+4% sunny").forEach { Text(it, style = TextStyle(fontFamily = Sans, fontSize = 12.sp, color = Paper.copy(alpha = 0.8f))) }
    }
    Text(
        if (dragged == null && preview == null) "That's its real day. Drag to see another one." else "It would be at ${MarketWeather.price(MarketWeather.priceIf(coin, change))}. A preview, not the real market.",
        Modifier.fillMaxWidth().padding(top = 8.dp),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontFamily = Sans, fontSize = 12.sp, lineHeight = 16.sp, color = Paper.copy(alpha = 0.9f), textAlign = TextAlign.Center),
    )
}

private val markStyle = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Paper)

private val labelStyle = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, color = Paper)

/**
 * Where the far ridge is drawn, as pixels: the same mapping as the shader's horizonRidge for each land, so the dotted
 * line sits on the painted mountains.
 */
fun ridgePoints(dna: WorldDna, week: List<Float>, width: Float, height: Float): List<Offset> {
    val r = dna.ridges[0]
    return week.indices.map { i ->
        var y = r.base + r.amplitude * 1.25f * ((week[i] - 0.5f) * 2f)
        y = when (dna.land) {
            Land.Valley -> y
            Land.Coast -> 0.47f + (y - 0.55f) * 0.55f
            Land.Dunes -> 0.53f + (y - 0.55f) * 0.75f
        }
        Offset((i + 0.5f) / week.size * width, (1f - y) * height)
    }
}
