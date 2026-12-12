package com.unchart

import android.content.Context
import com.unchart.chain.SeekerIdentity
import com.unchart.market.Coin
import com.unchart.world.Mood
import com.unchart.world.Scene
import com.unchart.world.WorldDna

/**
 * Remembers the world on this phone, so the wallpaper and the widgets can draw it without
 * asking the wallet again. The original signature is also kept locally for Freeze.
 */
class SeedStore(context: Context, name: String = "unchart") {
    private val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** Saves a world. A different world starts in the scene its own signature chose. */
    fun save(dna: WorldDna, address: String?, demoIndex: Int?, signature: ByteArray? = null) {
        val edit = prefs.edit()
        if (prefs.getString(KEY_SEED, null) != dna.seedHex) edit.remove(KEY_SCENE)
        edit.putString(KEY_SEED, dna.seedHex)
            .putString(KEY_SIGNATURE, signature?.joinToString("") { "%02x".format(it) })
            .putString(KEY_ADDRESS, address)
            .putInt(KEY_DEMO, demoIndex ?: -1)
            .apply()
    }

    /** The scene the user picked for this world, or null to keep the one its signature chose. */
    var scene: Scene?
        get() = Scene.entries.find { it.name == prefs.getString(KEY_SCENE, null) }
        set(value) = prefs.edit().putString(KEY_SCENE, value?.name).apply()

    fun load(): Saved? {
        val hex = prefs.getString(KEY_SEED, null) ?: return null
        val seed = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        if (seed.size != 32) return null
        val demo = prefs.getInt(KEY_DEMO, -1).takeIf { it >= 0 }
        val dna = WorldDna.fromSeed(seed)
        return Saved(scene?.let(dna::styled) ?: dna, prefs.getString(KEY_ADDRESS, null), demo)
    }

    /** The weather the user is looking at. Until market data arrives, it is the preview they picked. */
    var mood: Mood
        get() = Mood.entries.getOrElse(prefs.getInt(KEY_MOOD, Mood.Clear.ordinal)) { Mood.Clear }
        set(value) = prefs.edit().putInt(KEY_MOOD, value.ordinal).apply()

    /** The weather the wallpaper last finished showing, so the next unlock can move from it. */
    var lastSeen: Mood?
        get() = prefs.getInt(KEY_LAST_SEEN, -1).takeIf { it >= 0 }?.let { Mood.entries.getOrNull(it) }
        set(value) = prefs.edit().putInt(KEY_LAST_SEEN, value?.ordinal ?: -1).apply()

    /** Last market reading, shared by the app and the wallpaper. */
    var coin: Coin?
        get() {
            val id = prefs.getString(KEY_COIN_ID, null) ?: return null
            return Coin(
                id = id,
                symbol = prefs.getString(KEY_COIN_SYMBOL, "") ?: "",
                price = prefs.getFloat(KEY_COIN_PRICE, 0f).toDouble(),
                change1h = prefs.getFloat(KEY_COIN_1H, 0f).toDouble(),
                change24h = prefs.getFloat(KEY_COIN_24H, 0f).toDouble(),
                fetchedAt = prefs.getLong(KEY_COIN_AT, 0L),
                updatedAt = prefs.getLong("source_time", 0L),
                change7d = prefs.getFloat(KEY_COIN_7D, Float.NaN).toDouble(),
                horizon = prefs.getString(KEY_COIN_HORIZON, "").orEmpty().split(',').mapNotNull { it.toFloatOrNull() }.toFloatArray(),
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
                .putFloat(KEY_COIN_PRICE, value.price.toFloat())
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
        prefs.edit().clear().putString(KEY_COIN_CHOICE, keepCoin).putBoolean(KEY_STORY, keepStory).apply()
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
        const val KEY_LAST_SEEN = "last_seen"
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
        const val KEY_GENESIS = "genesis"
        const val KEY_SCENE = "scene"
    }
}
