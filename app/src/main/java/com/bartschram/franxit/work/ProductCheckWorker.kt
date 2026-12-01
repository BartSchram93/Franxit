package com.bartschram.franxit.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * A product's own nightly task, from before the nightly round (NightWorker): one still planned removes itself; the
 * round checks the product.
 */
class ProductCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getLong(PRODUCT, -1)
        if (id >= 0) Scheduler.cancel(applicationContext, id)
        return Result.success()
    }

    companion object {
        const val PRODUCT = "product"
    }
}
