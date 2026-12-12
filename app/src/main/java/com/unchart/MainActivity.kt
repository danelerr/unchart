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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.unchart.ui.WelcomeScreen
import com.unchart.ui.WorldScreen
import com.unchart.ui.theme.UnchartTheme
import com.unchart.wallpaper.UnchartWallpaperService
import com.unchart.widget.MarketWorker
import com.unchart.widget.WindowWidgetReceiver

class MainActivity : ComponentActivity() {

    /** Opens the system preview for our live wallpaper, where the user confirms it. */
    private fun openWallpaperPicker() {
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, ComponentName(this, UnchartWallpaperService::class.java))
        startActivity(intent)
    }

    /** Asks the launcher to place the Window widget (the system shows its own confirmation). */
    private fun pinWindowWidget() {
        val manager = AppWidgetManager.getInstance(this)
        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(ComponentName(this, WindowWidgetReceiver::class.java), null, null)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModels<MainViewModel>().value.refreshMarket()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MarketWorker.schedule(this)

        setContent {
            UnchartTheme {
                val viewModel: MainViewModel = viewModel()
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
                        onOpenUrl = { url -> startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) },
                        onAddWidget = ::pinWindowWidget,
                        onStoryNext = viewModel::nextStory,
                        onStorySkip = viewModel::skipStory,
                        onHowItWorks = viewModel::startStory,
                    )
                }
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }
}
