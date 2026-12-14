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

    /** The app speaks English: "1.9%" next to "$120.50", also on a phone that writes 1,9. */
    @Test fun numbersReadTheSameOnEveryPhone() {
        val phone = java.util.Locale.getDefault()
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("es-ES"))
            val coin = coin(1.94, 2.5).copy(change7d = -3.21)
            assertEquals("+1.9%", MarketWeather.change(coin))
            assertEquals("−3.2%", MarketWeather.change7d(coin))
            assertEquals("SKR rose 1.9% in 24 hours", MarketWeather.because(coin))
        } finally {
            java.util.Locale.setDefault(phone)
        }
    }

    /** Read again from storage, the same reading is equal: nothing on screen has to change. */
    @Test fun equalReadingsAreEqual() {
        assertEquals(coin(1.0).copy(horizon = List(56) { it / 56f }), coin(1.0).copy(horizon = List(56) { it / 56f }))
    }

    @Test fun movementIsBoundedEvenOnExtremeDays() {
        assertEquals(1f, MarketWeather.score(coin(57.0)))
        assertEquals(-1f, MarketWeather.score(coin(-77.0)))
        assertEquals(0.5f, MarketWeather.score(coin(1.0)))
        assertEquals(0.5f, MarketWeather.weather(coin(0.0, -4.0)).rain)
    }

    /** One rule for rain, in the painting and in the words: a foggy day, or a last hour that moved 1.5% or more. */
    @Test fun rainFollowsTheWordsExactly() {
        assertEquals(0f, MarketWeather.weather(coin(-0.5)).rain)
        assertEquals(0f, MarketWeather.weather(coin(0.3, 1.49)).rain)
        assertTrue(MarketWeather.weather(coin(0.3, 1.5)).rain > 0f)
        assertTrue(MarketWeather.why(coin(0.3, 1.5)).contains("rain is falling"))
        assertTrue(MarketWeather.weather(coin(-1.0)).rain > 0f)
        assertEquals(0f, MarketWeather.weather(coin(2.0)).rain)
    }

    @Test fun aWhatIfPriceSurvivesATotalCrash() {
        val crashed = Coin("x", "X", 0.0001, 0.0, -100.0, fetchedAt = 1L)
        assertEquals(0.0001, MarketWeather.priceIf(crashed, 2.0), 0.0)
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

    @Test
    fun theReasonInWordsMatchesTheWeather() {
        assertTrue(MarketWeather.why(coin(6.2)).startsWith("Sunny, because SKR rose 6.2%"))
        assertTrue(MarketWeather.why(coin(-3.1)).startsWith("Foggy, because SKR fell 3.1%"))
        assertTrue(MarketWeather.why(coin(0.4)).startsWith("Clear, because SKR moved less than 1%"))
        assertTrue(MarketWeather.why(coin(0.4, hour = 2.0)).contains("rain is falling"))
        assertEquals("SKR rose 6.2% in 24 hours", MarketWeather.because(coin(6.2)))
    }

    @Test
    fun aWhatIfDayHasTheSameWeatherAsARealOne() {
        assertEquals(MarketWeather.weather(coin(-2.0)), MarketWeather.weather(-2.0))
        assertEquals(MarketWeather.weather(coin(2.0)), MarketWeather.weather(2.0))
        // SKR at 0.01 after +10%: had it fallen 2% instead, it would be at 0.01 / 1.10 * 0.98.
        val up = Coin("seeker", "SKR", 0.011, 0.0, 10.0, fetchedAt = 1L)
        assertEquals(0.011 / 1.10 * 0.98, MarketWeather.priceIf(up, -2.0), 1e-12)
    }

    /** Day or night is a choice, not a trait: every palette has both, and the two hand-made nights stay as painted. */
    @Test fun everyPaletteHasADayAndANight() {
        fun value(argb: Int) = maxOf(argb shr 16 and 0xFF, argb shr 8 and 0xFF, argb and 0xFF) / 255f
        for (palette in PALETTES) {
            assertFalse(palette.name, palette.night)
            val night = palette.atNight()
            assertTrue(night.night)
            assertTrue(palette.name, value(night.skyTop) < value(palette.skyTop) - 0.3f)
            // At night the ridges darken from the farthest to the nearest.
            assertTrue(palette.name, night.layers.zipWithNext().all { (far, near) -> value(far) >= value(near) })
            assertEquals(night, palette.shifted(0f).atNight())
        }
        assertEquals(0xFF2B2850.toInt(), PALETTES.first { it.name == "Violet" }.atNight().skyTop)
        assertEquals(0xFF10283A.toInt(), PALETTES.first { it.name == "Teal" }.atNight().skyTop)
        assertTrue(Theme.System.night(systemDark = true) && !Theme.System.night(systemDark = false))
        assertFalse(Theme.Day.night(systemDark = true))
        assertTrue(Theme.Night.night(systemDark = false))
    }
}
