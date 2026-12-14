package com.unchart.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.unchart.chain.Day
import com.unchart.market.Coin
import com.unchart.market.MarketWeather
import com.unchart.world.Develop
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Everything that decides a painting. Two equal ones are the same picture, so it is never painted twice. */
data class Picture(
    val dna: WorldDna,
    val weather: Weather,
    /** The token's last 7 days (56 points), compared by content. */
    val week: List<Float>? = null,
    val genesis: Boolean = false,
    /** Painted from a wallet's signature: it carries that wallet's seal. */
    val sealed: Boolean = false,
    val night: Boolean = false,
)

/**
 * A painting and the market reading the words on screen describe it with. Compared by content: the screen builds one
 * every time it recomposes, and an equal one must change nothing (or showing it would recompose the screen again,
 * forever).
 */
data class Scene(
    val picture: Picture,
    val coin: Coin? = null,
    /** A "what if" day, as a 24-hour change, or null for the real market. */
    val preview: Double? = null,
    /** A day kept on Solana, or null for today. */
    val day: Day? = null,
    /** -1 for a falling token, 1 for a rising one. */
    val warmth: Float = (day?.change24h ?: preview ?: coin?.change24h)?.let(MarketWeather::score) ?: 0f,
) {
    val mood get() = if (warmth <= -0.5f) Mood.Mist else if (warmth >= 0.5f) Mood.Bloom else Mood.Clear
}

/** How a painting is being shown. Only [None] is at rest. */
enum class Effect { None, Develop, Reveal, Sweep, Fade }

/** One painting on the canvas: how much of it is already painted, and the effect playing over it. */
@Stable
class Painting(val scene: Scene, bands: Int = 0) {
    /** Painted in this many horizontal bands, one per frame, so no single frame carries the whole watercolor. */
    var bands by mutableIntStateOf(bands)
    var effect by mutableStateOf(Effect.None)
    /** How far the effect has gone, 0 to 1. Read only while drawing. */
    var progress by mutableFloatStateOf(0f)
    /** The bands on the GPU. They belong to the painting: it is painted in one place, out of sight, and shown in another. */
    internal val surface = PaintingSurface()

    /** For [Effect.Sweep]: the picture taking this one's place. The front starts at its sun. */
    var next: Picture? = null
}

/** The bands a painting is split into. A painting costs ~260 ms of GPU on a POCO X3 NFC: about 22 ms per band. */
const val BANDS = 12

private const val SWEEP_MS = 850
private const val REVEAL_MS = 1550
private const val FADE_MS = 450
private const val HURRY_MS = 180

/** Where the intro hands over to the painting: the seal is formed and starts flying to its place. */
private const val SEAL_FORMED = 0.6f

private val SweepEasing = CubicBezierEasing(0.35f, 0.1f, 0.5f, 1f)

/**
 * The painting on screen and the only code that changes it. The screen says which scene it wants ([follow]); the
 * stage takes them one at a time and every change ends at rest: one painting, whole, with no effect on it. Nothing
 * else writes these values, so a change can't be left halfway by another one.
 *
 * Each animation means one thing:
 * - The app opens: the color comes back to the world, as on the wallpaper.
 * - A new world (signed, or another sample): squares of data turn into pigment.
 * - The same world on another day (a token, day or night, a "what if"): the change sweeps out from the sun.
 * - A fresh reading of the same token: a quiet fade.
 *
 * Before any of them the next painting is painted out of sight, a band per frame, with the old one still on screen.
 */
@Stable
class WorldStage(first: Scene, newWorld: Boolean, intro: Boolean) {
    /** From back to front. */
    var paintings by mutableStateOf(if (newWorld) emptyList() else listOf(Painting(first, BANDS).apply { effect = Effect.Develop }))
        private set

    /**
     * The next painting while it is being painted. It is drawn behind everything, outside what the glass refracts (see
     * [Upcoming]): a band added here costs that band, not every piece of glass on screen again.
     */
    var coming by mutableStateOf<Painting?>(null)
        private set

    /** The shaders of this stage, compiled once and shared by the paintings that pass through it. */
    internal val brushes by lazy { Brushes() }

    /** The scene the words and the glass go with. It waits for the landscape: never ahead of the new painting. */
    var said by mutableStateOf(first)
        private set

    /** The signature becoming the seal, 0 to 1. At 1 there is no intro on screen. */
    var intro by mutableFloatStateOf(if (newWorld && intro) 0f else 1f)
        private set

