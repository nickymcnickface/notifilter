package com.donotnotify.donotnotify

import java.text.Normalizer

/** How NotiFilter treats a notification from an app on the hidden list. */
enum class HideMode {
    /** Every notification goes to the Inbox (Spren's "Hide" category). */
    ALL,

    /** Only group conversations go to the Inbox; private messages still reach the shade. */
    GROUPS_ONLY
}

/**
 * The facts about one posted notification that the hiding decision needs. The listener reads
 * them once from the StatusBarNotification so [HidingPolicy] stays pure and JVM-testable.
 */
data class NotificationFacts(
    val packageName: String,
    val title: String?,
    val text: String?,
    val bigText: String? = null,
    val category: String? = null,
    val isOngoing: Boolean = false,
    val isForegroundService: Boolean = false,
    val isNoClear: Boolean = false,
    val isMedia: Boolean = false,
    val isGroupSummary: Boolean = false,
    val isGroupConversation: Boolean = false,
)

/**
 * NotiFilter's hiding decision: the "Masquer" rules ([HideRule], with their mode and words) and
 * the exceptions that always reach the user. It runs before the upstream rules: a hidden
 * notification skips them entirely, a shown one is judged by them as usual.
 */
object HidingPolicy {

    enum class Decision {
        /** Leave it alone; DoNotNotify's rules still apply. */
        SHOW,

        /** Remove it from the shade and keep it in the Inbox. */
        HIDE,

        /**
         * A hidden app's group summary. It holds no message of its own, so it is never stored;
         * the listener cancels it only once no visible child is left under it, because
         * cancelling a summary also cancels its children.
         */
        SUMMARY
    }

    /** Categories that always reach the user, even from a hidden app. */
    private val ALWAYS_SHOWN_CATEGORIES = setOf(
        "call",        // Notification.CATEGORY_CALL
        "missed_call", // Notification.CATEGORY_MISSED_CALL
        "alarm",       // Notification.CATEGORY_ALARM
        "transport",   // Notification.CATEGORY_TRANSPORT (media playback)
        "navigation",  // Notification.CATEGORY_NAVIGATION
        "stopwatch"    // Notification.CATEGORY_STOPWATCH
    )

    fun decide(
        facts: NotificationFacts,
        rules: List<HideRule>,
        paused: Boolean,
        otpPassthrough: Boolean,
        priorityKeywords: List<String>,
    ): Decision {
        if (paused) return Decision.SHOW
        val covering = rules.filter { it.isEnabled && it.covers(facts.packageName) }
        if (covering.isEmpty()) return Decision.SHOW
        if (isAlwaysShown(facts)) return Decision.SHOW
        // A summary carries no message of its own; a rule narrowed by words can't judge it.
        if (facts.isGroupSummary) {
            return if (covering.any { it.keywords.isEmpty() }) Decision.SUMMARY else Decision.SHOW
        }
        if (covering.none { it.matches(facts) }) return Decision.SHOW
        if (isException(facts, otpPassthrough, priorityKeywords)) return Decision.SHOW
        return Decision.HIDE
    }

    /** One-time codes and priority keywords: they reach the user even when a rule would hide them. */
    fun isException(facts: NotificationFacts, otpPassthrough: Boolean, priorityKeywords: List<String>): Boolean =
        (otpPassthrough && looksLikeOtp(facts.title, facts.text, facts.bigText)) ||
            matchesPriorityKeyword(priorityKeywords, facts.title, facts.text, facts.bigText)

    /** Calls, alarms, media, navigation, running services and notifications that can't be cleared. */
    fun isAlwaysShown(facts: NotificationFacts): Boolean =
        facts.isOngoing ||
            facts.isForegroundService ||
            facts.isNoClear ||
            facts.isMedia ||
            facts.category in ALWAYS_SHOWN_CATEGORIES

    // ---- F5: one-time codes ------------------------------------------------------------------

    /** A 4–8 digit code, or two groups of three ("123 456", "123-456"), not part of a longer number. */
    private val CODE = Regex("(?<!\\d)(?<!\\d[.,])(\\d{4,8}|\\d{3}[ -]\\d{3})(?!\\d)(?![.,]\\d)")

    /** Words that say a number is a code. Short ones need word boundaries ("pin" in "spinning"). */
    private val CODE_WORD = Regex(
        "\\b(otp|pin|tan|2fa|mfa)\\b|code|codice|codigo|kod|verif|passcode|password|mot de passe|" +
            "one[- ]time|usage unique|authent|token|identifiant|connexion|login|sign[- ]in|bestatig"
    )

    /** How far apart, in characters, the code and its keyword may be. */
    private const val MAX_DISTANCE = 60

    /**
     * True when the text holds a 4–8 digit code within [MAX_DISTANCE] characters of a word such
     * as "code", "OTP", "vérification" or "PIN". Matching ignores case and accents.
     */
    fun looksLikeOtp(vararg parts: String?): Boolean {
        val text = normalize(parts.filterNotNull().joinToString(" \n "))
        if (text.isBlank()) return false
        val codes = CODE.findAll(text).map { it.range }.toList()
        if (codes.isEmpty()) return false
        val words = CODE_WORD.findAll(text).map { it.range }.toList()
        return codes.any { code ->
            words.any { word -> distance(code, word) <= MAX_DISTANCE }
        }
    }

    private fun distance(a: IntRange, b: IntRange): Int = when {
        a.last < b.first -> b.first - a.last
        b.last < a.first -> a.first - b.last
        else -> 0
    }

    // ---- F5: priority keywords ---------------------------------------------------------------

    /** True when any non-blank keyword appears in the title or text (case and accents ignored). */
    fun matchesPriorityKeyword(keywords: List<String>, vararg parts: String?): Boolean {
        val wanted = keywords.map { normalize(it).trim() }.filter { it.isNotEmpty() }
        if (wanted.isEmpty()) return false
        val text = normalize(parts.filterNotNull().joinToString(" \n "))
        return wanted.any { text.contains(it) }
    }

    /** Lower case without diacritics, so "Vérification" matches "verification". */
    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

    /** Splits the settings field into keywords: one per line or separated by commas. */
    fun parseKeywords(raw: String): List<String> =
        raw.split('\n', ',', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { normalize(it) }
}
