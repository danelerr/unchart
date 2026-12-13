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
import java.util.concurrent.TimeUnit

/**
 * Best effort every 30 minutes, only with a placed widget, network and sufficient battery.
 * The wallpaper also refreshes when it becomes visible; this keeps widgets current when it isn't.
 * https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
 */
class MarketWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!Widgets.installed(applicationContext)) return Result.success()
        val store = SeedStore(applicationContext)
        val coin = MarketClient.current(store, 5 * 60_000L) ?: return Result.success() // Next periodic run will try again.
        if (store.accept(coin)) Widgets.refresh(applicationContext)
        return Result.success()
    }

    companion object {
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

/** Repaints the widgets after the app changed what they show (see [Widgets.refreshLater]). */
class WidgetRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Widgets.refresh(applicationContext)
        return Result.success()
    }
}
