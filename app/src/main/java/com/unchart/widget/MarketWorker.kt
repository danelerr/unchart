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
import com.unchart.market.MarketWeather
import java.util.concurrent.TimeUnit

/**
 * Every 30 minutes, with network: read the market and redraw the widgets, so they never show an old day.
 * The wallpaper also refreshes when it becomes visible; this keeps widgets current when it isn't.
 * https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work
 */
class MarketWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = SeedStore(applicationContext)
        val coin = runCatching { MarketClient.fetch(listOf(store.coinId)).firstOrNull() }.getOrNull() ?: return Result.retry()
        store.coin = coin
        store.mood = MarketWeather.mood(coin)
        Widgets.refresh(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<MarketWorker>(30, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("unchart-market", ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
