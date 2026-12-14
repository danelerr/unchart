package com.unchart.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.unchart.SeedStore
import com.unchart.market.MarketClient
import com.unchart.market.railOf
import com.unchart.ui.Fraunces
import com.unchart.ui.GlassButton
import com.unchart.ui.Ink
import com.unchart.ui.Paper
import com.unchart.ui.StickerEditor
import com.unchart.ui.paperAt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Changes a sticker that is already on the home screen: the launcher opens it when the widget is held.
 * https://developer.android.com/develop/ui/views/appwidgets/configuration
 */
class StickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        setResult(Activity.RESULT_CANCELED, result)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        val store = SeedStore(this)
        setContent {
            val dark = store.theme.night(isSystemInDarkTheme())
            val fg = if (dark) Paper else Ink
            // The bars' icons follow Unchart's own day or night, not only the phone's.
            LaunchedEffect(dark) { SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }.let { enableEdgeToEdge(it, it) } }
            var sticker by remember { mutableStateOf(Widgets.sticker(store, widgetId).let { it.copy(coinId = it.coinId ?: store.coinId) }) }
            // With its own token among them, also when it has left the first ones of the list.
            val tokens = remember { railOf(store.myTokens.map { it.id }, sticker.coinId) }
            var readings by remember { mutableStateOf(tokens.mapNotNull(store::reading)) }
            var saving by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                val missing = tokens.filter { id -> readings.none { it.id == id } }
                if (missing.isEmpty()) return@LaunchedEffect
                val fresh = try {
                    MarketClient.fetch(missing)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@LaunchedEffect // Without a connection, their letters.
                }
                store.keepReadings(fresh)
                readings = readings + fresh
            }
            val ground = rememberLayerBackdrop()
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(ground).background(paperAt(dark)))
                Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(22.dp)) {
                    Text("Your sticker", style = TextStyle(fontFamily = Fraunces, fontSize = 30.sp, color = fg))
                    StickerEditor(sticker, tokens, { id -> readings.find { it.id == id } }, { id -> store.myTokens.find { it.id == id }?.name ?: id }, dark, ground) { sticker = it }
                    GlassButton("Done", ground, {
                        saving = true
                        store.keepSticker(widgetId, sticker)
                        setResult(Activity.RESULT_OK, result)
                        // The activity draws the widget before it leaves, and nothing cuts it halfway:
                        // https://developer.android.com/develop/ui/views/appwidgets/configuration#update-from-configuration
                        // With what the phone already has, so it never waits for the network: what is missing comes later.
                        lifecycleScope.launch {
                            withContext(NonCancellable) { if (!Widgets.refresh(applicationContext, online = false)) Widgets.refreshLater(applicationContext, 0) }
                            finish()
                        }
                    }, Modifier.padding(top = 24.dp), dark = dark, enabled = !saving)
                }
            }
        }
    }
}
