package com.unchart.widget

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.unchart.SeedStore
import com.unchart.market.MarketClient
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Best effort every 30 minutes, only with a placed widget, network and sufficient battery.
 * The wallpaper also refreshes when it becomes visible; this keeps widgets current when it isn't.
 * https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
 */
class MarketWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = SeedStore(applicationContext)
        val now = System.currentTimeMillis()
        val old = Widgets.tokens(applicationContext, store).filter { id -> store.reading(id)?.let { now - it.fetchedAt in 0 until RECENT_MS } != true }
        if (old.isEmpty()) return Result.success()
        // One request for every token on the home screen. If it fails, the next run tries again.
        val readings = try {
            MarketClient.fetch(old)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.success()
        }
        readings.find { it.id == store.coinId }?.let { store.accept(it) }
        store.keepReadings(readings)
        Widgets.refresh(applicationContext)
        return Result.success()
    }

    companion object {
        private const val RECENT_MS = 5 * 60_000L

        fun schedule(context: Context) {
            val manager = WorkManager.getInstance(context)
            if (!Widgets.installed(context)) {
                manager.cancelUniqueWork("unchart-market")
                return
            }
            val request = PeriodicWorkRequestBuilder<MarketWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
                .build()
            manager.enqueueUniquePeriodicWork("unchart-market", ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}

/** Draws the widgets again after the app changed what they show (see [Widgets.refreshLater]). */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Widgets.refresh(applicationContext)
        return Result.success()
    }
}
