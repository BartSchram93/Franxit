package com.bartschram.franxit.work

import android.content.Context
import androidx.core.content.edit

/**
 * What the last nightly round did: when Android started it, when it ended, and how it went. The Overview says from it
 * why prices weren't checked at night (Android didn't start the round, or there was no internet).
 */
object NightLog {

    private const val PREFS = "night"

    data class Round(val started: Long, val ended: Long?, val due: Int, val checked: Int, val noConnection: Int)

    fun started(context: Context, now: Long, due: Int) =
        prefs(context).edit { putLong("started", now); remove("ended"); putInt("due", due); putInt("checked", 0); putInt("no_connection", 0) }

    fun ended(context: Context, now: Long, checked: Int, noConnection: Int) =
        prefs(context).edit { putLong("ended", now); putInt("checked", checked); putInt("no_connection", noConnection) }

    /** The last round; null when none ran yet. */
    fun last(context: Context): Round? {
        val p = prefs(context)
        val started = p.getLong("started", -1).takeIf { it > 0 } ?: return null
        return Round(started, p.getLong("ended", -1).takeIf { it > 0 }, p.getInt("due", 0), p.getInt("checked", 0), p.getInt("no_connection", 0))
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
