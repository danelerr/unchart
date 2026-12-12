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

    @Test fun everySceneKeepsTheSignaturesPaletteAndShapes() {
        val original = WorldDna.demo(0)
        for (style in Scene.entries) {
            val scene = original.styled(style)
            assertEquals(style, scene.scene)
            assertEquals(original.seedHex, scene.seedHex)
            assertEquals(original.palette, scene.palette)
            assertEquals(original.ridges, scene.ridges)
            assertEquals(original.sunX, scene.sunX)
            assertEquals(original, scene.styled(original.ownScene))
        }
        assertEquals(Scene.entries.size, Scene.entries.map { original.styled(it) }.distinct().size)
    }
}
