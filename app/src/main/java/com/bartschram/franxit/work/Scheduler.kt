package com.bartschram.franxit.work

import android.content.Context
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * One nightly round that checks every product that's due (see NightWorker), at this phone's own moment between 2 and
 * 4 at night. One task rather than one per product: Android gives an app that isn't opened every day only some ten
 * minutes of background work a day, and a task per product used it up after two or three products (the rest waited
 * until the app was opened, and so did their price alerts).
 */
object Scheduler {

    private const val PREFS = "schedule"

    /** The one check for all products the app used to run at a time you chose. */
    private const val OLD_WORK = "daily-price-check"

    /** The nightly round. */
    private const val NIGHT_WORK = "night-round"

    /** Bumped when the way products are scheduled changes: then it's scheduled again once. 2: one round, no task per product. */
    private const val VERSION = 2

    /** Each product's own nightly task, before version 2. */
    private fun productWork(productId: Long) = "check-product-$productId"

    /** This phone's moment between 2:00 and 4:00 (from its anonymous id): not every phone at once. */
    internal fun nightTime(seed: String): LocalTime =
        LocalTime.of(2, 0).plusMinutes(java.util.Random(seed.hashCode().toLong() * 7919 + 104729).nextInt(2 * 60).toLong())

    /** The nightly round scheduled; the tasks of before removed ([productIds]: every product, for their old tasks). */
    fun ensureScheduled(context: Context, productIds: List<Long>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val again = prefs.getInt("version", 0) != VERSION
        val work = WorkManager.getInstance(context)
        work.cancelUniqueWork(OLD_WORK)
        if (again) productIds.forEach { work.cancelUniqueWork(productWork(it)) }
        scheduleNight(context, if (again) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP)
        if (again) prefs.edit { putInt("version", VERSION) }
    }

    /** A new product: the nightly round checks it (scheduled when it wasn't yet). */
    fun schedule(context: Context, @Suppress("UNUSED_PARAMETER") productId: Long) = scheduleNight(context, ExistingPeriodicWorkPolicy.KEEP)

    /** A deleted product: the round passes it by; an old task of its own, from before, is removed. */
    fun cancel(context: Context, productId: Long) {
        WorkManager.getInstance(context).cancelUniqueWork(productWork(productId))
    }

    private fun scheduleNight(context: Context, policy: ExistingPeriodicWorkPolicy) {
        val seed = context.getSharedPreferences("install", Context.MODE_PRIVATE).getString("id", null) ?: "franxit"
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(nightTime(seed))
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<NightWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(NIGHT_WORK, policy, request)
    }
}
