package com.unchart.chain

import com.solana.publickey.ProgramDerivedAddress
import com.solana.publickey.SolanaPublicKey
import com.solana.transaction.AccountMeta
import com.solana.transaction.Message
import com.solana.transaction.Transaction
import com.solana.transaction.TransactionInstruction
import com.unchart.BuildConfig
import com.unchart.market.Coin
import com.unchart.world.Mood
import com.unchart.world.WorldDna
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.roundToInt

/** What the user sees after freezing a moment. */
data class Frozen(val signature: String, val index: Int, val line: String, val mood: Mood) {
    val explorerUrl get() = "https://explorer.solana.com/tx/$signature?cluster=devnet"
}

/** A day kept on Solana: whose market it was, how it moved, and the weather it made. */
data class Day(
    val index: Int,
    /** When it was kept, by Solana's clock (milliseconds). */
    val at: Long,
    /** CoinGecko coin id. */
    val coinId: String,
    val price: Double,
    val change24h: Double,
    val mood: Mood,
) {
    companion object {
        private const val COIN_AT = 98

        /**
         * A Moment account, as the program writes it (program/src/lib.rs): tag, owner, seed, index, time, price, change
         * in basis points, mood, the length of the coin id and the id. Version 1 kept the price in micro-dollars,
         * version 2 as a double.
         */
        fun parse(data: ByteArray): Day? {
            if (data.size < COIN_AT + 1) return null
            val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val price = when (String(data, 0, 8, Charsets.US_ASCII)) {
                "unchmom2" -> buffer.getDouble(84)
                "unchmomt" -> buffer.getLong(84) / 1_000_000.0
                else -> return null
            }
            val length = data[97].toInt()
            if (length !in 1..(data.size - COIN_AT)) return null
            return Day(
                index = buffer.getInt(72),
                at = buffer.getLong(76) * 1000,
                coinId = String(data, COIN_AT, length, Charsets.UTF_8),
                price = price,
                change24h = buffer.getInt(92) / 100.0,
                mood = Mood.entries.getOrElse(data[96].toInt()) { Mood.Clear },
            )
        }
    }
}

/**
 * "Freeze this moment" on Solana (devnet), with Unchart's own program:
 * https://explorer.solana.com/address/26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ?cluster=devnet
 *
 * The transaction holds three instructions: Solana's native Ed25519 check of the painting signature (the world's
 * seed), a second Ed25519 check of the owner's "keep today" message ([momentMessage]), and the program's version 3
 * `freeze`, which stores the moment. The wallet only signs that message (Mobile Wallet Adapter signMessages), never a
 * transaction: wallets simulate every transaction on the network they are connected to, and a devnet transaction
 * simulated on mainnet looks broken, so Phantom blocks it. Unchart's sponsor is the only signer of the transaction and
 * pays fees and rent; our Worker signs and sends it. Transactions are built with Solana Mobile's web3-solana library.
 */
object FreezeClient {
    private val PROGRAM = SolanaPublicKey.from("26TfAEXkZYPgS4EsnbLyYVFLgmjGKr31WgqoN8TNWNwZ")
    private val SPONSOR = SolanaPublicKey.from("GXJbJhESCE6ZxRtowqZnHhcvojPFjATbKHN1wnWPenpL")
    private val ED25519 = SolanaPublicKey.from("Ed25519SigVerify111111111111111111111111111")
    private val INSTRUCTIONS_SYSVAR = SolanaPublicKey.from("Sysvar1nstructions1111111111111111111111111")
    private val SYSTEM = SolanaPublicKey.from("11111111111111111111111111111111")
    private const val RPC = "https://api.devnet.solana.com"
    /** How many days the app goes back to: a month. */
    private const val MAX_DAYS = 30

