package com.unchart.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.unchart.MainActivity
import com.unchart.R
import com.unchart.SeedStore
import com.unchart.market.Coin
import com.unchart.market.CoinImages
import com.unchart.world.Theme
import com.unchart.world.WorldDna
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The home screen widgets, with Jetpack Glance: a token as a sticker, and why the screen looks the way it does. They
 * show market data only, and they stand on their own over any wallpaper.
 * https://developer.android.com/develop/ui/compose/glance
 */
class TokenWidget : GlanceAppWidget() {
    // The sticker is drawn for the exact space it has, so its edge stays sharp.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        Widgets.loadSymbols(context)
        provideContent {
            // What a sticker shows of a reading: the rest can change without drawing it again.
            Drawn({ store -> store.reading(Widgets.sticker(store, widgetId).coinId)?.copy(fetchedAt = 0, updatedAt = 0, change1h = 0.0, change7d = 0.0, horizon = emptyList()) }, { store -> Widgets.sticker(store, widgetId) }, { coin ->
                Intent(context, MainActivity::class.java).setData(Uri.parse("unchart://token/${coin?.id}")).putExtra(MainActivity.OPEN_TOKEN, coin?.id)
            }) { art, store, coin, width, height, night -> art.token(Widgets.sticker(store, widgetId), coin, Widgets.symbol(coin), width, height, night) }
        }
    }
}

class WhyWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.loadSymbols(context)
        provideContent {
            // Its edge is the system's, so opening the app grows from the widget.
            val shape = GlanceModifier.appWidgetBackground().cornerRadius(android.R.dimen.system_app_widget_background_radius)
            Drawn({ store -> store.reading(null)?.copy(fetchedAt = 0, change1h = 0.0) }, { null }, { Intent(context, MainActivity::class.java).setData(Uri.parse("unchart://why")).putExtra(MainActivity.OPEN_WHY, true) }, shape) { art, _, coin, width, height, night ->
                art.why(coin, Widgets.symbol(coin), width, height, night, radius = 0f) // The launcher rounds it.
            }
        }
    }
}

/**
 * A widget drawn as one image, by day and at night: Android shows the one for the phone's mode and changes it by itself,
 * without waking the app (https://developer.android.com/reference/android/widget/RemoteViews#setIcon(int,%20java.lang.String,%20android.graphics.drawable.Icon,%20android.graphics.drawable.Icon)).
 * Glance reuses a running composition for the updates of the next seconds, so what it shows is read in here, again at
 * every [Widgets.revision]. While it lasts, only what changed is drawn.
 */
@Composable
private fun Drawn(coinOf: (SeedStore) -> Coin?, styleOf: (SeedStore) -> Sticker?, open: (Coin?) -> Intent, modifier: GlanceModifier = GlanceModifier, draw: (WidgetArt, SeedStore, Coin?, Int, Int, Boolean) -> Bitmap) {
    val context = LocalContext.current
    val size = LocalSize.current
    val revision by Widgets.revision.collectAsState()
    val store = remember { SeedStore(context) }
    val theme = remember(revision) { store.theme }
    val coin = remember(revision) { coinOf(store) }
    val style = remember(revision) { styleOf(store) }
    val symbol = remember(revision, coin) { Widgets.symbol(coin) }
    val view = remember(theme, coin, style, symbol, size) {
        val density = Widgets.density(context, size.width.value, size.height.value)
        val width = (size.width.value * density).roundToInt().coerceAtLeast(1)
        val height = (size.height.value * density).roundToInt().coerceAtLeast(1)
        val art = WidgetArt(context, density)
        fun icon(night: Boolean) = Icon.createWithBitmap(draw(art, store, coin, width, height, night))
        RemoteViews(context.packageName, R.layout.widget_image).apply {
            if (theme == Theme.System) setIcon(R.id.widget_image, "setImageIcon", icon(night = false), icon(night = true))
            else setImageViewIcon(R.id.widget_image, icon(theme.night(false))) // Always the same one.
            setContentDescription(R.id.widget_image, words(coin))
        }
    }
    Box(modifier.fillMaxSize().clickable(actionStartActivity(open(coin)))) { AndroidRemoteViews(view, GlanceModifier.fillMaxSize()) }
}

abstract class MarketReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        MarketWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        MarketWorker.schedule(context)
    }
}

class TokenWidgetReceiver : MarketReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TokenWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        SeedStore(context).dropStickers(appWidgetIds.toSet())
    }
}

/**
 * The launcher placed a sticker made in the app, and says which widget it is (see [Widgets.pin]). Apart from the widget's
 * own receiver, which any app can call, and closed to the others.
 */
class StickerPlacedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val sticker = intent.getStringExtra(Widgets.STICKER)?.let { runCatching { Sticker.parse(JSONObject(it)) }.getOrNull() }
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || sticker == null) return
        SeedStore(context).keepSticker(widgetId, sticker)
        Widgets.refreshLater(context, 0)
    }
}

