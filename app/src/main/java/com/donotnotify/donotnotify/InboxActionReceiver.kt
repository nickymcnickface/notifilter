package com.donotnotify.donotnotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Buttons of the Inbox notification (F2). Not exported: only this app's own PendingIntents,
 * which are explicit and immutable, can reach it.
 */
class InboxActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_PAUSE_1H = "com.nico.notifilter.action.PAUSE_1H"
        const val ACTION_RESUME = "com.nico.notifilter.action.RESUME"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_PAUSE_1H -> {
                InboxPause.pauseFor(context, InboxPause.ONE_HOUR_MS)
                InboxRefreshWorker.scheduleIn(context, InboxPause.ONE_HOUR_MS)
            }
            ACTION_RESUME -> {
                InboxPause.resume(context)
                InboxRefreshWorker.cancel(context)
            }
            else -> return
        }
        InboxNotifier.onPauseChanged(context)
    }
}
