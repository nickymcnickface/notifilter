package com.donotnotify.donotnotify

import org.junit.Assert.assertEquals
import org.junit.Test

/** Wording of the permanent Inbox notification (F2). */
class InboxSummaryTest {

    private fun e(app: String, t: Long, title: String? = "t$t", text: String? = null) =
        InboxSummary.Entry(app, title, text, t)

    @Test
    fun `counts per app, largest first, ties broken by the most recent app`() {
        val s = InboxSummary.build(
            listOf(
                e("Temu", 1), e("WhatsApp", 2), e("Amazon", 3), e("WhatsApp", 4),
                e("Amazon", 5), e("Temu", 6), e("WhatsApp", 7)
            )
        )
        assertEquals(7, s.total)
        assertEquals(listOf("WhatsApp" to 3, "Temu" to 2, "Amazon" to 2), s.perApp)
        assertEquals("WhatsApp 3 · Temu 2 · Amazon 2", s.perAppLine())
    }

    @Test
    fun `latest entries come newest first and are capped`() {
        val s = InboxSummary.build((1L..9L).map { e("A", it) })
        assertEquals(listOf(9L, 8L, 7L, 6L, 5L), s.latest.map { it.timestamp })
    }

    @Test
    fun `a line uses the title, then the text, then the app alone`() {
        assertEquals("Temu — Flash sale", e("Temu", 1, title = "Flash sale").line())
        assertEquals("Temu — -70%", e("Temu", 1, title = " ", text = "-70%").line())
        assertEquals("Temu", e("Temu", 1, title = null, text = null).line())
    }

    @Test
    fun `an empty inbox has no lines`() {
        val s = InboxSummary.build(emptyList())
        assertEquals(0, s.total)
        assertEquals(emptyList<Pair<String, Int>>(), s.perApp)
        assertEquals("", s.perAppLine())
    }
}
