package com.unchart

import android.app.WallpaperManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.unchart.ui.WelcomeScreen
import com.unchart.ui.WorldScreen
import com.unchart.ui.theme.UnchartTheme
import com.unchart.wallpaper.UnchartWallpaperService
import com.unchart.widget.MarketWorker
import com.unchart.widget.WindowWidgetReceiver
import com.unchart.widget.SealWidgetReceiver
import android.widget.Toast

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    /** Opens the system preview for our live wallpaper, where the user confirms it. */
    private fun openWallpaperPicker() {
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, UnchartWallpaperService::class.java))
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, "Open Wallpaper & style and choose Unchart in Live wallpapers.", Toast.LENGTH_LONG).show()
        }
    }

    /** Asks the launcher to place a widget (the system shows its own confirmation). */
    private fun pinWidget(compact: Boolean) {
        val manager = AppWidgetManager.getInstance(this)
        val receiver = if (compact) SealWidgetReceiver::class.java else WindowWidgetReceiver::class.java
        if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(ComponentName(this, receiver), null, null)) {
            Toast.makeText(this, "Long press your home screen, open Widgets and choose Unchart.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshMarket()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MarketWorker.schedule(this)

        setContent {
            UnchartTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()

                if (state.dna == null) {
                    WelcomeScreen(
                        state = state,
                        onPaint = { viewModel.paint(this) },
                        onExplore = viewModel::explore,
                    )
                } else {
                    WorldScreen(
                        state = state,
                        onNextDemo = viewModel::nextDemo,
                        onSetWallpaper = ::openWallpaperPicker,
                        onSignOut = viewModel::signOut,
                        onRevealDone = viewModel::revealDone,
                        onOpenTokens = viewModel::openTokens,
                        onChooseToken = viewModel::chooseToken,
                        onCloseTokens = viewModel::closeTokens,
                        onAskFreeze = viewModel::askFreeze,
                        onFreeze = { viewModel.freeze(this) },
                        onCancelFreeze = viewModel::cancelFreeze,
                        onCloseFrozen = viewModel::closeFrozen,
                        onOpenUrl = { url ->
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                            } catch (_: android.content.ActivityNotFoundException) {
                                Toast.makeText(this, "Install a browser to open the explorer.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onAddWidget = ::pinWidget,
                        onPaint = { viewModel.paint(this) },
                        onPreview = viewModel::preview,
                        onRefresh = { viewModel.refreshMarket(force = true) },
                        onStorySkip = viewModel::skipStory,
                        onHowItWorks = viewModel::startStory,
                        onSearch = viewModel::searchTokens,
                        onChooseSearched = { hit -> viewModel.chooseSearched(hit) },
                        onShowWorld = viewModel::showWorld,
                        onCloseWorld = viewModel::closeWorld,
                    )
                }
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }
}
