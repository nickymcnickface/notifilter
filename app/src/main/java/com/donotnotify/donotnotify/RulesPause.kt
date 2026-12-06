package com.donotnotify.donotnotify

import android.content.Context

/**
 * The Rules tab's master switch. Pausing leaves every rule's own enabled flag untouched and
 * makes the listener behave as if there were no rules at all, so resuming restores exactly the
 * set that was active before. Notifications are still recorded in History while paused.
 *
 * NotiFilter (G7): one pause for the whole app. This switch, the quick-settings tile and the
 * Inbox notification's "Pause 1 h" all act on [InboxPause]; upstream's own flag is read once to
 * carry a pause set before the update over, then retired.
 */
object RulesPause {
    private const val PREFS = "settings"
    private const val KEY_PAUSED = "rules_paused"

    fun isPaused(context: Context): Boolean {
        migrateLegacyFlag(context)
        return InboxPause.isPaused(context)
    }

    fun setPaused(context: Context, paused: Boolean) {
        migrateLegacyFlag(context)
        if (paused) {
            InboxPause.pauseUntilResumed(context)
        } else {
            InboxPause.resume(context)
            InboxRefreshWorker.cancel(context)
        }
        InboxNotifier.onPauseChanged(context)
    }

    private fun migrateLegacyFlag(context: Context) {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_PAUSED)) return
        if (prefs.getBoolean(KEY_PAUSED, false)) InboxPause.pauseUntilResumed(context)
        prefs.edit().remove(KEY_PAUSED).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
