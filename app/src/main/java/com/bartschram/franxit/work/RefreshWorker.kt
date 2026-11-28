package com.bartschram.franxit.work

import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bartschram.franxit.data.Repository

/**
 * "Refresh all" as Android's own background work: it goes on when you leave the app. No foreground service (Google
 * Play asks a video for one): from Android 12 an expedited job, which Android gives some ten minutes, enough for the
 * 20 products at most; before, plain background work. (A phone's strictest battery saving can still stop it; what it
 * didn't check is checked when you next open the app, or at night.)
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val summary = Repository.get(applicationContext).checkAll()
        return Result.success(workDataOf(FAILED to summary.failed))
    }

    companion object {
        const val NAME = "refresh-all"
        const val FAILED = "failed"

        /** Refreshes every product, unless a refresh is running already. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>()
                // Before Android 12 an expedited job runs as a foreground service: not asked for there.
                .apply { if (Build.VERSION.SDK_INT >= 31) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
