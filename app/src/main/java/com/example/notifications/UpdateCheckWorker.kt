package com.example.notifications

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.GamingVaultApp
import com.example.data.model.AlertFrequency
import com.example.data.model.SyncBannerState
import java.util.concurrent.TimeUnit

class UpdateCheckWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? GamingVaultApp ?: return Result.failure()
        return runCatching {
            val prefs = app.container.preferencesRepository.current()
            if (!prefs.notificationsEnabled && !isRetryWork()) {
                return@runCatching Result.success()
            }
            when (app.container.vaultRepository.syncFromWebsite(notifyOnNew = prefs.notificationsEnabled)) {
                is SyncBannerState.OfflineFallback -> {
                    if (runAttemptCount >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
                }
                else -> Result.success()
            }
        }.getOrElse {
            if (runAttemptCount >= MAX_RETRY_ATTEMPTS) Result.failure() else Result.retry()
        }
    }

    private fun isRetryWork(): Boolean = tags.contains(TAG_RETRY_QUEUE)

    companion object {
        private const val UNIQUE_WORK_NAME = "gaming_vault_update_check"
        private const val UNIQUE_RETRY_WORK_NAME = "gaming_vault_sync_retry"
        private const val TAG_RETRY_QUEUE = "retry_queue"
        private const val MAX_RETRY_ATTEMPTS = 4

        fun schedule(context: Context, frequency: AlertFrequency, enabled: Boolean) {
            val manager = WorkManager.getInstance(context)
            if (!enabled) {
                manager.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(
                frequency.hours,
                TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .build()

            manager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun enqueueImmediateRetry(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val retryRequest = OneTimeWorkRequestBuilder<UpdateCheckWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
                .addTag(TAG_RETRY_QUEUE)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_RETRY_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                retryRequest,
            )
        }

        fun cancelPendingRetry(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_RETRY_WORK_NAME)
        }
    }
}