class WhyWidgetReceiver : MarketReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WhyWidget()
}

object Widgets {
    val revision = MutableStateFlow(0L)

    private val symbols = ConcurrentHashMap<String, Bitmap>()

    internal fun symbol(coin: Coin?): Bitmap? = coin?.image?.let { symbols[it] }

    /** The sticker of a widget: the one the person made, or the one their signature picks. */
    internal fun sticker(store: SeedStore, widgetId: Int): Sticker = store.stickers[widgetId] ?: Sticker.of(store.load()?.dna ?: WorldDna.demo(0))

    /** CoinGecko ids of the tokens on the home screen, the one followed first. */
    fun tokens(context: Context, store: SeedStore = SeedStore(context)): List<String> = buildList {
        if (count(context, WhyWidgetReceiver::class.java) > 0) add(store.coinId)
        ids(context, TokenWidgetReceiver::class.java).forEach { add(sticker(store, it).coinId ?: store.coinId) }
    }.distinct()

    /** The symbols of those tokens, ready to be drawn. [online]: the ones the phone doesn't have are read too. True when none is missing. */
    internal suspend fun loadSymbols(context: Context, online: Boolean = true): Boolean = withContext(Dispatchers.IO) {
        val store = SeedStore(context)
        val needed = tokens(context, store).mapNotNull { store.reading(it)?.image }.toSet()
        symbols.keys.retainAll(needed)
        for (url in needed) if (url !in symbols.keys) runCatching {
            (if (online) CoinImages.load(context, url, SYMBOL_PX) else CoinImages.kept(context, url, SYMBOL_PX))?.let { symbols[url] = it }
        }
        symbols.keys.containsAll(needed)
    }

    private fun ids(context: Context, receiver: Class<*>): IntArray = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver))
    private fun count(context: Context, receiver: Class<*>) = ids(context, receiver).size

    fun installed(context: Context): Boolean = count(context, TokenWidgetReceiver::class.java) + count(context, WhyWidgetReceiver::class.java) > 0

    /** Draws the widgets again soon, as background work that outlives the screen that asked for it. */
    fun refreshLater(context: Context, seconds: Long = 1) {
        if (!installed(context)) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "unchart-widgets", ExistingWorkPolicy.REPLACE,
            // After the way home has been animated.
            OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(seconds, TimeUnit.SECONDS).build(),
        )
    }

    /** Only the widgets placed on the phone are drawn. [online] and the answer, as in [loadSymbols]. */
    suspend fun refresh(context: Context, online: Boolean = true): Boolean {
        if (!installed(context)) return true
        val whole = loadSymbols(context, online)
        revision.update { it + 1 }
        for ((widget, receiver) in listOf(TokenWidget() to TokenWidgetReceiver::class.java, WhyWidget() to WhyWidgetReceiver::class.java)) {
            if (count(context, receiver) == 0) continue
            try {
                widget.updateAll(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Unchart", "Widget refresh failed", e)
            }
        }
        return whole
    }

    /**
     * Pixels per dp for a widget of this size: the screen's, or fewer when it is large. Android limits the memory of what
     * a widget shows, and each one carries its day and its night in every size its launcher may need.
     * https://developer.android.com/develop/ui/compose/glance/create-app-widget
     */
    fun density(context: Context, widthDp: Float, heightDp: Float, metrics: DisplayMetrics = context.resources.displayMetrics): Float {
        // The limit is 6 bytes for each pixel of the screen. A launcher asks for up to three sizes, by day and at night:
        // six images of 4 bytes a pixel, in four fifths of it.
        val room = metrics.widthPixels.toFloat() * metrics.heightPixels * 6f * 0.8f / 24f
        return minOf(metrics.density, sqrt(minOf(MAX_PIXELS, room) / (widthDp * heightDp).coerceAtLeast(1f)))
    }

    /**
     * Asks the launcher to place a widget: a [sticker] made in the app, or the Why when there is none. The system shows
     * its own confirmation, with the widget as it will look. False when the launcher can't.
     * https://developer.android.com/develop/ui/views/appwidgets/discoverability#pin
     */
    fun pin(context: Context, sticker: Sticker?, look: Bitmap?): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val receiver = ComponentName(context, if (sticker != null) TokenWidgetReceiver::class.java else WhyWidgetReceiver::class.java)
        val preview = look?.let { Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, RemoteViews(context.packageName, R.layout.widget_image).apply { setImageViewBitmap(R.id.widget_image, it) }) } }
        // Mutable, so the launcher can add the id of the widget it placed.
        val placed = sticker?.let {
            PendingIntent.getBroadcast(context, 0, Intent(context, StickerPlacedReceiver::class.java).putExtra(STICKER, it.json().toString()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        }
        return manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(receiver, preview, placed)
    }

    internal const val STICKER = "sticker"
    private const val SYMBOL_PX = 192
    private const val MAX_PIXELS = 600_000f
}
