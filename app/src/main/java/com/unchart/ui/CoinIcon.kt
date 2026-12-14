package com.unchart.ui

import android.graphics.ImageDecoder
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.nio.ByteBuffer
import java.security.MessageDigest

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

/**
 * The icon's bytes: from the phone if it was seen before (so the row of tokens is whole at once, and offline), or from
 * CoinGecko. Kept in the cache folder, which Android may empty when it needs the space:
 * https://developer.android.com/training/data-storage/app-specific#internal-create-cache
 */
private fun iconBytes(folder: File, url: String): ByteArray {
    val file = File(folder, MessageDigest.getInstance("SHA-256").digest(url.encodeToByteArray()).joinToString("") { "%02x".format(it) })
    if (file.exists()) return file.readBytes()
    val bytes = URL(url).openConnection().apply { connectTimeout = 4000; readTimeout = 4000 }.getInputStream().use { it.readBytes() }
    runCatching {
        folder.mkdirs()
        // Written aside and renamed, so a half-written icon is never read.
        val part = File.createTempFile("icon", null, folder)
        part.writeBytes(bytes)
        part.renameTo(file)
    }
    return bytes
}

/** A coin's icon as CoinGecko serves it. [name] lends its first letter until the icon arrives. */
@Composable
fun CoinIcon(url: String?, size: Dp = 22.dp, name: String? = null, color: Color = Color.Unspecified) {
    val folder = File(LocalContext.current.cacheDir, "icons")
    key(url) {
        val bitmap by produceState(initialValue = url?.let { icons.get(it) }, url) {
            if (url == null || value != null) return@produceState
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = iconBytes(folder, url)
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                        val side = maxOf(info.size.width, info.size.height)
                        if (side > ICON_PX) decoder.setTargetSize(info.size.width * ICON_PX / side, info.size.height * ICON_PX / side)
                    }.asImageBitmap()
                }.getOrNull()
            }?.also { icons.put(url, it) }
        }
        // It keeps its place while it loads, so nothing next to it moves.
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            val icon = bitmap
            if (icon != null) Image(icon, contentDescription = null, modifier = Modifier.matchParentSize().clip(CircleShape))
            else if (name != null) Text(name.take(1).uppercase(), style = TextStyle(fontFamily = Fraunces, fontSize = 20.sp, color = color))
        }
    }
}
