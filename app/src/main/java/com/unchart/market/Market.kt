package com.unchart.market

import com.unchart.BuildConfig
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.SeedStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
    val change7d: Double = Double.NaN,
    val updatedAt: Long = fetchedAt,
    /** The last 7 days, 56 points between 0 and 1 (CoinGecko sparkline): the farthest ridge of the world. */
    val horizon: List<Float> = emptyList(),
    /** The coin's icon, from CoinGecko. */
    val image: String? = null,
) {
    fun json(): JSONObject = JSONObject().put("id", id).put("symbol", symbol).put("price", price).put("change1h", change1h).put("change24h", change24h)
        .put("fetchedAt", fetchedAt).put("updatedAt", updatedAt).put("horizon", JSONArray(horizon)).put("image", image ?: JSONObject.NULL)
        .apply { if (change7d.isFinite()) put("change7d", change7d) }

    companion object {
        fun parse(json: JSONObject) = Coin(
            json.getString("id"), json.getString("symbol"), json.getDouble("price"), json.getDouble("change1h"), json.getDouble("change24h"),
            json.getLong("fetchedAt"), json.optDouble("change7d", Double.NaN), json.getLong("updatedAt"),
            json.getJSONArray("horizon").let { h -> List(h.length()) { h.getDouble(it).toFloat() } }, json.optString("image").takeIf { it.startsWith("https://") },
        )
    }
}

/** Tokens a user can pick to set the weather. Ids are CoinGecko coin ids. */
data class Token(val id: String, val name: String)

/** A token found by name or symbol on CoinGecko. */
data class SearchHit(val id: String, val symbol: String, val name: String, val rank: Int?, val thumb: String?)

