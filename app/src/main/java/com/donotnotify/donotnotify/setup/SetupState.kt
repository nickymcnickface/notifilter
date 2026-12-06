package com.donotnotify.donotnotify.setup

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.donotnotify.donotnotify.InboxNotifier

object SetupState {
    const val CURRENT_SETUP_VERSION = 1

    private const val PREFS = "settings"
    private const val KEY_SEEN_OEM_AUTOSTART = "seen_oem_autostart"
    private const val KEY_LAST_SEEN_SETUP_VERSION = "last_seen_setup_version"
    const val KEY_LAST_LISTENER_CONNECTED_MS = "last_listener_connected_ms"
    const val KEY_LAST_UNHEALTHY_NOTIF_MS = "last_unhealthy_notif_ms"

    fun isNotificationListenerEnabled(context: Context): Boolean {
        val enabled = NotificationManagerCompat.getEnabledListenerPackages(context)
        return enabled.contains(context.packageName)
    }

    /** API < 33 grants POST_NOTIFICATIONS implicitly; 33+ requires a runtime grant. */
    fun isPostNotificationsGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * NotiFilter: whether the permanent Inbox notification can reach the notification shade —
     * the runtime permission (Android 13+), the app's own "allow notifications" switch, and the
     * Inbox category, which the user can turn off by itself.
     */
    fun canShowInboxNotification(context: Context): Boolean {
        if (!isPostNotificationsGranted(context)) return false
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = context.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(InboxNotifier.CHANNEL_ID)
            if (channel != null && channel.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        return true
    }

    /**
     * The wizard's notification step: NotiFilter's Inbox lives in the shade, so the step shows
     * whenever its notification can't, on every Android version (not just 13+).
     */
    fun needsPostNotificationsStep(context: Context): Boolean = !canShowInboxNotification(context)

    /**
     * Where the user turns NotiFilter's notifications back on: the Inbox category when only it
     * is off, else the app's notification settings (the app's info page before Android 8).
     */
    fun notificationSettingsIntent(context: Context): Intent {
        val pkg = context.packageName
        return when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O ->
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
            isPostNotificationsGranted(context) &&
                NotificationManagerCompat.from(context).areNotificationsEnabled() ->
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, InboxNotifier.CHANNEL_ID)
            else ->
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun hasSeenOemAutostart(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SEEN_OEM_AUTOSTART, false)

    fun markOemAutostartSeen(context: Context) {
        prefs(context).edit().putBoolean(KEY_SEEN_OEM_AUTOSTART, true).apply()
    }

    fun lastSeenSetupVersion(context: Context): Int =
        prefs(context).getInt(KEY_LAST_SEEN_SETUP_VERSION, 0)

    fun setLastSeenSetupVersion(context: Context, version: Int) {
        prefs(context).edit().putInt(KEY_LAST_SEEN_SETUP_VERSION, version).apply()
    }

    fun shouldShowSetupWizard(context: Context): Boolean {
        if (!isNotificationListenerEnabled(context)) return true
        return lastSeenSetupVersion(context) < CURRENT_SETUP_VERSION
    }

    /** Wall-clock time of the listener's last sign of life (0 = never connected). */
    fun lastListenerAliveMs(context: Context): Long =
        prefs(context).getLong(KEY_LAST_LISTENER_CONNECTED_MS, 0L)

    /**
     * Records that the listener is alive right now: it connected, handled a notification, or the
     * health check found it connected. The pref key keeps its old name for existing installs.
     */
    fun recordListenerAlive(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_LISTENER_CONNECTED_MS, System.currentTimeMillis())
            .apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
