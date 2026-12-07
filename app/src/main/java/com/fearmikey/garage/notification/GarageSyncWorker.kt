package com.fearmikey.garage.notification

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fearmikey.garage.data.sync.GarageSyncRepository
import com.fearmikey.garage.data.sync.GarageSyncResult
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Runs Garage Server two-way sync in the background (see [GarageSyncScheduler]). Failures a retry
 * can't fix (not set up, password rejected, incompatible server, deletions awaiting confirmation,
 * the first-sync replace/merge question)
 * wait for the next period instead of retrying.
 */
@HiltWorker
class GarageSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val repository: GarageSyncRepository,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = when (val r = repository.syncNow(background = true)) {
        is GarageSyncResult.Success -> Result.success()
        is GarageSyncResult.Failure -> if (r.retryable && runAttemptCount < 3) Result.retry() else Result.failure()
        is GarageSyncResult.DeletesNeedConfirmation -> Result.failure()
        is GarageSyncResult.FirstSyncChoiceNeeded -> Result.failure()
    }

    companion object {
        const val PERIODIC_WORK_NAME = "garage-server-sync"
        const val ONE_TIME_WORK_NAME = "garage-server-sync-now"
        const val EDIT_WORK_NAME = "garage-server-sync-edit"
    }
}

/**
 * Schedules Garage Server sync: every 15 minutes (WorkManager's minimum) on any network, at app
 * start, shortly after each edit ([com.fearmikey.garage.data.sync.GarageSyncEditTrigger]) and on demand.
 */
object GarageSyncScheduler {
    private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun scheduleOrCancel(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<GarageSyncWorker>(15, TimeUnit.MINUTES).setConstraints(constraints).build()
            wm.enqueueUniquePeriodicWork(GarageSyncWorker.PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            wm.cancelUniqueWork(GarageSyncWorker.PERIODIC_WORK_NAME)
            wm.cancelUniqueWork(GarageSyncWorker.ONE_TIME_WORK_NAME)
            wm.cancelUniqueWork(GarageSyncWorker.EDIT_WORK_NAME)
        }
    }

    /** A sync soon (app start); keeps an already queued one. */
    fun syncSoon(context: Context) {
        val request = OneTimeWorkRequestBuilder<GarageSyncWorker>().setConstraints(constraints).build()
        WorkManager.getInstance(context).enqueueUniqueWork(GarageSyncWorker.ONE_TIME_WORK_NAME, ExistingWorkPolicy.KEEP, request)
    }

    /** Seconds between the last edit and the sync it triggers. */
    const val EDIT_DELAY_SECONDS = 45L

    /** States of the after-edit work currently queued (blocking: call off the main thread). */
    fun editWorkStates(context: Context): List<WorkInfo.State> =
        runCatching { WorkManager.getInstance(context).getWorkInfosForUniqueWork(GarageSyncWorker.EDIT_WORK_NAME).get().map { it.state } }
            .getOrDefault(emptyList())

    /** A sync [EDIT_DELAY_SECONDS] after an edit; [policy] from EditSyncPolicy.workPolicy. */
    fun syncAfterEdit(context: Context, policy: ExistingWorkPolicy) {
        val request = OneTimeWorkRequestBuilder<GarageSyncWorker>()
            .setConstraints(constraints)
            .setInitialDelay(EDIT_DELAY_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(GarageSyncWorker.EDIT_WORK_NAME, policy, request)
    }
}
