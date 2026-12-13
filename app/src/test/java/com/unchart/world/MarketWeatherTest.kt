package com.unchart.world

import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import org.junit.Assert.*
import org.junit.Test

class MarketWeatherTest {
    private fun coin(day: Double, hour: Double = 0.0) =
        Coin("seeker", "SKR", 0.01, hour, day, fetchedAt = 5000L, updatedAt = 1000L)

    @Test fun thresholdsMatchTheVisibleLabels() {
        assertEquals(Mood.Mist, MarketWeather.mood(coin(-1.0)))
        assertEquals(Mood.Clear, MarketWeather.mood(coin(-0.9999)))
        assertEquals(Mood.Clear, MarketWeather.mood(coin(0.9999)))
        assertEquals(Mood.Bloom, MarketWeather.mood(coin(1.0)))
        assertTrue(MarketWeather.change(coin(0.9999)).startsWith("+0"))
        assertTrue(MarketWeather.change(coin(-0.9999)).startsWith("−0"))
        assertEquals("—", MarketWeather.change7d(coin(0.0)))
    }

    @Test fun movementIsBoundedEvenOnExtremeDays() {
        assertEquals(1f, MarketWeather.score(coin(57.0)))
        assertEquals(-1f, MarketWeather.score(coin(-77.0)))
        assertEquals(0.5f, MarketWeather.score(coin(1.0)))
        assertEquals(0f, MarketWeather.weather(coin(0.0, 1.5)).rain)
        assertEquals(0.5f, MarketWeather.weather(coin(0.0, -4.0)).rain)
    }

    @Test fun freshnessUsesTheSourceTime() {
        assertFalse(MarketWeather.isStale(coin(1.0), 900_000L))
        assertTrue(MarketWeather.isStale(coin(1.0), 902_000L))
        assertTrue(MarketWeather.isStale(coin(1.0).copy(updatedAt = 0), 100L))
    }

    @Test fun theSignatureTurnsThePaletteAndStampsASymmetricSeal() {
        val worlds = (0 until 12).map { WorldDna.demo(it) }
        for (w in worlds) {
            assertTrue(w.tint in -30f..30f)
            assertTrue(w.sunScale in 0.8f..1.35f)
            assertTrue(w.stacks in 0..3)
            assertTrue(w.sharpness.all { it in 0f..1f })
            assertTrue(listOf(w.hand.grain, w.hand.edge, w.hand.blooms, w.hand.wet, w.trees).all { it in 0f..1f })
            val seal = w.seal
            assertEquals(64, seal.size)
            for (row in 0 until 8) for (col in 0 until 4) assertEquals(seal[row * 8 + col], seal[row * 8 + 7 - col])
        }
        // Different wallets: different seals and different tints.
        assertEquals(worlds.size, worlds.map { it.seal.toList() }.distinct().size)
        assertEquals(worlds.size, worlds.map { it.tint }.distinct().size)
        // The painter's hand differs too, not only the colors.
        assertEquals(worlds.size, worlds.map { it.hand }.distinct().size)
    }

    @Test fun hueRotationKeepsGreysAndTurnsColors() {
        val grey = 0xFF808080.toInt()
        assertEquals(grey, rotateHue(grey, 90f))
        val red = 0xFFFF0000.toInt()
        assertEquals(0xFF00FF00.toInt(), rotateHue(red, 120f))
        assertEquals(red, rotateHue(rotateHue(red, 25f), -25f))
    }
}
