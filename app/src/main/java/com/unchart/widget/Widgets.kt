package com.unchart.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.glance.background
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.withLock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontFamily
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.unchart.MainActivity
import com.unchart.SeedStore
import com.unchart.chain.SeekerIdentity
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import com.unchart.world.WorldSnapshot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Home screen widgets, another way to look at your world without opening the app. Built with Jetpack Glance:
 * https://developer.android.com/develop/ui/compose/glance
 */
private data class WidgetWorld(
    val dna: WorldDna,
    val weather: Weather,
    val mood: Mood,
    val coin: Coin?,
    val seeker: SeekerIdentity?,
    /** Painted from a wallet's signature, so it carries that wallet's seal. */
    val signed: Boolean,
    /** Day or night, as the app's setting and the phone's dark mode say. */
    val night: Boolean,
) {
    val onGround get() = Color(0xFFFFFAF4)

    companion object {
        fun load(context: Context): WidgetWorld {
            val store = SeedStore(context)
            val saved = store.load()
            val coin = store.coin
            return WidgetWorld(
                dna = saved?.dna ?: WorldDna.demo(0),
                weather = coin?.let(MarketWeather::weather) ?: Weather.of(store.mood),
                mood = coin?.let(MarketWeather::mood) ?: store.mood,
                coin = coin,
                seeker = store.seeker.takeIf { saved?.demoIndex == null },
                signed = saved != null && saved.demoIndex == null,
                night = store.theme.night(
                    context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES,
                ),
            )
        }
    }
}

/**
 * The painting a widget shows, already painted off the main thread by [Widgets.paint]. Glance composes widgets on the
 * main thread, so painting there (a GPU render plus a copy back) froze the app every time the market refreshed.
 */
private fun worldImage(world: WidgetWorld, kind: String): ImageProvider? = Widgets.image(imageKey(world, kind))?.let(::ImageProvider)

/** What a widget's painting shows: the same key means the same painting. */
private fun imageKey(world: WidgetWorld, kind: String) = listOf(
    kind, world.dna.seedHex, world.weather, world.coin?.horizon?.hashCode(), world.signed, world.seeker?.isGenesis, world.night,
).joinToString("|")

// Glance reuses a running composition for subsequent updateAll calls. Read its revision inside
// provideContent so a second choice made while the launcher is still composing is visible too.
@Composable
private fun currentWorld(context: Context): WidgetWorld {
    val revision by Widgets.revision.collectAsState()
    return remember(revision) { WidgetWorld.load(context) }
}

/** Window and Seal expose market data only, including on lock screen hosts. */
class WindowWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.paint(context, setOf("window"))
        provideContent {
            val world = currentWorld(context)
            val size = LocalSize.current
            val onGround = ColorProvider(world.onGround)
            Box(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).clickable(actionStartActivity<MainActivity>()),
            ) {
                worldImage(world, "window")?.let { image ->
                    Image(
                        provider = image,
                        contentDescription = "Your Unchart world, ${world.mood.label}",
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                }
                val compact = size.height < 108.dp || size.width < 165.dp
                Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                    Column(
                        GlanceModifier.background(Color(0xCC241F2C)).cornerRadius(16.dp)
                            .padding(horizontal = if (compact) 8.dp else 13.dp, vertical = if (compact) 4.dp else 8.dp),
                    ) {
                        val coin = world.coin
                        if (!compact && coin != null) {
                            Text(world.mood.label, style = TextStyle(color = onGround, fontSize = 21.sp, fontFamily = FontFamily.Serif))
                        }
                        // With room, the reason in words ("MON rose 6.2% in 24 hours"); small, just the numbers.
                        Text(coin?.let { if (compact) MarketWeather.line(it) else MarketWeather.because(it) } ?: "Open Unchart",
                            style = TextStyle(color = onGround, fontSize = if (compact) 11.sp else 13.sp))
                        if (coin != null) {
                            val source = if (compact) "CoinGecko" else "CoinGecko · ${MarketWeather.time(coin)}"
                            Text(source, style = TextStyle(color = onGround, fontSize = 11.sp))
                        }
                    }
                }
            }
        }
    }
}

