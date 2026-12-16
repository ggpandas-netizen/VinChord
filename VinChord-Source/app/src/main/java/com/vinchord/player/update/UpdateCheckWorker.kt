package com.vinchord.player.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vinchord.player.VinChordApplication
import java.util.concurrent.TimeUnit

/**
 * Periodic WorkManager background check (~24h interval, network-connected, battery-friendly,
 * exponential backoff on temporary failures). Reuses the exact same UpdateManager check logic.
 */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? VinChordApplication ?: return Result.success()
        val outcome = app.container.updateManager.checkForUpdates(
            force = true,
            fromBackground = true
        )
        return when (outcome) {
            is UpdateCheckResult.Error -> if (outcome.retryable && runAttemptCount < 3) {
                Result.retry()
            } else {
                Result.success()
            }
            else -> Result.success()
        }
    }
}

object UpdateScheduler {
    private const val UNIQUE_WORK_NAME = "vinchord_ota_periodic_check"

    fun schedulePeriodicChecks(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
            repeatInterval = 24L,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
            flexTimeInterval = 3L,
            flexTimeIntervalUnit = TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30L,
                TimeUnit.MINUTES
            )
            .build()

        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
