package com.unchart.ui

import android.graphics.ImageDecoder
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.nio.ByteBuffer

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

/** A coin's icon as CoinGecko serves it. */
@Composable
fun CoinIcon(url: String?, size: Dp = 22.dp) {
    key(url) {
        val bitmap by produceState(initialValue = url?.let { icons.get(it) }, url) {
            if (url == null || value != null) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = URL(url).openConnection().apply { connectTimeout = 4000; readTimeout = 4000 }.getInputStream().use { it.readBytes() }
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                        val side = maxOf(info.size.width, info.size.height)
                        if (side > ICON_PX) decoder.setTargetSize(info.size.width * ICON_PX / side, info.size.height * ICON_PX / side)
                    }.asImageBitmap()
                }.getOrNull()
            }?.also { icons.put(url, it) }
        }
        bitmap?.let { Image(it, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape)) }
    }
}
