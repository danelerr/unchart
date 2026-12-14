package com.unchart.market

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.File
import java.net.URL
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * The tokens' symbols, as CoinGecko serves them. Each one comes from the phone if it was seen before (so the row of
 * tokens is whole at once, and the widgets have theirs offline), or from CoinGecko. Kept in the cache folder, which
 * Android may empty when it needs the space: https://developer.android.com/training/data-storage/app-specific#internal-create-cache
 */
object CoinImages {
    private fun file(context: Context, url: String) =
        File(File(context.cacheDir, "icons"), MessageDigest.getInstance("SHA-256").digest(url.encodeToByteArray()).joinToString("") { "%02x".format(it) })

    /** The symbol, if the phone already has it: no network. At most [px] pixels a side. It reads the disk. */
    fun kept(context: Context, url: String, px: Int): Bitmap? {
        val file = file(context, url)
        if (!file.exists()) return null
        return runCatching { decoded(file.readBytes(), px) }.onFailure { file.delete() }.getOrNull() // Damaged: read again.
    }

    /** Reads the symbols the phone doesn't have yet, so they are there without a connection, seen before or not. */
    fun keep(context: Context, urls: List<String>) = urls.forEach { if (!file(context, it).exists()) runCatching { load(context, it, 96) } }

    /** At most [px] pixels a side. It reads the disk and maybe the network: call it off the main thread. */
    fun load(context: Context, url: String, px: Int): Bitmap {
        kept(context, url, px)?.let { return it }
        val file = file(context, url)
        val folder = file.parentFile!!
        val bytes = URL(url).openConnection().apply { connectTimeout = 4000; readTimeout = 4000 }.getInputStream().use { it.readBytes() }
        val image = decoded(bytes, px) // Only what is an image is kept.
        runCatching {
            folder.mkdirs()
            // Written aside and renamed, so a half-written icon is never read.
            val part = File.createTempFile("icon", null, folder)
            part.writeBytes(bytes)
            part.renameTo(file)
        }
        return image
    }

    /** In memory the processor can read: the widgets draw with it. */
    private fun decoded(bytes: ByteArray, px: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val side = maxOf(info.size.width, info.size.height)
            if (side > px) decoder.setTargetSize(info.size.width * px / side, info.size.height * px / side)
        }
}
