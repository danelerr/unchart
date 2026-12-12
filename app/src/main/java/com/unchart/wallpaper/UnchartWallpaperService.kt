package com.unchart.wallpaper

import android.app.WallpaperColors
import android.graphics.Paint
import android.os.PowerManager
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import com.unchart.SeedStore
import com.unchart.market.Coin
import com.unchart.market.MarketClient
import com.unchart.market.MarketWeather
import com.unchart.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.unchart.world.Mood
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import com.unchart.world.WorldPainter

/**
 * The live wallpaper. It draws with AGSL on a hardware canvas (the way Google's own Pixel
 * wallpapers do) and follows the battery plan in ANDROID-WALLPAPER-BATERIA.md:
 * - draw only while visible (onVisibilityChanged);
 * - on each unlock, play a short transition from the weather last seen to the current one, then stop;
 * - in Battery Saver or when the phone runs hot, draw one still frame instead of animating.
 *
 * Docs: https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine
 */
class UnchartWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = WorldEngine()

    private inner class WorldEngine : Engine() {
        private val store = SeedStore(this@UnchartWallpaperService)
        private val painter = WorldPainter()
        private val paint = Paint().apply { shader = painter.shader }
        private val signaturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = androidx.core.content.res.ResourcesCompat.getFont(this@UnchartWallpaperService, com.unchart.R.font.fraunces)
            textAlign = Paint.Align.RIGHT
            fontVariationSettings = "'wght' 300, 'opsz' 48"
        }
        private var seeker: com.unchart.chain.SeekerIdentity? = null
        private val choreographer = Choreographer.getInstance()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private var visible = false
        private var dna: WorldDna = WorldDna.demo(0)
        private var from: Weather = Weather.Clear
        private var to: Weather = Weather.Clear
        private var target: Mood = Mood.Clear
        private var startNanos = 0L

        private val frame = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!visible) return
                val elapsed = (frameTimeNanos - startNanos) / 1_000_000_000f
                val t = (elapsed / TRANSITION_SECONDS).coerceIn(0f, 1f)
                draw(Weather.lerp(from, to, ease(t)), elapsed)
                if (t < 1f) {
                    choreographer.postFrameCallback(this)
                } else {
                    store.lastSeen = target
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            // Note: wallpapers can't use SurfaceHolder.setFixedSize ("only support sizing from layout").
            // If full resolution costs too much, the next step is HardwareBufferRenderer (API 34).
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            if (!visible) draw(to, 0f)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            choreographer.removeFrameCallback(frame)
            if (!visible) return

            val saved = store.load()
            dna = saved?.dna ?: WorldDna.demo(0)
            seeker = store.seeker.takeIf { saved?.demoIndex == null }
            val coin = store.coin
            target = coin?.let(MarketWeather::mood) ?: store.mood
            from = Weather.of(store.lastSeen ?: target)
            to = coin?.let(MarketWeather::weather) ?: Weather.of(target)
            if (store.lastSeen != target) notifyColorsChanged()
            refreshMarketIfStale(coin)

            if (shouldStayStill()) {
                draw(to, 0f)
                store.lastSeen = target
            } else {
                // Same weather as last time: still breathe a little so the world feels alive.
                if (from == to) from = to.copy(mist = (to.mist + 0.25f).coerceAtMost(1f), light = to.light * 0.94f)
                startNanos = System.nanoTime()
                choreographer.postFrameCallback(frame)
            }
        }

        override fun onDestroy() {
            choreographer.removeFrameCallback(frame)
            scope.cancel()
            super.onDestroy()
        }

        /** Fetch on becoming visible, at most every few minutes (plan: section 5 of the battery notes). */
        private fun refreshMarketIfStale(coin: Coin?) {
            if (coin != null && System.currentTimeMillis() - coin.fetchedAt < REFRESH_MS) return
            scope.launch {
                val fresh = runCatching { MarketClient.fetch(listOf(store.coinId)).firstOrNull() }.getOrNull() ?: return@launch
                store.coin = fresh
                store.mood = MarketWeather.mood(fresh)
                Widgets.refresh(this@UnchartWallpaperService)
                if (visible) onVisibilityChanged(true)
            }
        }

        override fun onComputeColors(): WallpaperColors {
            val p = dna.palette
            return WallpaperColors(
                android.graphics.Color.valueOf(p.layers[1]),
                android.graphics.Color.valueOf(p.skyHorizon),
                android.graphics.Color.valueOf(p.layers[3]),
            )
        }

        private fun draw(weather: Weather, timeSeconds: Float) {
            val holder = surfaceHolder
            val canvas = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: return
            try {
                painter.update(dna, weather, canvas.width.toFloat(), canvas.height.toFloat(), timeSeconds, genesis = seeker?.isGenesis == true, horizon = store.coin?.horizon)
                canvas.drawPaint(paint)
                // The painter's signature: the wallet's .skr name, low on the right like on a canvas.
                seeker?.domain?.let { name ->
                    signaturePaint.textSize = canvas.height * 0.0135f
                    signaturePaint.color = if (dna.palette.night) 0xCCF2ECE1.toInt() else 0xCC2B2630.toInt()
                    canvas.drawText(name, canvas.width * 0.92f, canvas.height * 0.585f, signaturePaint)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun shouldStayStill(): Boolean {
            val power = getSystemService(PowerManager::class.java)
            return power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        }

        private fun ease(t: Float) = t * t * (3f - 2f * t)
    }

    private companion object {
        const val TRANSITION_SECONDS = 2.6f
        const val REFRESH_MS = 5 * 60_000L
    }
}
