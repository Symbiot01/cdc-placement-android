package `in`.ewrpkgp.cdc.data.poller

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import `in`.ewrpkgp.cdc.CdcApplication
import java.util.concurrent.TimeUnit

class ErpSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? CdcApplication ?: return Result.failure()
        if (!app.isAppInForeground) {
            // A closed app must not sign into ERP. That login is what blocks the laptop,
            // and wiping cookies afterwards does not free the server session.
            val released = app.releaseErpSessionIfBackground()
            return if (released) Result.success() else Result.retry()
        }
        val res = app.backgroundPoller.pollOnce(logoutAfterCheck = false)
        return if (res.skippedReason == "error") {
            Result.retry()
        } else {
            Result.success()
        }
    }
}

object ErpSyncScheduler {

    private const val PERIODIC_WORK_NAME = "cdc_erp_15min_poller"
    private const val IMMEDIATE_WORK_NAME = "cdc_erp_immediate_poller"

    fun syncSchedule(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<ErpSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun triggerImmediateCheck(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<ErpSyncWorker>()
            .setConstraints(constraints)
            .build()

        wm.enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun enqueueSessionRelease(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<ErpSessionReleaseWorker>()
            .setConstraints(constraints)
            .build()
        wm.enqueueUniqueWork(
            RELEASE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancelSessionRelease(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(RELEASE_WORK_NAME)
    }

    private const val RELEASE_WORK_NAME = "cdc_erp_release_session"
}

/**
 * Backup logout for when the process is killed as the app closes.
 * Skips itself if the user has the app open again.
 */
class ErpSessionReleaseWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? CdcApplication ?: return Result.success()
        if (app.isAppInForeground) return Result.success()
        val released = app.releaseErpSessionIfBackground()
        return if (released) Result.success() else Result.retry()
    }
}
