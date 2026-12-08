package com.donotnotify.donotnotify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * F2: the permanent, silent "Inbox" notification. It shows how many notifications the Inbox
 * holds, a count per app, the five latest entries when expanded, and only "Inbox (N)" on the
 * lock screen. Its buttons pause hiding for an hour or resume it. Its status-bar icon changes
 * when the Inbox holds something (7.4-nf.4): [smallIconFor].
 */
object InboxNotifier {
    const val NOTIFICATION_ID = 7_777
    const val CHANNEL_ID = "notifilter_inbox"
    const val EXTRA_OPEN_INBOX = "com.nico.notifilter.OPEN_INBOX"
    private const val ACTION_OPEN_INBOX = "com.nico.notifilter.action.OPEN_INBOX"
    private const val GROUP = "notifilter_inbox"
    private const val TAG = "InboxNotifier"

    /** Android drops updates past a few per second, so a burst is posted once it settles. */
    private const val DEBOUNCE_MS = 400L

    private val scheduler = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "inbox-notifier").apply { isDaemon = true }
    }
    private var pending: ScheduledFuture<*>? = null

    /** Refreshes the notification shortly, off the calling thread; bursts collapse into one post. */
    @Synchronized
    fun requestRefresh(context: Context) {
        val app = context.applicationContext
        pending?.cancel(false)
        pending = scheduler.schedule({ refreshNow(app) }, DEBOUNCE_MS, TimeUnit.MILLISECONDS)
    }

    /** Pause state changed: refresh the notification and the quick-settings tile. */
    fun onPauseChanged(context: Context) {
        requestRefresh(context)
        updateTile(context)
    }

    fun updateTile(context: Context) {
        try {
            TileService.requestListeningState(context, ComponentName(context, InboxTileService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "Tile update request failed", e)
        }
    }

    // canPost() checks POST_NOTIFICATIONS before notify(); lint can't see across the call.
    @SuppressLint("MissingPermission")
    fun refreshNow(context: Context) {
        try {
            val nm = NotificationManagerCompat.from(context)
            val entries = BlockedNotificationHistoryStorage(context).getHistory().map {
                InboxSummary.Entry(it.appLabel ?: it.packageName.orEmpty(), it.title, it.text, it.timestamp)
            }
            val summary = InboxSummary.build(entries)
            val pausedUntil = InboxPause.pausedUntil(context)
            val paused = InboxPause.isPausedAt(pausedUntil, System.currentTimeMillis())

            if (summary.total == 0 && !paused && InboxSettings.hideNotificationWhenEmpty(context)) {
                nm.cancel(NOTIFICATION_ID)
                return
            }
            if (!canPost(context, nm)) {
                // The Inbox tab shows a banner with the fix; see SetupState.canShowInboxNotification.
                Log.i(TAG, "Notifications not allowed: Inbox notification not shown")
                return
            }
            ensureChannel(context)
            nm.notify(NOTIFICATION_ID, build(context, summary, paused, pausedUntil))
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission missing", e)
        } catch (e: Exception) {
            Log.w(TAG, "Inbox notification refresh failed", e)
        }
    }

    private fun canPost(context: Context, nm: NotificationManagerCompat): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return false
        return nm.areNotificationsEnabled()
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.nf_channel_inbox),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.nf_channel_inbox_desc)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }

    /** An empty tray when the Inbox is empty, a tray with lines in it otherwise. */
    fun smallIconFor(total: Int): Int =
        if (total > 0) R.drawable.ic_stat_inbox_full else R.drawable.ic_stat_inbox

    private fun build(
        context: Context,
        summary: InboxSummary,
        paused: Boolean,
        pausedUntil: Long,
    ): android.app.Notification {
        val res = context.resources
        val countText = if (summary.total == 0) {
            context.getString(R.string.nf_inbox_empty)
        } else {
            res.getQuantityString(R.plurals.nf_inbox_count, summary.total, summary.total)
        }
        val pauseText = when {
            !paused -> null
            pausedUntil == Long.MAX_VALUE -> context.getString(R.string.nf_inbox_paused)
            else -> context.getString(
                R.string.nf_inbox_paused_until,
                DateFormat.getTimeFormat(context).format(Date(pausedUntil))
            )
        }

        val publicVersion = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIconFor(summary.total))
            .setContentTitle(context.getString(R.string.nf_inbox_public, summary.total))
            .setSubText(pauseText)
            .build()

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(smallIconFor(summary.total))
            .setContentTitle(countText)
            .setContentText(summary.perAppLine().ifEmpty { null })
            .setSubText(pauseText)
            .setContentIntent(openInboxIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setLocalOnly(true)
            .setGroup(GROUP)
            .setNumber(summary.total)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)

        if (summary.latest.isNotEmpty()) {
            val style = NotificationCompat.InboxStyle().setBigContentTitle(countText)
            summary.latest.forEach { style.addLine(it.line()) }
            val more = summary.total - summary.latest.size
            if (more > 0) style.setSummaryText(context.getString(R.string.nf_inbox_more, more))
            builder.setStyle(style)
        }

        if (paused) {
            builder.addAction(0, context.getString(R.string.nf_action_resume), actionIntent(context, InboxActionReceiver.ACTION_RESUME))
        } else {
            builder.addAction(0, context.getString(R.string.nf_action_pause_1h), actionIntent(context, InboxActionReceiver.ACTION_PAUSE_1H))
        }
        return builder.build()
    }

    fun openInboxIntent(context: Context): PendingIntent {
        // Own action and request code: PendingIntents ignore extras when matching, so sharing
        // HealthCheckWorker's (MainActivity, 0) would let one notification's tap carry the other's.
        // SINGLE_TOP delivers it to onNewIntent when NotiFilter is already open.
        val intent = Intent(context, MainActivity::class.java)
            .setAction(ACTION_OPEN_INBOX)
            .putExtra(EXTRA_OPEN_INBOX, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            context, NOTIFICATION_ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIntent(context: Context, action: String): PendingIntent {
        val intent = Intent(context, InboxActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context, action.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
