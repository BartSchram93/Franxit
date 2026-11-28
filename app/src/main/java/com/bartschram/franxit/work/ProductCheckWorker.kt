package com.bartschram.franxit.work

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bartschram.franxit.data.Activity
import com.bartschram.franxit.data.Repository
import com.bartschram.franxit.data.UpdatePolicy
import java.time.Instant
import java.time.LocalDate

/**
 * One product's nightly check (see Scheduler); alerts are sent by the repository as it checks. Only when it's due by
 * how recently you used the app (see UpdatePolicy): daily, every three days, or paused.
 */
class ProductCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getLong(PRODUCT, -1)
        val repo = Repository.get(applicationContext)
        // A product deleted in the meantime: its check stops.
        val product = if (id >= 0) repo.product(id) else null
        if (product == null) {
            if (id >= 0) Scheduler.cancel(applicationContext, id)
            return Result.success()
        }
        // The phone's one user follows it: their last use decides (never set by this background check itself).
        val now = Instant.now()
        val frequency = UpdatePolicy.forProduct(listOf(Activity.lastActiveForSchedule(applicationContext, now)), now)
        val due = UpdatePolicy.shouldCheck(
            UpdatePolicy.Trigger.SCHEDULED, frequency, product.lastChecked?.let(Instant::ofEpochMilli), product.lastError != null, now,
        )
        if (runAttemptCount == 0 && frequency != null) record(applicationContext, frequency, due)
        if (!due) return Result.success()
        // A failed check (no connection) is tried again a few times; a page that changed shows on the product.
        // (Six times, 15 minutes apart and more: the phone's network can sleep for a while at night.)
        return if (repo.checkOne(id, background = true).isFailure && runAttemptCount < 6) Result.retry() else Result.success()
    }

    companion object {
        const val PRODUCT = "product"
        private const val STATS = "update_stats"

        /** Tonight's scheduled checks counted (by frequency, checked or not) and logged: what the policy saves. */
        private fun record(context: Context, frequency: UpdatePolicy.Frequency, checked: Boolean) {
            val prefs = context.getSharedPreferences(STATS, Context.MODE_PRIVATE)
            val day = LocalDate.now().toString()
            // A new day: counted from zero.
            if (prefs.getString("day", null) != day) prefs.edit { clear(); putString("day", day) }
            prefs.edit {
                putInt(frequency.name, prefs.getInt(frequency.name, 0) + 1)
                if (checked) putInt("checked", prefs.getInt("checked", 0) + 1)
            }
            val counts = UpdatePolicy.Frequency.entries.associateWith { prefs.getInt(it.name, 0) }
            val summary = UpdatePolicy.Summary(
                products = counts.values.sum(),
                daily = counts.getValue(UpdatePolicy.Frequency.DAILY),
                everyThreeDays = counts.getValue(UpdatePolicy.Frequency.EVERY_3_DAYS),
                paused = counts.getValue(UpdatePolicy.Frequency.PAUSED),
                checked = prefs.getInt("checked", 0),
            )
            Log.i("FranxitUpdates", "$day $summary")
        }
    }
}
