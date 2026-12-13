package com.unchart.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.unchart.UiState
import com.unchart.market.MarketWeather
import com.unchart.share.ShareImage
import com.unchart.share.Story
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FullDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)

/** The story of what's on screen: today's reading, or a kept day's. */
private fun storyOf(state: UiState, said: Scene, signed: Boolean): Story? {
    val at = said.day?.at ?: said.coin?.updatedAt?.takeIf { it > 0 } ?: return null
    val name = if (signed) state.seeker?.domain ?: state.address?.let { "${it.take(4)}…${it.takeLast(4)}" } else null
    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(FullDate)
    val day = said.day
    return Story(
        title = day?.mood?.label ?: MarketWeather.mood(said.coin!!).label,
        because = if (day != null) "${nameOf(day.coinId, state)} ${movedIn(day)} in 24 hours" else MarketWeather.because(said.coin!!),
        signature = listOfNotNull(date, name).joinToString("  ·  "),
    )
}

/** Share the world on screen, or keep it in the gallery: with the story of its weather, or just the painting. */
@Composable
internal fun ShareSheet(
    state: UiState,
    said: Scene,
    signed: Boolean,
    backdrop: Backdrop,
    sheetBackdrop: LayerBackdrop,
    progress: () -> Float,
    onTell: (String) -> Unit,
    onClose: () -> Unit,
) {
    val dark = said.picture.night
    val fg = if (dark) Paper else Ink
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val story = remember(said) { storyOf(state, said, signed) }
    var choice by remember { mutableIntStateOf(if (story == null) 1 else 0) }
    val image by produceState<android.graphics.Bitmap?>(null, said.picture, story, choice) {
        value = ShareImage.render(context, said.picture, story.takeIf { choice == 0 })
    }
    GlassSheet(backdrop, dark, progress, "Close", onClose, sheetBackdrop = sheetBackdrop) { panel ->
        Text(if (said.day != null) "Share this day" else "Share today", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, lineHeight = 36.sp, color = fg))
        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.height(330.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(20.dp)).background(paperAt(dark))) {
                image?.let { Image(it.asImageBitmap(), contentDescription = "The image to share", modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            }
        }
        if (story != null) LiquidRail(2, choice, { choice = it }, panel, dark, 46.dp, { if (it == 0) "With its story" else "Only the painting" }, Modifier.fillMaxWidth()) { i ->
            Text(if (i == 0) "With its story" else "Only the painting", maxLines = 1,
                style = TextStyle(fontFamily = Sans, fontSize = 14.sp, fontWeight = if (i == choice) FontWeight.SemiBold else FontWeight.Medium, color = fg))
        }
        val ready = image
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Save", panel, {
                ready?.let { bitmap ->
                    scope.launch {
                        val name = "unchart-${System.currentTimeMillis() / 1000}"
                        val saved = runCatching { ShareImage.save(context, bitmap, name) }.isSuccess
                        onTell(if (saved) "Saved to your gallery, in the Unchart album." else "Couldn't save it. Check your phone's free space.")
                        if (saved) onClose()
                    }
                }
            }, Modifier.weight(1f), dark = dark, enabled = ready != null)
            GlassButton("Share", panel, {
                ready?.let { bitmap ->
                    scope.launch {
                        val words = story?.let { "${it.title}, because ${it.because}. My wallet's world on Unchart." } ?: "My wallet's world, painted by Unchart."
                        context.startActivity(ShareImage.shareIntent(context, bitmap, if (signed) words else words.replace("My wallet's", "A")))
                    }
                }
            }, Modifier.weight(1f), dark = dark, enabled = ready != null)
        }
    }
}
