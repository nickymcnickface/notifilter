package com.donotnotify.donotnotify

import com.donotnotify.donotnotify.HidingPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** NotiFilter's hiding decision: "Masquer" rules (apps, mode, words) and the exceptions. */
class HidingPolicyTest {

    private fun facts(
        title: String? = "Promo",
        text: String? = "-20% on everything",
        category: String? = null,
        isOngoing: Boolean = false,
        isForegroundService: Boolean = false,
        isNoClear: Boolean = false,
        isMedia: Boolean = false,
        isGroupSummary: Boolean = false,
        isGroupConversation: Boolean = false,
    ) = NotificationFacts(
        packageName = "com.shop",
        title = title,
        text = text,
        category = category,
        isOngoing = isOngoing,
        isForegroundService = isForegroundService,
        isNoClear = isNoClear,
        isMedia = isMedia,
        isGroupSummary = isGroupSummary,
        isGroupConversation = isGroupConversation,
    )

    /** [mode] null: no rule covers the app. Otherwise one rule naming it, with that mode. */
    private fun decide(
        f: NotificationFacts,
        mode: HideMode? = HideMode.ALL,
        paused: Boolean = false,
        otp: Boolean = true,
        keywords: List<String> = emptyList(),
    ) = HidingPolicy.decide(
        f,
        listOfNotNull(mode?.let { HideRule(name = "r", packages = listOf("com.shop"), mode = it) }),
        paused,
        otp,
        keywords,
    )

    private fun decideWith(f: NotificationFacts, vararg rules: HideRule) =
        HidingPolicy.decide(f, rules.toList(), paused = false, otpPassthrough = true, priorityKeywords = emptyList())

    // ---- F1: hidden apps --------------------------------------------------------------------

    @Test
    fun `a notification from a hidden app is hidden`() {
        assertEquals(Decision.HIDE, decide(facts()))
    }

    @Test
    fun `an app that is not hidden is left to the rules`() {
        assertEquals(Decision.SHOW, decide(facts(), mode = null))
    }

    @Test
    fun `nothing is hidden while paused`() {
        assertEquals(Decision.SHOW, decide(facts(), paused = true))
    }

    @Test
    fun `calls, alarms, media, navigation and running services always show`() {
        for (category in listOf("call", "missed_call", "alarm", "transport", "navigation", "stopwatch")) {
            assertEquals(category, Decision.SHOW, decide(facts(category = category)))
        }
        assertEquals(Decision.SHOW, decide(facts(isOngoing = true)))
        assertEquals(Decision.SHOW, decide(facts(isForegroundService = true)))
        assertEquals(Decision.SHOW, decide(facts(isNoClear = true)))
        assertEquals(Decision.SHOW, decide(facts(isMedia = true)))
    }

    @Test
    fun `other categories are hidden`() {
        assertEquals(Decision.HIDE, decide(facts(category = "promo")))
        assertEquals(Decision.HIDE, decide(facts(category = "msg")))
    }

    @Test
    fun `a hidden app's group summary is handled as a summary, never stored`() {
        assertEquals(Decision.SUMMARY, decide(facts(isGroupSummary = true)))
        assertEquals(Decision.SUMMARY, decide(facts(isGroupSummary = true), mode = HideMode.GROUPS_ONLY))
    }

    @Test
    fun `an ongoing summary still shows`() {
        assertEquals(Decision.SHOW, decide(facts(isGroupSummary = true, isOngoing = true)))
    }

    // ---- F4: groups only --------------------------------------------------------------------

    @Test
    fun `groups only hides group conversations and shows private messages`() {
        assertEquals(Decision.HIDE, decide(facts(isGroupConversation = true), mode = HideMode.GROUPS_ONLY))
        assertEquals(Decision.SHOW, decide(facts(isGroupConversation = false), mode = HideMode.GROUPS_ONLY))
    }

    // ---- F5: one-time codes -----------------------------------------------------------------

    @Test
    fun `a one-time code passes even from a hidden app`() {
        assertEquals(Decision.SHOW, decide(facts(title = "Bank", text = "Votre code est 482913")))
    }

    @Test
    fun `codes are found in many phrasings`() {
        val samples = listOf(
            "Votre code est 482913",
            "482913 est votre code de vérification",
            "Your verification code: 123-456",
            "OTP 7721 for your login",
            "Use 123 456 to sign in",
            "G-482913 is your Google verification code",
            "Ihr Bestätigungscode lautet 99812",
            "Code de connexion : 1234",
            "PIN: 4821",
        )
        for (sample in samples) {
            assertTrue(sample, HidingPolicy.looksLikeOtp(sample))
        }
    }

