package com.bartschram.franxit.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bartschram.franxit.data.Repository

/**
 * The nightly round (see Scheduler): every product that's due by how recently you used the app (UpdatePolicy), those
 * with a price alert first, four at a time; alerts are sent as each one is checked. Within Android's time for one task;
 * what doesn't fit (or had no connection) is tried again a little later, else checked when you open the app.
 */
class NightWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val round = Repository.get(applicationContext).checkNight(first = runAttemptCount == 0)
        // No connection (the phone's network asleep), or not all done in time: once more a little later, a few times.
        return if ((round.noConnection > 0 || round.notStarted > 0) && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
