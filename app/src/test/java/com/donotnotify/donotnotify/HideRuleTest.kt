package com.donotnotify.donotnotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NotiFilter (V2): "Masquer" rules — matching, storage format, V1 migration, archive cutoff. */
class HideRuleTest {

    private fun facts(pkg: String = "com.whatsapp", text: String = "hello", group: Boolean = false) =
        NotificationFacts(packageName = pkg, title = "Family", text = text, isGroupConversation = group)

    @Test
    fun `groups only matches group conversations only`() {
        val rule = HideRule(packages = listOf("com.whatsapp"), mode = HideMode.GROUPS_ONLY)
        assertTrue(rule.matches(facts(group = true)))
        assertFalse(rule.matches(facts(group = false)))
        assertFalse(rule.matches(facts(pkg = "org.signal", group = true)))
    }

    @Test
    fun `words ignore case and accents`() {
        val rule = HideRule(packages = listOf("com.whatsapp"), keywords = listOf("Réunion"))
        assertTrue(rule.matches(facts(text = "la reunion de parents")))
        assertFalse(rule.matches(facts(text = "rien")))
    }

    @Test
    fun `V1 hidden apps become one rule per mode`() {
        val rules = HideRule.fromHiddenApps(
            mapOf("com.temu" to HideMode.ALL, "com.shein" to HideMode.ALL, "com.whatsapp" to HideMode.GROUPS_ONLY),
            nameAll = "Hidden apps",
            nameGroups = "Hidden groups",
        )
        assertEquals(2, rules.size)
        assertEquals(listOf("com.shein", "com.temu"), rules[0].packages)
        assertEquals(HideMode.ALL, rules[0].mode)
        assertEquals("Hidden groups", rules[1].name)
        assertEquals(listOf("com.whatsapp"), rules[1].packages)
        assertEquals(HideMode.GROUPS_ONLY, rules[1].mode)
        assertTrue(HideRule.fromHiddenApps(emptyMap(), "a", "b").isEmpty())
    }

    @Test
    fun `stored rules round-trip and parse leniently`() {
        val rules = listOf(
            HideRule(id = "1", name = "Shops", packages = listOf("com.temu")),
            HideRule(id = "2", name = "Promo", keywords = listOf("promo"), mode = HideMode.GROUPS_ONLY, isEnabled = false),
        )
        assertEquals(rules, HideRule.parseList(HideRule.toJson(rules)))
        assertEquals(emptyList<HideRule>(), HideRule.parseList(null))
        assertEquals(emptyList<HideRule>(), HideRule.parseList("not json"))
        assertEquals(emptyList<HideRule>(), HideRule.parseList("""{"a":1}"""))
        // Missing fields take their defaults; a rule that would hide everything is dropped.
        val parsed = HideRule.parseList("""[{"packages":["com.a"]},{"name":"all","packages":[]}]""")
        assertEquals(1, parsed.size)
        assertEquals(HideMode.ALL, parsed[0].mode)
        assertTrue(parsed[0].isEnabled)
        assertTrue(parsed[0].id.isNotBlank())
    }

    @Test
    fun `rules with the same apps, mode and words have the same effect`() {
        val a = HideRule(id = "1", name = "A", packages = listOf("com.b", "com.a"), keywords = listOf("Promo"))
        val b = HideRule(id = "2", name = "B", packages = listOf("com.a", "com.b"), keywords = listOf("promo"), isEnabled = false)
        assertTrue(a.sameEffectAs(b))
        assertFalse(a.sameEffectAs(b.copy(mode = HideMode.GROUPS_ONLY)))
        assertFalse(a.sameEffectAs(b.copy(packages = listOf("com.a"))))
    }

    @Test
    fun `entries leave the Inbox after 30 days`() {
        val day = 24 * 60 * 60 * 1000L
        val now = 100 * day
        assertEquals(70 * day, InboxArchive.autoArchiveCutoff(now))
        assertEquals(30, InboxArchive.AUTO_ARCHIVE_DAYS)
    }

    @Test
    fun `an archived entry counts from its archiving in History`() {
        val n = SimpleNotification("App", "com.a", "t", "x", timestamp = 1_000L)
        assertEquals(1_000L, NotificationHistoryStorage.effectiveTime(n))
        assertEquals(5_000L, NotificationHistoryStorage.effectiveTime(n.copy(archivedAt = 5_000L)))
    }
}
