package com.donotnotify.donotnotify

import android.content.Context
import androidx.annotation.Keep

/**
 * NotiFilter's part of the export file (F6): hidden apps with their mode and the Inbox
 * settings. Written next to the rules in [RuleExport.notifilter]; files without it (upstream
 * DoNotNotify exports) import as before. @Keep for the same reason as [RuleExport]: R8 would
 * otherwise rename the fields in release builds.
 */
@Keep
data class NotiFilterBackup(
    /** Package name → [HideMode] name. */
    val hiddenApps: Map<String, String>? = null,
    val otpPassthrough: Boolean? = null,
    val priorityKeywords: List<String>? = null,
    val hideNotificationWhenEmpty: Boolean? = null,
    val inboxDays: Int? = null,
) {
    /** The hidden apps whose mode this version understands. */
    fun hiddenAppModes(): Map<String, HideMode> =
        hiddenApps.orEmpty().mapNotNull { (pkg, mode) ->
            val parsed = runCatching { HideMode.valueOf(mode) }.getOrNull()
            if (pkg.isBlank() || parsed == null) null else pkg to parsed
        }.toMap()

    companion object {
        const val MAX_KEYWORDS = 200
        const val MAX_KEYWORD_LENGTH = 100
        const val MAX_APPS = 1000

        /**
         * Cleans a backup read from a file: drops unknown modes and blank keywords, caps sizes,
         * and keeps the retention within range. Returns null when nothing usable is left.
         */
        fun sanitize(raw: NotiFilterBackup?): NotiFilterBackup? {
            if (raw == null) return null
            val apps = raw.hiddenAppModes().entries.take(MAX_APPS).associate { it.key to it.value.name }
            val keywords = raw.priorityKeywords
                ?.filterNotNull()
                ?.map { it.trim().take(MAX_KEYWORD_LENGTH) }
                ?.filter { it.isNotEmpty() }
                ?.take(MAX_KEYWORDS)
            val cleaned = NotiFilterBackup(
                hiddenApps = apps.ifEmpty { null },
                otpPassthrough = raw.otpPassthrough,
                priorityKeywords = keywords?.ifEmpty { null },
                hideNotificationWhenEmpty = raw.hideNotificationWhenEmpty,
                inboxDays = raw.inboxDays?.coerceIn(InboxSettings.MIN_DAYS, InboxSettings.MAX_DAYS),
            )
            return if (cleaned == NotiFilterBackup()) null else cleaned
        }

        fun current(context: Context): NotiFilterBackup = NotiFilterBackup(
            hiddenApps = HiddenAppsStorage(context).getAll().mapValues { it.value.name },
            otpPassthrough = InboxSettings.otpPassthrough(context),
            priorityKeywords = InboxSettings.priorityKeywords(context),
            hideNotificationWhenEmpty = InboxSettings.hideNotificationWhenEmpty(context),
            inboxDays = InboxSettings.inboxDays(context),
        )

        /**
         * Applies an imported backup: hidden apps are added (an imported mode wins), keywords
         * are merged, and the switches and retention take the file's values.
         */
        fun apply(context: Context, backup: NotiFilterBackup) {
            val apps = backup.hiddenAppModes()
            if (apps.isNotEmpty()) HiddenAppsStorage(context).merge(apps)
            backup.otpPassthrough?.let { InboxSettings.setOtpPassthrough(context, it) }
            backup.priorityKeywords?.let { imported ->
                val merged = (InboxSettings.priorityKeywords(context) + imported)
                    .distinctBy { HidingPolicy.normalize(it) }
                InboxSettings.setPriorityKeywords(context, merged)
            }
            backup.hideNotificationWhenEmpty?.let { InboxSettings.setHideNotificationWhenEmpty(context, it) }
            backup.inboxDays?.let { InboxSettings.setInboxDays(context, it) }
            InboxNotifier.requestRefresh(context)
        }
    }
}
