package com.unchart

import android.content.Context
import com.unchart.chain.SeekerIdentity
import com.unchart.market.Coin
import com.unchart.widget.Sticker
import com.unchart.world.Mood
import com.unchart.world.WorldDna

/**
 * Remembers the world on this phone, so the wallpaper and the widgets can draw it without
 * asking the wallet again. The original signature is also kept locally for Freeze.
 */
class SeedStore(context: Context, name: String = "unchart") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun save(dna: WorldDna, address: String?, demoIndex: Int?, signature: ByteArray? = null) {
        prefs.edit()
            .remove(KEY_SCENE) // scenes were a choice in an earlier build; the land is now the signature's
            .putString(KEY_SEED, dna.seedHex)
            .putString(KEY_SIGNATURE, signature?.joinToString("") { "%02x".format(it) })
            .putString(KEY_ADDRESS, address)
            .putInt(KEY_DEMO, demoIndex ?: -1)
            .apply()
    }

    fun load(): Saved? {
        val hex = prefs.getString(KEY_SEED, null) ?: return null
        val seed = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        if (seed.size != 32) return null
        val demo = prefs.getInt(KEY_DEMO, -1).takeIf { it >= 0 }
        return Saved(WorldDna.fromSeed(seed), prefs.getString(KEY_ADDRESS, null), demo)
    }

    /** The weather the user is looking at. Until market data arrives, it is the preview they picked. */
    var mood: Mood
        get() = Mood.entries.getOrElse(prefs.getInt(KEY_MOOD, Mood.Clear.ordinal)) { Mood.Clear }
        set(value) = prefs.edit().putInt(KEY_MOOD, value.ordinal).apply()

    /** Last market reading, shared by the app and the wallpaper. */
    var coin: Coin?
        get() {
            val id = prefs.getString(KEY_COIN_ID, null) ?: return null
            return Coin(
                id = id,
                symbol = prefs.getString(KEY_COIN_SYMBOL, "") ?: "",
                // Kept as text, so a long-tail price like 0.00000123 keeps every digit (a Float would round it).
                price = prefs.getString(KEY_COIN_PRICE_EXACT, null)?.toDoubleOrNull() ?: prefs.getFloat(KEY_COIN_PRICE, 0f).toDouble(),
                change1h = prefs.getFloat(KEY_COIN_1H, 0f).toDouble(),
                change24h = prefs.getFloat(KEY_COIN_24H, 0f).toDouble(),
                fetchedAt = prefs.getLong(KEY_COIN_AT, 0L),
                updatedAt = prefs.getLong("source_time", 0L),
                change7d = prefs.getFloat(KEY_COIN_7D, Float.NaN).toDouble(),
                horizon = prefs.getString(KEY_COIN_HORIZON, "").orEmpty().split(',').mapNotNull { it.toFloatOrNull() },
                image = prefs.getString(KEY_COIN_IMAGE, null),
            )
        }
        set(value) {
            if (value == null) return
            prefs.edit()
                .putString(KEY_COIN_ID, value.id)
                .putString(KEY_COIN_CHOICE, value.id)
                .putLong("source_time", value.updatedAt)
                .putString(KEY_COIN_SYMBOL, value.symbol)
                .putString(KEY_COIN_PRICE_EXACT, value.price.toString())
                .putFloat(KEY_COIN_1H, value.change1h.toFloat())
                .putFloat(KEY_COIN_24H, value.change24h.toFloat())
                .putLong(KEY_COIN_AT, value.fetchedAt)
                .putFloat(KEY_COIN_7D, value.change7d.toFloat())
                .putString(KEY_COIN_HORIZON, value.horizon.joinToString(","))
                .putString(KEY_COIN_IMAGE, value.image)
                .apply()
        }

    /** Seeker identity of the wallet, so the wallpaper can sign the painting and gild the sun. */
    var seeker: SeekerIdentity?
        get() {
            if (!prefs.contains(KEY_SKR_CHECKED)) return null
            val number = prefs.getLong(KEY_GENESIS, -1L).takeIf { it >= 0 }
            return SeekerIdentity(prefs.getString(KEY_SKR, null), number)
        }
        set(value) {
            prefs.edit()
                .putBoolean(KEY_SKR_CHECKED, value != null)
                .putString(KEY_SKR, value?.domain)
                .putLong(KEY_GENESIS, value?.genesisNumber ?: -1L)
                .apply()
        }

    /**
     * Whether the Seeker identity was read for this wallet in the last 6 hours. A .skr name and a Genesis Token
     * rarely change, so opening the app doesn't ask the network again. Signing out or switching wallets clears it.
     */
    fun seekerFresh(address: String): Boolean = prefs.getString(KEY_SKR_FOR, null) == address &&
        System.currentTimeMillis() - prefs.getLong(KEY_SKR_AT, 0L) in 0 until 6 * 60 * 60_000L

    fun keepSeeker(address: String, identity: SeekerIdentity) {
        seeker = identity
        prefs.edit().putString(KEY_SKR_FOR, address).putLong(KEY_SKR_AT, System.currentTimeMillis()).apply()
    }

    /** The world was registered on Solana (its first moment frozen with the seed proof). */
    var registered: Boolean
        get() = prefs.getBoolean(KEY_REGISTERED, false)
        set(value) = prefs.edit().putBoolean(KEY_REGISTERED, value).apply()

    /** The days kept on Solana, as last read from the chain: they open at once, and without a connection. */
    var days: List<com.unchart.chain.Day>
        get() = runCatching {
            val array = org.json.JSONArray(prefs.getString(KEY_DAYS, "[]"))
            (0 until array.length()).map { i ->
                val d = array.getJSONArray(i)
                com.unchart.chain.Day(d.getInt(0), d.getLong(1), d.getString(2), d.getDouble(3), d.getDouble(4), Mood.entries[d.getInt(5)])
            }
        }.getOrDefault(emptyList())
        set(value) {
            val array = org.json.JSONArray()
            value.forEach { array.put(org.json.JSONArray().put(it.index).put(it.at).put(it.coinId).put(it.price).put(it.change24h).put(it.mood.ordinal)) }
            prefs.edit().putString(KEY_DAYS, array.toString()).apply()
        }

    /**
     * The last reading of the tokens a widget may show, besides the one followed (see [coin]). The newest of each, for
     * at most [MAX_READINGS] of them.
     */
    var readings: List<Coin>
        get() = runCatching { org.json.JSONArray(prefs.getString(KEY_READINGS, "[]")).let { a -> List(a.length()) { Coin.parse(a.getJSONObject(it)) } } }.getOrDefault(emptyList())
        private set(value) = prefs.edit().putString(KEY_READINGS, org.json.JSONArray(value.map { it.json() }).toString()).apply()

    fun keepReadings(fresh: List<Coin>) = synchronized(SeedStore::class.java) {
        if (fresh.isNotEmpty()) readings = (fresh + readings).sortedByDescending { it.updatedAt }.distinctBy { it.id }.take(MAX_READINGS)
    }

    /** The newest reading of a token, or of the one followed when [id] is null. */
    fun reading(id: String?): Coin? = (readings + listOfNotNull(coin)).filter { it.id == (id ?: coinId) }.maxByOrNull { it.updatedAt }

    /** The token stickers on the home screen, by widget id. Kept on sign-out: they are the person's, like the theme. */
    var stickers: Map<Int, Sticker>
        get() {
            val all = runCatching { org.json.JSONObject(prefs.getString(KEY_STICKERS, "{}").orEmpty()) }.getOrNull() ?: return emptyMap()
            // One at a time: a damaged one doesn't take the others with it.
            return all.keys().asSequence().mapNotNull { id -> runCatching { Sticker.parse(all.getJSONObject(id))?.let { id.toInt() to it } }.getOrNull() }.toMap()
        }
        private set(value) = prefs.edit().putString(KEY_STICKERS, org.json.JSONObject(value.entries.associate { (id, sticker) -> "$id" to sticker.json() }).toString()).apply()

    fun keepSticker(widgetId: Int, sticker: Sticker) = synchronized(SeedStore::class.java) { stickers = stickers + (widgetId to sticker) }

    fun dropStickers(widgetIds: Set<Int>) = synchronized(SeedStore::class.java) { stickers = stickers - widgetIds }

    /** Day or night for every painting: following the phone's dark mode, or always one of them. Kept on sign-out. */
    var theme: com.unchart.world.Theme
        get() = com.unchart.world.Theme.entries.getOrElse(prefs.getInt(KEY_THEME, 0)) { com.unchart.world.Theme.System }
        set(value) = prefs.edit().putInt(KEY_THEME, value.ordinal).apply()

    /**
     * The tokens in the person's list, in their order (at most [com.unchart.market.MAX_TOKENS]). Starts with Unchart's six; kept on
     * sign-out, like the theme. Stored as JSON pairs of CoinGecko id and name.
     */
    var myTokens: List<com.unchart.market.Token>
        get() {
            val raw = prefs.getString(KEY_MY_TOKENS, null) ?: return com.unchart.market.TOKENS
            return runCatching {
                val array = org.json.JSONArray(raw)
                (0 until array.length()).map { i -> array.getJSONArray(i).let { com.unchart.market.Token(it.getString(0), it.getString(1)) } }
            }.getOrDefault(com.unchart.market.TOKENS)
        }
        set(value) {
            val array = org.json.JSONArray()
            value.take(com.unchart.market.MAX_TOKENS).forEach { array.put(org.json.JSONArray().put(it.id).put(it.name)) }
            prefs.edit().putString(KEY_MY_TOKENS, array.toString()).apply()
        }

    /** Whether the first-run story has been told on this phone. */
    var storySeen: Boolean
        get() = prefs.getBoolean(KEY_STORY, false)
        set(value) = prefs.edit().putBoolean(KEY_STORY, value).apply()

    /** The coin whose market sets the weather. */
    val coinId: String
        get() = prefs.getString(KEY_COIN_CHOICE, "solana") ?: "solana"


    // All app, service and worker writes share one process. Reject late results after a switch.
    fun accept(value: Coin, selected: Boolean = false): Boolean = synchronized(SeedStore::class.java) {
        if (!selected && value.id != coinId) return false
        val previous = coin
        if (previous?.id == value.id && previous.updatedAt > value.updatedAt) return false
        coin = value
        mood = com.unchart.market.MarketWeather.mood(value)
        true
    }

    fun clear() {
        val keepCoin = coinId
        val keepStory = storySeen
        val keepTheme = theme
        val keepTokens = prefs.getString(KEY_MY_TOKENS, null)
        val keepStickers = prefs.getString(KEY_STICKERS, null)
        val keepReadings = prefs.getString(KEY_READINGS, null)
        prefs.edit().clear().putString(KEY_COIN_CHOICE, keepCoin).putBoolean(KEY_STORY, keepStory).putInt(KEY_THEME, keepTheme.ordinal)
            .putString(KEY_MY_TOKENS, keepTokens).putString(KEY_STICKERS, keepStickers).putString(KEY_READINGS, keepReadings).apply()
    }

    /**
     * The wallet's signature over the Unchart message. It isn't secret (it signs a public text and moves
     * nothing), and the program needs it to prove on chain that the world's seed came from this wallet.
     */
    val signature: ByteArray?
        get() = prefs.getString(KEY_SIGNATURE, null)?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray()

    data class Saved(val dna: WorldDna, val address: String?, val demoIndex: Int?)

    private companion object {
        const val KEY_SEED = "seed"
        const val KEY_ADDRESS = "address"
        const val KEY_DEMO = "demo"
        const val KEY_SIGNATURE = "signature"
        const val KEY_MOOD = "mood"
        const val KEY_COIN_PRICE_EXACT = "coin_price_exact"
        const val KEY_THEME = "theme"
        const val KEY_MY_TOKENS = "my_tokens"
        const val KEY_COIN_ID = "coin_id"
        const val KEY_COIN_SYMBOL = "coin_symbol"
        const val KEY_COIN_PRICE = "coin_price"
        const val KEY_COIN_1H = "coin_1h"
        const val KEY_COIN_24H = "coin_24h"
        const val KEY_COIN_AT = "coin_at"
        const val KEY_COIN_7D = "coin_7d"
        const val KEY_COIN_HORIZON = "coin_horizon"
        const val KEY_COIN_IMAGE = "coin_image"
        const val KEY_COIN_CHOICE = "coin_choice"
        const val KEY_STORY = "story_seen"
        const val KEY_SKR = "skr"
        const val KEY_SKR_CHECKED = "skr_checked"
        const val KEY_SKR_FOR = "skr_for"
        const val KEY_SKR_AT = "skr_at"
        const val KEY_GENESIS = "genesis"
        const val KEY_SCENE = "scene"
        const val KEY_REGISTERED = "registered"
        const val KEY_DAYS = "days"
        const val KEY_READINGS = "readings"
        const val KEY_STICKERS = "stickers"
        const val MAX_READINGS = 20
    }
}
