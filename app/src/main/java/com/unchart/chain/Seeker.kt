package com.unchart.chain

import com.unchart.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * A wallet's Seeker identity: its primary .skr name and its Seeker Genesis Token number. Our Worker reads both
 * from mainnet with Solana Mobile's skr-domain and skr-genesis-token libraries.
 */
data class SeekerIdentity(val domain: String?, val genesisNumber: Long?) {
    val isGenesis get() = genesisNumber != null
}

object SeekerClient {
    suspend fun identity(owner: String): SeekerIdentity? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL("${BuildConfig.WEATHER_URL}/seeker?owner=$owner").openConnection() as HttpURLConnection
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            try {
                if (connection.responseCode != 200) return@runCatching null
                val body = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                SeekerIdentity(
                    domain = body.optString("domain").takeIf { it.isNotBlank() && it != "null" },
                    genesisNumber = body.optJSONObject("genesis")?.optLong("memberNumber"),
                )
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }
}
