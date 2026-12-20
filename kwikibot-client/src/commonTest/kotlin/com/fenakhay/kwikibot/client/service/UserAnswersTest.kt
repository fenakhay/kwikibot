package com.fenakhay.kwikibot.client.service

import com.fenakhay.kwikibot.client.internal.ApiUserService
import com.fenakhay.kwikibot.model.WikiError
import com.fenakhay.kwikibot.model.page.WikiId
import com.fenakhay.kwikibot.model.title.NamespaceMap
import com.fenakhay.kwikibot.net.auth.TokenStore
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import com.fenakhay.kwikibot.protocol.decode.ActivityDecoder
import com.fenakhay.kwikibot.protocol.decode.PageDecoder
import com.fenakhay.kwikibot.testkit.MockTransport
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

/** What the user service makes of answers about the session that say little, or say it oddly. */
class UserAnswersTest {

    @Test
    fun `an answer that does not say whether there are messages says there are none`() = runTest {
        val answers =
            listOf(
                "{}",
                """{"query":{}}""",
                """{"query":{"userinfo":{"id":7}}}""",
                """{"query":{"userinfo":{"id":7,"messages":{}}}}""",
            )

        answers.map { users(answer(it)).hasNewMessages() } shouldBe List(4) { false }
    }

    @Test
    fun `an answer about nobody has no preferences`() = runTest {
        users(answer("""{"query":{}}""")).preferences() shouldBe emptyMap()
    }

    @Test
    fun `a preference that is neither text nor a tick comes back as it was written`() = runTest {
        val transport =
            answer("""{"query":{"userinfo":{"options":{"rclimit":50,"watch":true,"hide":false}}}}""")

        users(transport).preferences() shouldBe mapOf("rclimit" to "50", "watch" to "1", "hide" to "0")
    }

    @Test
    fun `a refused preference is found where its name starts or ends the warning`() = runTest {
        val transport =
            answer(
                """{"warnings":[{"code":"validationfailed","module":"options","text":"math: not valid"},
                   {"code":"validationfailed","module":"options","text":"not valid: skin"},
                   {"code":"validationfailed","module":"options","text":"gender_x and x_gender and x-gender"}],
                   "options":"success"}"""
            )

        users(transport).setPreferences(mapOf("math" to "1", "skin" to "x", "gender" to "y")) shouldBe
            mapOf("math" to "math: not valid", "skin" to "not valid: skin")
    }

    @Test
    fun `a mail failure that names no code is a failure all the same`() = runTest {
        val failed =
            assertFailsWith<WikiError.Api> {
                users(answer("""{"emailuser":{"result":"Failure","errors":[{"text":"The mailer died."}]}}"""))
                    .email("Mailbox", "Hello", "Body")
            }

        failed.code shouldBe "failure"
        failed.info shouldBe "The mailer died."
    }

    private fun users(transport: MediaWikiTransport): UserService =
        ApiUserService(
            transport = transport,
            tokens = TokenStore(transport),
            activity = ActivityDecoder(PageDecoder(WikiId("testwiki"), NamespaceMap.CANONICAL)),
        )

    private fun answer(body: String) = MockTransport { request ->
        if (request.params["meta"] == "tokens") {
            MockTransport.json("""{"query":{"tokens":{"csrftoken":"TOKEN"}}}""")
        } else {
            MockTransport.json(body)
        }
    }

    @Test
    fun `a user service of anyone else's cannot tell whether there are new messages`() = runTest {
        val api = users(answer("{}"))
        val service =
            object : UserService by api {
                override suspend fun hasNewMessages(): Boolean = super<UserService>.hasNewMessages()
            }

        assertFailsWith<UnsupportedOperationException> { service.hasNewMessages() }.message shouldBe
            "this UserService cannot tell whether there are new messages"
    }
}
