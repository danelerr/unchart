package com.unchart.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import com.unchart.BuildConfig
import com.unchart.world.Theme

/** The settings button: a small round drop of glass with two sliders drawn in it. */
@Composable
internal fun SettingsButton(backdrop: Backdrop, dark: Boolean, onClick: () -> Unit) {
    val ink = if (dark) Paper else Ink
    LiquidButton(onClick, backdrop, Modifier.size(44.dp).semantics { contentDescription = "Settings" }, dark = dark, height = 44.dp, tint = 0.30f, onClickLabel = "Open settings") {
        Canvas(Modifier.size(18.dp)) {
            val stroke = 1.6.dp.toPx()
            val w = size.width
            listOf(0.3f to 0.68f, 0.7f to 0.32f).forEach { (y, knob) ->
                drawLine(ink, Offset(0f, size.height * y), Offset(w, size.height * y), stroke, StrokeCap.Round)
                drawCircle(ink, 2.8.dp.toPx(), Offset(w * knob, size.height * y))
            }
        }
    }
}

/** The licenses Unchart ships under, with their texts (the files in the repository's licenses/ folder). */
private val Licenses = listOf(
    Triple("Backdrop, its shapes and catalog components", "Kyant0 · Apache License 2.0", "AndroidLiquidGlass-LICENSE.txt"),
    Triple("Seeker Connect, Mobile Wallet Adapter, web3-solana", "Solana Mobile · Apache License 2.0", "AndroidLiquidGlass-LICENSE.txt"),
    Triple("Reorderable", "Calvin Liang · Apache License 2.0", "AndroidLiquidGlass-LICENSE.txt"),
    Triple("Jetpack Compose, Glance, WorkManager, Kotlin", "Google, JetBrains · Apache License 2.0", "AndroidLiquidGlass-LICENSE.txt"),
    Triple("Fraunces", "Undercase Type · SIL Open Font License 1.1", "fraunces-OFL.txt"),
    Triple("Instrument Sans", "Instrument · SIL Open Font License 1.1", "instrumentsans-OFL.txt"),
    Triple("IBM Plex Mono", "IBM · SIL Open Font License 1.1", "ibmplexmono-OFL.txt"),
)

/**
 * Day or night for the paintings (only on the welcome screen: inside, it lives in You), and what Unchart is (version, author, its policies and the licenses of
 * what it is built with). A glass sheet like every other.
 */
@Composable
internal fun SettingsSheet(
    theme: Theme,
    backdrop: Backdrop,
    sheetBackdrop: com.kyant.backdrop.backdrops.LayerBackdrop,
    dark: Boolean,
    progress: () -> Float,
    onTheme: (Theme) -> Unit,
    onClose: () -> Unit,
    withTheme: Boolean = true,
) {
    val fg = if (dark) Paper else Ink
    val uri = LocalUriHandler.current
    var listing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<String?>(null) }
    GlassSheet(backdrop, dark, progress, closeLabel = "Close settings", onClose = onClose, sheetBackdrop = sheetBackdrop) { panel ->
        val license = reading
        if (license != null) {
            val text = LocalContext.current.let { context -> remember(license) { runCatching { context.assets.open(license).bufferedReader().use { it.readText() } }.getOrDefault("") } }
            Text("Licenses", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, color = fg))
            Text(text, Modifier.padding(top = 10.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, lineHeight = 15.sp, color = fg.copy(alpha = 0.85f)))
            Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) { GlassChip("Back", panel, { reading = null }, dark = dark) }
            return@GlassSheet
        }
        Text(if (withTheme) "Settings" else "About Unchart", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, color = fg))

        if (withTheme) {
            Section("Day and night", fg)
            ThemeRail(theme, onTheme, panel, dark, Modifier.fillMaxWidth(), height = 48.dp)
            Text(
                when (theme) {
                    Theme.System -> "Follows your phone: your world by day while it's light, under the moon in dark mode."
                    Theme.Day -> "Always by day, even when your phone is in dark mode."
                    Theme.Night -> "Always at night, under the moon. The market reads the same: bright moon up, clouded moon down."
                },
                Modifier.padding(top = 8.dp),
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp, color = fg.copy(alpha = 0.85f)),
            )
        }

        Section("About", fg)
        Fact("Version", BuildConfig.VERSION_NAME, fg)
        Fact("Created by", "Daniel Cueto", fg)
        Fact("Market data", "CoinGecko API ›", fg, Modifier.clickable(role = Role.Button, onClickLabel = "Open CoinGecko") { uri.openUri("https://www.coingecko.com/en/api") })
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip("Privacy", panel, { uri.openUri("https://unchart.parmelia.workers.dev/privacy") }, Modifier.weight(1f), dark = dark)
            GlassChip("Terms", panel, { uri.openUri("https://unchart.parmelia.workers.dev/terms") }, Modifier.weight(1f), dark = dark)
            GlassChip("Licenses", panel, { listing = !listing }, Modifier.weight(1f), dark = dark)
        }
        if (listing) {
            // The list of what Unchart is built with; tap one to read its license.
            Licenses.forEach { (what, by, file) ->
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Read the license") { reading = file }.padding(vertical = 8.dp)) {
                    Text(what, style = TextStyle(fontFamily = Sans, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = fg))
                    Text("$by ›", style = TextStyle(fontFamily = Sans, fontSize = 12.sp, color = fg.copy(alpha = 0.75f)))
                }
            }
        }
        Text("Unchart · Built for Seeker", Modifier.fillMaxWidth().padding(top = 16.dp), style = TextStyle(fontFamily = Fraunces, fontSize = 15.sp, color = fg.copy(alpha = 0.8f), textAlign = androidx.compose.ui.text.style.TextAlign.Center))
        Box(Modifier.fillMaxWidth().padding(top = 10.dp), contentAlignment = Alignment.Center) { GlassChip("Done", panel, onClose, dark = dark) }
    }
}

@Composable
private fun Section(title: String, fg: Color) {
    Text(title.uppercase(), Modifier.padding(top = 18.dp, bottom = 8.dp), style = TextStyle(fontFamily = PlexMono, fontSize = 11.sp, letterSpacing = 1.4.sp, color = fg.copy(alpha = 0.7f)))
}

@Composable
private fun Fact(label: String, value: String, fg: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = TextStyle(fontFamily = Sans, fontSize = 15.sp, color = fg.copy(alpha = 0.8f)))
        Text(value, style = TextStyle(fontFamily = Sans, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = fg))
    }
}
