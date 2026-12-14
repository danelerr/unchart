package com.unchart.wallpaper

import android.animation.ValueAnimator
import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.Choreographer
import android.view.SurfaceHolder
import com.unchart.SeedStore
import com.unchart.market.Coin
import com.unchart.market.MarketClient
import com.unchart.market.MarketWeather
import com.unchart.market.hasNetwork
import com.unchart.widget.Widgets
import com.unchart.world.Develop
import com.unchart.world.Mood
import com.unchart.world.PaintedWorlds
import com.unchart.world.Picture
import com.unchart.world.RainPainter
import com.unchart.world.Weather
import com.unchart.world.WorldDna
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The live wallpaper. It follows the battery plan in ANDROID-WALLPAPER-BATERIA.md:
 * - The watercolor is painted once into a GPU image, off the main thread, and shared with the app (see
 *   [PaintedWorlds]): going home from the app paints nothing. It is painted again only when the world, the weather or
 *   the week changes; until the new one is ready, the one on screen stays.
 * - The first time it is shown, when the market moved, or when the screen comes back after being off for a while, the
 *   color comes back from the sun for 1.3 to 2.3 seconds (see [Develop]): a cheap shader over that image, drawn at
 *   most 60 times a second. Then it stops drawing.
 * - Otherwise (a quick glance back, returning from an app), and always in Battery Saver, with animations off or when
 *   the phone runs hot, it shows the still image. Off screen or covered by an app, it draws nothing.
 * - The market is read when the wallpaper is seen and the reading is older than 15 minutes (an hour when it stays
 *   still), shared with the app and the widgets.
 *
 * Docs: https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine ·
 * https://developer.android.com/reference/android/graphics/Bitmap#createBitmap(android.graphics.Picture,%20int,%20int,%20android.graphics.Bitmap.Config)
 */
class UnchartWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = WorldEngine().also { engines += it }

    private val engines = mutableSetOf<WorldEngine>()

    /** The phone switched between light and dark mode: visible wallpapers repaint as day or night right away. */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        engines.forEach { it.themeChanged() }
    }

    /** Day or night for the painting: the app's setting, or the phone's dark mode. */
    private fun night(): Boolean {
        val dark = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        return SeedStore(this).theme.night(dark)
    }

    private inner class WorldEngine : Engine() {
        private val store = SeedStore(this@UnchartWallpaperService)
        private val rain = RainPainter()
        private val rainPaint = Paint().apply { shader = rain.shader }
        private val develop = Develop()
        private val developPaint = Paint().apply { shader = develop.shader }
        private val signaturePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = androidx.core.content.res.ResourcesCompat.getFont(this@UnchartWallpaperService, com.unchart.R.font.fraunces)
            textAlign = Paint.Align.RIGHT
            fontVariationSettings = "'wght' 300, 'opsz' 48"
        }
        private var seeker: com.unchart.chain.SeekerIdentity? = null
        private var signed = false
        private var night = false
        private val choreographer = Choreographer.getInstance()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        private var visible = false
        private var dna: WorldDna = WorldDna.demo(0)
        private var to: Weather = Weather.Clear
        private var target: Mood = Mood.Clear
        private var warmth = 0f
        private var refresh: Job? = null
        // What the wallpaper last showed, as you'd describe it: the token and its weather word. A new reading whose
        // decimals moved repaints the still image but doesn't replay the color coming back.
        private var lastShown: String? = null
        private var shownKey: String? = null

        // What the wallpaper should show, the finished painting on screen, and the one being painted.
        private var wanted: Picture? = null
        private var painting: Shader? = null
        private var preparing: Job? = null

        // The next time the wallpaper is seen, the color comes back: on creation and after the screen was off for a
        // while (a glance back within [GLANCE_MS] keeps the still image).
        private var developNext = true
        private var offAt = 0L
        private var startNanos = 0L
        private var drawnNanos = 0L
        private var seconds = 1.7f

        private val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                developNext = true
                offAt = SystemClock.elapsedRealtime()
            }
        }

        private val frame = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!visible) return
                if (startNanos == 0L) startNanos = frameTimeNanos
                val t = ((frameTimeNanos - startNanos) / 1_000_000_000f / seconds).coerceIn(0f, 1f)
                // A slow wash needs no more than 60 frames a second: on a 120 Hz screen, every other frame.
                if (t < 1f && frameTimeNanos - drawnNanos < MIN_FRAME_NANOS) {
                    choreographer.postFrameCallback(this)
                    return
                }
                drawnNanos = frameTimeNanos
                draw(t * t * (3f - 2f * t))
                if (t < 1f) choreographer.postFrameCallback(this) else rememberWeather()
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            // Armed when the screen turns off, so it is ready before the wallpaper is seen again (screen-on arrives
            // after the wallpaper is already visible). A system broadcast, received only by runtime receivers:
            // https://developer.android.com/reference/android/content/Intent#ACTION_SCREEN_OFF
            registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (visible && wanted != null) paintReading(store.coin)
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            if (visible && startNanos == 0L) draw(1f)
        }

        override fun onVisibilityChanged(visible: Boolean) {
            this.visible = visible
            choreographer.removeFrameCallback(frame)
            if (!visible) {
                refresh?.cancel()
                preparing?.cancel()
                return
            }
            val saved = store.load()
            val previous = dna
            dna = saved?.dna ?: WorldDna.demo(0)
            seeker = store.seeker.takeIf { saved?.demoIndex == null }
            signed = saved != null && saved.demoIndex == null
            val wasNight = night
            night = night()
            val coin = store.coin
            if (previous.palette != dna.palette || wasNight != night) notifyColorsChanged()
            paintReading(coin)
            val ttl = if (shouldStayStill()) STILL_REFRESH_MS else REFRESH_MS
            if (coin != null && System.currentTimeMillis() - coin.fetchedAt in 0 until ttl) return
            // Without a network it keeps its last weather, and the next time it is seen it asks at once.
            if (refresh?.isActive == true || !hasNetwork(this@UnchartWallpaperService)) return
            refresh = scope.launch {
                val fresh = MarketClient.current(store, ttl) ?: return@launch
                if (!visible || !store.accept(fresh)) return@launch
                paintReading(fresh)
                Widgets.refresh(this@UnchartWallpaperService)
            }
        }

        private fun paintReading(coin: Coin?) {
            choreographer.removeFrameCallback(frame)
            target = coin?.let(MarketWeather::mood) ?: store.mood
            val picture = Picture.today(dna, coin, signed, genesis = seeker?.isGenesis == true, night = night, weather = if (coin == null) Weather.of(target) else null)
            wanted = picture
            to = picture.weather
            warmth = coin?.let(MarketWeather::score) ?: 0f
            shownKey = "${coin?.id}|$target"
            startNanos = 0L
            preparing?.cancel()
            val surface = surfaceHolder.surfaceFrame
            if (surface.width() <= 0 || surface.height() <= 0) return // onSurfaceChanged brings the size
            val ready = PaintedWorlds.ready(picture, surface.width(), surface.height())
            if (ready != null) {
                show(ready)
                return
            }
            // Not painted yet: what was there stays (blank paper the very first time) while it is painted.
            draw(1f)
            preparing = scope.launch {
                val image = PaintedWorlds.paint(picture, surface.width(), surface.height())
                if (visible) show(image)
            }
        }

        /** The painting is ready: the color comes back over it, or it is simply there. */
        private fun show(image: Bitmap) {
            val surface = surfaceHolder.surfaceFrame
            // Painted at PAINT_SCALE and drawn back at full size with linear filtering, like in the app.
            painting = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
                setLocalMatrix(android.graphics.Matrix().apply { setScale(surface.width() / image.width.toFloat(), surface.height() / image.height.toFloat()) })
            }
            val changed = lastShown != null && lastShown != shownKey
            val away = developNext && SystemClock.elapsedRealtime() - offAt >= GLANCE_MS
            developNext = false
            startNanos = 0L
            if ((away || changed || lastShown == null) && !shouldStayStill()) {
                seconds = Develop.seconds(target)
                choreographer.postFrameCallback(frame)
            } else {
                draw(1f)
                rememberWeather()
            }
        }

        private fun rememberWeather() {
            startNanos = 0L
            lastShown = shownKey
        }

        /** Repaints as day or night when the phone's dark mode changes while the wallpaper is on screen. */
        fun themeChanged() {
            if (!visible) return
            val now = night()
            if (now == night) return
            night = now
            notifyColorsChanged()
            paintReading(store.coin)
        }

        override fun onDestroy() {
            engines.remove(this)
            choreographer.removeFrameCallback(frame)
            scope.cancel()
            unregisterReceiver(screenOff)
            super.onDestroy()
        }

        override fun onComputeColors(): WallpaperColors {
            val p = if (night) dna.palette.atNight() else dna.palette
            return WallpaperColors(
                android.graphics.Color.valueOf(p.layers[1]),
                android.graphics.Color.valueOf(p.skyHorizon),
                android.graphics.Color.valueOf(p.layers[3]),
            )
        }

        /** Draws the painting with the color [progress] of the way back (1 = the finished painting). */
        private fun draw(progress: Float) {
            val holder = surfaceHolder
            if (!visible || !holder.surface.isValid) return
            val size = holder.surfaceFrame
            if (size.width() <= 0 || size.height() <= 0) return
            val image = painting
            val canvas = runCatching { holder.lockHardwareCanvas() }.getOrNull() ?: return
            try {
                val w = canvas.width.toFloat()
                val h = canvas.height.toFloat()
                if (image == null) {
                    canvas.drawColor(if (night) 0xFF1B1B2B.toInt() else 0xFFF2ECE1.toInt())
                    return
                }
                develop.update(image, w, h, Develop.sunPixels(dna, to, w, h), progress, warmth, night)
                canvas.drawPaint(developPaint)
                if (to.rain > 0.01f) {
                    rain.update(dna, to.copy(rain = to.rain * progress), w, h, 0f, night)
                    canvas.drawPaint(rainPaint)
                }
                // The painter's signature: the wallet's .skr name, low on the right like on a canvas.
                // Only on a surface known to be the home screen, never on the lock screen.
                if (Build.VERSION.SDK_INT >= 34 && wallpaperFlags == WallpaperManager.FLAG_SYSTEM) seeker?.domain?.let { name ->
                    signaturePaint.textSize = h * 0.0135f
                    signaturePaint.color = if (night) 0xCCF2ECE1.toInt() else 0xCC2B2630.toInt()
                    canvas.drawText(name, w * 0.92f, h * 0.585f, signaturePaint)
                }
            } finally {
                holder.unlockCanvasAndPost(canvas)
            }
        }

        private fun shouldStayStill(): Boolean {
            val power = getSystemService(PowerManager::class.java)
            return !ValueAnimator.areAnimatorsEnabled() || power.isPowerSaveMode || power.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
        }
    }

    private companion object {
        const val REFRESH_MS = 15 * 60_000L
        const val STILL_REFRESH_MS = 60 * 60_000L
        const val GLANCE_MS = 30_000L
        const val MIN_FRAME_NANOS = 15_000_000L
    }
}
