package com.donotnotify.donotnotify

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * NotiFilter's Inbox (F3): notifications from hidden apps and those blocked by a rule. Same file
 * as upstream's blocked history (kept out of every backup transport by data_extraction_rules),
 * with its own retention ([InboxSettings.inboxDays], 14 days by default) and a process-wide lock
 * because the listener and the UI both read-modify-write it.
 */
class BlockedNotificationHistoryStorage(private val context: Context) {

    companion object {
        private const val TAG = "BlockedNotificationHistoryStorage"
        private val lock = Any()
    }

    private val gson = Gson()
    private val historyFile = File(context.filesDir, "blocked_notification_history.json")
    private val retentionDays get() = InboxSettings.inboxDays(context)

    private fun cutoff(): Long = System.currentTimeMillis() - (retentionDays * 24 * 60 * 60 * 1000L)

    fun getHistory(): List<SimpleNotification> = synchronized(lock) { readUnlocked() }

    private fun readUnlocked(): List<SimpleNotification> {
        if (!historyFile.exists()) {
            return emptyList()
        }
        return try {
            val json = historyFile.readText()
            val type = object : TypeToken<List<SimpleNotification>>() {}.type
            val history: List<SimpleNotification> = gson.fromJson(json, type) ?: emptyList()
            // Filter out notifications older than the Inbox retention
            val cutoff = cutoff()
            history.filter { it.timestamp >= cutoff }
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

        // Prune notifications older than the Inbox retention
        val cutoff = cutoff()
        writeUnlocked(history.filter { it.timestamp >= cutoff })

        isNew
    }

    /** Puts back an entry removed by a swipe ("Annuler"), at its place in time. */
    fun restoreNotification(notification: SimpleNotification) {
        synchronized(lock) {
            val history = readUnlocked().filterNot { it.id != null && it.id == notification.id }
            writeUnlocked((history + notification).sortedByDescending { it.timestamp })
        }
    }

    fun deleteNotification(notification: SimpleNotification) {
        synchronized(lock) {
            val history = readUnlocked().toMutableList()
            history.remove(notification)
            writeUnlocked(history)
        }
    }

    /** "Tout supprimer" for one app in the Inbox. */
    fun deleteNotificationsFromPackage(packageName: String) {
        synchronized(lock) {
            writeUnlocked(readUnlocked().filterNot { it.packageName == packageName })
        }
    }

    fun clearHistory() {
        synchronized(lock) {
            if (historyFile.exists()) {
                historyFile.delete()
            }
        }
    }
}
