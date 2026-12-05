package com.donotnotify.donotnotify

/**
 * What the permanent Inbox notification shows (F2): the total, a count per app (largest first)
 * and the latest entries. Pure so the wording rules are JVM-tested; [InboxNotifier] maps
 * [SimpleNotification]s to [Entry] and renders the result.
 */
data class InboxSummary(
    val total: Int,
    val perApp: List<Pair<String, Int>>,
    val latest: List<Entry>,
) {
    data class Entry(
        val app: String,
        val title: String?,
        val text: String?,
        val timestamp: Long,
    ) {
        /** "App — title", falling back to the text when there is no title. */
        fun line(): String {
            val body = title?.takeIf { it.isNotBlank() } ?: text?.takeIf { it.isNotBlank() } ?: ""
            return if (body.isEmpty()) app else "$app — $body"
        }
    }

    /** "WhatsApp 5 · Amazon 4 · Temu 3" */
    fun perAppLine(): String = perApp.joinToString(" · ") { (app, count) -> "$app $count" }

    companion object {
        const val MAX_LINES = 5

        fun build(entries: List<Entry>, maxLines: Int = MAX_LINES): InboxSummary {
            val perApp = entries
                .groupBy { it.app }
                .map { (app, items) -> Triple(app, items.size, items.maxOf { it.timestamp }) }
                // Most entries first; on a tie, the app heard from most recently.
                .sortedWith(compareByDescending<Triple<String, Int, Long>> { it.second }.thenByDescending { it.third })
                .map { it.first to it.second }
            val latest = entries.sortedByDescending { it.timestamp }.take(maxLines)
            return InboxSummary(entries.size, perApp, latest)
        }
    }
}
