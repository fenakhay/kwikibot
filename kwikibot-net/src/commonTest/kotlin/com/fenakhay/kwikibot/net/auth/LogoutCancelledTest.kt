package com.fenakhay.kwikibot.net.auth

import com.fenakhay.kwikibot.net.transport.ApiEndpoint
import com.fenakhay.kwikibot.net.transport.ApiRequest
import com.fenakhay.kwikibot.net.transport.MediaWikiTransport
import io.kotest.matchers.shouldBe
import kotlin.test.Test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** What becomes of a session whose logout the wiki never got to answer. */
class LogoutCancelledTest {

    private fun answer(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    @Test
    fun `a logout cancelled before the wiki answers is cancelled and the session is kept`() = runTest {
        val asked = CompletableDeferred<Unit>()
        val transport =
            object : MediaWikiTransport {
                override val endpoint = ApiEndpoint("en.wiktionary.org")

                override suspend fun call(request: ApiRequest): JsonObject =
                    when {
                        request.action == "logout" -> {
                            asked.complete(Unit)
                            awaitCancellation()
                        }

                        request.params["meta"] == "tokens" ->
                            answer("""{"query":{"tokens":{"csrftoken":"abc","logintoken":"L"}}}""")

                        request.action == "login" -> answer("""{"login":{"result":"Success"}}""")

                        else -> answer("""{"query":{"userinfo":{"id":7,"name":"FenaBot"}}}""")
                    }
            }
        val manager = LoginManager(transport, Credentials.BotPassword("FenaBot", "task", "secret"))
        val identity = manager.login()

        val leaving = launch { manager.logout() }
        asked.await()
        leaving.cancelAndJoin()

        leaving.isCancelled shouldBe true
        manager.currentIdentity shouldBe identity
    }
}
