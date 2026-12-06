package com.donotnotify.donotnotify

import android.content.Context

/**
 * NotiFilter (G5): archiving moves entries out of the Inbox into History, marked with the time
 * they were archived; History then keeps them for its own retention (14 days by default),
 * counted from that time. "Annuler" moves an entry back.
 */
object InboxArchive {
    const val AUTO_ARCHIVE_DAYS = 30
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /** Entries older than this go to History by themselves. */
    fun autoArchiveCutoff(now: Long): Long = now - AUTO_ARCHIVE_DAYS * DAY_MS

    fun archive(context: Context, notification: SimpleNotification): List<SimpleNotification> =
        archiveWhere(context) { it == notification || (notification.id != null && it.id == notification.id) }

    fun archivePackage(context: Context, packageName: String): List<SimpleNotification> =
        archiveWhere(context) { it.packageName == packageName }

    fun archiveAll(context: Context): List<SimpleNotification> = archiveWhere(context) { true }

    /** Archives what has waited more than [AUTO_ARCHIVE_DAYS] days in the Inbox. */
    fun autoArchiveExpired(context: Context, now: Long = System.currentTimeMillis()): List<SimpleNotification> {
        val cutoff = autoArchiveCutoff(now)
        return archiveWhere(context, now) { it.timestamp < cutoff }
    }

    /** "Annuler": the entries leave History and go back to the Inbox as they were. */
    fun unarchive(context: Context, notifications: List<SimpleNotification>) {
        if (notifications.isEmpty()) return
        NotificationHistoryStorage(context).deleteByIds(notifications.mapNotNull { it.id }.toSet())
        BlockedNotificationHistoryStorage(context).restoreAll(notifications.map { it.copy(archivedAt = null) })
        InboxNotifier.requestRefresh(context)
    }

    private fun archiveWhere(
        context: Context,
        now: Long = System.currentTimeMillis(),
        predicate: (SimpleNotification) -> Boolean,
    ): List<SimpleNotification> {
        val taken = BlockedNotificationHistoryStorage(context).takeWhere(predicate)
        if (taken.isEmpty()) return taken
        val archived = taken.map { it.copy(archivedAt = now) }
        NotificationHistoryStorage(context).saveArchived(archived)
        InboxNotifier.requestRefresh(context)
        return archived
    }
}
