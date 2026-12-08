package com.donotnotify.donotnotify

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.JsonParser

/**
 * NotiFilter's own settings live in their own SharedPreferences file, apart from upstream's
 * "settings", so merges from DoNotNotify stay clean. Like every preference file they follow
 * Android backup (data_extraction_rules); the Inbox contents do not.
 */
internal object NotiFilterPrefs {
    const val FILE = "notifilter"

    fun get(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}

/**
 * V1's hidden-app list (F1/F4). Since V2 the "Masquer" rules ([HideRuleStorage]) replace it:
 * it is read once to migrate, then emptied, and still parses V1 export files.
 */
class HiddenAppsStorage(context: Context) {

    companion object {
        private const val KEY = "hidden_apps"
        private val lock = Any()

        @Volatile
        private var cache: Map<String, HideMode>? = null

        /** Reads the stored JSON object, dropping blank packages and unknown modes. */
        internal fun parse(json: String?): Map<String, HideMode> {
            if (json.isNullOrBlank()) return emptyMap()
            return try {
                val obj = JsonParser.parseString(json).asJsonObject
                obj.entrySet().mapNotNull { (pkg, value) ->
                    val mode = runCatching { HideMode.valueOf(value.asString) }.getOrNull()
                    if (pkg.isBlank() || mode == null) null else pkg to mode
                }.toMap()
            } catch (e: Exception) {
                emptyMap()
            }
        }
    }

    private val prefs = NotiFilterPrefs.get(context)
    private val gson = Gson()

    fun getAll(): Map<String, HideMode> {
        cache?.let { return it }
        synchronized(lock) {
            cache?.let { return it }
            return parse(prefs.getString(KEY, null)).also { cache = it }
        }
    }

    fun modeFor(packageName: String): HideMode? = getAll()[packageName]

    /** Hides [packageName] with [mode], or un-hides it when [mode] is null. */
    fun set(packageName: String, mode: HideMode?) {
        synchronized(lock) {
            val updated = getAll().toMutableMap()
            if (mode == null) updated.remove(packageName) else updated[packageName] = mode
            save(updated)
        }
    }

    /** V2: emptied once its apps have become [HideRule]s. */
    fun clear() {
        synchronized(lock) { save(emptyMap()) }
    }

    /** Adds every entry of [apps]; an imported mode replaces the current one. */
    fun merge(apps: Map<String, HideMode>) {
        synchronized(lock) { save(getAll() + apps) }
    }

    private fun save(apps: Map<String, HideMode>) {
        prefs.edit().putString(KEY, gson.toJson(apps.mapValues { it.value.name })).apply()
        cache = apps.toMap()
    }
}

/** F2/F3/F5 settings. */
object InboxSettings {
    private const val KEY_OTP = "otp_passthrough"
    private const val KEY_KEYWORDS = "priority_keywords"
    private const val KEY_HIDE_WHEN_EMPTY = "hide_notification_when_empty"
    private const val KEY_CONFIRM_OPEN = "confirm_before_open"

    fun otpPassthrough(context: Context): Boolean =
        NotiFilterPrefs.get(context).getBoolean(KEY_OTP, true)

    fun setOtpPassthrough(context: Context, value: Boolean) =
        NotiFilterPrefs.get(context).edit().putBoolean(KEY_OTP, value).apply()

    fun priorityKeywords(context: Context): List<String> =
        HidingPolicy.parseKeywords(NotiFilterPrefs.get(context).getString(KEY_KEYWORDS, "").orEmpty())

    fun setPriorityKeywords(context: Context, keywords: List<String>) =
        NotiFilterPrefs.get(context).edit().putString(KEY_KEYWORDS, keywords.joinToString("\n")).apply()

    fun hideNotificationWhenEmpty(context: Context): Boolean =
        NotiFilterPrefs.get(context).getBoolean(KEY_HIDE_WHEN_EMPTY, false)

    fun setHideNotificationWhenEmpty(context: Context, value: Boolean) =
        NotiFilterPrefs.get(context).edit().putBoolean(KEY_HIDE_WHEN_EMPTY, value).apply()

    /**
     * 7.4-nf.4: off by default, a tap on an Inbox entry opens its app at once (and archives the
     * entry). On, the tap first shows the entry's details, as before.
     */
    fun confirmBeforeOpen(context: Context): Boolean =
        NotiFilterPrefs.get(context).getBoolean(KEY_CONFIRM_OPEN, false)

    fun setConfirmBeforeOpen(context: Context, value: Boolean) =
        NotiFilterPrefs.get(context).edit().putBoolean(KEY_CONFIRM_OPEN, value).apply()
}

/**
 * "Pause 1 h" and the quick-settings tile (F2, F6). While paused nothing goes to the Inbox:
 * hidden apps show normally and DoNotNotify's rules are treated as empty, so every notification
 * reaches the shade. The pause ends by itself; nothing needs to run at the deadline.
 */
object InboxPause {
    private const val KEY_UNTIL = "paused_until"
    const val ONE_HOUR_MS = 60 * 60 * 1000L

    /** [pausedUntil] is an epoch-ms deadline; [Long.MAX_VALUE] means "until resumed". */
    fun isPausedAt(pausedUntil: Long, now: Long): Boolean = pausedUntil > now

    fun pausedUntil(context: Context): Long =
        NotiFilterPrefs.get(context).getLong(KEY_UNTIL, 0L)

    fun isPaused(context: Context): Boolean =
        isPausedAt(pausedUntil(context), System.currentTimeMillis())

    fun pauseFor(context: Context, durationMs: Long) =
        setUntil(context, System.currentTimeMillis() + durationMs)

    fun pauseUntilResumed(context: Context) = setUntil(context, Long.MAX_VALUE)

    fun resume(context: Context) = setUntil(context, 0L)

    private fun setUntil(context: Context, until: Long) {
        // commit(): the listener may read this from another thread right after the tap.
        NotiFilterPrefs.get(context).edit().putLong(KEY_UNTIL, until).commit()
    }
}
