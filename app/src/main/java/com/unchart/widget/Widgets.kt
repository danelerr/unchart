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
            )
        }
    }
}

@Composable
private fun worldImage(context: Context, world: WidgetWorld, size: DpSize, sealed: Boolean = false): ImageProvider {
    val density = context.resources.displayMetrics.density
    // Keep the bitmap under the RemoteViews memory budget: watercolor stays soft at this size.
    val scale = min(1f, 720f / (maxOf(size.width.value, size.height.value) * density))
    val w = (size.width.value * density * scale).roundToInt().coerceAtLeast(64)
    val h = (size.height.value * density * scale).roundToInt().coerceAtLeast(64)
    val bitmap = remember(world, w, h, sealed) {
        WorldSnapshot.render(world.dna, world.weather, w, h, genesis = world.seeker?.isGenesis == true, horizon = world.coin?.horizon, sealed = sealed)
    }
    return ImageProvider(bitmap)
}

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
        provideContent {
            val world = currentWorld(context)
            val size = LocalSize.current
            val onGround = ColorProvider(world.onGround)
            Box(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).clickable(actionStartActivity<MainActivity>()),
            ) {
                Image(
                    provider = worldImage(context, world, size, sealed = world.signed),
                    contentDescription = "Your Unchart world, ${world.mood.label}",
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.fillMaxSize(),
                )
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
                        Text(coin?.let(MarketWeather::line) ?: "Open Unchart",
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
        provideContent {
            val world = currentWorld(context)
            val size = LocalSize.current
            val side = min(size.width.value, size.height.value).dp
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Box(
                    GlanceModifier.size(side).cornerRadius(side / 2).clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Image(
                        provider = worldImage(context, world, DpSize(side, side)),
                        contentDescription = "Your Unchart world, ${world.mood.label}",
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.fillMaxSize(),
                    )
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

    fun installed(context: Context): Boolean {
        val manager = AppWidgetManager.getInstance(context)
        return listOf(WindowWidgetReceiver::class.java, SealWidgetReceiver::class.java).any {
            manager.getAppWidgetIds(ComponentName(context, it)).isNotEmpty()
        }
    }

    suspend fun refresh(context: Context) {
        if (!installed(context)) return
        revision.update { it + 1 }
        for (widget in listOf(WindowWidget(), SealWidget())) {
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
