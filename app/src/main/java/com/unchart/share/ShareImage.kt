package com.unchart.share

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import com.unchart.R
import com.unchart.ui.Picture
import com.unchart.world.PAINT_SCALE
import com.unchart.world.WorldSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/** What the image says under the painting. */
data class Story(
    /** "Foggy" */
    val title: String,
    /** "SKR fell 3.8% in 24 hours" */
    val because: String,
    /** "Dec 13, 2026 · alice.skr" */
    val signature: String,
)

/**
 * A world as an image to send or to keep. With its story: 1080×1920, the shape of a phone story. Without it: just the
 * painting, at the phone's own size, ready to be a still wallpaper anywhere.
 */
object ShareImage {
    private const val W = 1080
    private const val H = 1920

    suspend fun render(context: Context, picture: Picture, story: Story?): Bitmap = withContext(Dispatchers.Default) {
        val (w, h) = if (story != null) W to H else context.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds.let { it.width() to it.height() }
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        // Painted at the same scale as in the app and on the wallpaper: the washes are soft, so it looks the same.
        val painting = WorldSnapshot.render(picture.dna, picture.weather, (w * PAINT_SCALE).toInt(), (h * PAINT_SCALE).toInt(),
            genesis = picture.genesis, horizon = picture.week?.toFloatArray(), sealed = picture.sealed, night = picture.night)
        canvas.drawBitmap(painting, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        painting.recycle()
        if (story != null) write(context, canvas, picture, story)
        image
    }

    private fun write(context: Context, canvas: Canvas, picture: Picture, story: Story) {
        val paper = 0xFFF2ECE1.toInt()
        // The land darkens toward the bottom, as in the app, so the words read on any palette.
        val land = (if (picture.night) picture.dna.palette.atNight() else picture.dna.palette).layers.last()
        fun shade(alpha: Int) = android.graphics.Color.argb(alpha, android.graphics.Color.red(land) / 3 + 12, android.graphics.Color.green(land) / 3 + 10, android.graphics.Color.blue(land) / 3 + 14)
        canvas.drawRect(0f, H * 0.55f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, H * 0.55f, 0f, H.toFloat(), intArrayOf(shade(0), shade(150), shade(215)), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        })
        fun text(font: Int, size: Float, alpha: Int = 255, settings: String? = null) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, font)
            settings?.let { fontVariationSettings = it }
            textSize = size
            color = paper
            this.alpha = alpha
        }
        val left = 84f
        canvas.drawText(story.title, left, 1520f, text(R.font.fraunces, 150f, settings = "'wght' 400, 'opsz' 144"))
        val because = text(R.font.instrument_sans, 50f)
        canvas.save()
        canvas.translate(left, 1556f)
        StaticLayout.Builder.obtain(story.because, 0, story.because.length, because, W - 168).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(6f, 1f).build().draw(canvas)
        canvas.restore()
        canvas.drawText(story.signature, left, 1772f, text(R.font.instrument_sans, 36f, 225))
        canvas.drawText("Market data by CoinGecko", left, 1824f, text(R.font.instrument_sans, 30f, 200))
        val mark = text(R.font.fraunces, 54f, settings = "'wght' 400, 'opsz' 72").apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("Unchart", W - left, 1820f, mark)
    }

    private fun write(image: Bitmap, out: OutputStream) = check(image.compress(Bitmap.CompressFormat.JPEG, 95, out)) { "couldn't write the image" }

    /** Keeps it in the phone's gallery. No permission: an app may add its own images. https://developer.android.com/training/data-storage/shared/media#add-item */
    suspend fun save(context: Context, image: Bitmap, name: String): Uri = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Unchart")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { write(image, it) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        uri
    }

    /**
     * Android's own share sheet, with the image and a line of text. The file is shared from the app's cache with a
     * one-time read grant. https://developer.android.com/training/sharing/send#send-binary-content
     */
    suspend fun shareIntent(context: Context, image: Bitmap, text: String): Intent = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "share").apply { mkdirs() }.resolve("unchart.jpg")
        file.outputStream().use { write(image, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, text)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Intent.createChooser(send, null)
    }
}
