package com.unchart.world

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PaintedWorldsTest {
    private fun picture(i: Int, night: Boolean = false) = Picture(
        WorldDna.demo(i), Weather.of(Mood.entries[i % 3]).copy(rain = 0f), week = if (i % 2 == 0) List(56) { 0.5f + 0.4f * kotlin.math.sin(it * 0.3f) } else null,
        genesis = i % 3 == 0, sealed = i % 2 == 1, night = night,
    )

    /** Painted in bands by one renderer and joined, a world is the same picture as painted whole: no seams, no shift. */
    @Test fun inBandsItIsTheSamePainting() = runBlocking {
        for (i in 0 until 6) for (night in listOf(false, true)) {
            val p = picture(i, night)
            val bands = PaintedWorlds.once(p, 700, 1501).copy(Bitmap.Config.ARGB_8888, false)
            val whole = WorldSnapshot.render(p.dna, p.weather, bands.width, bands.height, p.genesis, p.week?.toFloatArray(), p.sealed, p.night)
            assertEquals(whole.height, bands.height)
            var worst = 0
            for (y in 0 until whole.height step 3) for (x in 0 until whole.width step 7) {
                val a = whole.getPixel(x, y)
                val b = bands.getPixel(x, y)
                worst = maxOf(worst, abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)), abs(Color.blue(a) - Color.blue(b)))
            }
            assertTrue("world $i, night $night: a pixel differs by $worst", worst <= 2)
        }
    }

    /** The app and the wallpaper get the same image, also when they ask at the same time; a cancelled one leaves no mess. */
    @Test fun eachWorldIsPaintedOnce() = runBlocking {
        val p = picture(7)
        val cancelled = launch { PaintedWorlds.paint(picture(8), 1080, 2340) }
        delay(20)
        cancelled.cancelAndJoin()
        val app = async { PaintedWorlds.paint(p, 1080, 2340) }
        val wallpaper = async { PaintedWorlds.paint(p.copy(), 1080, 2340) }
        assertSame(app.await(), wallpaper.await())
        assertSame(app.await(), PaintedWorlds.ready(p, 1080, 2340))
        assertNotNull(PaintedWorlds.paint(picture(8), 1080, 2340))
        assertTrue(!app.await().isRecycled)
    }
}
