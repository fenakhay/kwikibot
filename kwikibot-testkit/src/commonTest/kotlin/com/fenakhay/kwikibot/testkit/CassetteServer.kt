package com.fenakhay.kwikibot.testkit

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.http.parseQueryString
import io.ktor.util.flattenEntries
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A wiki behind an HTTP engine, for a cassette to record: it logs a bot password in with a session cookie,
 * takes an OAuth 2.0 bearer token, and reads, edits and uploads. Every request is kept, under a lock since
 * the engine answers concurrently.
 */
internal class CassetteServer {

    private val lock = Mutex()
    private val asked = mutableListOf<Map<String, String>>()
    private val texts = mutableMapOf("Volcano" to "ash")
    private var revision = 1L

    /** How many requests reached the server. */
    suspend fun count(): Int = lock.withLock { asked.size }

    /** The parameters of every request that reached the server, in order. */
    suspend fun requests(): List<Map<String, String>> = lock.withLock { asked.toList() }

    val engine: MockEngine = MockEngine { request -> answer(request) }

    private suspend fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        val body = request.body.toByteArray()
        val multipart = request.body.contentType?.match(ContentType.MultiPart.FormData) == true
        val form = if (multipart) emptyList() else parseQueryString(body.decodeToString()).flattenEntries()
        val params = (request.url.parameters.flattenEntries() + form).toMap()
        val loggedIn =
            request.headers[HttpHeaders.Cookie]?.contains("session=$SESSION") == true ||
                request.headers[HttpHeaders.Authorization] == "Bearer $ACCESS_TOKEN"
        return lock.withLock {
            asked += params
            when {
                multipart -> json("""{"upload":{"result":"Success","filename":"Lava.png"}}""")
                params["meta"] == "tokens" -> json(tokens(loggedIn))
                params["action"] == "login" -> login(params)
                params["meta"] == "userinfo" -> json(if (loggedIn) BOT_USER else ANONYMOUS_USER)
                params["meta"] == "siteinfo" -> json(SITEINFO)
                "revisions" in params["prop"].orEmpty() -> json(content(params.getValue("titles")))
                params["action"] == "edit" -> json(edit(params))
                else -> json("""{"error":{"code":"unexpected","info":"$params"}}""")
            }
        }
    }

    private fun tokens(loggedIn: Boolean): String {
        val csrf = if (loggedIn) CSRF_TOKEN else "+\\\\"
        return """{"query":{"tokens":{"logintoken":"$LOGIN_TOKEN","csrftoken":"$csrf"}}}"""
    }

    private fun MockRequestHandleScope.login(params: Map<String, String>): HttpResponseData =
        if (params["lgpassword"] == PASSWORD && params["lgtoken"] == LOGIN_TOKEN.replace("\\\\", "\\")) {
            respond(
                """{"login":{"result":"Success","lguserid":7,"lgusername":"TestBot"}}""",
                HttpStatusCode.OK,
                headersOf(
                    HttpHeaders.ContentType to listOf("application/json; charset=utf-8"),
                    HttpHeaders.SetCookie to listOf("session=$SESSION; Path=/"),
                ),
            )
        } else {
            json("""{"login":{"result":"Failed","reason":{"code":"wrongpassword","text":"Wrong."}}}""")
        }

    private fun content(title: String): String {
        val text = texts[title] ?: return """{"query":{"pages":[{"ns":0,"title":"$title","missing":true}]}}"""
        return """{"query":{"pages":[{"pageid":1,"ns":0,"title":"$title","revisions":[{"revid":$revision,
            "timestamp":"2026-01-01T00:00:00Z","slots":{"main":{"content":"$text"}}}]}]}}"""
    }

    private fun edit(params: Map<String, String>): String {
        val title = params.getValue("title")
        texts[title] = params.getValue("text")
        val old = revision++
        return """{"edit":{"result":"Success","pageid":1,"title":"$title","oldrevid":$old,
            "newrevid":$revision,"newtimestamp":"2026-01-02T00:00:00Z"}}"""
    }

    private fun MockRequestHandleScope.json(body: String): HttpResponseData =
        respond(
            body,
            HttpStatusCode.OK,
            headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8"),
        )

    companion object {
        const val PASSWORD = "hunter2-secret-password"
        const val ACCESS_TOKEN = "oauth-secret-access-token"
        const val SESSION = "cookie-secret-session"
        const val LOGIN_TOKEN = "logintoken-secret-123+\\\\"
        const val CSRF_TOKEN = "csrftoken-secret-456+\\\\"
        const val ANONYMOUS_ADDRESS_SEEN = "198.51.100.7"

        private const val BOT_USER =
            """{"query":{"userinfo":{"id":7,"name":"TestBot","groups":["*","user","bot"],
            "rights":["read","edit","upload","bot"]}}}"""

        private const val ANONYMOUS_USER =
            """{"query":{"userinfo":{"id":0,"name":"$ANONYMOUS_ADDRESS_SEEN","anon":true,"groups":["*"],"rights":["read"]}}}"""

        private const val SITEINFO =
            """{"query":{
              "general":{"wikiid":"testwiki","sitename":"Test Wiki","lang":"en",
                         "server":"//test.example.org","articlepath":"/wiki/$1",
                         "mainpage":"Main Page","generator":"MediaWiki 1.47.0"},
              "namespaces":{
                "0":{"id":0,"name":"","case":"first-letter"},
                "6":{"id":6,"name":"File","canonical":"File","case":"first-letter"}}}}"""
    }
}
