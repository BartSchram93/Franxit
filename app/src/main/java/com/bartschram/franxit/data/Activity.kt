package com.bartschram.franxit.data

import android.content.Context
import androidx.core.content.edit
import java.time.Duration
import java.time.Instant

/**
 * When you last used Franxit (lastActiveAt): the scheduled checks are spaced by it (see UpdatePolicy). Set when the app
 * comes to the foreground (opened, or back from another app, a price alert's notification included): only what you
 * do yourself, never a background check. Written at most once an hour, not at every screen or request.
 */
object Activity {

    private const val PREFS = "activity"
    private const val LAST_ACTIVE = "last_active_at"

    /** No new write while the last one is younger than this. */
    private val WRITE_EVERY: Duration = Duration.ofHours(1)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Your last use; null when not known yet (an install from before it was kept). */
    fun lastActiveAt(context: Context): Instant? =
        prefs(context).getLong(LAST_ACTIVE, -1).takeIf { it >= 0 }?.let(Instant::ofEpochMilli)

    /**
     * You use the app now. Returns your frequency before ([UpdatePolicy.Frequency.PAUSED] or every three days: you're
     * back, and what went stale meanwhile is refreshed).
     */
    fun markActive(context: Context, now: Instant = Instant.now()): UpdatePolicy.Frequency {
        val last = lastActiveAt(context)
        val before = UpdatePolicy.frequency(last, now)
        if (last == null || Duration.between(last, now) >= WRITE_EVERY) {
            prefs(context).edit { putLong(LAST_ACTIVE, now.toEpochMilli()) }
        }
        return before
    }

    /**
     * Your last use for the scheduled check. An install that updated to this version but wasn't opened since has none
     * yet: its first scheduled check starts the count, so a phone left alone is still paused in time.
     */
    fun lastActiveForSchedule(context: Context, now: Instant = Instant.now()): Instant =
        lastActiveAt(context) ?: now.also { prefs(context).edit { putLong(LAST_ACTIVE, it.toEpochMilli()) } }
}
