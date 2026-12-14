package com.unchart.ui

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Picture
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whatever the person does, and however fast, the painting always ends whole: one painting, no effect on it, showing
 * the last thing asked for. The stuck mosaic of December 13 (choosing a token before any market had loaded) is the
 * second test.
 */
class WorldStageTest {

    /** 60 frames a second of a clock that doesn't wait. */
    private class Frames : MonotonicFrameClock {
        var count = 0
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            Snapshot.sendApplyNotifications()
            yield()
            count++
            return onFrame(count * 16_666_667L)
        }
    }

    private val world = WorldDna.demo(0)
    private fun coin(id: String, change: Double) = Coin(id, id.uppercase(), 1.0, 0.0, change, 1L, horizon = FloatArray(56) { it / 56f })
    private fun scene(coin: Coin?, night: Boolean = false, preview: Double? = null, dna: WorldDna = world, genesis: Boolean = false) = Scene(
        Picture(dna, preview?.let { MarketWeather.weather(it) } ?: coin?.let(MarketWeather::weather) ?: Weather.Clear, coin?.horizon?.asList(), genesis = genesis, night = night),
        coin, preview,
    )

    /** How long a painting takes here: a dozen frames, like on a modest phone. */
    private companion object { const val PAINTING = 12 }

    private class Screen(val stage: WorldStage, private val frames: Frames, first: Scene, private val painted: Set<Picture>) {
        var asked by mutableStateOf<Scene?>(first)
        var shown = 0
        suspend fun frames(n: Int) { val until = frames.count + n; repeat(n * 40) { if (frames.count < until) { Snapshot.sendApplyNotifications(); yield() } } }
        /** Long enough for anything to finish. With nothing moving, the clock simply stops. */
        suspend fun settle() = frames(1000)
        fun assertAtRest(scene: Scene) {
            assertEquals("one painting on screen", 1, stage.paintings.size)
            val painting = stage.paintings.single()
            assertEquals(Effect.None, painting.effect)
            assertTrue("painted whole before it is shown", scene.picture in painted)
            assertEquals(scene.picture, painting.scene.picture)
            assertSame("the words describe it", scene, stage.said)
            assertEquals("no intro left", 1f, stage.intro)
        }
    }

    private fun onStage(first: Scene, newWorld: Boolean = false, signature: Boolean = false, play: suspend CoroutineScope.(Screen) -> Unit) = runBlocking {
        val frames = Frames()
        val painted = mutableSetOf<Picture>()
        val stage = WorldStage(first, newWorld, signature) { picture -> repeat(PAINTING) { frames.withFrameNanos { } }; painted += picture; null }
        val screen = Screen(stage, frames, first, painted)
        val director = launch(frames) { screen.stage.follow({ screen.asked }, { signature }) { screen.shown++ } }
        play(screen)
        director.cancel()
    }

    @Test fun openingBringsTheColorBack() = onStage(scene(coin("solana", 2.0))) { screen ->
        val first = screen.asked!!
        assertEquals(Effect.Develop, screen.stage.paintings.single().effect)
        screen.settle()
        screen.assertAtRest(first)
    }

    @Test fun aTokenChosenBeforeAnyMarketHasLoaded() = onStage(scene(null)) { screen ->
        screen.settle()
        screen.asked = null // the token sheet covers the world
        screen.settle()
        val bonk = scene(coin("bonk", -3.0))
        screen.asked = bonk
        screen.settle()
        screen.assertAtRest(bonk)
        val another = scene(coin("bonk", -3.0), dna = WorldDna.demo(1))
        screen.asked = another
        screen.settle()
        screen.assertAtRest(another)
    }

    @Test fun dayAndNightToggledFasterThanTheyPlay() {
        for (gap in 0..40 step 3) onStage(scene(coin("solana", 2.0))) { screen ->
            val day = screen.asked!!
            screen.settle()
            screen.asked = scene(day.coin, night = true)
            screen.frames(gap)
            screen.asked = day
            screen.settle()
            screen.assertAtRest(day)
        }
    }

    @Test fun manyChangesAtOnceEndInTheLastOne() = onStage(scene(coin("solana", 2.0))) { screen ->
        screen.settle()
        var last = screen.asked!!
        repeat(30) { i ->
            last = scene(coin(if (i % 2 == 0) "bonk" else "jupiter", i / 10.0 - 1), night = i % 3 == 0, preview = if (i % 5 == 0) 2.0 else null)
            screen.asked = last
            screen.frames(i % 7)
        }
        screen.settle()
        screen.assertAtRest(last)
    }

    @Test fun aNewReadingThatPaintsTheSameIsNotPaintedAgain() = onStage(scene(coin("solana", 2.0))) { screen ->
        screen.settle()
        val painting = screen.stage.paintings.single()
        val refreshed = scene(coin("solana", 2.0).copy(price = 9.0, fetchedAt = 2L))
        screen.asked = refreshed
        screen.settle()
        screen.assertAtRest(refreshed)
        assertSame(painting, screen.stage.paintings.single())
    }

    /**
     * The screen builds its scene again every time [WorldStage.said] changes. If an equal scene counted as new, the app
     * would redraw at full speed with nothing moving (it did for an hour on December 13: 120 frames a second, idle).
     */
    @Test fun aScreenAtRestStaysAtRest() = runBlocking {
        val frames = Frames()
        val coin = coin("solana", 2.0)
        val stage = WorldStage(scene(coin), newWorld = false, intro = false) { null }
        var shown = 0
        val director = launch(frames) { stage.follow({ stage.said; scene(coin) }) { shown++ } }
        repeat(20_000) { Snapshot.sendApplyNotifications(); yield() }
        val (framesBefore, shownBefore) = frames.count to shown
        repeat(5_000) { Snapshot.sendApplyNotifications(); yield() }
        assertEquals("no frame asked for", framesBefore, frames.count)
        assertEquals("nothing shown again", shownBefore, shown)
        assertTrue("shown at most once, was $shown", shown <= 1)
        director.cancel()
    }

    @Test fun aSignedWorldStartsWithItsIntroAndCanBeSkipped() {
        for (skipAt in listOf(null, 0, 5, 60, 200, 260)) onStage(scene(coin("solana", 2.0)), newWorld = true, signature = true) { screen ->
            val signed = screen.asked!!
            assertTrue("blank paper first", screen.stage.paintings.isEmpty())
            assertEquals(0f, screen.stage.intro)
            skipAt?.let { screen.frames(it); screen.stage.skip() }
            screen.settle()
            screen.assertAtRest(signed)
            assertEquals("the screen is told once", 1, screen.shown)
        }
    }

    @Test fun theWordsWaitForTheLandscape() = onStage(scene(coin("solana", 2.0))) { screen ->
        screen.settle()
        val before = screen.stage.said
        val bonk = scene(coin("bonk", -3.0))
        screen.asked = bonk
        screen.frames(PAINTING - 2)
        assertSame("still painting out of sight", before, screen.stage.said)
        assertEquals("the one on screen is alone until the next is whole", 1, screen.stage.paintings.size)
        screen.frames(8)
        assertSame("the sweep starts with its words", bonk, screen.stage.said)
        assertEquals(Effect.Sweep, screen.stage.paintings.last().effect)
        screen.settle()
        assertSame(bonk, screen.stage.said)
    }
}
