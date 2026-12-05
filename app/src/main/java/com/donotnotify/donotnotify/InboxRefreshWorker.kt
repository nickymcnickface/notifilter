package com.donotnotify.donotnotify

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Redraws the Inbox notification and the tile once a timed pause has ended. Hiding resumes on
 * its own at the deadline ([InboxPause] compares against the clock); this only refreshes the
 * "paused until" texts.
 */
class InboxRefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {

    override fun doWork(): Result {
        InboxNotifier.refreshNow(applicationContext)
        InboxNotifier.updateTile(applicationContext)
        return Result.success()
    }

    companion object {
        private const val NAME = "notifilter_pause_end"

        fun scheduleIn(context: Context, delayMs: Long) {
            val request = OneTimeWorkRequestBuilder<InboxRefreshWorker>()
                .setInitialDelay(delayMs + 5_000L, TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
