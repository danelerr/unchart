package com.unchart.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.unchart.R
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Mood
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * What the widgets look like, drawn on a plain canvas: Unchart's letters and shapes can't be made with RemoteViews. No
 * GPU and no painting of the world, so a widget costs almost nothing and looks at home over any wallpaper.
 */
class WidgetArt(
    private val context: Context,
    /** Pixels per dp of the images it makes: the screen's, or fewer for a large widget (see [Widgets.density]). */
    private val dp: Float = context.resources.displayMetrics.density,
) {

    private fun letters(font: Int, size: Float, color: Int, settings: String? = null) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, font)
        settings?.let { fontVariationSettings = it }
        textSize = size
        this.color = color
    }

    private fun display(size: Float, color: Int) = letters(R.font.fraunces, size, color, "'wght' 480, 'opsz' 72")
    private fun body(size: Float, color: Int, weight: Int = 500) = letters(R.font.instrument_sans, size, color, "'wght' $weight")

    /** Writes [text], a little smaller if it doesn't fit in [room]. */
    private fun Canvas.write(text: String, x: Float, y: Float, paint: Paint, room: Float) {
        val width = paint.measureText(text)
        if (width > room) paint.textSize *= room / width
        drawText(text, x, y, paint)
    }

    private fun Canvas.logo(logo: Bitmap?, coin: Coin?, cx: Float, cy: Float, size: Float, ink: Int) {
        if (logo != null) {
            val fit = Matrix().apply { setScale(size / logo.width, size / logo.height); postTranslate(cx - size / 2f, cy - size / 2f) }
            drawCircle(cx, cy, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(logo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(fit) }
            })
        } else {
            val letter = display(size * 0.7f, ink).apply { textAlign = Paint.Align.CENTER }
            drawText(coin?.symbol?.take(1) ?: "·", cx, cy + size * 0.24f, letter)
        }
    }

    /** Fill and ink. At night they trade places; when the token fell, the fill drains to grey and the ink stays. */
    internal fun colors(color: StickerColor, night: Boolean, fell: Boolean): Pair<Int, Int> {
        val fill = if (night) color.ink else color.fill
        val ink = if (night) color.fill else color.ink
        return (if (fell) ColorUtils.blendARGB(fill, if (night) 0xFF2C2D34.toInt() else 0xFFB9BCC6.toInt(), 0.86f) else fill) to ink
    }

    /** A token as a sticker: its symbol, how its day went and its price. The color drains when it falls 1% or more. */
    fun token(sticker: Sticker, coin: Coin?, logo: Bitmap?, width: Int, height: Int, night: Boolean): Bitmap {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val room = minOf(width, height).toFloat()
        val margin = room * 0.035f
        val side = room - margin * 2
        val (fill, ink) = colors(sticker.color, night, fell = coin != null && MarketWeather.mood(coin) == Mood.Mist)
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.drawPath(sticker.shape.path(side), Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fill
            setShadowLayer(margin * 0.8f, 0f, margin * 0.35f, 0x40101018)
        })
        val u = side / 172f
        val cx = side / 2f
        fun line(text: String, y: Float, paint: Paint, room: Float) = canvas.write(text, cx, y * u, paint.apply { textAlign = Paint.Align.CENTER }, room * u)
        // One cell holds the symbol and its number; with more room, the price too. CoinGecko is always named:
        // https://brand.coingecko.com/resources/attribution-guide
        val large = side >= 96 * dp
        if (large) {
            canvas.logo(logo, coin, cx, 54 * u, 50 * u, ink)
            line(coin?.let(MarketWeather::change) ?: "…", 111f, display(31 * u, ink), 116f)
            line(coin?.let { "${it.symbol} · ${MarketWeather.price(it.price)}" } ?: "Open Unchart", 128f, body(11.5f * u, ink), 112f)
            line("CoinGecko", 141f, body(8f * u, ColorUtils.setAlphaComponent(ink, 205)), 90f)
        } else {
            canvas.logo(logo, coin, cx, 54 * u, 58 * u, ink)
            line(coin?.let(MarketWeather::change) ?: "…", 112f, body(29 * u, ink, 600), 124f)
            line("CoinGecko", 133f, body(16f * u, ink), 104f)
        }
        return image
    }

    /** The color of the last 24 hours: for its squares, and for its label, which is small and needs more contrast. */
    internal fun accents(mood: Mood?, night: Boolean): Pair<Int, Int> = when (mood) {
        Mood.Bloom -> if (night) 0xFFFF9A5C to 0xFFFF9A5C else 0xFFE06A2E to 0xFFB04512
        Mood.Mist -> if (night) 0xFFAEB4C2 to 0xFFAEB4C2 else 0xFF868C9A to 0xFF5E6472
        else -> if (night) 0xFF9EA1DC to 0xFF9EA1DC else 0xFF5D60A8 to 0xFF5D60A8
    }.let { (squares, words) -> squares.toInt() to words.toInt() }

    /** What [why] is drawn on. */
    internal fun ground(night: Boolean): Int = if (night) 0xFF16141A.toInt() else 0xFFFFFAF1.toInt()

    /**
     * Why the screen looks the way it does: the token's day in a sentence and its week in squares, CoinGecko's 56 points
     * of the last 7 days, one column each. The last 24 hours, the ones that decide, carry the color.
     */
    fun why(coin: Coin?, logo: Bitmap?, width: Int, height: Int, night: Boolean, radius: Float = 28 * dp): Bitmap {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val ink = if (night) 0xFFF7F2EA.toInt() else 0xFF16141A.toInt()
        val quiet = ColorUtils.setAlphaComponent(ink, 184)
        val (accent, label) = accents(coin?.let(MarketWeather::mood), night)
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ground(night) })

        val short = height < 104 * dp
        val pad = (if (short) 14 else 18) * dp
        val mark = (if (short) 28 else 34) * dp
        val top = (if (short) 11 else 16) * dp
        canvas.logo(logo, coin, pad + mark / 2f, top + mark / 2f, mark, ink)
        val x = pad + mark + 10 * dp
        val room = width - x - pad
        // With its date: offline, the widget stays as it was drawn, and "today" must say which day that was.
        val time = coin?.let { MarketWeather.time(it) }.orEmpty()
        canvas.write(coin?.let(MarketWeather::today) ?: "Open Unchart", x, top + mark * 0.44f, display((if (short) 17 else 20) * dp, ink), room)
        val under = if (coin == null) "Follow a token and its day shows here" else if (short) "CoinGecko · $time" else MarketWeather.week(coin) + MarketWeather.price(coin.price)
        canvas.write(under, x, top + mark * 0.95f, body(12 * dp, quiet), room)

        val foot = if (short) 10 * dp else 30 * dp
        val from = top + mark + (if (short) 7 else 13) * dp
        val columns = 56
        val cell = (width - pad * 2) / columns
        val rows = ((height - foot - from) / cell).toInt().coerceIn(0, 56)
        val week = coin?.horizon?.takeIf { it.size == columns }
        if (rows >= 3) squares(canvas, week, pad, height - foot, cell, rows, ink, accent)

        if (!short && coin != null) {
            val small = letters(R.font.ibm_plex_mono, 9.5f * dp, quiet)
            val y = height - 12 * dp
            val credit = "Powered by CoinGecko · $time"
            val gap = 12 * dp
            val side = small.measureText("7 days")
            if (week != null && small.measureText(credit) / 2f + side + gap < width / 2f - pad) {
                canvas.drawText("7 days", pad, y, small)
                canvas.drawText(credit, width / 2f, y, Paint(small).apply { textAlign = Paint.Align.CENTER })
                canvas.drawText("24 h", width - pad, y, Paint(small).apply { color = label; textAlign = Paint.Align.RIGHT })
            } else {
                // Narrow: the credit first, and "24 h" if there is room left for it.
                val last = small.measureText("24 h")
                val both = week != null && small.measureText(credit) + gap + last < width - pad * 2
                if (both) canvas.drawText("24 h", width - pad, y, Paint(small).apply { color = label; textAlign = Paint.Align.RIGHT })
                canvas.write(credit, pad, y, small, width - pad * 2 - if (both) gap + last else 0f)
            }
        }
        return image
    }

    /** The grid of squares, from the bottom up: solid where the price was, fading down; a speck where it wasn't. */
    private fun squares(canvas: Canvas, week: List<Float>?, left: Float, bottom: Float, cell: Float, rows: Int, ink: Int, accent: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val full = cell * 0.76f
        for (i in 0 until 56) {
            val last = if (week == null) -1 else (week[i].coerceIn(0f, 1f) * (rows - 1)).roundToInt()
            for (row in 0 until rows) {
                val down = last - row
                val side = if (down < 0) cell * 0.2f else if (down == 0) full else full * (1f - 0.42f * down / rows)
                paint.color = if (down >= 0 && i >= 48) accent else ink
                paint.alpha = if (down < 0) 62 else (255 * (1f - 0.62f * down / rows)).roundToInt()
                val cx = left + (i + 0.5f) * cell
                val cy = bottom - (row + 0.5f) * cell
                canvas.drawRect(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f, paint)
            }
        }
    }
}

/** What a screen reader says for either widget. */
internal fun words(coin: Coin?): String =
    if (coin == null) "Open Unchart to follow a token" else "${MarketWeather.because(coin)}, ${MarketWeather.price(coin.price)}. Powered by CoinGecko"