    /** The person tapped to skip what's playing. */
    private var skipped by mutableStateOf(false)
    private var hurry: () -> Boolean = { skipped }

    fun skip() { skipped = true }

    /**
     * Shows whatever [wanted] asks for, until cancelled. Null means "not now" (a sheet covers the painting): the last
     * change waits. [signature]: a new world comes from a signature, so it starts with the intro.
     */
    suspend fun follow(wanted: () -> Scene?, signature: () -> Boolean = { false }, onShown: () -> Unit = {}) {
        paintings.singleOrNull()?.takeIf { it.effect == Effect.Develop }?.let { open(it) }
        snapshotFlow(wanted).filterNotNull().collect { next ->
            skipped = false
            show(next, wanted, signature())
            onShown()
        }
    }

    private suspend fun open(painting: Painting) {
        // The first frames carry the painting itself. The color starts after them, so none of it is missed.
        repeat(2) { withFrameNanos { } }
        play((Develop.seconds(painting.scene.mood) * 1000).toInt(), FastOutSlowInEasing) { painting.progress = it }
        painting.effect = Effect.None
    }

    private suspend fun show(next: Scene, wanted: () -> Scene?, signature: Boolean) {
        val old = paintings.lastOrNull()
        if (old != null && old.scene.picture == next.picture) {
            said = next
            return
        }
        val new = Painting(next)
        if (old == null || old.scene.picture.dna != next.picture.dna) {
            hurry = { skipped }
            arrive(old, new, signature)
        } else {
            // Something newer is already waiting: finish this one quickly, never cut it.
            hurry = { skipped || wanted()?.let { it.picture != next.picture } == true }
            val before = old.scene
            val same = before.coin?.id == next.coin?.id && before.preview == next.preview && before.day == next.day && before.picture.night == next.picture.night
            paint(new)
            old.next = next.picture
            old.progress = 0f
            old.effect = if (same) Effect.Fade else Effect.Sweep
            paintings = listOf(new, old)
            coming = null
            // New words lay the glass panel out again, so they change just before the front starts, while nothing moves.
            // From day to night the glass itself changes: that waits until the front is over it.
            if (before.picture.night == next.picture.night) {
                said = next
                repeat(2) { withFrameNanos { } }
            }
            play(if (same) FADE_MS else SWEEP_MS, if (same) LinearEasing else SweepEasing) {
                old.progress = it
                if (it >= 0.42f && said !== next) said = next
            }
        }
        said = next
        paintings = listOf(new)
        new.effect = Effect.None
    }

    /** A world never seen before: after the intro if it was just signed, or over the sample that was there. */
    private suspend fun arrive(old: Painting?, new: Painting, signature: Boolean) = coroutineScope {
        new.effect = Effect.Reveal
        new.progress = 0f
        if (signature) {
            intro = 0f
            val painted = launch { paint(new) }
            play(2900) { intro = SEAL_FORMED * it }
            painted.join()
            // The intro's paper covers everything here, so the old world leaves unseen.
            paintings = listOf(new)
            coming = null
            said = new.scene
            launch { play(1900) { intro = SEAL_FORMED + (1f - SEAL_FORMED) * it } }
        } else {
            intro = 1f
            paint(new)
            paintings = listOfNotNull(old, new)
            coming = null
            said = new.scene
            old?.let { it.progress = 0f; it.effect = Effect.Fade }
        }
        play(REVEAL_MS) {
            new.progress = it
            // The old world gives its place back to the paper while the squares are drawn on it.
            old?.progress = (it / 0.34f).coerceAtMost(1f)
        }
    }

    private suspend fun paint(painting: Painting) {
        coming = painting
        while (painting.bands < BANDS) withFrameNanos { painting.bands++ }
    }

    /**
     * Runs [step] from 0 to 1 and always reaches 1: if [hurry] turns true on the way, what is left plays quickly.
     * Uses Compose's animation clock, so it follows the system's animation scale.
     */
    private suspend fun play(millis: Int, easing: Easing = LinearEasing, step: (Float) -> Unit) = coroutineScope {
        var at = 0f
        val playing = launch { animate(0f, 1f, animationSpec = tween(millis, easing = easing)) { value, _ -> at = value; step(value) } }
        val hurrying = launch {
            snapshotFlow { hurry() }.first { it }
            playing.cancelAndJoin()
            animate(at, 1f, animationSpec = tween(HURRY_MS, easing = LinearEasing)) { value, _ -> step(value) }
        }
        playing.join()
        if (!playing.isCancelled) hurrying.cancel()
    }
}