/** How many tokens the person's list holds. */
const val MAX_TOKENS = 10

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
    private val lock = Mutex()
    private var lastAttempt = 0L
    private var lastId: String? = null
    private var failures = 0

    /**
     * One request across the activity, wallpaper engines and worker. Offline, unlocks don't retry every time: the wait
     * doubles after each failure, from 1 minute up to 30 (a tap on Refresh in the app always tries).
     */
    suspend fun current(store: SeedStore, ttl: Long, force: Boolean = false): Coin? = lock.withLock {
        val id = store.coinId
        val last = store.coin
        if (!force && last?.id == id && System.currentTimeMillis() - last.fetchedAt in 0 until ttl) return last
        val now = android.os.SystemClock.elapsedRealtime()
        if (id != lastId) failures = 0
        val wait = (60_000L shl failures.coerceAtMost(5)).coerceAtMost(30 * 60_000L)
        if (!force && id == lastId && now - lastAttempt < wait) return null
        lastAttempt = now
        lastId = id
        val coin = try {
            fetch(listOf(id)).firstOrNull { it.id == id }
        } catch (e: kotlinx.coroutines.CancellationException) {
            lastId = null
            throw e
        } catch (_: Exception) { null }
        failures = if (coin == null) failures + 1 else 0
        coin
    }

    /**
     * Our proxy first (it holds the API key). If it can't be reached, CoinGecko's public endpoint,
     * which needs no key, so the app still shows the real weather and no key ever ships in the APK.
     */
    suspend fun fetch(ids: List<String>): List<Coin> = withContext(Dispatchers.IO) {
        val joined = ids.joinToString(",")
        val result = try {
            fromProxy(joined).filter(::valid).also { check(it.isNotEmpty()) }
        } catch (_: Exception) {
            ensureActive() // Nobody is waiting anymore: don't ask twice.
            fromPublicApi(joined).filter(::valid)
        }
        result.filter { it.id in ids }
    }

    private fun timestamp(value: String) =
        runCatching { java.time.Instant.parse(value).toEpochMilli() }.getOrDefault(0L)

    // Any token CoinGecko lists can be followed, not only the six in the picker.
    private fun valid(coin: Coin): Boolean = coin.price.isFinite() && coin.price > 0 &&
        coin.change24h.isFinite() && coin.symbol.isNotBlank() && coin.id.isNotBlank()

    /**
     * Any token on CoinGecko, the long tail included, through the Worker (which holds the key). Falls back to
     * CoinGecko's public search. https://docs.coingecko.com/reference/search-data
     */
    suspend fun search(query: String): List<SearchHit> = withContext(Dispatchers.IO) {
        val q = java.net.URLEncoder.encode(query.trim(), "UTF-8")
        val body = runCatching { get("${BuildConfig.WEATHER_URL}/search?q=$q") }.getOrNull()
        if (body != null) {
            val coins = JSONObject(body).getJSONArray("coins")
            (0 until coins.length()).map { i ->
                val c = coins.getJSONObject(i)
                SearchHit(c.getString("id"), c.getString("symbol"), c.getString("name"),
                    c.optInt("rank").takeIf { c.has("rank") && !c.isNull("rank") }, c.optString("thumb").takeIf { it.startsWith("https://") })
            }
        } else {
            ensureActive()
            val coins = JSONObject(get("https://api.coingecko.com/api/v3/search?query=$q")).getJSONArray("coins")
            (0 until minOf(coins.length(), 12)).map { i ->
                val c = coins.getJSONObject(i)
                SearchHit(c.getString("id"), c.getString("symbol").uppercase(), c.getString("name"),
                    c.optInt("market_cap_rank").takeIf { !c.isNull("market_cap_rank") }, c.optString("thumb").takeIf { it.startsWith("https://") })
            }
        }
    }

    private fun fromProxy(ids: String): List<Coin> {
        val body = get("${BuildConfig.WEATHER_URL}/weather?ids=$ids")
        val coins = JSONObject(body).getJSONArray("coins")
        val now = System.currentTimeMillis()
        return (0 until coins.length()).map { i ->
            val c = coins.getJSONObject(i)
            val h = c.optJSONArray("horizon")
            Coin(c.getString("id"), c.getString("symbol").uppercase(), c.optDouble("price", 0.0),
                c.optDouble("change1h", 0.0), c.optDouble("change24h", Double.NaN), now,
                change7d = c.optDouble("change7d", Double.NaN),
                updatedAt = timestamp(c.optString("updatedAt")),
                horizon = List(h?.length() ?: 0) { j -> h!!.optDouble(j, 0.5).toFloat() },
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
                r.optDouble("price_change_percentage_24h_in_currency", r.optDouble("price_change_percentage_24h", Double.NaN)), now,
                change7d = r.optDouble("price_change_percentage_7d_in_currency", Double.NaN),
                updatedAt = timestamp(r.optString("last_updated")),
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

    fun score(coin: Coin): Float = score(coin.change24h)

    fun score(change24h: Double): Float {
        val x = (change24h / FULL_SWING).coerceIn(-1.0, 1.0)
        return (Math.signum(x) * Math.sqrt(abs(x))).toFloat()
    }

    fun mood(coin: Coin): Mood = mood(coin.change24h)

    /** Foggy below -1%, sunny above +1%: the word always matches what the world shows. */
    fun mood(change24h: Double): Mood = when {
        change24h <= -1.0 -> Mood.Mist
        change24h >= 1.0 -> Mood.Bloom
        else -> Mood.Clear
    }

    fun weather(coin: Coin): Weather = weather(coin.change24h, coin.change1h)

    /**
     * The weather of a day: also for a "what if" preview, with a change the market didn't make.
     * Rain has one rule, shared by the painting and the words in [why]: it rains on a foggy day (down 1% or more in
     * 24 hours) and when the last hour moved 1.5% or more, and never otherwise.
     */
    fun weather(change24h: Double, change1h: Double = 0.0): Weather {
        val s = score(change24h)
        val base = if (s < 0f) Weather.lerp(Weather.Clear, Weather.Mist, -s) else Weather.lerp(Weather.Clear, Weather.Bloom, s)
        val dayRain = if (mood(change24h) == Mood.Mist) base.rain else 0f
        val hourRain = if (abs(change1h) >= HOUR_RAIN) (0.15 + (abs(change1h) - HOUR_RAIN) / 4.0).coerceAtMost(0.5).toFloat() else 0f
        return base.copy(rain = maxOf(dayRain, hourRain))
    }

    /** A last hour that moved this much (in %) brings rain. */
    private const val HOUR_RAIN = 1.5

    /**
     * "Why am I seeing this?" in words, from CoinGecko's numbers: the last 24 hours (the weather), the week (the far
     * mountains) and a fast last hour (rain). At [night] the moon stands where the sun was.
     */
    fun why(coin: Coin, night: Boolean = false): String {
        val day = when (mood(coin)) {
            Mood.Bloom -> "Sunny, because ${coin.symbol} rose ${percent(coin.change24h)} in the last 24 hours: " +
                if (night) "the moon is high and the northern lights are out." else "the sun is high and the colors are vivid."
            Mood.Mist -> "Foggy, because ${coin.symbol} fell ${percent(coin.change24h)} in the last 24 hours: the color drains, the ${if (night) "moon" else "sun"} sinks and it rains."
            Mood.Clear -> "Clear, because ${coin.symbol} moved less than 1% in the last 24 hours (${change(coin)}): a calm day."
        }
        val week = if (!coin.change7d.isFinite()) "" else if (coin.change7d >= 0)
            " This week it's up ${percent(coin.change7d)}, so the far mountains end higher than they start."
        else " This week it's down ${percent(coin.change7d)}, so the far mountains end lower than they start."
        val hour = if (abs(coin.change1h) >= HOUR_RAIN) " It moved ${percent(coin.change1h)} in the last hour, so rain is falling." else ""
        return day + week + hour
    }

    /** The shortest reason, for the Why widget: "MON rose 6.2% today". */
    fun today(coin: Coin): String = when (mood(coin)) {
        Mood.Bloom -> "${coin.symbol} rose ${percent(coin.change24h)} today"
        Mood.Mist -> "${coin.symbol} fell ${percent(coin.change24h)} today"
        Mood.Clear -> "${coin.symbol} barely moved today"
    }

    /** "Down 5.2% this week · ", or nothing when CoinGecko has no week for it. */
    fun week(coin: Coin): String = if (!coin.change7d.isFinite()) "" else "${if (coin.change7d >= 0) "Up" else "Down"} ${percent(coin.change7d)} this week · "

    /** The reason, short: "MON rose 6.2% in 24 hours". */
    fun because(coin: Coin): String = when (mood(coin)) {
        Mood.Bloom -> "${coin.symbol} rose ${percent(coin.change24h)} in 24 hours"
        Mood.Mist -> "${coin.symbol} fell ${percent(coin.change24h)} in 24 hours"
        Mood.Clear -> "${coin.symbol} barely moved in 24 hours (${change(coin)})"
    }

    /**
     * What the price would be now had the token made [change24h] over the last 24 hours instead of its real change
     * (the same starting price, another day). Not a forecast from now.
     */
    fun priceIf(coin: Coin, change24h: Double): Double {
        // A real change near -100% leaves no meaningful starting price.
        if (coin.change24h <= -99.0) return coin.price
        return coin.price / (1 + coin.change24h / 100) * (1 + change24h / 100)
    }

    fun price(value: Double): String = when {
        value >= 1000 -> "$" + "%,.0f".format(java.util.Locale.ENGLISH, value)
        value >= 1 -> "$" + "%.2f".format(java.util.Locale.ENGLISH, value)
        else -> "$" + java.math.BigDecimal(value).round(java.math.MathContext(3)).stripTrailingZeros().toPlainString()
    }

    private fun percent(value: Double) = "%.1f".format(java.util.Locale.ENGLISH, abs(value)) + "%"

    fun isStale(coin: Coin, now: Long = System.currentTimeMillis()) =
        coin.updatedAt <= 0 || now - coin.updatedAt > 15 * 60_000L

    /** Not asked for in a while. Apart from [isStale]: CoinGecko's own last price of a small token may be older than that. */
    fun isOld(coin: Coin, now: Long = System.currentTimeMillis()) = now - coin.fetchedAt > 15 * 60_000L

    fun time(coin: Coin): String = if (coin.updatedAt <= 0) "Time unknown" else
        java.time.Instant.ofEpochMilli(coin.updatedAt).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm", java.util.Locale.ENGLISH))

    fun change(coin: Coin): String {
        val magnitude = abs(coin.change24h)
        if (magnitude < 0.05) return "0.0%"
        val sign = if (coin.change24h >= 0) "+" else "−"
        if (magnitude < 1 && magnitude >= 0.95) return "$sign${"%.2f".format(java.util.Locale.ENGLISH, kotlin.math.floor(magnitude * 100) / 100)}%"
        return "$sign${"%.1f".format(java.util.Locale.ENGLISH, magnitude)}%"
    }

    fun change7d(coin: Coin): String {
        if (!coin.change7d.isFinite()) return "—"
        val sign = if (coin.change7d >= 0) "+" else "−"
        return "$sign${"%.1f".format(java.util.Locale.ENGLISH, abs(coin.change7d))}%"
    }

    fun line(coin: Coin): String = "${coin.symbol} ${change(coin)} · 24h"
}
