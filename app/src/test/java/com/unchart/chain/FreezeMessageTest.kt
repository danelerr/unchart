package com.unchart.chain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The app must build the program's `moment_message` byte for byte: these vectors come from the program's own test. */
class FreezeMessageTest {
    private fun reading(price: Double, changeBps: Int, mood: Int, coin: String): ByteArray {
        val id = coin.encodeToByteArray()
        return ByteBuffer.allocate(14 + id.size).order(ByteOrder.LITTLE_ENDIAN)
            .putDouble(price).putInt(changeBps).put(mood.toByte()).put(id.size.toByte()).put(id).array()
    }

    @Test
    fun matchesTheProgram() {
        assertEquals(
            "Unchart\n\nKeep today on Solana devnet.\nDay 3: solana +2.10% in 24 h, Sunny.\nFree. It moves no funds and approves nothing.\n\nCode 9dfbcc8c40de8ca9",
            FreezeClient.momentMessage(2, reading(123.45, 210, 2, "solana")).decodeToString(),
        )
        assertEquals(
            "Unchart\n\nKeep today on Solana devnet.\nDay 1: monad -0.35% in 24 h, Foggy.\nFree. It moves no funds and approves nothing.\n\nCode d8402744bcb7121e",
            FreezeClient.momentMessage(0, reading(0.00000012, -35, 0, "monad")).decodeToString(),
        )
    }
}
