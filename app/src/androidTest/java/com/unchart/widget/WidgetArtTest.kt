package com.unchart.widget

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import com.unchart.SeedStore
import com.unchart.market.Coin
import com.unchart.world.Mood
import com.unchart.world.WorldDna
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetArtTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun coin(id: String, day: Double, at: Long = 1000L) =
        Coin(id, id.take(4).uppercase(), 0.00000012, 0.1, day, at, 3.0, at, List(56) { it / 55f }, "https://example.com/$id.png")

    /** Widget quality guidelines: 4.5 to 1, by day and at night, also when the token fell and the color drained. */
    @Test fun everyStickerReads() {
        val art = WidgetArt(context)
        for (color in StickerColor.entries) for (night in listOf(false, true)) for (fell in listOf(false, true)) {
            val (fill, ink) = art.colors(color, night, fell)
            val contrast = ColorUtils.calculateContrast(ink, fill)
            assertTrue("$color, night $night, fell $fell: $contrast", contrast >= 4.5)
        }
        for (mood in Mood.entries + null) for (night in listOf(false, true)) {
            val contrast = ColorUtils.calculateContrast(art.accents(mood, night).second, art.ground(night))
            assertTrue("24 h, $mood, night $night: $contrast", contrast >= 4.5)
        }
    }

    /** From one cell to a tall one, with a token or before the first reading, they are drawn and nothing breaks. */
    @Test fun theyFitAnySpace() {
        val art = WidgetArt(context)
        val coins = listOf(null, coin("falls", -7.0), coin("flat", 0.2).copy(horizon = emptyList()), coin("rises", 123456.0))
        for (c in coins) for (night in listOf(false, true)) {
            for (shape in StickerShape.entries) for ((w, h) in listOf(1 to 1, 120 to 120, 420 to 260, 700 to 700)) {
                val image = art.token(Sticker(c?.id, shape, StickerColor.Mint), c, null, w, h, night)
                assertEquals(w to h, image.width to image.height)
                if (w >= 120) {
                    assertEquals("$shape fills its middle", 255, Color.alpha(image.getPixel(w / 2, h * 9 / 10 - 2).takeIf { Color.alpha(it) == 255 } ?: image.getPixel(w / 2, h / 2)))
                    assertEquals("$shape leaves its corner clear", 0, Color.alpha(image.getPixel(0, 0)))
                }
            }
            for ((w, h) in listOf(1 to 1, 480 to 150, 900 to 450, 600 to 900)) assertEquals(w, art.why(c, null, w, h, night).width)
        }
    }

    /** Large widgets are drawn with fewer pixels: day and night, in the three sizes a launcher asks for, they stay under Android's limit. */
    @Test fun theyFitInMemory() {
        for ((width, height, density) in listOf(Triple(720, 1600, 2f), Triple(1080, 2400, 2.75f), Triple(1200, 2670, 3f), Triple(1440, 3200, 4f))) {
            val metrics = android.util.DisplayMetrics().apply { widthPixels = width; heightPixels = height; this.density = density }
            val limit = 6L * width * height
            for ((w, h) in listOf(176f to 176f, 240f to 240f, 340f to 170f, 480f to 300f)) {
                val drawn = Widgets.density(context, w, h, metrics)
                assertTrue(drawn <= density)
                assertTrue("$w by $h dp on $width x $height", (w * drawn * h * drawn * 4).toLong() * 6 < limit)
            }
        }
    }

    /** Any app can call a widget's receiver, and storage can be damaged: neither breaks the others. */
    @Test fun aDamagedStickerDoesNotTakeTheOthers() {
        val prefs = context.getSharedPreferences("test_damaged", 0)
        try {
            prefs.edit().putString("stickers", """{"3":{"shape":"Gone","color":"Mint"},"4":"?","5":{"coin":null,"shape":"Pixel","color":"Mint"}}""").commit()
            assertEquals(mapOf(5 to Sticker(null, StickerShape.Pixel, StickerColor.Mint)), SeedStore(context, "test_damaged").stickers)
            prefs.edit().putString("stickers", "not json").commit()
            assertTrue(SeedStore(context, "test_damaged").stickers.isEmpty())
        } finally {
            context.deleteSharedPreferences("test_damaged")
        }
    }

    /** Each sticker keeps its own token, shape and color; signing out doesn't take them, and neither do old readings. */
    @Test fun stickersAndReadingsAreKept() {
        val store = SeedStore(context, "test_widgets")
        try {
            val mine = Sticker("jupiter-exchange-solana", StickerShape.Pixel, StickerColor.Rose)
            val followed = Sticker(null, StickerShape.Drop, StickerColor.Mint)
            store.keepSticker(7, mine)
            store.keepSticker(8, followed)
            store.keepSticker(9, mine)
            store.dropStickers(setOf(9))
            store.keepReadings(listOf(coin("solana", 1.0, at = 2000L), coin("bonk", -2.0)))
            store.keepReadings(listOf(coin("solana", 9.0, at = 1500L)))
            store.save(WorldDna.demo(1), null, 1)
            store.clear()
            assertEquals(mapOf(7 to mine, 8 to followed), store.stickers)
            assertEquals("the newest reading stays", 1.0, store.reading("solana")!!.change24h, 0.0)
            assertEquals(coin("bonk", -2.0), store.reading("bonk"))
            assertNull(store.reading("unknown"))
            assertNotNull("the one followed, solana at first", store.reading(null))
        } finally {
            context.deleteSharedPreferences("test_widgets")
        }
    }
}
