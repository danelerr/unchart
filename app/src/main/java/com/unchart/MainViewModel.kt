package com.unchart

import android.app.Application
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.unchart.chain.Day
import com.unchart.chain.FreezeClient
import com.unchart.chain.Frozen
import com.unchart.chain.SeekerClient
import com.unchart.chain.SeekerIdentity
import com.unchart.market.Coin
import com.unchart.market.MarketClient
import com.unchart.market.MarketWeather
import com.unchart.market.TOKENS
import com.unchart.market.hasNetwork
import com.unchart.market.readingsInOrder
import com.unchart.market.CoinImages
import com.unchart.widget.Sticker
import com.unchart.widget.WidgetArt
import com.unchart.widget.Widgets
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import com.unchart.world.WorldDna
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The three places of the app. */
enum class Tab(val label: String) { Today("Today"), Days("Days"), You("You") }

data class UiState(
    val tab: Tab = Tab.Today,
    /** The days kept on Solana, oldest first, and the one the world is showing. */
    val days: List<Day> = emptyList(),
    val day: Day? = null,
    /** Reading the days from the chain for the first time. */
    val readingDays: Boolean = false,
    /** The chain couldn't be read: no days here doesn't mean there are none. */
    val daysUnread: Boolean = false,
    /** The sheet that shares today's world. */
    val sharing: Boolean = false,
    /** The token sticker being made for the home screen. */
    val sticker: Sticker? = null,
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
    /** The market couldn't be read the last time. */
    val offline: Boolean = false,
    /** The phone reaches the internet (see [com.unchart.market.connection]). */
    val connected: Boolean = true,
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
    /** CoinGecko couldn't be asked: no results doesn't mean the token isn't there. */
    val searchError: Boolean = false,
    /** Day or night for the paintings (see [com.unchart.world.Theme]). */
    val theme: com.unchart.world.Theme = com.unchart.world.Theme.System,
    /** The settings sheet is open. */
    val showingSettings: Boolean = false,
    /** The person's list of tokens in the picker (ids and names). */
    val myTokens: List<com.unchart.market.Token> = TOKENS,
    val busy: Boolean = false,
    val message: String? = null,
) {
    /** What is on screen is the last weather read, not today's: the market couldn't be read since. */
    val past: Boolean get() = (offline || !connected) && coin?.let { MarketWeather.isStale(it) } == true
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()
    private val store = SeedStore(application)

    // Seeker Connect from the official template (Mobile Wallet Adapter underneath):
    // https://docs.solanamobile.com/android-native/using_mobile_wallet_adapter
    // The identity points at Unchart's site, which serves the Digital Asset Links file wallets use to verify
    // that this app really is Unchart (site/public/.well-known/assetlinks.json).
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            // The site that proves this app is Unchart (Digital Asset Links at /.well-known/assetlinks.json). Phantom
            // blocks apps that name a shared workers.dev subdomain, so Unchart names its own domain.
            identity = DappIdentity("Unchart", "https://unchart.camba.tech", "icon-192.png"),
            // Mainnet, the network every wallet works on by default: Phantom refuses devnet unless its Testnet Mode is on,
            // and a Seeker's wallet lives on mainnet. The wallet only ever signs messages (the world's, and each day's
            // consent), which belong to no network; our Worker sends the devnet transaction and the sponsor pays for it.
            // Chain ids: https://github.com/solana-labs/wallet-standard/blob/master/packages/core/chains/src/index.ts
            chain = "solana:mainnet",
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
    private var tokenJob: Deferred<List<Coin>>? = null

    init {
        store.load()?.let { saved ->
            _uiState.update { it.copy(dna = saved.dna, address = saved.address, demoIndex = saved.demoIndex) }
        }
        // Authorization alone does not prove a world was signed (the user can decline step two).
        viewModelScope.launch { runCatching { seekerConnect.restore() } }
        _uiState.value.address?.let(::loadSeeker)
        _uiState.update { it.copy(coin = store.coin, seeker = store.seeker, registered = store.registered, theme = store.theme, myTokens = store.myTokens, days = store.days,
            // As they were last read: the row of tokens is whole at once, also without a connection.
            tokens = read(store.readings)) }
        readTokens()
        refreshMarket()
    }

    /** The phone reaches the internet again, or no longer. When it does, what couldn't be read is read by itself. */
    fun connected(now: Boolean) {
        val back = now && !_uiState.value.connected
        _uiState.update { it.copy(connected = now) }
        if (!back) return
        // A read that set out with no connection would only run out its time.
        tokenJob?.cancel()
        marketJob?.cancel()
        _uiState.update { it.copy(refreshing = false) }
        readTokens()
        if (store.coin?.let { System.currentTimeMillis() - it.fetchedAt in 0 until MARKET_TTL_MS } != true) refreshMarket(force = true)
        val state = _uiState.value
        if (state.address != null) {
            loadSeeker(state.address)
            if (!state.registered) recoverRegistration(state.address)
        }
        if (state.tab == Tab.Days) readDays()
        if (state.searchError) searchTokens(state.search)
    }

    /** A tap on Refresh: it always tries, and it says so when it can't. */
    fun refresh() {
        readTokens()
        refreshMarket(force = true, asked = true)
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

    /** The reading of the token followed. If the whole list is being read (see [readTokens]), it comes from there: one request. */
    fun refreshMarket(force: Boolean = false, asked: Boolean = false) {
        if (marketJob?.isActive == true) return
        val last = store.coin
        if (!force && last != null && last.id == store.coinId && System.currentTimeMillis() - last.fetchedAt in 0 until MARKET_TTL_MS) {
            _uiState.update { it.copy(coin = last, offline = false) }
            return
        }
        marketJob = viewModelScope.launch {
            _uiState.update { it.copy(refreshing = true) }
            val requested = store.coinId
            val list = tokenJob?.takeIf { it.isActive }
            // Only a tap on Refresh skips the wait between tries; coming back to the app while offline respects it.
            val coin = if (list != null) list.await().find { it.id == requested } else if (hasNetwork(getApplication())) MarketClient.current(store, MARKET_TTL_MS, force) else null
            if (coin != null && store.accept(coin)) {
                _uiState.update { it.copy(coin = coin, offline = false, refreshing = false) }
                widgetsChanged = true
            } else {
                _uiState.update {
                    val failed = requested == store.coinId
                    it.copy(offline = failed, refreshing = false, message = if (!failed || !asked) it.message
                        else if (it.connected) "CoinGecko can't be reached right now. Try again in a moment."
                        else "You're offline. It will refresh by itself when you're back.")
                }
            }
        }
    }

    /**
     * Readings for the person's tokens, so a tap changes the world at once. Read when the app opens and at most every
     * few minutes; the token followed has its own, fresher reading (see [refreshMarket]). What was read before stays.
     */
    fun readTokens(ttl: Long = TOKENS_TTL_MS) {
        val ids = pickerIds()
        val tokens = _uiState.value.tokens
        val recent = tokens.map { it.id }.containsAll(ids) && System.currentTimeMillis() - tokens.minOf { it.fetchedAt } in 0 until ttl
        if (recent || tokenJob?.isActive == true) return
        tokenJob = viewModelScope.async {
            val readings = attempt { MarketClient.fetch(ids) }.orEmpty()
            store.keepReadings(readings)
            if (readings.isNotEmpty()) widgetsChanged = true
            viewModelScope.launch(Dispatchers.IO) { CoinImages.keep(getApplication(), readings.mapNotNull { it.image }) }
            _uiState.update { state -> read(state.tokens, readings).let { state.copy(tokens = it, tokenError = it.isEmpty()) } }
            readings
        }
    }

    /** Follows a token from the main screen. Its reading may be minutes old: the world changes now, then it is refreshed. */
    fun chooseToken(id: String) {
        chooseJob?.cancel()
        val known = _uiState.value.tokens.find { it.id == id } ?: store.reading(id)
        if (known != null) {
            follow(known)
            if (System.currentTimeMillis() - known.fetchedAt > MARKET_TTL_MS) refreshMarket(force = true)
            return
        }
        chooseJob = viewModelScope.launch {
            val coin = attempt { MarketClient.fetch(listOf(id)) }?.firstOrNull()
            if (coin != null) follow(coin) else tell(UNREACHABLE)
        }
    }

    fun openTab(tab: Tab) {
        // Days opens on the latest one; leaving it, the world goes back to today.
        _uiState.update { it.copy(tab = tab, day = if (tab == Tab.Days) it.day ?: it.days.lastOrNull() else null, message = null) }
        if (tab == Tab.Days) readDays()
    }

    fun showDay(day: Day) = _uiState.update { it.copy(day = day) }

    private var daysJob: Job? = null

    fun readDays() {
        val address = _uiState.value.address ?: return
        if (_uiState.value.demoIndex != null || daysJob?.isActive == true) return
        daysJob = viewModelScope.launch {
            _uiState.update { it.copy(readingDays = it.days.isEmpty()) }
            val days = FreezeClient.days(address)
            if (_uiState.value.address != address) return@launch
            if (days != null) store.days = days
            // The first day is the registration, which may have been made on another phone.
            if (!days.isNullOrEmpty()) store.registered = true
            _uiState.update { state ->
                val list = days ?: state.days
                state.copy(days = list, readingDays = false, daysUnread = days == null, registered = store.registered, day = if (state.tab == Tab.Days) state.day ?: list.lastOrNull() else null)
            }
        }
    }

    fun share() = _uiState.update { it.copy(sharing = true) }

    fun closeShare() = _uiState.update { it.copy(sharing = false) }

    /** A sticker starts as the token followed, in the shape and color the signature picks. */
    fun makeSticker() {
        val dna = _uiState.value.dna ?: return
        _uiState.update { it.copy(sticker = Sticker.of(dna).copy(coinId = store.coinId)) }
    }

    fun changeSticker(sticker: Sticker) = _uiState.update { it.copy(sticker = sticker) }

    fun closeSticker() = _uiState.update { it.copy(sticker = null) }

    /** Hands the sticker, or the Why widget when [sticker] is null, to the launcher, drawn as it will look. */
    fun pin(sticker: Sticker?) {
        if (pinJob?.isActive == true) return
        pinJob = viewModelScope.launch { place(sticker) }
    }

    private var pinJob: Job? = null

    private suspend fun place(sticker: Sticker?) {
        val app = getApplication<Application>()
        closeSticker()
        store.keepReadings(_uiState.value.tokens)
        val coin = store.reading(sticker?.coinId)
        val night = store.theme.night(app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
        val look = withContext(Dispatchers.IO) {
            val logo = coin?.image?.let { runCatching { CoinImages.load(app, it, 192) }.getOrNull() }
            // At its usual size, with at most two pixels per dp: it travels to the launcher.
            val density = minOf(app.resources.displayMetrics.density, 2f)
            fun px(dp: Int) = (dp * density).toInt()
            if (sticker != null) WidgetArt(app, density).token(sticker, coin, logo, px(176), px(176), night) else WidgetArt(app, density).why(coin, logo, px(340), px(170), night)
        }
        if (!Widgets.pin(app, sticker, look)) tell("Long press your home screen, open Widgets and choose Unchart.")
    }

    /** Opened from a widget: its token's world, or why the screen looks the way it does. */
    fun openFrom(token: String?, why: Boolean) {
        val state = _uiState.value
        if (state.dna == null || state.justPainted || (token == null && !why)) return
        _uiState.update {
            it.copy(choosingToken = false, sharing = false, showingSettings = false, showingWorld = false, sticker = null,
                askingFreeze = false, frozen = null, walletHint = null, message = null)
        }
        openTab(Tab.Today)
        if (token != null && token != store.coinId) chooseToken(token)
        if (why) startStory()
    }

    fun tell(message: String?) = _uiState.update { it.copy(message = message) }

    /** The person's list of tokens, plus the one they follow if it isn't in it. */
    private fun pickerIds(): List<String> {
        val mine = store.myTokens
        return (mine.map { it.id } + store.coinId).distinct()
    }

    /** Adds a token found with search at the end of the list, with its market reading. Its place is the person's to choose. */
    fun addToken(hit: com.unchart.market.SearchHit) {
        val mine = store.myTokens
        if (mine.any { it.id == hit.id }) return
        if (mine.size >= com.unchart.market.MAX_TOKENS) {
            _uiState.update { it.copy(message = "Your list holds ${com.unchart.market.MAX_TOKENS} tokens. Remove one to add ${hit.symbol}.") }
            return
        }
        val list = mine + com.unchart.market.Token(hit.id, hit.name)
        store.myTokens = list
        _uiState.update { it.copy(myTokens = list, message = null) }
        viewModelScope.launch {
            val coin = attempt { MarketClient.fetch(listOf(hit.id)) }?.firstOrNull() ?: return@launch
            store.keepReadings(listOf(coin))
            _uiState.update { it.copy(tokens = read(it.tokens, listOf(coin))) }
        }
    }

    /** The readings to show, with the [fresh] ones in: always in the order the person's list has now. */
    private fun read(known: List<Coin>, fresh: List<Coin> = emptyList()): List<Coin> = readingsInOrder(pickerIds(), known + listOfNotNull(store.coin), fresh)

    /** Moves a token in the person's list: the first ones are the main screen's. */
    fun moveToken(from: Int, to: Int) {
        val list = store.myTokens.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        list.add(to, list.removeAt(from))
        store.myTokens = list
        _uiState.update { it.copy(myTokens = list, tokens = read(it.tokens)) }
    }

    /** Takes a token out of the list. The one being followed stays, at the end, while it's followed. */
    fun removeToken(id: String) {
        val list = store.myTokens.filter { it.id != id }
        store.myTokens = list
        _uiState.update { it.copy(myTokens = list, tokens = read(it.tokens)) }
    }

    fun openTokens() {
        chooseJob?.cancel()
        _uiState.update { it.copy(choosingToken = true, tokens = read(it.tokens), tokenError = false, search = "", results = emptyList(), searchError = false) }
        readTokens(MARKET_TTL_MS)
    }

    private var searchJob: Job? = null
    private var chooseJob: Job? = null

    /**
     * Searches CoinGecko as the user types, a moment after the last key. Each key cancels the previous search, and a
     * cancelled search stays silent: only the latest query can show results or an error.
     */
    fun searchTokens(query: String) {
        _uiState.update { it.copy(search = query, searching = query.isNotBlank(), searchError = false) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            val hits = attempt { MarketClient.search(query) }
            _uiState.update { it.copy(results = hits.orEmpty(), searching = false, searchError = hits == null) }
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
            val answer = attempt { MarketClient.fetch(listOf(hit.id)) }
            val coin = answer?.firstOrNull()
            if (coin == null) {
                _uiState.update { it.copy(searching = false, message = if (answer == null) UNREACHABLE else "CoinGecko has no market data for ${hit.symbol} yet.") }
                return@launch
            }
            store.keepReadings(listOf(coin))
            _uiState.update { it.copy(searching = false) }
            // Following a token found with search also keeps it in the list, if there's room.
            val mine = store.myTokens
            if (mine.none { it.id == hit.id } && mine.size < com.unchart.market.MAX_TOKENS) {
                val list = mine + com.unchart.market.Token(hit.id, hit.name)
                store.myTokens = list
                _uiState.update { it.copy(myTokens = list) }
            }
            if (_uiState.value.choosingToken) follow(coin)
            _uiState.update { it.copy(tokens = read(it.tokens, listOf(coin))) }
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
     *
     * It runs in the ViewModel, like Solana Mobile's sample, so Android recreating the screen behind the wallet loses
     * nothing: https://github.com/solana-mobile/solana-kotlin-compose-scaffold
     */
    fun paint(host: ComponentActivity) = viewModelScope.launch {
        perform {
            val (address, signed) = seekerConnect.transact(host) { auth ->
                val account = auth.accounts.first().address
                account to signMessages(listOf(account), listOf(WorldDna.SIGN_MESSAGE.encodeToByteArray())).single()
            }
            val signature = WorldDna.signatureFrom(signed)
            val dna = WorldDna.fromSignature(signature)
            store.save(dna, address, demoIndex = null, signature = signature)
            store.registered = false
            _uiState.update { it.copy(dna = dna, address = address, demoIndex = null, justPainted = true, signature = signature, registered = false,
                tab = Tab.Today, days = emptyList(), day = null) }
            store.days = emptyList()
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

    /** Freezes the moment on Solana: the wallet signs a message, Unchart's sponsor sends and pays, the program keeps it. */
    fun freeze(host: ComponentActivity) = viewModelScope.launch {
        val state = _uiState.value
        val address = state.address ?: return@launch
        val coin = state.coin ?: return@launch
        if (state.freezing) return@launch
        if (MarketWeather.isStale(coin) || state.offline) {
            refresh()
            return@launch
        }
        val signature = store.signature
        if (signature == null) {
            _uiState.update { it.copy(message = "Sign your world once more to keep days.") }
            return@launch
        }
        _uiState.update { it.copy(freezing = true, askingFreeze = false, message = null) }
        var signed = false
        try {
            val frozen = FreezeClient.freeze(address, signature, coin, MarketWeather.mood(coin)) { text ->
                seekerConnect.signMessages(host, listOf(address), listOf(text)).single().also { signed = true }
            }
            store.registered = true
            // Shown at once; the next time Days opens it is read from the chain, with Solana's time.
            val kept = Day(frozen.index, System.currentTimeMillis(), coin.id, coin.price, coin.change24h, MarketWeather.mood(coin))
            val days = _uiState.value.days.filter { it.index != kept.index } + kept
            store.days = days
            _uiState.update { it.copy(frozen = frozen, registered = true, days = days, day = if (it.tab == Tab.Days) kept else null) }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(message = "The wallet didn't sign (${e.code}).") }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(message = if (signed) "Solana didn't confirm it in time. Look in Days before trying again: it may be there." else "Couldn't reach Solana, so nothing was signed. Try again in a moment.") }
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
        _uiState.update { it.copy(dna = dna, address = null, seeker = null, demoIndex = index, justPainted = true, message = null,
            tab = Tab.Today, days = emptyList(), day = null) }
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

    /** Asks to keep today (the first time, to register the world). What is kept is always a fresh reading. */
    fun askFreeze() {
        _uiState.update { it.copy(askingFreeze = true, message = null) }
        val state = _uiState.value
        if (state.offline || !state.connected || state.coin?.let { MarketWeather.isStale(it) } != false) refreshMarket(force = true)
    }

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
    fun switchWallet(host: ComponentActivity) = viewModelScope.launch {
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
        // The market isn't the wallet's: what was read of it stays.
        store.reading(null)?.let { store.accept(it) }
        _uiState.update { UiState(coin = store.coin, tokens = read(store.readings), theme = store.theme, myTokens = store.myTokens, connected = it.connected) }
        widgetsChanged = true
        readTokens()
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
        const val TOKENS_TTL_MS = 5 * 60_000L
        const val UNREACHABLE = "Couldn't reach CoinGecko. Check your connection."
    }
}
