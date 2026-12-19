package com.fenakhay.kwikibot.net.transport

import io.kotest.matchers.shouldBe
import io.ktor.client.plugins.cookies.CookiesStorage
import io.ktor.http.Cookie
import io.ktor.http.Url
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

/** Which cookies the wiki client's jar keeps, and for which hosts it hands them back. */
class HostBoundCookiesTest {

    private val wiki = Url("https://en.wikipedia.org/w/api.php")

    @Test
    fun `a host cannot set a cookie for a domain it is not in`() = runTest {
        val jar = HostBoundCookies()

        jar.addCookie(
            Url("https://tool.example/x"),
            Cookie("enwikiSession", "planted", domain = "wikipedia.org"),
        )
        jar.addCookie(
            Url("https://tool.example/x"),
            Cookie("enwikiSession", "planted", domain = ".en.wikipedia.org"),
        )
        jar.addCookie(Url("https://en.wikipedia.org/x"), Cookie("all", "x", domain = "org"))

        jar.get(wiki).map { it.name } shouldBe emptyList()
    }

    @Test
    fun `the wiki's own cookies and those for its parent domain are kept`() = runTest {
        val jar = HostBoundCookies()

        jar.addCookie(wiki, Cookie("enwikiSession", "a"))
        jar.addCookie(wiki, Cookie("centralauth_User", "b", domain = ".wikipedia.org"))

        jar.get(wiki).map { it.name }.toSet() shouldBe setOf("enwikiSession", "centralauth_User")
        jar.get(Url("https://de.wikipedia.org/w/api.php")).map { it.name } shouldBe listOf("centralauth_User")
    }

    @Test
    fun `a cookie naming the host itself or no domain at all is handed to the jar`() = runTest {
        val kept = mutableListOf<String>()
        val jar =
            HostBoundCookies(
                object : CookiesStorage {
                    override suspend fun get(requestUrl: Url): List<Cookie> = emptyList()

                    override suspend fun addCookie(requestUrl: Url, cookie: Cookie) {
                        kept += cookie.name
                    }

                    override fun close() = Unit
                }
            )

        jar.addCookie(wiki, Cookie("named", "a", domain = "EN.Wikipedia.org"))
        jar.addCookie(wiki, Cookie("blank", "b", domain = " "))
        jar.addCookie(wiki, Cookie("dot", "c", domain = "."))
        jar.addCookie(wiki, Cookie("elsewhere", "d", domain = "example.org"))

        kept shouldBe listOf("named", "blank", "dot")
    }
}
