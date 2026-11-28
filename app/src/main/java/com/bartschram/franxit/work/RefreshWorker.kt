package com.bartschram.franxit.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bartschram.franxit.R
import com.bartschram.franxit.data.Repository
import com.bartschram.franxit.ui.t
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * "Refresh all" as Android's own background work, with a notification of how far it is ("Refreshing prices… 7/18"):
 * it goes on when you leave the app. (A phone's strictest battery saving can still stop it; what it didn't check is
 * checked when you next open the app, or at night.)
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = info(applicationContext, null)

    override suspend fun doWork(): Result = coroutineScope {
        val repo = Repository.get(applicationContext)
        runCatching { setForeground(info(applicationContext, null)) }
        // The notification follows the progress the app shows.
        val shown = launch {
            repo.progress.collect { progress -> progress?.let { runCatching { setForeground(info(applicationContext, it)) } } }
        }
        val summary = try {
            repo.checkAll()
        } finally {
            shown.cancel()
        }
        Result.success(workDataOf(FAILED to summary.failed))
    }

    companion object {
        const val NAME = "refresh-all"
        const val FAILED = "failed"
        private const val CHANNEL = "refreshing"
        private const val NOTIFICATION_ID = 7301

        /** Refreshes every product, unless a refresh is running already. */
        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
        }

        private fun info(context: Context, progress: Pair<Int, Int>?): ForegroundInfo {
            val manager = context.getSystemService(NotificationManager::class.java)
            // Quiet: no sound or pop-up, just there while it runs.
            manager.createNotificationChannel(NotificationChannel(CHANNEL, t("Refreshing prices"), NotificationManager.IMPORTANCE_LOW))
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_price)
                .setContentTitle(t("Refreshing prices…"))
                .setOngoing(true)
                .setSilent(true)
                .apply {
                    if (progress != null) {
                        setContentText("${progress.first}/${progress.second}")
                        setProgress(progress.second, progress.first, false)
                    } else {
                        setProgress(0, 0, true)
                    }
                }
                .build()
            return if (Build.VERSION.SDK_INT >= 29) {
                ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                ForegroundInfo(NOTIFICATION_ID, notification)
            }
        }
    }
}
