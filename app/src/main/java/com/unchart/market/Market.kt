package com.unchart.market

import com.unchart.BuildConfig
import com.unchart.world.Mood
import com.unchart.world.Weather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

/** One coin as the Unchart proxy returns it (data from CoinGecko). */
data class Coin(
    val id: String,
    val symbol: String,
    val price: Double,
    val change1h: Double,
    val change24h: Double,
    val fetchedAt: Long,
    val change7d: Double = 0.0,
    /** The last 7 days, 56 points between 0 and 1 (CoinGecko sparkline): the farthest ridge of the world. */
    val horizon: FloatArray = FloatArray(0),
    /** The coin's icon, from CoinGecko. */
    val image: String? = null,
)

/** Tokens a user can pick to set the weather. Ids are CoinGecko coin ids. */
data class Token(val id: String, val name: String)

val TOKENS = listOf(
    Token("solana", "Solana"),
    Token("seeker", "Seeker"),
    Token("jupiter-exchange-solana", "Jupiter"),
    Token("bonk", "Bonk"),
    Token("dogwifcoin", "dogwifhat"),
    Token("bitcoin", "Bitcoin"),
)

/**
 * Reads market data. The API key lives only in our Cloudflare Worker, never in the app.
 * Uses the platform's HttpURLConnection and org.json: no extra libraries.
 */
object MarketClient {
    /**
     * Our proxy first (it holds the API key). If it can't be reached, CoinGecko's public endpoint,
     * which needs no key, so the app still shows the real weather and no key ever ships in the APK.
     */
    suspend fun fetch(ids: List<String>): List<Coin> = withContext(Dispatchers.IO) {
        val joined = ids.joinToString(",")
        runCatching { fromProxy(joined) }.getOrElse { fromPublicApi(joined) }
    }

    private fun fromProxy(ids: String): List<Coin> {
        val body = get("${BuildConfig.WEATHER_URL}/weather?ids=$ids")
        val coins = JSONObject(body).getJSONArray("coins")
        val now = System.currentTimeMillis()
        return (0 until coins.length()).map { i ->
            val c = coins.getJSONObject(i)
            val h = c.optJSONArray("horizon")
            Coin(c.getString("id"), c.getString("symbol").uppercase(), c.optDouble("price", 0.0),
                c.optDouble("change1h", 0.0), c.optDouble("change24h", 0.0), now,
                change7d = c.optDouble("change7d", 0.0),
                horizon = FloatArray(h?.length() ?: 0) { j -> h!!.optDouble(j, 0.5).toFloat() },
                image = c.optString("image").takeIf { it.startsWith("https://") })
        }
    }

    // https://docs.coingecko.com/reference/coins-markets
    private fun fromPublicApi(ids: String): List<Coin> {
        val body = get("https://api.coingecko.com/api/v3/coins/markets?vs_currency=usd&ids=$ids&price_change_percentage=1h,24h,7d")
        val rows = JSONArray(body)
        val now = System.currentTimeMillis()
        return (0 until rows.length()).map { i ->
            val r = rows.getJSONObject(i)
            Coin(r.getString("id"), r.getString("symbol").uppercase(), r.optDouble("current_price", 0.0),
                r.optDouble("price_change_percentage_1h_in_currency", 0.0),
                r.optDouble("price_change_percentage_24h_in_currency", r.optDouble("price_change_percentage_24h", 0.0)), now,
                change7d = r.optDouble("price_change_percentage_7d_in_currency", 0.0),
                image = r.optString("image").takeIf { it.startsWith("https://") })
        }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 6_000
        connection.readTimeout = 6_000
        connection.setRequestProperty("Accept", "application/json")
        try {
            check(connection.responseCode == 200) { "$url answered ${connection.responseCode}" }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * The market sets the weather. A 4% move in 24 hours is the full swing, and the light follows the square root
 * of the move so small days already show: a drop of 1% or more is Foggy, a rise of 1% or more is Sunny.
 * Fast moves in the last hour add rain.
 */
object MarketWeather {
    /** A 4% day is the full swing; the square root makes 1-2% days already visible, as they feel in crypto. */
    private const val FULL_SWING = 4.0

    fun score(coin: Coin): Float {
        val x = (coin.change24h / FULL_SWING).coerceIn(-1.0, 1.0)
        return (Math.signum(x) * Math.sqrt(abs(x))).toFloat()
    }

    /** Foggy below -1%, sunny above +1%: the word always matches what the world shows. */
    fun mood(coin: Coin): Mood = when {
        coin.change24h <= -1.0 -> Mood.Mist
        coin.change24h >= 1.0 -> Mood.Bloom
        else -> Mood.Clear
    }

    fun weather(coin: Coin): Weather {
        val s = score(coin)
        val base = if (s < 0f) Weather.lerp(Weather.Clear, Weather.Mist, -s) else Weather.lerp(Weather.Clear, Weather.Bloom, s)
        val rain = ((abs(coin.change1h) - 1.5) / 2.0).coerceIn(0.0, 0.5).toFloat()
        return base.copy(rain = maxOf(base.rain, rain))
    }

    fun change(coin: Coin): String {
        val sign = if (coin.change24h >= 0) "+" else "−"
        return "$sign${"%.1f".format(abs(coin.change24h))}%"
    }

    fun change7d(coin: Coin): String {
        val sign = if (coin.change7d >= 0) "+" else "−"
        return "$sign${"%.1f".format(abs(coin.change7d))}%"
    }

    fun line(coin: Coin): String = "${coin.symbol} ${change(coin)} · 24h"
}
