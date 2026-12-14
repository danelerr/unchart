package com.unchart.world

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Everything that decides a painting. Two equal ones are the same picture, so it is never painted twice. */
data class Picture(
    val dna: WorldDna,
    val weather: Weather,
    /** The token's last 7 days (56 points), compared by content. */
    val week: List<Float>? = null,
    val genesis: Boolean = false,
    /** Painted from a wallet's signature: it carries that wallet's seal. */
    val sealed: Boolean = false,
    val night: Boolean = false,
) {
    companion object {
        /** A world today, the same for the app and the wallpaper: they share its painting. */
        fun today(dna: WorldDna, coin: Coin?, signed: Boolean, genesis: Boolean, night: Boolean, weather: Weather? = null) = Picture(
            dna = dna,
            weather = weather ?: coin?.let { MarketWeather.weather(tenths(it.change24h), tenths(it.change1h)) } ?: Weather.Clear,
            week = coin?.horizon?.takeIf { it.size == 56 },
            genesis = signed && genesis,
            sealed = signed,
            night = night,
        )

        /**
         * Tenths of a percent are all anyone can see in a landscape: a smaller move doesn't repaint it. Cut, not rounded,
         * so a day never crosses into the next weather word (see [MarketWeather.mood]).
         */
        fun tenths(change: Double) = kotlin.math.truncate(change * 10) / 10
    }
}

/**
 * The paintings, finished: each world is painted once, off the main thread, into an image on the GPU that the app and
 * the wallpaper share (they run in the same process and fill the same screen).
 *
 * - It is painted in bands, one after another. They go through the same render thread as the screen, which takes its
 *   own frames in between: no frame waits for a whole watercolor (measured on a POCO X3 NFC with the screen moving at
 *   120 Hz: painted whole it holds a frame for 50 ms; in eight bands, 15).
 * - Every band is made with Android's own call for it. Rendering them into an ImageReader was a little faster on the
 *   POCO and left the Galaxy S23 without a picture.
 * - It is an image, not a layer: it survives leaving the app, when Android drops the layers of hidden windows. Coming
 *   back shows it at once instead of painting the world again.
 *
 * https://developer.android.com/reference/android/graphics/Bitmap#createBitmap(android.graphics.Picture,%20int,%20int,%20android.graphics.Bitmap.Config)
 */
object PaintedWorlds {
    private const val BANDS = 8

    private data class Key(val picture: Picture, val width: Int, val height: Int)

    /** The latest ones: the tokens on the main screen, and a day or a "what if" being looked at (about 2.6 MB each). */
    private val kept = LruCache<Key, Bitmap>(6)

    /** Out of sight, only the world that was on screen is kept: it is the wallpaper's too. */
    fun trim() = kept.trimToSize(1)
    private val one = Mutex()
    private val painter by lazy { WorldPainter() }
    private val paint by lazy { Paint().apply { shader = painter.shader } }

    /** The painting for a space of [width] by [height] pixels, if it is already done. It is [PAINT_SCALE] of that size. */
    fun ready(picture: Picture, width: Int, height: Int): Bitmap? = kept.get(Key(picture, width, height))

    suspend fun paint(picture: Picture, width: Int, height: Int): Bitmap = withContext(Dispatchers.IO) {
        val key = Key(picture, width, height)
        kept.get(key) ?: one.withLock { kept.get(key) ?: inBands(picture, width, height).also { kept.put(key, it) } }
    }

    /** The same, for a single use: it isn't kept. */
    suspend fun once(picture: Picture, width: Int, height: Int): Bitmap = withContext(Dispatchers.IO) { one.withLock { inBands(picture, width, height) } }

    private suspend fun inBands(picture: Picture, width: Int, height: Int): Bitmap {
        val w = (width * PAINT_SCALE).roundToInt().coerceAtLeast(1)
        val h = (height * PAINT_SCALE).roundToInt().coerceAtLeast(1)
        // Still: no clock, and no rain (it falls over the painting, see RainPainter).
        painter.update(picture.dna, picture.weather.copy(rain = 0f), w.toFloat(), h.toFloat(), 0f,
            picture.genesis, picture.week?.toFloatArray(), picture.sealed, picture.night)
        val band = (h + BANDS - 1) / BANDS
        val bands = ArrayList<Bitmap>(BANDS)
        try {
            for (top in 0 until h step band) {
                currentCoroutineContext().ensureActive()
                bands += image(w, band) {
                    translate(0f, -top.toFloat())
                    drawRect(0f, top.toFloat(), w.toFloat(), (top + band).toFloat(), paint)
                }
            }
            return image(w, h) { bands.forEachIndexed { i, part -> drawBitmap(part, 0f, (band * i).toFloat(), null) } }
        } finally {
            // Given back at once: the collector doesn't hurry for GPU memory.
            bands.forEach(Bitmap::recycle)
        }
    }

    private fun image(width: Int, height: Int, draw: Canvas.() -> Unit): Bitmap {
        val picture = android.graphics.Picture()
        picture.beginRecording(width, height).draw()
        picture.endRecording()
        return Bitmap.createBitmap(picture, width, height, Bitmap.Config.HARDWARE)
    }
}
