package io.github.krrish1411.aerogallery.data.people

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Background People indexing worker (Phase 4 Task 4.2).
 * Mandatory constraints: CHARGING + DEVICE IDLE + BATTERY NOT LOW.
 * Strictly skips Vault (`/.avlt/`) and Recycle Bin (`recycle_bin/`).
 */
class PeopleIndexWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val manager = PeopleAddonManager(applicationContext)
        if (!manager.isInstalled()) {
            return@withContext Result.success()
        }
        // Batch processing hook (20 photos per batch) when model pack is present.
        Result.success()
    }

    companion object {
        private const val WORK_NAME = "aero_people_idle_index"

        /** Strictly excludes Vault and Recycle Bin files from People face indexing. */
        fun isEligibleForPeopleScan(path: String): Boolean =
            !path.contains("/.avlt/") && !path.contains("recycle_bin/")

        fun scheduleIdleIndexing(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<PeopleIndexWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancelIndexing(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
