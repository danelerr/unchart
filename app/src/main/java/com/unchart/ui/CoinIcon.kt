package com.unchart.ui

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unchart.market.CoinImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Icons are drawn at 24dp at most: 96px covers the densest screens. */
private const val ICON_PX = 96

/**
 * Search reaches any of CoinGecko's tokens, so the icons a session sees are open-ended: they are decoded at the size
 * they are drawn and kept in a cache bounded by memory (2 MB, about 50 icons).
 * https://developer.android.com/topic/performance/graphics/cache-bitmap ·
 * https://developer.android.com/reference/android/graphics/ImageDecoder#setTargetSize(int,%20int)
 */
private val icons = object : LruCache<String, ImageBitmap>(2 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

/** Whether the phone reaches the internet: an icon that couldn't be read is asked for again when it does. */
internal val LocalConnected = staticCompositionLocalOf { true }

/** A coin's icon as CoinGecko serves it. [name] lends its first letter until the icon arrives. */
@Composable
fun CoinIcon(url: String?, size: Dp = 22.dp, name: String? = null, color: Color = Color.Unspecified) {
    val context = LocalContext.current.applicationContext
    val connected = LocalConnected.current
    key(url) {
        val bitmap by produceState(initialValue = url?.let { icons.get(it) }, url, connected) {
            if (url == null || value != null) return@produceState
            value = withContext(Dispatchers.IO) { runCatching { CoinImages.load(context, url, ICON_PX).asImageBitmap() }.getOrNull() }?.also { icons.put(url, it) }
        }
        // It keeps its place while it loads, so nothing next to it moves.
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            val icon = bitmap
            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.matchParentSize().clip(CircleShape))
            else if (name != null) Text(name.take(1).uppercase(), style = TextStyle(fontFamily = Fraunces, fontSize = 20.sp, color = color))
        }
    }
}
