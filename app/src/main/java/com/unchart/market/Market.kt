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

/** One reading of a coin from CoinGecko: the latest one, or an hour of the past week. */
data class Coin(
    val id: String,
    val symbol: String,
    val price: Double,
    val change1h: Double,
    val change24h: Double,
    /** When the reading is from, in epoch milliseconds. */
    val fetchedAt: Long,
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
            Coin(c.getString("id"), c.getString("symbol").uppercase(), c.optDouble("price", 0.0),
                c.optDouble("change1h", 0.0), c.optDouble("change24h", 0.0), now)
        }
    }

    // https://docs.coingecko.com/reference/coins-markets
    private fun fromPublicApi(ids: String): List<Coin> {
        val body = get("https://api.coingecko.com/api/v3/coins/markets?vs_currency=usd&ids=$ids&price_change_percentage=1h,24h")
        val rows = JSONArray(body)
        val now = System.currentTimeMillis()
        return (0 until rows.length()).map { i ->
            val r = rows.getJSONObject(i)
            Coin(r.getString("id"), r.getString("symbol").uppercase(), r.optDouble("current_price", 0.0),
                r.optDouble("price_change_percentage_1h_in_currency", 0.0),
                r.optDouble("price_change_percentage_24h_in_currency", r.optDouble("price_change_percentage_24h", 0.0)), now)
        }
    }

    /**
     * The last seven days of a coin, hour by hour, with the same fallback as [fetch]. It asks for eight days so
     * the first hour already has a 24 h change. CoinGecko returns hourly prices for 2 to 90 days:
     * https://docs.coingecko.com/reference/coins-id-market-chart
     */
    suspend fun week(id: String, symbol: String): List<Coin> = withContext(Dispatchers.IO) {
        val body = runCatching { get("${BuildConfig.WEATHER_URL}/history?id=$id") }
            .getOrElse { get("https://api.coingecko.com/api/v3/coins/$id/market_chart?vs_currency=usd&days=8") }
        val prices = JSONObject(body).getJSONArray("prices")
        hours(id, symbol, (0 until prices.length()).map { i -> prices.getJSONArray(i).let { it.getLong(0) to it.getDouble(1) } })
    }

    /** Each hour of the last seven days, compared with the hour before and with the price a day earlier. */
    internal fun hours(id: String, symbol: String, prices: List<Pair<Long, Double>>): List<Coin> {
        if (prices.size < 2) return emptyList()
        val start = prices.last().first - 7 * DAY_MS
        var dayAgo = 0
        return (1 until prices.size).mapNotNull { i ->
            val (time, price) = prices[i]
            while (prices[dayAgo + 1].first <= time - DAY_MS) dayAgo++
            if (time < start) return@mapNotNull null
            Coin(id, symbol, price, percent(prices[i - 1].second, price), percent(prices[dayAgo].second, price), time)
        }
    }

    private fun percent(from: Double, to: Double) = (to / from - 1) * 100

    private const val DAY_MS = 86_400_000L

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
 * The market sets the weather. A 5% move in 24 hours is the full swing: a drop fades the world
 * into Mist, a rise brings it to Bloom. Fast moves in the last hour add rain.
 */
object MarketWeather {
    private const val FULL_SWING = 5.0

    fun score(coin: Coin): Float = (coin.change24h / FULL_SWING).coerceIn(-1.0, 1.0).toFloat()

    fun mood(coin: Coin): Mood {
        val s = score(coin)
        return when {
            s <= -0.3f -> Mood.Mist
            s >= 0.3f -> Mood.Bloom
            else -> Mood.Clear
        }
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

    fun line(coin: Coin): String = "${coin.symbol} ${change(coin)} · 24h"
}
