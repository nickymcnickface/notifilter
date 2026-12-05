package com.donotnotify.donotnotify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** NotiFilter's part of the export file, hidden-app storage format and pause deadline. */
class NotiFilterBackupTest {

    private fun successOf(json: String): ImportResult.Success {
        val r = RuleImport.parse(json)
        assertTrue("expected Success but was $r", r is ImportResult.Success)
        return r as ImportResult.Success
    }

    @Test
    fun `an export round-trips hidden apps and settings`() {
        val backup = NotiFilterBackup(
            hiddenApps = mapOf("com.whatsapp" to "GROUPS_ONLY", "com.temu" to "ALL"),
            otpPassthrough = false,
            priorityKeywords = listOf("urgent"),
            hideNotificationWhenEmpty = true,
            inboxDays = 21,
        )
        val json = RuleExportSerializer.toJson(
            RuleExport(
                locale = "fr-BE",
                rules = listOf(BlockerRule(packageName = "com.x", textFilter = "promo")),
                notifilter = backup
            )
        )
        val s = successOf(json)
        assertEquals(1, s.rules.size)
        assertEquals(backup, s.notifilter)
        assertEquals(
            mapOf("com.whatsapp" to HideMode.GROUPS_ONLY, "com.temu" to HideMode.ALL),
            s.notifilter!!.hiddenAppModes()
        )
    }

    @Test
    fun `an upstream DoNotNotify file has no NotiFilter part`() {
        val s = successOf("""{"version":2,"locale":"en","rules":[{"packageName":"com.x","textFilter":"a"}]}""")
        assertNull(s.notifilter)
    }

    @Test
    fun `a file with hidden apps but no rules still imports`() {
        val s = successOf("""{"version":2,"rules":[],"notifilter":{"hiddenApps":{"com.temu":"ALL"}}}""")
        assertEquals(0, s.rules.size)
        assertEquals(mapOf("com.temu" to HideMode.ALL), s.notifilter!!.hiddenAppModes())
    }

    @Test
    fun `an empty file without NotiFilter part is still an error`() {
        assertEquals(ImportResult.Error(ImportError.Empty), RuleImport.parse("""{"version":2,"rules":[]}"""))
    }

    @Test
    fun `unknown modes, blank packages and blank keywords are dropped, retention is clamped`() {
        val s = successOf(
            """{"rules":[{"packageName":"com.x","textFilter":"a"}],
               "notifilter":{"hiddenApps":{"com.a":"ALL","com.b":"SOMETIMES"," ":"ALL","com.c":null},
                             "priorityKeywords":["  urgent ","", "   "],
                             "inboxDays":400}}"""
        )
        val n = s.notifilter!!
        assertEquals(mapOf("com.a" to HideMode.ALL), n.hiddenAppModes())
        assertEquals(listOf("urgent"), n.priorityKeywords)
        assertEquals(InboxSettings.MAX_DAYS, n.inboxDays)
    }

    @Test
    fun `a malformed NotiFilter part is ignored, the rules still import`() {
        val s = successOf("""{"rules":[{"packageName":"com.x","textFilter":"a"}],"notifilter":{"hiddenApps":"oops"}}""")
        assertEquals(1, s.rules.size)
        assertNull(s.notifilter)
    }

    @Test
    fun `stored hidden apps parse leniently`() {
        assertEquals(
            mapOf("com.a" to HideMode.ALL, "com.b" to HideMode.GROUPS_ONLY),
            HiddenAppsStorage.parse("""{"com.a":"ALL","com.b":"GROUPS_ONLY","com.c":"NOPE"}""")
        )
        assertEquals(emptyMap<String, HideMode>(), HiddenAppsStorage.parse(null))
        assertEquals(emptyMap<String, HideMode>(), HiddenAppsStorage.parse("not json"))
    }

    @Test
    fun `a pause holds until its deadline, and forever when resumed by hand only`() {
        assertTrue(InboxPause.isPausedAt(pausedUntil = 2_000, now = 1_000))
        assertFalse(InboxPause.isPausedAt(pausedUntil = 1_000, now = 1_000))
        assertFalse(InboxPause.isPausedAt(pausedUntil = 0, now = 1_000))
        assertTrue(InboxPause.isPausedAt(pausedUntil = Long.MAX_VALUE, now = Long.MAX_VALUE - 1))
    }
}
