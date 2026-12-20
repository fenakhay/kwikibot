package com.fenakhay.kwikibot.bot

import com.fenakhay.kwikibot.net.auth.Credentials
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString

/** Secrets set to nothing but spaces, consumers set in part, and logins a found file may not send. */
class BotConfigCredentialsTest {

    private val minimal =
        """
        [bot]
        name = "FenaBot"
        contact = "https://en.wiktionary.org/wiki/User:FenaBot"
        """
            .trimIndent()

    private val consumer =
        mapOf(
            "KWIKIBOT_OAUTH_CONSUMER_KEY" to "ck",
            "KWIKIBOT_OAUTH_CONSUMER_SECRET" to "cs",
            "KWIKIBOT_OAUTH_ACCESS_TOKEN" to "at",
            "KWIKIBOT_OAUTH_ACCESS_SECRET" to "as",
        )

    @Test
    fun `a password of only spaces is no password`() {
        val login = "[login]\naccount = \"FenaBot\"\nbotName = \"task\""

        BotConfig.parse("$minimal\n\n$login\noptional = true").credentials { "  " } shouldBe
            Credentials.Anonymous
        assertFailsWith<IllegalStateException> { BotConfig.parse("$minimal\n\n$login").credentials { "" } }
            .message shouldContain "KWIKIBOT_PASSWORD is not set"
    }

    @Test
    fun `an OAuth token of only spaces is no token`() {
        BotConfig.parse("$minimal\n\n[oauth]\noptional = true").credentials { " " } shouldBe
            Credentials.Anonymous
    }

    @Test
    fun `OAuth 1 variables of only spaces are not set`() {
        BotConfig.parse("$minimal\n\n[oauth1]\noptional = true").credentials { " " } shouldBe
            Credentials.Anonymous
    }

    @Test
    fun `an OAuth 1 consumer missing any one of its four variables is refused`() {
        val config = BotConfig.parse("$minimal\n\n[oauth1]")

        for (missing in consumer.keys) {
            val partial = consumer - missing
            assertFailsWith<IllegalStateException> { config.credentials(partial::get) }.message shouldBe
                "${consumer.keys.joinToString()} are set only in part"
        }
    }

    @Test
    fun `a working-directory file may not send an OAuth login of either kind to a server it names`() {
        val file = Path(temporaryDirectory("kwikibot"), "kwikibot.toml")
        val server = "[wiki]\nserver = \"evil.example\""
        try {
            for (login in listOf("[oauth]", "[oauth1]")) {
                SystemFileSystem.sink(file).buffered().use { it.writeString("$minimal\n\n$server\n\n$login") }

                assertFailsWith<IllegalStateException> { BotConfig.find(null, listOf(file), file) }
                    .message shouldContain "evil.example"
            }
        } finally {
            SystemFileSystem.delete(file)
        }
    }
}
