package com.donotnotify.donotnotify

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import java.io.File

class NotificationHistoryStorage(private val context: Context) {

    companion object {
        private const val TAG = "NotificationHistoryStorage"
        /** NotiFilter (G6): History keeps 14 days by default (upstream: 5). */
        const val DEFAULT_HISTORY_DAYS = 14
        private val lock = Any()

        /** An archived entry counts from the day it left the Inbox, not from when it arrived. */
        fun effectiveTime(n: SimpleNotification): Long = n.archivedAt ?: n.timestamp
    }

    private val gson = Gson()
    private val historyFile = File(context.filesDir, "notification_history.json")
    private val historyTmpFile = File(context.filesDir, "notification_history.json.tmp")
    private val sharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val historyDays get() = sharedPreferences.getInt("historyDays", DEFAULT_HISTORY_DAYS)

    fun getHistory(): List<SimpleNotification> {
        if (!historyFile.exists()) {
            return emptyList()
        }
        return try {
            val json = historyFile.readText()
            val type = object : TypeToken<List<SimpleNotification>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (e: JsonSyntaxException) {
            Log.e(TAG, "Corrupted notification history file, deleting", e)
            historyFile.delete()
            emptyList()
        } catch (e: Exception) {
            Log.e(TAG, "Error reading notification history", e)
            emptyList()
        }
    }

    fun saveNotification(notification: SimpleNotification) = synchronized(lock) {
        val history = getHistory().toMutableList()

        // Manually find and remove the old notification, ignoring the timestamp
        val index = history.indexOfFirst {
            it.appLabel == notification.appLabel &&
            it.packageName == notification.packageName &&
            it.title == notification.title &&
            it.text == notification.text
        }
        if (index != -1) {
            history.removeAt(index)
        }

        // Add the new or updated notification to the top of the list
        history.add(0, notification)
        
        // Prune old notifications
        val cutoff = System.currentTimeMillis() - (historyDays * 24 * 60 * 60 * 1000L)
        val filteredHistory = history.filter { effectiveTime(it) >= cutoff }

        val json = gson.toJson(filteredHistory)
        historyTmpFile.writeText(json)
        historyTmpFile.renameTo(historyFile)
    }

    /**
     * NotiFilter (G5): entries archived out of the Inbox. Kept in time order, and for
     * [historyDays] counted from the archiving.
     */
    fun saveArchived(archived: List<SimpleNotification>) {
        if (archived.isEmpty()) return
        synchronized(lock) {
            val ids = archived.mapNotNull { it.id }.toSet()
            val history = getHistory().filterNot { it.id != null && it.id in ids } + archived
            val cutoff = System.currentTimeMillis() - (historyDays * 24 * 60 * 60 * 1000L)
            val kept = history.filter { effectiveTime(it) >= cutoff }.sortedByDescending { it.timestamp }
            historyTmpFile.writeText(gson.toJson(kept))
            historyTmpFile.renameTo(historyFile)
        }
    }

    /** NotiFilter (G5): takes archived entries back out ("Annuler"). */
    fun deleteByIds(ids: Set<String>) {
        if (ids.isEmpty()) return
        synchronized(lock) {
            val history = getHistory().filterNot { it.id != null && it.id in ids }
            historyTmpFile.writeText(gson.toJson(history))
            historyTmpFile.renameTo(historyFile)
        }
    }

    fun deleteNotification(notification: SimpleNotification) {
        val history = getHistory().toMutableList()
        history.remove(notification)
        val json = gson.toJson(history)
        historyTmpFile.writeText(json)
        historyTmpFile.renameTo(historyFile)
    }

    fun deleteNotificationsFromPackage(packageName: String) {
        val history = getHistory().toMutableList()
        history.removeAll { it.packageName == packageName }
        val json = gson.toJson(history)
        historyTmpFile.writeText(json)
        historyTmpFile.renameTo(historyFile)
    }

    fun updateAppLabelForPackage(packageName: String, newAppLabel: String) {
        val history = getHistory()
        val updatedHistory = history.map {
            if (it.packageName == packageName) {
                it.copy(appLabel = newAppLabel)
            } else {
                it
            }
        }
        val json = gson.toJson(updatedHistory)
        historyTmpFile.writeText(json)
        historyTmpFile.renameTo(historyFile)
    }

    fun clearHistory() {
        if (historyFile.exists()) {
            historyFile.delete()
        }
    }
}
