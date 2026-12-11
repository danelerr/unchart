package com.unchart.market

import org.junit.Assert.assertEquals
import org.junit.Test

/** The replay rebuilds each hour of the week from CoinGecko's hourly prices. */
class WeekTest {

    private val hour = 3_600_000L

    // Eight days of hourly prices: 100 for the first four days, 110 after that.
    private val prices = (0..192).map { h -> h * hour to if (h < 96) 100.0 else 110.0 }
    private val week = MarketClient.hours("solana", "SOL", prices)

    private fun at(h: Int) = week.single { it.fetchedAt == h * hour }

    @Test
    fun keepsOnlyTheLastSevenDays() {
        assertEquals(24 * hour, week.first().fetchedAt)
        assertEquals(192 * hour, week.last().fetchedAt)
        assertEquals(169, week.size)
    }

    @Test
    fun comparesWithTheHourBeforeAndTheDayBefore() {
        assertEquals(10.0, at(96).change1h, 1e-9)
        assertEquals(10.0, at(96).change24h, 1e-9)
        assertEquals(0.0, at(97).change1h, 1e-9)
        assertEquals(10.0, at(119).change24h, 1e-9)
        assertEquals(0.0, at(120).change24h, 1e-9)
    }
}
