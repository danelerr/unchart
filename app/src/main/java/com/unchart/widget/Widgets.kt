package com.unchart.widget

import android.content.Context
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
) {
    /** Text over the sky (top): dark unless the sky is night. */
    val ink get() = if (dna.palette.night) Color(0xFFF2ECE1) else Color(0xFF2B2630)

    /** Text over the ground (bottom): the nearest ridge is dark in every palette, so paper reads best. */
    val onGround get() = Color(0xFFF2ECE1)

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
            )
        }
    }
}

@Composable
private fun worldImage(context: Context, world: WidgetWorld, size: DpSize): ImageProvider {
    val density = context.resources.displayMetrics.density
    // Keep the bitmap under the RemoteViews memory budget: watercolor stays soft at this size.
    val scale = min(1f, 720f / (maxOf(size.width.value, size.height.value) * density))
    val w = (size.width.value * density * scale).roundToInt().coerceAtLeast(64)
    val h = (size.height.value * density * scale).roundToInt().coerceAtLeast(64)
    val bitmap = remember(world, w, h) {
        WorldSnapshot.render(world.dna, world.weather, w, h, genesis = world.seeker?.isGenesis == true, horizon = world.coin?.horizon)
    }
    return ImageProvider(bitmap)
}

/** "Window": your world with today's weather and the market line. Resizes from a strip to a large window. */
class WindowWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val world = WidgetWorld.load(context)
        provideContent {
            val size = LocalSize.current
            val ink = ColorProvider(world.ink)
            val onGround = ColorProvider(world.onGround)
            Box(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).clickable(actionStartActivity<MainActivity>()),
            ) {
                Image(
                    provider = worldImage(context, world, size),
                    contentDescription = "Your Unchart world, ${world.mood.label}",
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Column(GlanceModifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.Bottom) {
                    Text(
                        world.mood.label,
                        style = TextStyle(color = onGround, fontSize = if (size.height < 100.dp) 18.sp else 24.sp, fontFamily = FontFamily.Serif),
                    )
                    Text(
                        world.coin?.let(MarketWeather::line) ?: "Open Unchart to read the market",
                        style = TextStyle(color = onGround, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                    )
                }
                world.seeker?.domain?.let { name ->
                    Box(GlanceModifier.fillMaxSize().padding(14.dp), contentAlignment = Alignment.TopEnd) {
                        Text(name, style = TextStyle(color = ink, fontSize = 12.sp, fontFamily = FontFamily.Serif))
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
        val world = WidgetWorld.load(context)
        provideContent {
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
                        Text(
                            "${coin.symbol} ${MarketWeather.change(coin)}",
                            modifier = GlanceModifier.padding(bottom = side / 7),
                            style = TextStyle(color = ColorProvider(world.onGround), fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            }
        }
    }
}

class WindowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WindowWidget()
}

class SealWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SealWidget()
}

object Widgets {
    /** Redraws every Unchart widget with the stored world and the latest market reading. */
    suspend fun refresh(context: Context) {
        runCatching {
            WindowWidget().updateAll(context)
            SealWidget().updateAll(context)
        }
    }
}