    @Test
    fun `ordinary numbers are not codes`() {
        val samples = listOf(
            "Your order 123456789 has shipped",
            "-20% on everything this weekend",
            "Price 1299,99 euros",
            "12 new messages",
            "Pin this chat with 3 friends",
            "Spinning class at 1800",
            "Delivery between 10:30 and 12:00",
        )
        for (sample in samples) {
            assertFalse(sample, HidingPolicy.looksLikeOtp(sample))
        }
    }

    @Test
    fun `a code too far from its keyword does not count`() {
        val far = "code " + "x".repeat(80) + " 482913"
        assertFalse(HidingPolicy.looksLikeOtp(far))
    }

    @Test
    fun `the code can sit in the title and the keyword in the text`() {
        assertTrue(HidingPolicy.looksLikeOtp("482913", "is your verification code"))
    }

    @Test
    fun `codes are hidden when the exception is off`() {
        assertEquals(Decision.HIDE, decide(facts(text = "Votre code est 482913"), otp = false))
    }

    // ---- F5: priority keywords --------------------------------------------------------------

    @Test
    fun `a priority keyword passes, ignoring case and accents`() {
        val f = facts(title = "Rappel", text = "Réunion URGENTE à l'école")
        assertEquals(Decision.SHOW, decide(f, keywords = listOf("urgente")))
        assertEquals(Decision.SHOW, decide(f, keywords = listOf("ecole")))
        assertEquals(Decision.SHOW, decide(f, keywords = listOf("  Réunion ")))
    }

    @Test
    fun `blank keywords never match`() {
        assertEquals(Decision.HIDE, decide(facts(), keywords = listOf("", "   ")))
    }

    @Test
    fun `keywords split on lines, commas and semicolons`() {
        assertEquals(
            listOf("Loulia", "urgent", "colis"),
            HidingPolicy.parseKeywords("Loulia\nurgent, colis;\n urgent ")
        )
    }

    // ---- V2: rules ---------------------------------------------------------------------------

    @Test
    fun `a rule hides only the apps it names`() {
        val rule = HideRule(packages = listOf("com.other", "com.shop"))
        assertEquals(Decision.HIDE, decideWith(facts(), rule))
        assertEquals(Decision.SHOW, decideWith(facts(), HideRule(packages = listOf("com.other"))))
    }

    @Test
    fun `a disabled rule hides nothing`() {
        assertEquals(Decision.SHOW, decideWith(facts(), HideRule(packages = listOf("com.shop"), isEnabled = false)))
    }

    @Test
    fun `a rule with words hides only notifications containing one`() {
        val rule = HideRule(packages = listOf("com.shop"), keywords = listOf("promo"))
        assertEquals(Decision.HIDE, decideWith(facts(title = "PROMO du jour"), rule))
        assertEquals(Decision.SHOW, decideWith(facts(title = "Your parcel", text = "is on its way"), rule))
    }

    @Test
    fun `an all-apps rule needs a word and hides any app's matching notification`() {
        val rule = HideRule(packages = emptyList(), keywords = listOf("newsletter"))
        assertTrue(rule.isValid)
        assertFalse(HideRule(packages = emptyList()).isValid)
        assertEquals(Decision.HIDE, decideWith(facts(text = "Our weekly newsletter"), rule))
        assertEquals(Decision.SHOW, decideWith(facts(), rule))
    }

    @Test
    fun `any matching rule hides, whatever the others say`() {
        val groups = HideRule(packages = listOf("com.shop"), mode = HideMode.GROUPS_ONLY)
        val words = HideRule(packages = listOf("com.shop"), keywords = listOf("-20%"))
        assertEquals(Decision.HIDE, decideWith(facts(isGroupConversation = false), groups, words))
        assertEquals(Decision.SHOW, decideWith(facts(text = "hello", isGroupConversation = false), groups, words))
    }

    @Test
    fun `a summary is held back only by a rule without words`() {
        val words = HideRule(packages = listOf("com.shop"), keywords = listOf("promo"))
        assertEquals(Decision.SHOW, decideWith(facts(isGroupSummary = true), words))
        assertEquals(Decision.SUMMARY, decideWith(facts(isGroupSummary = true), words, HideRule(packages = listOf("com.shop"))))
    }

    @Test
    fun `exceptions also pass the rules' words`() {
        val rule = HideRule(packages = emptyList(), keywords = listOf("code"))
        assertTrue(HidingPolicy.isException(facts(text = "Votre code est 482913"), otpPassthrough = true, priorityKeywords = emptyList()))
        assertEquals(Decision.SHOW, decideWith(facts(text = "Votre code est 482913"), rule))
    }
}