    suspend fun freeze(
        owner: String,
        signature: ByteArray,
        coin: Coin,
        mood: Mood,
        signMessage: suspend (ByteArray) -> ByteArray,
    ): Frozen {
        val ownerKey = SolanaPublicKey.from(owner)
        val (world, index, moment) = withContext(Dispatchers.IO) {
            val world = ProgramDerivedAddress.find(listOf("world".encodeToByteArray(), ownerKey.bytes), PROGRAM).getOrThrow()
            val index = momentCount(world.base58())
            Triple(world, index, ProgramDerivedAddress.find(listOf("moment".encodeToByteArray(), ownerKey.bytes, le(4) { putInt(index) }), PROGRAM).getOrThrow())
        }
        val data = freezeData(coin, mood)
        val text = momentMessage(index, data.copyOfRange(1, data.size))
        val consent = WorldDna.signatureOver(text, signMessage(text))

        val freeze = TransactionInstruction(
            PROGRAM,
            listOf(
                AccountMeta(ownerKey, false, false),
                AccountMeta(SPONSOR, true, true),
                AccountMeta(world, false, true),
                AccountMeta(moment, false, true),
                AccountMeta(INSTRUCTIONS_SYSVAR, false, false),
                AccountMeta(SYSTEM, false, false),
            ),
            data,
        )
        val paintProof = TransactionInstruction(ED25519, emptyList(), ed25519Data(ownerKey.bytes, signature, WorldDna.SIGN_MESSAGE.encodeToByteArray()))
        val momentProof = TransactionInstruction(ED25519, emptyList(), ed25519Data(ownerKey.bytes, consent, text))
        val blockhash = withContext(Dispatchers.IO) { latestBlockhash() }
        val message = Message.Builder().addInstruction(paintProof).addInstruction(momentProof).addInstruction(freeze).setRecentBlockhash(blockhash).build()
        check(message.accounts.first() == SPONSOR) { "the sponsor must pay the fees" }

        val txSignature = withContext(Dispatchers.IO) { submit(Transaction(message).serialize()) }
        return Frozen(txSignature, index, "${coin.symbol} ${"%+.1f".format(java.util.Locale.ENGLISH, coin.change24h)}% · ${mood.label}", mood)
    }

    /** Native Ed25519 program data: one signature, all offsets inside this instruction (index u16::MAX). */
    private fun ed25519Data(publicKey: ByteArray, signature: ByteArray, message: ByteArray): ByteArray {
        val keyOffset = 16
        val signatureOffset = keyOffset + 32
        val messageOffset = signatureOffset + 64
        return le(messageOffset + message.size) {
            put(1.toByte()); put(0.toByte())
            putShort(signatureOffset.toShort()); putShort(-1)
            putShort(keyOffset.toShort()); putShort(-1)
            putShort(messageOffset.toShort()); putShort(message.size.toShort()); putShort(-1)
            put(publicKey); put(signature); put(message)
        }
    }

    /**
     * The text the wallet signs to keep a day, byte for byte the program's `moment_message`: the day's number, the
     * coin, its 24 h change and the mood, and a code (the first 8 bytes of SHA-256 of [reading], the instruction data
     * after its first byte) that ties the signature to the exact price stored.
     */
    internal fun momentMessage(index: Int, reading: ByteArray): ByteArray {
        val buffer = ByteBuffer.wrap(reading).order(ByteOrder.LITTLE_ENDIAN)
        val changeBps = buffer.getInt(8)
        val mood = Mood.entries.getOrNull(reading[12].toInt())?.label ?: "?"
        val coin = reading.copyOfRange(14, 14 + reading[13].toInt())
        val abs = kotlin.math.abs(changeBps.toLong())
        val sign = if (changeBps < 0) "-" else "+"
        val code = java.security.MessageDigest.getInstance("SHA-256").digest(reading).copyOfRange(0, 8).joinToString("") { "%02x".format(it) }
        return "Unchart\n\nKeep today on Solana devnet.\nDay ${index.toLong() + 1}: ".encodeToByteArray() + coin +
            " $sign${abs / 100}.${(abs % 100).toString().padStart(2, '0')}% in 24 h, $mood.\nFree. It moves no funds and approves nothing.\n\nCode $code".encodeToByteArray()
    }

    /**
     * The program's version 3 freeze, which stores version 2's moment: the price as the f64 CoinGecko returned (a
     * long-tail token at $0.00000012 keeps every digit; micro-dollars rounded it to zero) and CoinGecko ids up to 64
     * bytes. Only the consent changes: a signed message instead of the owner's signature on the transaction.
     */
    private fun freezeData(coin: Coin, mood: Mood): ByteArray {
        val id = coin.id.encodeToByteArray()
        require(id.size in 1..64) { "coin id too long for the program" }
        return le(15 + id.size) {
            put(2.toByte())
            putDouble(coin.price)
            putInt((coin.change24h * 100).roundToInt())
            put(mood.ordinal.toByte())
            put(id.size.toByte())
            put(id)
        }
    }

