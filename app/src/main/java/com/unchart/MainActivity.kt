package com.unchart

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.unchart.market.connection
import com.unchart.ui.LocalConnected
import com.unchart.ui.WelcomeScreen
import com.unchart.ui.WorldScreen
import com.unchart.ui.theme.UnchartTheme
import com.unchart.wallpaper.UnchartWallpaperService
import com.unchart.widget.MarketWorker
import com.unchart.world.PaintedWorlds
import android.widget.Toast
import kotlinx.coroutines.launch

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

    /**
     * The wallet Android always opens, when more than one is installed: then it never asks which one to use.
     * Returns its name and package, or null when Android will ask (or only one wallet is installed).
     */
    private val walletIntent get() = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("solana-wallet:/v1/associate/local?association=x&port=1"))

    /** Whether any Mobile Wallet Adapter wallet is installed (visible through the manifest's <queries>). */
    private fun hasWallet() = packageManager.queryIntentActivities(walletIntent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()

    private fun paintOrExplain() = if (hasWallet()) viewModel.paint(this) else viewModel.noWallet()

    private fun alwaysOpenedWallet(): Pair<String, String>? {
        val intent = walletIntent
        val wallets = packageManager.queryIntentActivities(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        if (wallets.size < 2) return null
        val resolved = packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY) ?: return null
        val pkg = resolved.activityInfo.packageName
        if (wallets.none { it.activityInfo.packageName == pkg }) return null // Android shows its chooser
        return resolved.loadLabel(packageManager).toString() to pkg
    }

    /** Opens the wallet's app settings, where "Open by default" can be cleared. */
    private fun openAppSettings(pkg: String) {
        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", pkg, null)))
    }

    override fun onResume() {
        super.onResume()
        viewModel.readTokens()
        viewModel.refreshMarket()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** A widget was tapped. */
    private fun openFrom(intent: Intent) = viewModel.openFrom(intent.getStringExtra(OPEN_TOKEN), intent.getBooleanExtra(OPEN_WHY, false))

    companion object {
        const val OPEN_TOKEN = "token"
        const val OPEN_WHY = "why"
    }

    override fun onStop() {
        super.onStop()
        viewModel.leaving()
    }

    /** https://developer.android.com/topic/performance/memory#release */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) PaintedWorlds.trim()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MarketWorker.schedule(this)
        // Only while the app is on screen: https://developer.android.com/topic/libraries/architecture/coroutines#restart
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { connection(this@MainActivity).collect(viewModel::connected) } }
        // Not when it comes back from Recents, which brings the old intent again.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) openFrom(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            UnchartTheme { CompositionLocalProvider(LocalConnected provides state.connected) {

                // The last world shown: after signing out it stays painted while the welcome comes in over it.
                val lastWorld = remember { arrayOf(state) }
                if (state.dna != null) lastWorld[0] = state

                // The two screens melt into each other: no hard cut from the welcome painting to blank paper.
                Crossfade(state.dna == null, animationSpec = tween(350), label = "screen") { welcome ->
                    if (welcome) {
                        WelcomeScreen(
                            state = state,
                            onPaint = { paintOrExplain() },
                            // While the screens melt, the welcome can still take a second tap.
                            onExplore = { if (state.dna == null) viewModel.explore() },
                            onShowSettings = viewModel::showSettings,
                            onCloseSettings = viewModel::closeSettings,
                            onTheme = viewModel::setTheme,
                        )
                    } else {
                        WorldScreen(
                            state = lastWorld[0],
                            onNextDemo = viewModel::nextDemo,
                            onSetWallpaper = ::openWallpaperPicker,
                            onSignOut = viewModel::signOut,
                            onRevealDone = viewModel::revealDone,
                            onOpenTokens = viewModel::openTokens,
                            onChooseToken = { coin: com.unchart.market.Coin -> viewModel.chooseToken(coin) },
                            onToken = { id: String -> viewModel.chooseToken(id) },
                            onTab = viewModel::openTab,
                            onDay = viewModel::showDay,
                            onShare = viewModel::share,
                            onCloseShare = viewModel::closeShare,
                            onTell = viewModel::tell,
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
                            onWhyWidget = { viewModel.pin(null) },
                            onMakeSticker = viewModel::makeSticker,
                            onSticker = viewModel::changeSticker,
                            onPlaceSticker = { viewModel.pin(state.sticker) },
                            onCloseSticker = viewModel::closeSticker,
                            onPaint = { paintOrExplain() },
                            onPreview = viewModel::preview,
                            onRefresh = viewModel::refresh,
                            onReadDays = viewModel::readDays,
                            onStorySkip = viewModel::skipStory,
                            onHowItWorks = viewModel::startStory,
                            onSearch = viewModel::searchTokens,
                            onChooseSearched = { hit -> viewModel.chooseSearched(hit) },
                            onShowWorld = viewModel::showWorld,
                            onCloseWorld = viewModel::closeWorld,
                            onSwitchWallet = {
                                val always = alwaysOpenedWallet()
                                if (always == null) viewModel.switchWallet(this) else viewModel.showWalletHint(always.first, always.second)
                            },
                            onWalletSettings = { pkg -> openAppSettings(pkg) },
                            onContinueWallet = { viewModel.switchWallet(this) },
                            onCloseWalletHint = viewModel::closeWalletHint,
                            onShowSettings = viewModel::showSettings,
                            onCloseSettings = viewModel::closeSettings,
                            onTheme = viewModel::setTheme,
                            onAddToken = viewModel::addToken,
                            onRemoveToken = viewModel::removeToken,
                            onMoveToken = viewModel::moveToken,
                        )
                    }
                }
                SeekerConnectDialogs(viewModel.dialogs)
            } }
        }
    }
}
