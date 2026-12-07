package com.riyadm.tellybari.core.data.update

import android.content.Context

/**
 * Reopening TellyBari after an in-app update. Android stops the app to replace it and does not start it again, which
 * leaves a TV viewer on the launcher after pressing "Update now". The updater marks the moment it hands the APK to
 * Android; the new version's `MY_PACKAGE_REPLACED` receiver calls [consume] and reopens the app only when that mark is
 * fresh — never after an update that came from somewhere else.
 */
object UpdateRelaunch {
    internal const val PREFS = "tellybari_updates"
    internal const val KEY_RELAUNCH_UNTIL = "relaunch_until"
    internal const val WINDOW_MS = 10L * 60 * 1000

    /** True (once) when this update was started by TellyBari's own updater in the last few minutes. */
    fun consume(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val until = prefs.getLong(KEY_RELAUNCH_UNTIL, 0L)
        if (until == 0L) return false
        prefs.edit().remove(KEY_RELAUNCH_UNTIL).apply()
        return now <= until
    }
}
