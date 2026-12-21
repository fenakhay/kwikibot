package com.fenakhay.kwikibot.fleet

import com.fenakhay.kwikibot.client.WikiConfig
import com.fenakhay.kwikibot.net.UserAgent
import com.fenakhay.kwikibot.net.auth.Credentials
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

/** Where accounts find their credentials, read from an environment each test sets. */
class AccountsCredentialsTest {

    private val config = WikiConfig(UserAgent("TestBot", "1.0", "https://example.org/TestBot"))

    @Test
    fun `an account whose credentials cannot be read opens no wiki`() = runTest {
        val refusing =
            Accounts(config, credentials = { error("no") }, clients = { _, _ -> error("not made") })

        assertFailsWith<IllegalStateException> { refusing.wiki(testEndpoint) }
        refusing.close()
    }

    @Test
    fun `the default account with nothing in the environment logs in as nobody`() = runTest {
        val fromEnvironment =
            Accounts(
                config,
                credentials = Accounts.credentialsIn { null },
                clients = { _, login -> error("would log in as $login") },
            )

        assertFailsWith<IllegalStateException> { fromEnvironment.wiki(testEndpoint) }.message!! shouldContain
            "Anonymous"
        Accounts(config).close()
    }

    @Test
    fun `accounts read the default account and named ones from the environment they are given`() {
        val environment =
            mapOf("KWIKIBOT_OAUTH_TOKEN" to "default token", "KWIKIBOT_ONE_OAUTH_TOKEN" to "one's token")
        val read = Accounts.credentialsIn(environment::get)

        read(null) shouldBe Credentials.OAuth2("default token")
        read("one") shouldBe Credentials.OAuth2("one's token")
        assertFailsWith<IllegalStateException> { read("two") }.message!! shouldContain "KWIKIBOT_TWO_"
    }

    @Test
    fun `a named account is looked for in the process environment unless told otherwise`() {
        assertFailsWith<IllegalStateException> { Accounts.namedCredentials("no-such-account") }
            .message!! shouldContain "KWIKIBOT_NO-SUCH-ACCOUNT_OAUTH_TOKEN"
    }
}
