package com.donotnotify.donotnotify

import android.content.Context
import androidx.annotation.Keep
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.UUID

/**
 * NotiFilter (G4): a "Masquer" rule. Its apps' notifications are hidden: they skip the
 * notification panel and wait in the Inbox. One rule can cover dozens of apps.
 */
@Keep
data class HideRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    /** The apps covered; empty means every app, which then needs [keywords]. */
    val packages: List<String> = emptyList(),
    val mode: HideMode = HideMode.ALL,
    /** Optional: only hide notifications whose title or text contains one of these words. */
    val keywords: List<String> = emptyList(),
    val isEnabled: Boolean = true,
) {
    val isAllApps: Boolean get() = packages.isEmpty()

    fun covers(packageName: String): Boolean = isAllApps || packageName in packages

    /** Some apps, or every app narrowed by at least one word (it would hide everything otherwise). */
    val isValid: Boolean get() = packages.isNotEmpty() || keywords.any { it.isNotBlank() }

    /** Same apps, mode and words, whatever the name, id or switch. */
    fun sameEffectAs(other: HideRule): Boolean =
        packages.toSet() == other.packages.toSet() && mode == other.mode &&
            keywords.map { HidingPolicy.normalize(it) }.toSet() == other.keywords.map { HidingPolicy.normalize(it) }.toSet()

    /** Whether this rule hides that notification, before the exceptions of [HidingPolicy]. */
    fun matches(facts: NotificationFacts): Boolean {
        if (!isEnabled || !covers(facts.packageName)) return false
        if (mode == HideMode.GROUPS_ONLY && !facts.isGroupConversation) return false
        if (keywords.isEmpty()) return true
        return HidingPolicy.matchesPriorityKeyword(keywords, facts.title, facts.text, facts.bigText)
    }

    companion object {
        /** V1 hidden apps → rules: one for "everything" apps, one for "groups only" apps. */
        fun fromHiddenApps(apps: Map<String, HideMode>, nameAll: String, nameGroups: String): List<HideRule> =
            listOfNotNull(
                apps.filterValues { it == HideMode.ALL }.keys.sorted().takeIf { it.isNotEmpty() }
                    ?.let { HideRule(name = nameAll, packages = it, mode = HideMode.ALL) },
                apps.filterValues { it == HideMode.GROUPS_ONLY }.keys.sorted().takeIf { it.isNotEmpty() }
                    ?.let { HideRule(name = nameGroups, packages = it, mode = HideMode.GROUPS_ONLY) },
            )

        /**
         * Reads rules leniently, field by field: Gson would leave missing lists null in a Kotlin
         * non-null field. Drops rules that would hide nothing or everything ([isValid]).
         */
        fun parseList(json: String?): List<HideRule> {
            if (json.isNullOrBlank()) return emptyList()
            return try {
                val element = JsonParser.parseString(json)
                if (!element.isJsonArray) return emptyList()
                element.asJsonArray.mapNotNull { if (it.isJsonObject) fromJson(it.asJsonObject) else null }
            } catch (e: Exception) {
                emptyList()
            }
        }

        fun fromJson(o: JsonObject): HideRule? = try {
            fun strings(key: String): List<String> =
                o.get(key)?.takeIf { it.isJsonArray }?.asJsonArray
                    ?.mapNotNull { e: JsonElement -> if (e.isJsonPrimitive) e.asString.trim() else null }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    .orEmpty()
            val rule = HideRule(
                id = o.get("id")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString(),
                name = o.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().take(100),
                packages = strings("packages"),
                mode = o.get("mode")?.takeIf { it.isJsonPrimitive }
                    ?.let { runCatching { HideMode.valueOf(it.asString) }.getOrNull() } ?: HideMode.ALL,
                keywords = strings("keywords").map { it.take(100) },
                isEnabled = o.get("isEnabled")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: true,
            )
            rule.takeIf { it.isValid }
        } catch (e: Exception) {
            null
        }

        fun toJson(rules: List<HideRule>): String = Gson().toJson(rules)
    }
}

/**
 * NotiFilter (G4): the "Masquer" rules, kept in NotiFilter's preference file (backed up with the
 * other settings). On first use it takes over the V1 hidden-app list.
 */
class HideRuleStorage(context: Context) {

    companion object {
        private const val KEY = "hide_rules"
        private const val KEY_MIGRATED = "hide_rules_migrated_from_v1"
        private val lock = Any()

        @Volatile
        private var cache: List<HideRule>? = null
    }

    private val appContext = context.applicationContext
    private val prefs = NotiFilterPrefs.get(context)

    fun getAll(): List<HideRule> {
        cache?.let { return it }
        synchronized(lock) {
            cache?.let { return it }
            migrateFromV1IfNeeded()
            return HideRule.parseList(prefs.getString(KEY, null)).also { cache = it }
        }
    }

    /** Every package that some enabled rule hides (all-apps rules aside). */
    fun hiddenPackages(): Set<String> =
        getAll().filter { it.isEnabled }.flatMap { it.packages }.toSet()

    /** Adds [rule], or replaces the rule with the same id. */
    fun save(rule: HideRule) = update { rules ->
        if (rules.any { it.id == rule.id }) rules.map { if (it.id == rule.id) rule else it } else rules + rule
    }

    fun delete(id: String) = update { rules -> rules.filterNot { it.id == id } }

    fun setEnabled(id: String, enabled: Boolean) = update { rules ->
        rules.map { if (it.id == id) it.copy(isEnabled = enabled) else it }
    }

    fun addPackage(ruleId: String, packageName: String) = update { rules ->
        rules.map {
            if (it.id == ruleId && packageName !in it.packages) it.copy(packages = it.packages + packageName) else it
        }
    }

    /**
     * "Ne plus masquer": takes [packageName] out of every rule. A rule left with no app and no
     * word would hide every notification, so it is removed.
     */
    fun removePackageEverywhere(packageName: String) = update { rules ->
        rules.mapNotNull { rule ->
            if (packageName !in rule.packages) {
                rule
            } else {
                rule.copy(packages = rule.packages - packageName).takeIf { it.packages.isNotEmpty() }
            }
        }
    }

    /**
     * Import: adds each rule unless one hiding the same apps, the same way, with the same words
     * already exists. A clashing id gets a fresh one. Returns how many rules were added.
     */
    fun addUnlessPresent(imported: List<HideRule>): Int {
        var added = 0
        update { rules ->
            val result = rules.toMutableList()
            for (rule in imported.filter { it.isValid }) {
                if (result.any { it.sameEffectAs(rule) }) continue
                result += if (result.any { it.id == rule.id }) rule.copy(id = UUID.randomUUID().toString()) else rule
                added++
            }
            result
        }
        return added
    }

    private fun update(change: (List<HideRule>) -> List<HideRule>) {
        synchronized(lock) {
            val updated = change(getAll()).filter { it.isValid }
            prefs.edit().putString(KEY, HideRule.toJson(updated)).apply()
            cache = updated
        }
    }

    private fun migrateFromV1IfNeeded() {
        if (prefs.getBoolean(KEY_MIGRATED, false)) return
        val hiddenApps = HiddenAppsStorage(appContext)
        val migrated = HideRule.fromHiddenApps(
            hiddenApps.getAll(),
            appContext.getString(R.string.nf_rule_migrated_all),
            appContext.getString(R.string.nf_rule_migrated_groups),
        )
        val existing = HideRule.parseList(prefs.getString(KEY, null))
        prefs.edit()
            .putString(KEY, HideRule.toJson(existing + migrated))
            .putBoolean(KEY_MIGRATED, true)
            .apply()
        hiddenApps.clear()
    }
}
