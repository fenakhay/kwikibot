package com.fenakhay.kwikibot.net

import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith

class UserAgentTest {

    @Test
    fun `a user agent prints as the header it sends`() {
        val agent = UserAgent("FenaBot", "2.0", "https://en.wiktionary.org/wiki/User:FenaBot")

        agent.toString() shouldBe agent.headerValue
        agent.headerValue shouldBe
            "FenaBot/2.0 (https://en.wiktionary.org/wiki/User:FenaBot) kwikibot/${UserAgent.LIBRARY_VERSION}"
    }

    @Test
    fun `a user agent without a name or a way to reach its operator is refused`() {
        assertFailsWith<IllegalArgumentException> { UserAgent(" ", "1.0", "https://example.org") }
        assertFailsWith<IllegalArgumentException> { UserAgent("FenaBot", "1.0", "") }
    }

    @Test
    fun `a part holding what no header may carry is refused with what to do about it`() {
        val control =
            assertFailsWith<IllegalArgumentException> { UserAgent("Fena\tBot", "1.0", "https://example.org") }
        val letters =
            assertFailsWith<IllegalArgumentException> {
                UserAgent("FenaBot", "1.0", "https://fr.wiktionary.org/wiki/Utilisateur:Hélène")
            }

        control.message shouldBe
            "the user agent's tool holds what no HTTP header may carry; percent-encode it: Fena\tBot"
        letters.message shouldBe
            "the user agent's contact holds what no HTTP header may carry; percent-encode it: " +
                "https://fr.wiktionary.org/wiki/Utilisateur:Hélène"
    }
}
