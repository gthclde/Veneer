package io.github.gthclde.veneer.feed

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.gthclde.veneer.VeneerApp
import java.util.concurrent.TimeUnit

/** Background feed refresh (brainstorm Q7): every few hours, only with a network connection. */
class FeedRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as VeneerApp).feedRefresher.refresh(maxAgeMs = TimeUnit.HOURS.toMillis(1))
        return Result.success()
    }

    companion object {
        private const val NAME = "feed-refresh"
        private const val INTERVAL_HOURS = 4L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<FeedRefreshWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
