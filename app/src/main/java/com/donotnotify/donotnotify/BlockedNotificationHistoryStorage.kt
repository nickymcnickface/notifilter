package com.donotnotify.donotnotify

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * NotiFilter's Inbox: notifications hidden by a rule. Same file as upstream's blocked history
 * (kept out of every backup transport by data_extraction_rules), with a process-wide lock
 * because the listener and the UI both read-modify-write it. Entries never expire here: they
 * leave by being archived ([InboxArchive]), by hand or after [InboxArchive.AUTO_ARCHIVE_DAYS].
 */
class BlockedNotificationHistoryStorage(private val context: Context) {

    companion object {
        private const val TAG = "BlockedNotificationHistoryStorage"
        private val lock = Any()
    }

    private val gson = Gson()
    private val historyFile = File(context.filesDir, "blocked_notification_history.json")
    fun getHistory(): List<SimpleNotification> = synchronized(lock) { readUnlocked() }

    private fun readUnlocked(): List<SimpleNotification> {
        if (!historyFile.exists()) {
            return emptyList()
        }
        return try {
            val json = historyFile.readText()
            val type = object : TypeToken<List<SimpleNotification>>() {}.type
            gson.fromJson<List<SimpleNotification>>(json, type) ?: emptyList()
        } catch (e: JsonSyntaxException) {
            Log.e(TAG, "Corrupted blocked notification history file, deleting", e)
            historyFile.delete()
            emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Error reading blocked notification history", e)
            emptyList()
        }
    }

    private fun writeUnlocked(history: List<SimpleNotification>) {
        historyFile.writeText(gson.toJson(history))
    }

    // Returns true if a new notification was added, false if it was a duplicate
    fun saveNotification(notification: SimpleNotification): Boolean = synchronized(lock) {
        val history = readUnlocked().toMutableList()

        // Manually find and remove the old notification, ignoring the timestamp
        val index = history.indexOfFirst {
            it.appLabel == notification.appLabel &&
            it.packageName == notification.packageName &&
            it.title == notification.title &&
            it.text == notification.text
        }

        val isNew = index == -1
        if (!isNew) {
            history.removeAt(index)
        }

        // Add the new or updated notification to the top of the list
        history.add(0, notification)
        writeUnlocked(history)

        isNew
    }

    /** Puts back entries taken out by archiving ("Annuler"), at their place in time. */
    fun restoreAll(notifications: List<SimpleNotification>) {
        if (notifications.isEmpty()) return
        synchronized(lock) {
            val ids = notifications.mapNotNull { it.id }.toSet()
            val history = readUnlocked().filterNot { it.id != null && it.id in ids }
            writeUnlocked((history + notifications).sortedByDescending { it.timestamp })
        }
    }

    fun deleteNotification(notification: SimpleNotification) {
        synchronized(lock) {
            val history = readUnlocked().toMutableList()
            history.remove(notification)
            writeUnlocked(history)
        }
    }

    /** Removes and returns the entries matching [predicate] (archiving moves them to History). */
    fun takeWhere(predicate: (SimpleNotification) -> Boolean): List<SimpleNotification> =
        synchronized(lock) {
            val (taken, kept) = readUnlocked().partition(predicate)
            if (taken.isNotEmpty()) writeUnlocked(kept)
            taken
        }

    fun clearHistory() {
        synchronized(lock) {
            if (historyFile.exists()) {
                historyFile.delete()
            }
        }
    }
}
