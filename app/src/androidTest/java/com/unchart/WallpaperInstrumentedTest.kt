package com.unchart

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.unchart.market.Coin
import com.unchart.world.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WallpaperInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun staleResponsesCannotUndoASelection() {
        val store = SeedStore(context, "test_selection")
        val btc = Coin("bitcoin", "BTC", 100.0, 0.0, 2.0, 500L)
        val wif = Coin("dogwifcoin", "WIF", 2.0, 0.0, -2.6, 600L)
        assertTrue(store.accept(btc, selected = true))
        assertTrue(store.accept(wif, selected = true))
        assertFalse(store.accept(btc.copy(updatedAt = 700L)))
        assertFalse(store.accept(wif.copy(updatedAt = 300L)))
        assertEquals(wif.symbol, store.coin?.symbol)
        assertEquals(Mood.Mist, store.mood)
        store.save(WorldDna.demo(0), null, 0)
        store.scene = Scene.Dunes
        assertEquals(Scene.Dunes, store.load()?.dna?.scene)
        store.save(WorldDna.demo(1), null, 1)
        assertEquals(WorldDna.demo(1).ownScene, store.load()?.dna?.scene)
        context.deleteSharedPreferences("test_selection")
    }

    @Test fun allScenesRenderDistinctWeatherOnAndroid() {
        // With -e gallery true it also writes samples of four worlds to the app's cache, for the README and site.
        val export = InstrumentationRegistry.getArguments().getString("gallery") == "true"
        val w = if (export) 720 else 120
        val h = if (export) 1560 else 260
        val suns = mutableListOf<String>()
        for (world in 0 until if (export) 4 else 1) {
            for (style in Scene.entries) {
                val samples = mutableSetOf<Int>()
                for (mood in Mood.entries) {
                    val dna = WorldDna.demo(world).styled(style)
                    val bitmap = WorldSnapshot.render(dna, Weather.of(mood), w, h)
                    samples.add(bitmap.getPixel(w / 2, h / 3))
                    assertNotEquals(bitmap.getPixel(10, 10), bitmap.getPixel(10, h - 10))
                    if (export) {
                        val name = "$world-${style.name}-${mood.name}"
                        File(context.cacheDir, "$name.webp").outputStream().use {
                            assertTrue(bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 86, it))
                        }
                        // Where the sun is, so the site's "color comes back" starts from it, as the wallpaper does.
                        val (sx, sy) = Develop.sunPixels(dna, Weather.of(mood), w.toFloat(), h.toFloat())
                        suns.add("\"$name\":[${sx.toInt()},${sy.toInt()}]")
                    }
                    bitmap.recycle()
                }
                assertEquals(3, samples.size)
            }
        }
        if (export) File(context.cacheDir, "suns.json").writeText(suns.joinToString(",", "{", "}"))
    }
}
