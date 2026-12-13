package com.unchart.chain

import com.unchart.world.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Base64

/** Two Moment accounts as they are on devnet, written by the program's own tests (owners are disposable keys). */
class DayTest {
    private fun account(base64: String) = Base64.getDecoder().decode(base64)

    private val v1 = account("dW5jaG1vbXTGMHv1jqhbKAYRDQDf+veZgxIfloSngi/paS1EvTALrul6nwc3U+Mx4qslMHGzqWPr8pJRkkAOSsKt9oloRMBdAQAAAKoCH2sAAAAAsLNrAwAAAABp/v//AAZzb2xhbmEAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA==")
    private val v2 = account("dW5jaG1vbTKU49GpsQGrbPGj5JM4FU4hhUKppb+3c/WAQPXFF2jd8MiElP0Medc/ePHStAGcYv9wJf5gVL1CZGXfYjyz1IOoAgAAAJECH2sAAAAAr+d3ZvGRgD7SBAAAAjJhLXZlcnktbG9uZy1jb2luZ2Vja28taWQtZm9yLWEtbG9uZy10YWlsLXRva2VuLXh5egAAAAAAAAAAAAAAAAAA")

    @Test fun aDayFromTheFirstVersion() {
        val day = Day.parse(v1)!!
        assertEquals(1, day.index)
        assertEquals(1797194410_000L, day.at)
        assertEquals("solana", day.coinId)
        assertEquals(57.39, day.price, 1e-9) // it was kept in micro-dollars
        assertEquals(-4.07, day.change24h, 1e-9)
        assertEquals(Mood.Mist, day.mood)
    }

    @Test fun aDayFromTheSecondVersionKeepsALongTailPrice() {
        val day = Day.parse(v2)!!
        assertEquals(2, day.index)
        assertEquals("a-very-long-coingecko-id-for-a-long-tail-token-xyz", day.coinId)
        assertEquals(1.23456789e-7, day.price, 0.0) // every digit
        assertEquals(12.34, day.change24h, 1e-9)
        assertEquals(Mood.Bloom, day.mood)
    }

    @Test fun anythingElseIsNotADay() {
        assertNull(Day.parse(ByteArray(0)))
        assertNull(Day.parse(ByteArray(77)))
        assertNull(Day.parse(v1.copyOf().also { it[0] = 0 }))
        assertNull(Day.parse(v1.copyOf().also { it[97] = 0 }))
        assertNull(Day.parse(v1.copyOf().also { it[97] = 60 }))
    }
}
