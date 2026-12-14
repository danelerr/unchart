package com.unchart.ui

import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import com.unchart.world.Picture
import com.unchart.world.WorldSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Small paintings already made (each kept day, the widgets' previews), bounded by memory: 6 MB. */
private val small = object : LruCache<Triple<Picture, Int, Int>, ImageBitmap>(6 * 1024 * 1024) {
    override fun sizeOf(key: Triple<Picture, Int, Int>, value: ImageBitmap) = value.width * value.height * 4
}
private val onePainting = Mutex()

/** Painting shares the render thread with the screen, so a panel finishes coming in before its pictures are painted. */
private const val AFTER_ENTERING_MS = 320L

/**
 * A small still painting of a world: painted once, off the main thread and one at a time, and kept. [width] and
 * [height] are its pixels; it fills the space it is given.
 */
@Composable
internal fun SmallPainting(picture: Picture, width: Int, height: Int, modifier: Modifier = Modifier) {
    val key = Triple(picture, width, height)
    val image by produceState(small.get(key), key) {
        if (small.get(key) == null) delay(AFTER_ENTERING_MS)
        value = small.get(key) ?: withContext(Dispatchers.Default) {
            onePainting.withLock {
                WorldSnapshot.render(picture.dna, picture.weather, width, height, genesis = picture.genesis,
                    horizon = picture.week?.toFloatArray(), sealed = picture.sealed, night = picture.night).asImageBitmap()
            }
        }.also { small.put(key, it) }
    }
    val seen by animateFloatAsState(if (image == null) 0f else 1f, tween(220), label = "painting")
    Box(modifier.background(paperAt(picture.night))) {
        image?.let { Image(it, contentDescription = null, modifier = Modifier.matchParentSize().graphicsLayer { alpha = seen }, contentScale = ContentScale.Crop) }
    }
}
