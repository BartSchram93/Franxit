package com.bartschram.franxit.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.edit

/**
 * Android's battery saving for Franxit. An app that isn't opened every day gets little time in the background, and
 * phones from OnePlus, Oppo, Xiaomi and Samsung stop it sooner still: the nightly round (and the price alerts it sends)
 * then waits until the app is opened. With Franxit's battery on "Unrestricted" it runs at night.
 */
object Battery {

    /** Whether Android lets Franxit work in the background without its battery limits. */
    fun unrestricted(context: Context): Boolean =
        runCatching { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(true)

    /** Franxit's page in Android's settings, where its battery use is set ("Battery" → "Unrestricted"). */
    fun openSettings(context: Context) {
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(app) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }

    private const val PREFS = "battery"
    private const val ASK_EVERY_MS = 14L * 24 * 60 * 60 * 1000

    /** Whether to ask now (after setting a price alert): restricted, and not asked in the last two weeks. */
    fun shouldAsk(context: Context, now: Long = System.currentTimeMillis()): Boolean =
        !unrestricted(context) && now - context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("asked", 0) > ASK_EVERY_MS

    fun asked(context: Context, now: Long = System.currentTimeMillis()) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putLong("asked", now) }
}