/** "Seal": your world in a small circle, with the day's change. */
class SealWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.paint(context, setOf("seal"))
        provideContent {
            val world = currentWorld(context)
            val size = LocalSize.current
            val side = min(size.width.value, size.height.value).dp
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    GlanceModifier.size(side).cornerRadius(side / 2).clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    worldImage(world, "seal")?.let { image ->
                        Image(
                            provider = image,
                            contentDescription = "Your Unchart world, ${world.mood.label}",
                            contentScale = ContentScale.Crop,
                            modifier = GlanceModifier.fillMaxSize(),
                        )
                    }
                    world.coin?.let { coin ->
                        Column(
                            GlanceModifier.fillMaxSize().background(Color(0x80201B2A)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val label = ColorProvider(world.onGround)
                            Text(coin.symbol, style = TextStyle(color = label, fontSize = if (side < 100.dp) 13.sp else 20.sp, fontFamily = FontFamily.Serif))
                            Text(MarketWeather.change(coin), style = TextStyle(color = label, fontSize = if (side < 100.dp) 12.sp else 17.sp))
                            if (side >= 108.dp) {
                                Text("24h · ${MarketWeather.time(coin).substringAfterLast("· ")}", style = TextStyle(color = label, fontSize = 11.sp))
                            }
                            Text("CoinGecko", style = TextStyle(color = label, fontSize = 10.sp))
                        }
                    }
                }
            }
        }
    }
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

class WindowWidgetReceiver : MarketReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WindowWidget()
}

class SealWidgetReceiver : MarketReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SealWidget()
}

object Widgets {
    val revision = MutableStateFlow(0L)

    // Paintings for the widgets, by what they show. Painted once per change, off the main thread.
    private val images = java.util.concurrent.ConcurrentHashMap<String, android.graphics.Bitmap>()
    private val painting = kotlinx.coroutines.sync.Mutex()

    internal fun image(key: String): android.graphics.Bitmap? = images[key]


    /**
     * Paints, for the current world, the widgets placed on the phone and only those: the Window (wide, with the seal)
     * and the Seal (square), if not painted yet. Fixed sizes under the RemoteViews budget; Glance crops them to each
     * widget's shape.
     */
    internal suspend fun paint(context: Context, kinds: Set<String> = placed(context)) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        painting.withLock {
            val world = WidgetWorld.load(context)
            for ((kind, w, h) in listOf(Triple("window", 720, 432), Triple("seal", 360, 360))) {
                if (kind !in kinds) continue
                val k = imageKey(world, kind)
                if (images.containsKey(k)) continue
                images[k] = WorldSnapshot.render(
                    world.dna, world.weather, w, h,
                    genesis = world.seeker?.isGenesis == true, horizon = world.coin?.horizon?.toFloatArray(), sealed = kind == "window" && world.signed,
                    night = world.night,
                )
                // Only the latest painting of each kind is kept. The one before goes once this one is ready.
                images.keys.removeAll { it.startsWith("$kind|") && it != k }
            }
        }
    }

    /** The kinds of widget placed on the phone: "window", "seal", both or none. */
    private fun placed(context: Context): Set<String> {
        val manager = AppWidgetManager.getInstance(context)
        return buildSet {
            if (manager.getAppWidgetIds(ComponentName(context, WindowWidgetReceiver::class.java)).isNotEmpty()) add("window")
            if (manager.getAppWidgetIds(ComponentName(context, SealWidgetReceiver::class.java)).isNotEmpty()) add("seal")
        }
    }

    fun installed(context: Context): Boolean = placed(context).isNotEmpty()

    /** Repaints the widgets soon, as background work that outlives the screen that asked for it. */
    fun refreshLater(context: Context) {
        androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
            "unchart-widgets", androidx.work.ExistingWorkPolicy.REPLACE,
            // After the way home has been animated: they are painted on the same render thread.
            androidx.work.OneTimeWorkRequestBuilder<WidgetRefreshWorker>().setInitialDelay(2, java.util.concurrent.TimeUnit.SECONDS).build(),
        )
    }

    suspend fun refresh(context: Context) {
        val kinds = placed(context)
        if (kinds.isEmpty()) return
        paint(context, kinds)
        revision.update { it + 1 }
        for (widget in listOfNotNull(WindowWidget().takeIf { "window" in kinds }, SealWidget().takeIf { "seal" in kinds })) {
            try {
                widget.updateAll(context)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Unchart", "Widget refresh failed", e)
            }
        }
    }
}