    /**
     * Whether this wallet's world is already registered on chain (its World account holds at least one moment), so
     * signing again on a new phone or after a reinstall finds it. Null when devnet can't be reached.
     */
    suspend fun isRegistered(owner: String): Boolean? = withContext(Dispatchers.IO) {
        runCatching {
            val world = ProgramDerivedAddress.find(listOf("world".encodeToByteArray(), SolanaPublicKey.from(owner).bytes), PROGRAM).getOrThrow()
            momentCount(world.base58()) > 0
        }.getOrNull()
    }

    /**
     * The days this wallet has kept, oldest first (the latest [MAX_DAYS]), read from its Moment accounts. Null when
     * devnet can't be reached. https://solana.com/docs/rpc/http/getmultipleaccounts
     */
    suspend fun days(owner: String): List<Day>? = withContext(Dispatchers.IO) {
        runCatching {
            val ownerKey = SolanaPublicKey.from(owner)
            val world = ProgramDerivedAddress.find(listOf("world".encodeToByteArray(), ownerKey.bytes), PROGRAM).getOrThrow()
            val count = momentCount(world.base58())
            if (count == 0) return@runCatching emptyList()
            val accounts = JSONArray()
            for (i in maxOf(0, count - MAX_DAYS) until count) {
                accounts.put(ProgramDerivedAddress.find(listOf("moment".encodeToByteArray(), ownerKey.bytes, le(4) { putInt(i) }), PROGRAM).getOrThrow().base58())
            }
            val values = rpc("getMultipleAccounts", JSONArray().put(accounts).put(JSONObject().put("encoding", "base64"))).getJSONArray("value")
            (0 until values.length()).mapNotNull { i ->
                values.optJSONObject(i)?.getJSONArray("data")?.getString(0)?.let { Day.parse(Base64.getDecoder().decode(it)) }
            }
        }.getOrNull()
    }

    private fun momentCount(world: String): Int {
        val result = rpc("getAccountInfo", JSONArray().put(world).put(JSONObject().put("encoding", "base64")))
        val value = result.optJSONObject("value") ?: return 0
        val data = Base64.getDecoder().decode(value.getJSONArray("data").getString(0))
        return ByteBuffer.wrap(data, 72, 4).order(ByteOrder.LITTLE_ENDIAN).int
    }

    private fun latestBlockhash(): String =
        rpc("getLatestBlockhash", JSONArray().put(JSONObject().put("commitment", "confirmed")))
            .getJSONObject("value").getString("blockhash")

    private fun rpc(method: String, params: JSONArray): JSONObject {
        val body = JSONObject().put("jsonrpc", "2.0").put("id", 1).put("method", method).put("params", params)
        val response = post(RPC, body.toString())
        response.optJSONObject("error")?.let { error(it.optString("message")) }
        return response.getJSONObject("result")
    }

    private fun submit(transaction: ByteArray): String {
        val response = post("${BuildConfig.WEATHER_URL}/freeze", JSONObject().put("transaction", Base64.getEncoder().encodeToString(transaction)).toString())
        if (!response.optBoolean("confirmed")) error(response.optString("error", "not confirmed yet"))
        return response.getString("signature")
    }

    /** Retries only when the request never left the phone (no DNS, no connection), so nothing is sent twice. */
    private fun post(url: String, body: String): JSONObject {
        var attempt = 0
        while (true) {
            try {
                return postOnce(url, body)
            } catch (e: java.io.IOException) {
                val notSent = e is java.net.UnknownHostException || e is java.net.ConnectException
                if (!notSent || ++attempt >= 3) throw e
                Thread.sleep(1_500L * attempt)
            }
        }
    }

    private fun postOnce(url: String, body: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.connectTimeout = 10_000
        connection.readTimeout = 40_000
        connection.setRequestProperty("Content-Type", "application/json")
        try {
            connection.outputStream.use { it.write(body.encodeToByteArray()) }
            val stream = if (connection.responseCode < 400) connection.inputStream else connection.errorStream
            return JSONObject(stream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private inline fun le(size: Int, block: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(block).array()
}
