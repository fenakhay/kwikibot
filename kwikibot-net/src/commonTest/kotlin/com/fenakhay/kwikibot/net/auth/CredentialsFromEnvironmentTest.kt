package com.fenakhay.kwikibot.net.auth

import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertFailsWith

class CredentialsFromEnvironmentTest {

    @Test
    fun `an OAuth token in the environment wins`() {
        val environment = mapOf("KWIKIBOT_OAUTH_TOKEN" to "secret", "KWIKIBOT_ACCOUNT" to "FenaBot")

        Credentials.fromEnvironment(environment = environment::get) shouldBe
            Credentials.OAuth2("secret", "FenaBot")
    }

    @Test
    fun `a bot password is read from three variables under the prefix`() {
        val environment = mapOf("ETY_ACCOUNT" to "FenaBot", "ETY_BOT_NAME" to "ety", "ETY_PASSWORD" to "p")

        Credentials.fromEnvironment("ETY", environment::get) shouldBe
            Credentials.BotPassword("FenaBot", "ety", "p")
    }

    @Test
    fun `a variable set to nothing counts as unset`() {
        val environment = mapOf("KWIKIBOT_OAUTH_TOKEN" to " ", "KWIKIBOT_ACCOUNT" to "")

        Credentials.fromEnvironment(environment = environment::get) shouldBe Credentials.Anonymous
    }

    @Test
    fun `the process environment is read when no other is given`() {
        val prefix = "KWIKIBOT_TEST_NEVER_SET_${Random.nextLong().toULong()}"

        Credentials.fromEnvironment(prefix) shouldBe Credentials.Anonymous
    }

    @Test
    fun `nothing set is anonymous and a bot password set only in part is a mistake`() {
        Credentials.fromEnvironment(environment = { null }) shouldBe Credentials.Anonymous

        val partial = mapOf("KWIKIBOT_ACCOUNT" to "FenaBot")
        assertFailsWith<IllegalStateException> { Credentials.fromEnvironment(environment = partial::get) }
    }

    @Test
    fun `a bot password missing any one of its three variables is a mistake`() {
        val complete =
            mapOf("KWIKIBOT_ACCOUNT" to "FenaBot", "KWIKIBOT_BOT_NAME" to "ety", "KWIKIBOT_PASSWORD" to "p")

        for (missing in complete.keys) {
            val partial = complete - missing
            val error =
                assertFailsWith<IllegalStateException> {
                    Credentials.fromEnvironment(environment = partial::get)
                }

            error.message shouldContain "set only in part"
        }
    }

    private val consumer =
        mapOf(
            "KWIKIBOT_OAUTH_CONSUMER_KEY" to "ck",
            "KWIKIBOT_OAUTH_CONSUMER_SECRET" to "cs-hush",
            "KWIKIBOT_OAUTH_ACCESS_TOKEN" to "at",
            "KWIKIBOT_OAUTH_ACCESS_SECRET" to "as-hush",
        )

    @Test
    fun `an OAuth 1 consumer is read from four variables with the account as its username`() {
        Credentials.fromEnvironment(environment = consumer::get) shouldBe
            Credentials.OAuth1("ck", "cs-hush", "at", "as-hush")

        val named = consumer + ("KWIKIBOT_ACCOUNT" to "FenaBot")
        Credentials.fromEnvironment(environment = named::get) shouldBe
            Credentials.OAuth1("ck", "cs-hush", "at", "as-hush", "FenaBot")

        val prefixed = consumer.mapKeys { it.key.replace("KWIKIBOT_", "ETY_") }
        Credentials.fromEnvironment("ETY", prefixed::get) shouldBe
            Credentials.OAuth1("ck", "cs-hush", "at", "as-hush")
    }

    @Test
    fun `an OAuth 1 consumer wins over a bot password set beside it`() {
        val both =
            consumer +
                mapOf(
                    "KWIKIBOT_ACCOUNT" to "FenaBot",
                    "KWIKIBOT_BOT_NAME" to "ety",
                    "KWIKIBOT_PASSWORD" to "p",
                )

        Credentials.fromEnvironment(environment = both::get) shouldBe
            Credentials.OAuth1("ck", "cs-hush", "at", "as-hush", "FenaBot")
    }

    @Test
    fun `an OAuth 1 consumer missing any of its four variables is a mistake naming no secret`() {
        for (missing in consumer.keys) {
            val partial = consumer - missing + (missing to " ")
            val error =
                assertFailsWith<IllegalStateException> {
                    Credentials.fromEnvironment(environment = partial::get)
                }

            error.message shouldContain "set only in part"
            consumer.keys.forEach { error.message shouldContain it }
            error.message shouldNotContain "hush"
        }
    }

    @Test
    fun `an OAuth 2 token and any part of an OAuth 1 consumer set together are refused`() {
        val both = consumer + ("KWIKIBOT_OAUTH_TOKEN" to "tok-hush")
        val error =
            assertFailsWith<IllegalStateException> { Credentials.fromEnvironment(environment = both::get) }
        error.message shouldContain "KWIKIBOT_OAUTH_TOKEN"
        error.message shouldContain "KWIKIBOT_OAUTH_ACCESS_SECRET"
        error.message shouldNotContain "hush"

        for (one in consumer.keys) {
            val token = mapOf("KWIKIBOT_OAUTH_TOKEN" to "tok-hush", one to consumer.getValue(one))
            assertFailsWith<IllegalStateException> { Credentials.fromEnvironment(environment = token::get) }
        }
    }
}
