package com.unchart.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private val icons = ConcurrentHashMap<String, ImageBitmap>()

/** A coin's icon as CoinGecko serves it. Six small images, so a tiny in-memory cache is enough. */
@Composable
fun CoinIcon(url: String?, size: Dp = 22.dp) {
    key(url) {
        val bitmap by produceState(initialValue = url?.let { icons[it] }, url) {
            if (url == null || value != null) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching { URL(url).openConnection().apply { connectTimeout = 4000; readTimeout = 4000 }.getInputStream().use { BitmapFactory.decodeStream(it) }?.asImageBitmap() }.getOrNull()
            }?.also { icons[url] = it }
        }
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape)) }
    }
}
