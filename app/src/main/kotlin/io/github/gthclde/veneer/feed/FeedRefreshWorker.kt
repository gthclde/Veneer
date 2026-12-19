package io.github.gthclde.veneer.feed

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.gthclde.veneer.VeneerApp
import java.util.concurrent.TimeUnit

/**
 * Feed refreshes as WorkManager jobs: every few hours in the background (brainstorm Q7), and
 * the ones started in the app (pull to refresh, opening the feed), so that leaving the app does
 * not stop them half way (owner's question). Android keeps the app running for a job; one that
 * is stopped anyway is run again later, and channels already refreshed are then skipped.
 */
class FeedRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val maxAgeMs = inputData.getLong(KEY_MAX_AGE, TimeUnit.HOURS.toMillis(1))
        (applicationContext as VeneerApp).feedRefresher.refresh(maxAgeMs)
        return Result.success()
    }

    companion object {
        private const val NAME = "feed-refresh"
        private const val NAME_NOW = "feed-refresh-now"
        private const val KEY_MAX_AGE = "max_age_ms"
        private const val INTERVAL_HOURS = 4L

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<FeedRefreshWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /**
         * A refresh of the channels older than [maxAgeMs], now: an expedited job, which needs no
         * notification on Android 12 and later (when the app has used up its share of those,
         * a normal job). It runs after one already waiting or running (that one may have had
         * another age, such as "all channels" after switching Shorts on). It also waits for the
         * 4-hourly job if that one is running (FeedRefresher.refresh, issue #42); channels
         * refreshed just before are then skipped.
         */
        fun runNow(context: Context, maxAgeMs: Long) {
            val request = OneTimeWorkRequestBuilder<FeedRefreshWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(workDataOf(KEY_MAX_AGE to maxAgeMs))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME_NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
