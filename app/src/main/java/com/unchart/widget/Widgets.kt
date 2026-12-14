package com.unchart.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.fillMaxSize
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.unchart.MainActivity
import com.unchart.R
import com.unchart.SeedStore
import com.unchart.market.Coin
import com.unchart.market.CoinImages
import com.unchart.world.WorldDna
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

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
            Drawn({ store -> store.reading(Widgets.sticker(store, widgetId).coinId) }, { coin ->
                Intent(context, MainActivity::class.java).setData(Uri.parse("unchart://token/${coin?.id}")).putExtra(MainActivity.OPEN_TOKEN, coin?.id)
            }) { store, coin, width, height, night ->
                WidgetArt(context).token(Widgets.sticker(store, widgetId), coin, Widgets.symbol(coin), width, height, night)
            }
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
            Drawn({ store -> store.reading(null) }, { Intent(context, MainActivity::class.java).setData(Uri.parse("unchart://why")).putExtra(MainActivity.OPEN_WHY, true) }, shape) { _, coin, width, height, night ->
                // The launcher cuts every widget with this radius: the same one, so the corners match.
                val radius = context.resources.getDimension(android.R.dimen.system_app_widget_background_radius)
                WidgetArt(context).why(coin, Widgets.symbol(coin), width, height, night, radius)
            }
        }
    }
}

/**
 * A widget drawn as one image. Glance reuses a running composition for the next updates, so what it shows is read in
 * here, again at every [Widgets.revision].
 */
@Composable
private fun Drawn(coinOf: (SeedStore) -> Coin?, open: (Coin?) -> Intent, modifier: GlanceModifier = GlanceModifier, draw: (SeedStore, Coin?, Int, Int, Boolean) -> Bitmap) {
    val context = LocalContext.current
    val size = LocalSize.current
    val revision by Widgets.revision.collectAsState()
    val (coin, image) = remember(revision, size) {
        val store = SeedStore(context)
        val density = context.resources.displayMetrics.density
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val coin = coinOf(store)
        coin to draw(store, coin, (size.width.value * density).toInt().coerceAtLeast(1), (size.height.value * density).toInt().coerceAtLeast(1), store.theme.night(dark))
    }
    Image(ImageProvider(image), contentDescription = words(coin), modifier = modifier.fillMaxSize().clickable(actionStartActivity(open(coin))))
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

    /** The launcher placed a sticker made in the app, and says which widget it is (see [Widgets.pin]). */
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Widgets.PLACED) return super.onReceive(context, intent)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val sticker = intent.getStringExtra(Widgets.STICKER)?.let { Sticker.parse(JSONObject(it)) }
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID || sticker == null) return
        SeedStore(context).apply { stickers = stickers + (widgetId to sticker) }
        Widgets.refreshLater(context, 0)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        SeedStore(context).apply { stickers = stickers - appWidgetIds.toSet() }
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

    /** The symbols of those tokens, ready to be drawn. */
    internal suspend fun loadSymbols(context: Context) = withContext(Dispatchers.IO) {
        val store = SeedStore(context)
        val needed = tokens(context, store).mapNotNull { store.reading(it)?.image }.toSet()
        symbols.keys.retainAll(needed)
        needed.filterNot(symbols::containsKey).forEach { url -> runCatching { symbols[url] = CoinImages.load(context, url, SYMBOL_PX) } }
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

    /** Only the widgets placed on the phone are drawn. */
    suspend fun refresh(context: Context) {
        if (!installed(context)) return
        loadSymbols(context)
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
    }

    /**
     * Asks the launcher to place a widget: a [sticker] made in the app, or the Why when there is none. The system shows
     * its own confirmation, with the widget as it will look. False when the launcher can't.
     * https://developer.android.com/develop/ui/views/appwidgets/discoverability#pin
     */
    fun pin(context: Context, sticker: Sticker?, look: Bitmap?): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        val receiver = ComponentName(context, if (sticker != null) TokenWidgetReceiver::class.java else WhyWidgetReceiver::class.java)
        val preview = look?.let { Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, RemoteViews(context.packageName, R.layout.widget_pin_preview).apply { setImageViewBitmap(R.id.widget_pin_preview, it) }) } }
        // Mutable, so the launcher can add the id of the widget it placed.
        val placed = sticker?.let {
            PendingIntent.getBroadcast(context, 0, Intent(PLACED).setComponent(receiver).putExtra(STICKER, it.json().toString()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        }
        return manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(receiver, preview, placed)
    }

    internal const val PLACED = "com.unchart.STICKER_PLACED"
    internal const val STICKER = "sticker"
    private const val SYMBOL_PX = 192
}
