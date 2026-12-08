package com.donotnotify.donotnotify

import android.content.Context
import androidx.annotation.Keep
import com.google.gson.JsonObject

/**
 * NotiFilter's part of the export file: the "Masquer" rules and the Inbox settings. Written next
 * to the rules in [RuleExport.notifilter]; files without it (upstream DoNotNotify exports) import
 * as before, and V1 files (hidden apps instead of rules) still import. @Keep for the same reason
 * as [RuleExport]: R8 would otherwise rename the fields in release builds.
 */
@Keep
data class NotiFilterBackup(
    /** V2: the "Masquer" rules. The export leaves out their ids, like the other rules'. */
    val hideRules: List<HideRule>? = null,
    /** V1 only: package name → [HideMode] name. Read on import, never written any more. */
    val hiddenApps: Map<String, String>? = null,
    val otpPassthrough: Boolean? = null,
    val priorityKeywords: List<String>? = null,
    val hideNotificationWhenEmpty: Boolean? = null,
    val confirmBeforeOpen: Boolean? = null,
) {
    /** The V1 hidden apps whose mode this version understands. */
    fun hiddenAppModes(): Map<String, HideMode> =
        hiddenApps.orEmpty().mapNotNull { (pkg, mode) ->
            val parsed = runCatching { HideMode.valueOf(mode) }.getOrNull()
            if (pkg.isBlank() || parsed == null) null else pkg to parsed
        }.toMap()

    companion object {
        const val MAX_KEYWORDS = 200
        const val MAX_KEYWORD_LENGTH = 100
        const val MAX_APPS = 1000
        const val MAX_RULES = 200

        /**
         * Reads the "notifilter" object of an export file field by field, dropping what this
         * version doesn't understand, and capping sizes. Null when nothing usable is left.
         */
        fun fromJson(o: JsonObject): NotiFilterBackup? {
            fun bool(key: String): Boolean? =
                o.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
            val rules = o.get("hideRules")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.mapNotNull { if (it.isJsonObject) HideRule.fromJson(it.asJsonObject) else null }
                ?.take(MAX_RULES)
            val apps = o.get("hiddenApps")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet()
                ?.mapNotNull { (pkg, value) ->
                    val mode = if (value.isJsonPrimitive) runCatching { HideMode.valueOf(value.asString) }.getOrNull() else null
                    if (pkg.isBlank() || mode == null) null else pkg to mode.name
                }
                ?.take(MAX_APPS)
                ?.toMap()
            val keywords = o.get("priorityKeywords")?.takeIf { it.isJsonArray }?.asJsonArray
                ?.mapNotNull { if (it.isJsonPrimitive) it.asString.trim().take(MAX_KEYWORD_LENGTH) else null }
                ?.filter { it.isNotEmpty() }
                ?.take(MAX_KEYWORDS)
            val backup = NotiFilterBackup(
                hideRules = rules?.ifEmpty { null },
                hiddenApps = apps?.ifEmpty { null },
                otpPassthrough = bool("otpPassthrough"),
                priorityKeywords = keywords?.ifEmpty { null },
                hideNotificationWhenEmpty = bool("hideNotificationWhenEmpty"),
                confirmBeforeOpen = bool("confirmBeforeOpen"),
            )
            return if (backup == NotiFilterBackup()) null else backup
        }

        fun current(context: Context): NotiFilterBackup = NotiFilterBackup(
            hideRules = HideRuleStorage(context).getAll(),
            otpPassthrough = InboxSettings.otpPassthrough(context),
            priorityKeywords = InboxSettings.priorityKeywords(context),
            hideNotificationWhenEmpty = InboxSettings.hideNotificationWhenEmpty(context),
            confirmBeforeOpen = InboxSettings.confirmBeforeOpen(context),
        )

        /** How many "Masquer" rules an import brings (a V1 file's hidden apps count as rules). */
        fun importedRules(context: Context, backup: NotiFilterBackup): List<HideRule> =
            backup.hideRules.orEmpty() + HideRule.fromHiddenApps(
                backup.hiddenAppModes(),
                context.getString(R.string.nf_rule_migrated_all),
                context.getString(R.string.nf_rule_migrated_groups),
            )

        /**
         * Applies an imported backup: its rules are added unless an identical one exists,
         * keywords are merged, and the switches take the file's values.
         */
        fun apply(context: Context, backup: NotiFilterBackup): Int {
            val rules = importedRules(context, backup)
            val added = HideRuleStorage(context).addUnlessPresent(rules)
            backup.otpPassthrough?.let { InboxSettings.setOtpPassthrough(context, it) }
            backup.priorityKeywords?.let { imported ->
                val merged = (InboxSettings.priorityKeywords(context) + imported)
                    .distinctBy { HidingPolicy.normalize(it) }
                InboxSettings.setPriorityKeywords(context, merged)
            }
            backup.hideNotificationWhenEmpty?.let { InboxSettings.setHideNotificationWhenEmpty(context, it) }
            backup.confirmBeforeOpen?.let { InboxSettings.setConfirmBeforeOpen(context, it) }
            InboxNotifier.requestRefresh(context)
            return added
        }
    }
}
