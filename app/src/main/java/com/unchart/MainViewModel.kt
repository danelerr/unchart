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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class UiState(
    val address: String? = null,
    val dna: WorldDna? = null,
    /** Set when the world comes from a demo seed instead of a signature. */
    val demoIndex: Int? = null,
    /** Live market reading that sets the weather (data from CoinGecko). */
    val coin: Coin? = null,
    /** "What if": a 24-hour change the user previews (−2, 0 or +2 %). Null means the live market. */
    val preview: Double? = null,
    /** The token sheet: open or not, and the latest reading of every token. */
    val choosingToken: Boolean = false,
    val tokens: List<Coin> = emptyList(),
    val tokenError: Boolean = false,
    val offline: Boolean = false,
    val refreshing: Boolean = false,
    /** The last moment frozen on Solana, shown until the user goes back to their world. */
    val frozen: Frozen? = null,
    /** The wallet's .skr name and Genesis Token, when it has them. */
    val seeker: SeekerIdentity? = null,
    val freezing: Boolean = false,
    /** The sheet that explains freezing before the wallet opens. */
    val askingFreeze: Boolean = false,
    val showingGuide: Boolean = false,
    /** True right after a new world is painted, so the screen plays the reveal once. */
    val justPainted: Boolean = false,
    /** The wallet's signature, right after signing: the intro draws its 64 bytes before they become the world. */
    val signature: ByteArray? = null,
    /** The card that shows what the signature made: shown once after signing, and from the wallet's seal. */
    val showingWorld: Boolean = false,
    /** The world is registered on Solana (its first moment frozen with the seed proof). */
    val registered: Boolean = false,
    /** Android always opens this wallet (name, package): switching needs its default cleared first. */
    val walletHint: Pair<String, String>? = null,
    /** Searching CoinGecko from the token sheet. */
    val search: String = "",
    val results: List<com.unchart.market.SearchHit> = emptyList(),
    val searching: Boolean = false,
    /** Day or night for the paintings (see [com.unchart.world.Theme]). */
    val theme: com.unchart.world.Theme = com.unchart.world.Theme.System,
    /** The settings sheet is open. */
    val showingSettings: Boolean = false,
    /** The person's list of tokens in the picker (ids and names). */
    val myTokens: List<com.unchart.market.Token> = TOKENS,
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

    private var seekerFor: String? = null

    /**
     * Widgets can't be seen while the app is open, and painting them shares the render thread with the app, so they
     * are repainted when the user leaves (see [leaving]) instead of in the middle of a transition.
     */
    private var widgetsChanged = false

    fun leaving() {
        if (!widgetsChanged) return
        widgetsChanged = false
        Widgets.refreshLater(getApplication())
    }
    private var marketJob: Job? = null
    private var tokenJob: Job? = null

    init {
        store.load()?.let { saved ->
            _uiState.update { it.copy(dna = saved.dna, address = saved.address, demoIndex = saved.demoIndex) }
        }
        // Authorization alone does not prove a world was signed (the user can decline step two).
        viewModelScope.launch { runCatching { seekerConnect.restore() } }
        _uiState.value.address?.let(::loadSeeker)
        _uiState.update { it.copy(coin = store.coin, seeker = store.seeker, registered = store.registered, theme = store.theme, myTokens = store.myTokens) }
        refreshMarket()
    }

    private fun loadSeeker(address: String) {
        if (seekerFor == address || store.seekerFresh(address)) return
        seekerFor = address
        viewModelScope.launch {
            val identity = SeekerClient.identity(address)
            if (identity == null) {
                // Couldn't reach it: let the next opening of the app try again.
                if (seekerFor == address) seekerFor = null
                return@launch
            }
            if (_uiState.value.address != address) return@launch
            store.keepSeeker(address, identity)
            widgetsChanged = true
            _uiState.update { it.copy(seeker = identity) }
        }
    }

    fun refreshMarket(force: Boolean = false) {
        if (marketJob?.isActive == true) return
        val last = store.coin
        if (!force && last != null && last.id == store.coinId && System.currentTimeMillis() - last.fetchedAt in 0 until MARKET_TTL_MS) {
            _uiState.update { it.copy(coin = last, offline = false) }
            return
        }
        marketJob = viewModelScope.launch {
            _uiState.update { it.copy(refreshing = true) }
            val requested = store.coinId
            // Only a tap on Refresh skips the wait between tries; coming back to the app while offline respects it.
            val coin = MarketClient.current(store, MARKET_TTL_MS, force)
            if (coin != null && store.accept(coin)) {
                _uiState.update { it.copy(coin = coin, offline = false, refreshing = false) }
                widgetsChanged = true
            } else {
                _uiState.update { it.copy(offline = requested == store.coinId, refreshing = false) }
            }
        }
    }

    /** The person's list of tokens, plus the one they follow if it isn't in it. */
    private fun pickerIds(): List<String> {
        val mine = store.myTokens
        return (listOfNotNull(store.coinId.takeIf { id -> mine.none { it.id == id } }) + mine.map { it.id }).distinct()
    }

    /** Adds a token found with search to the list (at the top), with its market reading. */
    fun addToken(hit: com.unchart.market.SearchHit) {
        val mine = store.myTokens
        if (mine.any { it.id == hit.id }) return
        if (mine.size >= com.unchart.market.MAX_TOKENS) {
            _uiState.update { it.copy(message = "Your list holds ${com.unchart.market.MAX_TOKENS} tokens. Remove one to add ${hit.symbol}.") }
            return
        }
        val list = listOf(com.unchart.market.Token(hit.id, hit.name)) + mine
        store.myTokens = list
        _uiState.update { it.copy(myTokens = list, message = null) }
        viewModelScope.launch {
            val coin = attempt { MarketClient.fetch(listOf(hit.id)) }?.firstOrNull() ?: return@launch
            _uiState.update { it.copy(tokens = listOf(coin) + it.tokens.filter { t -> t.id != coin.id }) }
        }
    }

    /** Takes a token out of the list. The one being followed stays at the top of the picker while it's followed. */
    fun removeToken(id: String) {
        val list = store.myTokens.filter { it.id != id }
        store.myTokens = list
        _uiState.update { state ->
            state.copy(myTokens = list, tokens = state.tokens.filter { it.id != id || it.id == store.coinId })
        }
    }

    fun openTokens() {
        chooseJob?.cancel()
        val ids = pickerIds()
        val cached = _uiState.value.tokens
        val recent = cached.map { it.id } == ids && System.currentTimeMillis() - cached.first().fetchedAt in 0 until MARKET_TTL_MS
        _uiState.update { it.copy(choosingToken = true, tokens = if (recent) cached else emptyList(), tokenError = false, search = "", results = emptyList()) }
        if (recent || tokenJob?.isActive == true) return
        tokenJob = viewModelScope.launch {
            val readings = attempt { MarketClient.fetch(ids) }.orEmpty()
            val coins = ids.mapNotNull { id -> readings.find { it.id == id } }
            _uiState.update { it.copy(tokens = coins, tokenError = coins.isEmpty()) }
        }
    }

    private var searchJob: Job? = null
    private var chooseJob: Job? = null

    /**
     * Searches CoinGecko as the user types, a moment after the last key. Each key cancels the previous search, and a
     * cancelled search stays silent: only the latest query can show results or an error.
     */
    fun searchTokens(query: String) {
        _uiState.update { it.copy(search = query, searching = query.isNotBlank()) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            val hits = attempt { MarketClient.search(query) }
            _uiState.update { it.copy(results = hits.orEmpty(), searching = false, tokenError = hits == null) }
        }
    }

    /**
     * Follows a token found with search: reads its market, then it sets the weather like any other. The latest tap
     * wins, and closing the sheet drops a choice still on its way.
     */
    fun chooseSearched(hit: com.unchart.market.SearchHit) {
        chooseJob?.cancel()
        chooseJob = viewModelScope.launch {
            _uiState.update { it.copy(searching = true) }
            val coin = attempt { MarketClient.fetch(listOf(hit.id)) }?.firstOrNull()
            if (coin == null) {
                _uiState.update { it.copy(searching = false, message = "CoinGecko has no market data for ${hit.symbol} yet.") }
                return@launch
            }
            _uiState.update { it.copy(searching = false, tokens = (listOf(coin) + it.tokens.filter { t -> t.id != coin.id })) }
            // Following a token found with search also keeps it in the list, if there's room.
            val mine = store.myTokens
            if (mine.none { it.id == hit.id } && mine.size < com.unchart.market.MAX_TOKENS) {
                val list = listOf(com.unchart.market.Token(hit.id, hit.name)) + mine
                store.myTokens = list
                _uiState.update { it.copy(myTokens = list) }
            }
            follow(coin)
        }
    }

    fun closeTokens() {
        searchJob?.cancel()
        chooseJob?.cancel()
        _uiState.update { it.copy(choosingToken = false, searching = false) }
    }

    fun chooseToken(coin: Coin) {
        chooseJob?.cancel()
        follow(coin)
    }

    private fun follow(coin: Coin) {
        if (!_uiState.value.choosingToken) return
        searchJob?.cancel()
        marketJob?.cancel()
        store.accept(coin, selected = true)
        _uiState.update { it.copy(coin = store.coin, choosingToken = false, preview = null, searching = false,
            offline = false, refreshing = false, message = null) }
        widgetsChanged = true
    }

    /** Like runCatching, except that cancellation stays cancellation: a replaced request never reports an error. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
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
            store.registered = false
            _uiState.update { it.copy(dna = dna, address = address, demoIndex = null, justPainted = true, signature = signature, registered = false) }
            loadSeeker(address)
            recoverRegistration(address)
            widgetsChanged = true
        }
    }

    /** A world registered from another phone, or before a reinstall, is still registered: ask the chain. */
    private fun recoverRegistration(address: String) = viewModelScope.launch {
        if (FreezeClient.isRegistered(address) != true || _uiState.value.address != address) return@launch
        store.registered = true
        _uiState.update { it.copy(registered = true) }
    }

    /** No Solana wallet on this phone: say so plainly instead of the wallet adapter's error. */
    fun noWallet() = _uiState.update {
        it.copy(message = "No Solana wallet on this phone. Install Phantom or Solflare (a Seeker has Seed Vault built in), then tap Paint mine again.")
    }

    /** Freezes the moment on Solana: the wallet signs, Unchart's sponsor pays, the program keeps it. */
    fun freeze(host: ComponentActivity) = host.lifecycleScope.launch {
        val state = _uiState.value
        val address = state.address ?: return@launch
        val coin = state.coin ?: return@launch
        if (state.freezing) return@launch
        if (MarketWeather.isStale(coin) || state.offline) {
            _uiState.update { it.copy(askingFreeze = false, message = "Refresh the market before saving a moment.") }
            return@launch
        }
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
            store.registered = true
            _uiState.update { it.copy(frozen = frozen, registered = true) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "The wallet didn't sign (${e.code}).") }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(message = "Couldn’t confirm on devnet. Check your wallet history before retrying.") }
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
        widgetsChanged = true
        _uiState.update { it.copy(dna = dna, address = null, seeker = null, demoIndex = index, justPainted = true, message = null) }
    }

    fun preview(change24h: Double?) = _uiState.update { it.copy(preview = change24h) }

    /** After the reveal: a signed world shows what the signature made; a sample goes straight to the explanation. */
    fun revealDone() {
        val state = _uiState.value
        if (!state.justPainted) return
        val signed = state.demoIndex == null && state.address != null
        _uiState.update { it.copy(justPainted = false, showingWorld = signed) }
        if (!signed && !store.storySeen) startStory()
    }

    fun showWorld() = _uiState.update { it.copy(showingWorld = true) }

    fun closeWorld() {
        _uiState.update { it.copy(showingWorld = false, signature = null) }
        if (!store.storySeen) startStory()
    }

    fun startStory() = _uiState.update { it.copy(showingGuide = true, preview = null) }

    fun skipStory() {
        store.storySeen = true
        _uiState.update { it.copy(showingGuide = false, preview = null) }
    }

    fun askFreeze() = _uiState.update { it.copy(askingFreeze = true, message = null) }

    fun cancelFreeze() = _uiState.update { it.copy(askingFreeze = false) }

    /**
     * Signs out: Seeker Connect forgets the wallet's authorization (and which wallet it was), and the phone forgets
     * the world and its seal. Signing again with the same wallet brings the same world back.
     */
    fun signOut() = viewModelScope.launch { forget() }

    /**
     * Another wallet: sign out, then connect again. With no wallet remembered, Android opens the wallet chooser
     * (unless a wallet was set to always open), so Phantom, Solflare or Seed Vault can be picked.
     */
    fun switchWallet(host: ComponentActivity) = host.lifecycleScope.launch {
        forget()
        paint(host).join()
    }

    fun showSettings() = _uiState.update { it.copy(showingSettings = true) }

    fun closeSettings() = _uiState.update { it.copy(showingSettings = false) }

    /** Day, night or the phone's choice. The wallpaper reads it the next time it is seen; widgets repaint on leaving. */
    fun setTheme(theme: com.unchart.world.Theme) {
        store.theme = theme
        widgetsChanged = true
        _uiState.update { it.copy(theme = theme) }
    }

    fun showWalletHint(name: String, pkg: String) = _uiState.update { it.copy(walletHint = name to pkg) }

    fun closeWalletHint() = _uiState.update { it.copy(walletHint = null) }

    private suspend fun forget() {
        runCatching { seekerConnect.disconnect() }
        marketJob?.cancel()
        tokenJob?.cancel()
        seekerFor = null
        store.clear()
        _uiState.update { UiState(theme = store.theme, myTokens = store.myTokens) }
        widgetsChanged = true
        refreshMarket(force = true)
    }

    private suspend fun perform(action: suspend () -> Unit) {
        if (_uiState.value.busy) return
        _uiState.update { it.copy(busy = true, message = null) }
        try {
            action()
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "The wallet didn't sign (${e.code}). Try again.") }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(message = "Couldn’t finish signing. Try again or explore a sample.") }
        } finally {
            _uiState.update { it.copy(busy = false) }
        }
    }

    private companion object {
        const val MARKET_TTL_MS = 60_000L
    }
}
