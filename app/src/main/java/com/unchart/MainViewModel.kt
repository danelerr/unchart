package com.unchart

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.unchart.chain.FreezeClient
import com.unchart.chain.Frozen
import com.unchart.chain.SeekerClient
import com.unchart.chain.SeekerIdentity
import com.unchart.market.Coin
import com.unchart.market.MarketClient
import com.unchart.market.MarketWeather
import com.unchart.market.TOKENS
import com.unchart.widget.Widgets
import kotlinx.coroutines.Job
import com.unchart.world.Mood
import com.unchart.world.WorldDna
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val address: String? = null,
    val dna: WorldDna? = null,
    /** Set when the world comes from a demo seed instead of a signature. */
    val demoIndex: Int? = null,
    /** Live market reading that sets the weather (data from CoinGecko). */
    val coin: Coin? = null,
    /** A weather the user taps to preview. Null means the live market weather. */
    val preview: Mood? = null,
    /** The token sheet: open or not, and the latest reading of every token. */
    val choosingToken: Boolean = false,
    val tokens: List<Coin> = emptyList(),
    /** The last moment frozen on Solana, shown until the user goes back to their world. */
    val frozen: Frozen? = null,
    /** The wallet's .skr name and Genesis Token, when it has them. */
    val seeker: SeekerIdentity? = null,
    val freezing: Boolean = false,
    /** The sheet that explains freezing before the wallet opens. */
    val askingFreeze: Boolean = false,
    /** The first-run story over the painting: 0..3, or null when it isn't showing. */
    val storyStep: Int? = null,
    /** True right after a new world is painted, so the screen plays the reveal once. */
    val justPainted: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()
    private val store = SeedStore(application)

    // Seeker Connect from the official template (Mobile Wallet Adapter underneath):
    // https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter
    // The identity points at Unchart's site, which serves the Digital Asset Links file wallets use to verify
    // that this app really is Unchart (site/public/.well-known/assetlinks.json).
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Unchart", "https://unchart.parmelia.workers.dev", "icon-192.png"),
            chain = "solana:devnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    init {
        store.load()?.let { saved ->
            _uiState.update { it.copy(dna = saved.dna, address = saved.address, demoIndex = saved.demoIndex) }
        }
        seekerConnect.authorization
            .onEach { auth ->
                val address = auth?.accounts?.firstOrNull()?.address
                if (address != null) {
                    _uiState.update { it.copy(address = address) }
                    loadSeeker(address)
                }
            }
            .launchIn(viewModelScope)
        viewModelScope.launch { seekerConnect.restore() }
        _uiState.update { it.copy(coin = store.coin, seeker = store.seeker) }
        refreshMarket()
    }

    private var seekerFor: String? = null

    private fun loadSeeker(address: String) {
        if (seekerFor == address) return
        seekerFor = address
        viewModelScope.launch {
            val identity = SeekerClient.identity(address) ?: return@launch
            store.seeker = identity
            _uiState.update { it.copy(seeker = identity) }
        }
    }

    private var marketJob: Job? = null

    /** Reads the market through the proxy; keeps the last reading if the network fails. */
    fun refreshMarket() {
        if (marketJob?.isActive == true) return
        val last = _uiState.value.coin
        if (last != null && last.id == store.coinId && System.currentTimeMillis() - last.fetchedAt < MARKET_TTL_MS) return
        marketJob = viewModelScope.launch {
            runCatching { MarketClient.fetch(listOf(store.coinId)).firstOrNull() }
                .onSuccess { coin -> if (coin != null) useCoin(coin) }
        }
    }

    fun openTokens() {
        _uiState.update { it.copy(choosingToken = true) }
        viewModelScope.launch {
            runCatching { MarketClient.fetch(TOKENS.map { it.id }) }.onSuccess { coins ->
                _uiState.update { s -> s.copy(tokens = TOKENS.mapNotNull { t -> coins.find { it.id == t.id } }) }
            }
        }
    }

    fun closeTokens() = _uiState.update { it.copy(choosingToken = false) }

    fun chooseToken(coin: Coin) {
        store.coinId = coin.id
        useCoin(coin)
        _uiState.update { it.copy(choosingToken = false, preview = null) }
    }

    private fun useCoin(coin: Coin) {
        store.coin = coin
        store.mood = MarketWeather.mood(coin)
        _uiState.update { it.copy(coin = coin) }
        viewModelScope.launch { Widgets.refresh(getApplication()) }
    }

    /**
     * One tap, one wallet session: Seeker Connect's transact authorizes (or reuses the authorization) and signs
     * in the same session, so the wallet opens once and asks for both in a row.
     */
    fun paint(host: ComponentActivity) = host.lifecycleScope.launch {
        perform {
            val (address, signed) = seekerConnect.transact(host) { auth ->
                val account = auth.accounts.first().address
                account to signMessages(listOf(account), listOf(WorldDna.SIGN_MESSAGE.encodeToByteArray())).single()
            }
            val signature = WorldDna.signatureFrom(signed)
            val dna = WorldDna.fromSignature(signature)
            store.save(dna, address, demoIndex = null, signature = signature)
            Widgets.refresh(getApplication())
            _uiState.update { it.copy(dna = dna, address = address, demoIndex = null, justPainted = true) }
        }
    }

    /** Freezes the moment on Solana: the wallet signs, Unchart's sponsor pays, the program keeps it. */
    fun freeze(host: ComponentActivity) = host.lifecycleScope.launch {
        val state = _uiState.value
        val address = state.address ?: return@launch
        val coin = state.coin ?: return@launch
        val signature = store.signature
        if (signature == null) {
            _uiState.update { it.copy(message = "Sign your world once more to freeze moments.") }
            return@launch
        }
        _uiState.update { it.copy(freezing = true, askingFreeze = false, message = null) }
        try {
            val frozen = FreezeClient.freeze(address, signature, coin, MarketWeather.mood(coin)) { tx ->
                seekerConnect.signTransactions(host, listOf(tx)).single()
            }
            _uiState.update { it.copy(frozen = frozen) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "The wallet didn't sign (${e.code}).") }
        } catch (e: Exception) {
            android.util.Log.e("Unchart", "freeze failed: " + e.stackTraceToString().take(3000))
            _uiState.update { it.copy(message = "Couldn't freeze it: ${e.message ?: e::class.simpleName}") }
        } finally {
            _uiState.update { it.copy(freezing = false) }
        }
    }

    fun closeFrozen() = _uiState.update { it.copy(frozen = null) }

    fun explore() = showDemo(0)

    fun nextDemo() = showDemo(((_uiState.value.demoIndex ?: -1) + 1) % WorldDna.DEMO_COUNT)

    private fun showDemo(index: Int) {
        val dna = WorldDna.demo(index)
        store.save(dna, address = null, demoIndex = index)
        viewModelScope.launch { Widgets.refresh(getApplication()) }
        _uiState.update { it.copy(dna = dna, demoIndex = index, justPainted = true, message = null) }
    }

    /** Tapping the live weather again clears the preview. */
    fun preview(mood: Mood) = _uiState.update {
        val live = it.coin?.let(MarketWeather::mood)
        it.copy(preview = if (mood == live || mood == it.preview) null else mood)
    }

    fun revealDone() {
        _uiState.update { it.copy(justPainted = false) }
        if (!store.storySeen) startStory()
    }

    private var storyJob: Job? = null

    fun startStory() = _uiState.update { it.copy(storyStep = 0, preview = null) }

    fun nextStory() {
        val step = (_uiState.value.storyStep ?: return) + 1
        _uiState.update { it.copy(storyStep = step) }
        storyJob?.cancel()
        if (step == 2) {
            // Show the weather instead of describing it: a falling day, a rising day, then today again.
            storyJob = viewModelScope.launch {
                kotlinx.coroutines.delay(700)
                _uiState.update { it.copy(preview = Mood.Mist) }
                kotlinx.coroutines.delay(2200)
                _uiState.update { it.copy(preview = Mood.Bloom) }
                kotlinx.coroutines.delay(2200)
                _uiState.update { it.copy(preview = null) }
            }
        } else {
            _uiState.update { it.copy(preview = null) }
        }
    }

    fun skipStory() {
        storyJob?.cancel()
        store.storySeen = true
        _uiState.update { it.copy(storyStep = null, preview = null) }
    }

    fun askFreeze() = _uiState.update { it.copy(askingFreeze = true, message = null) }

    fun cancelFreeze() = _uiState.update { it.copy(askingFreeze = false) }

    fun signOut() = viewModelScope.launch {
        runCatching { seekerConnect.disconnect() }
        store.clear()
        _uiState.update { UiState() }
    }

    private suspend fun perform(action: suspend () -> Unit) {
        _uiState.update { it.copy(busy = true, message = null) }
        try {
            action()
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "The wallet didn't sign (${e.code}). Try again.") }
        } finally {
            _uiState.update { it.copy(busy = false) }
        }
    }

    private companion object {
        const val MARKET_TTL_MS = 60_000L
    }
}
